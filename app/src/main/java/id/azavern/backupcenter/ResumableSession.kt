package id.azavern.backupcenter

import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection

internal class ResumableSession(
    private val token: (force: Boolean) -> String,
    private val connect: (URL) -> HttpsURLConnection,
    private val pause: (Long) -> Unit,
    private val checkpoint: (wait: Boolean) -> Boolean
) {
    private class PauseChunk : Exception()

    private fun checkChunk() {
        if (checkpoint(false)) throw PauseChunk()
    }

    fun transfer(
        metadata: JSONObject,
        total: Long,
        open: () -> InputStream,
        previous: String?,
        progress: (Long) -> Unit,
        save: (String) -> Unit
    ) {
        try {
            Chunks(open, total).use { source ->
                var uri = previous
                var offset = 0L
                var probe = previous != null
                var retries = 0
                var restarted = false
                while (true) {
                    if (checkpoint(true)) {
                        source.close()
                        if (uri != null) probe = true
                    }
                    if (uri == null) {
                        val data = metadata.toString().toByteArray()
                        val result = retry(retries) {
                            request(ENDPOINT, total, data, data.size, null)
                        }
                        if (result == null) {
                            retries++
                            continue
                        }
                        uri = checkedSession(result.location)
                        save(uri)
                    }
                    val statusOnly = probe || offset == total
                    val session = checkedSession(uri)
                    val length: Int
                    val result = try {
                        length = if (statusOnly) 0 else source.load(offset, ::checkChunk)
                        val range = if (statusOnly) "bytes */$total" else "bytes $offset-${offset + length - 1}/$total"
                        retry(retries) {
                            request(session, total, source.buffer, length, range)
                        }
                    } catch (_: PauseChunk) {
                        // The server may already have accepted part of this PUT. Keep the
                        // encrypted session and ask Drive for the offset after resuming.
                        source.close()
                        probe = true
                        continue
                    }
                    if (result == null) {
                        // A lost response can still mean part or all of the chunk arrived.
                        probe = true
                        retries++
                        continue
                    }
                    when (result.status) {
                        200, 201 -> {
                            if (result.id != metadata.getString("id")) throw Problem(R.string.resumable_unverified)
                            return
                        }
                        404, 410 -> {
                            if (restarted) throw Problem(R.string.resumable_expired)
                            restarted = true
                            uri = null
                            offset = 0L
                            retries = 0
                            progress(0L)
                        }
                        308 -> {
                            val next = acceptedBytes(result.range, total)
                            if (!statusOnly && next > offset + length) throw Problem(R.string.resumable_offset)
                            if (next > offset) {
                                retries = 0
                            } else if (!probe || offset == total) {
                                if (retries >= MAX_RETRIES) throw Problem(R.string.resumable_stalled)
                                waitBeforeRetry(retries++)
                            }
                            offset = next
                            progress(offset)
                        }
                    }
                    probe = false
                }
            }
        } catch (_: IOException) {
            checkUploadActive()
            throw Problem(R.string.resumable_local)
        }
    }

    private inline fun retry(attempt: Int, request: () -> Reply): Reply? {
        try {
            return request()
        } catch (failure: DriveFailure) {
            if (!failure.retryable || attempt >= MAX_RETRIES) throw failure
        } catch (_: IOException) {
            checkUploadActive()
            if (attempt >= MAX_RETRIES) throw Problem(R.string.drive_network_error)
        }
        waitBeforeRetry(attempt)
        return null
    }

    private fun waitBeforeRetry(attempt: Int) {
        checkUploadActive()
        try {
            pause(1000L shl attempt)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException()
        }
    }

    private data class Reply(
        val status: Int, val location: String? = null, val range: String? = null, val id: String? = null
    )

    private fun request(
        url: String, total: Long, body: ByteArray, length: Int, range: String?
    ): Reply {
        for (attempt in 0..1) {
            if (range == null) checkpoint(true) else checkChunk()
            val bearer = token(attempt == 1)
            if (bearer.isEmpty() || bearer.any { it !in '!'..'~' }) throw Problem(R.string.account_refresh_error)
            val connection = connect(URL(url))
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 60_000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.requestMethod = if (range == null) "POST" else "PUT"
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(length)
                connection.setRequestProperty("Authorization", "Bearer $bearer")
                if (range == null) {
                    connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connection.setRequestProperty("X-Upload-Content-Type", "application/octet-stream")
                    connection.setRequestProperty("X-Upload-Content-Length", total.toString())
                } else {
                    connection.setRequestProperty("Content-Type", "application/octet-stream")
                    connection.setRequestProperty("Content-Range", range)
                }
                connection.outputStream.use { out ->
                    var start = 0
                    while (start < length) {
                        if (range != null) checkChunk() else checkUploadActive()
                        val count = minOf(length - start, 64 * 1024)
                        out.write(body, start, count)
                        start += count
                    }
                }
                val status = connection.responseCode
                if (status == 401 && attempt == 0) continue
                if (range == null && status in 200..299) return Reply(status, location = connection.getHeaderField("Location"))
                if (range != null) {
                    when (status) {
                        308 -> return Reply(status, range = connection.getHeaderField("Range"))
                        404, 410 -> return Reply(status)
                        200, 201 -> {
                            val data = connection.inputStream.use { stream -> driveData { stream.readAccountText() } }
                            return Reply(status, id = driveData { JSONObject(data).get("id") as String })
                        }
                    }
                }
                val transient = when (status) {
                    408, 429, 500, 502, 503, 504 -> true
                    403 -> isRateLimit(connection)
                    else -> false
                }
                throw DriveFailure(status, transient)
            } finally {
                connection.disconnect()
            }
        }
        throw DriveFailure(401)
    }

    private fun isRateLimit(connection: HttpsURLConnection): Boolean {
        val reason = try {
            val data = connection.errorStream?.use { it.readAccountText() } ?: return false
            JSONObject(data).optJSONObject("error")?.optJSONArray("errors")
                ?.optJSONObject(0)?.optString("reason")
        } catch (_: org.json.JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        return reason == "rateLimitExceeded" || reason == "userRateLimitExceeded"
    }

    private fun checkedSession(value: String?): String {
        if (value.isNullOrBlank()) throw Problem(R.string.resumable_location)
        val uri = try {
            URI(value)
        } catch (_: java.net.URISyntaxException) {
            throw Problem(R.string.resumable_location)
        }
        if (uri.scheme != "https" || uri.rawAuthority !in HOSTS || uri.rawFragment != null
            || uri.rawPath != "/upload/drive/v3/files"
        ) throw Problem(R.string.resumable_location)
        return value
    }

    private fun acceptedBytes(range: String?, total: Long): Long {
        if (range == null) return 0L
        val end = RANGE.matchEntire(range)?.groupValues?.get(1)?.toLongOrNull()
        if (end == null || end !in 0L until total) throw Problem(R.string.resumable_offset)
        return end + 1
    }

    private companion object {
        const val MAX_RETRIES = 4
        const val ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&supportsAllDrives=true&fields=id"
        val HOSTS = setOf("www.googleapis.com", "content.googleapis.com", "upload.drive.google.com")
        val RANGE = Regex("bytes=0-([0-9]+)")
    }
}

private class Chunks(private val open: () -> InputStream, private val total: Long) : Closeable {
    val buffer = ByteArray(minOf(8L * 1024 * 1024, total).toInt())
    private var source: InputStream? = null
    private var position = 0L

    fun load(offset: Long, checkChunk: () -> Unit): Int {
        if (position > offset) close()
        val input = source ?: open().also { source = it }
        while (position < offset) {
            checkChunk()
            val remaining = offset - position
            val skipped = input.skip(remaining)
            position += when {
                skipped in 1..remaining -> skipped
                skipped == 0L && input.read() >= 0 -> 1L
                else -> throw Problem(R.string.resumable_local)
            }
        }
        val count = minOf(buffer.size.toLong(), total - offset).toInt()
        var read = 0
        while (read < count) {
            checkChunk()
            val n = input.read(buffer, read, minOf(64 * 1024, count - read))
            if (n <= 0) throw Problem(R.string.resumable_local)
            read += n
        }
        position += read
        if (position == total && input.read() != -1) throw Problem(R.string.resumable_local)
        return read
    }

    override fun close() {
        source?.close()
        source = null
        position = 0L
    }
}
