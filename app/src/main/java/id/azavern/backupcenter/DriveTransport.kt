package id.azavern.backupcenter

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection

private fun HttpsURLConnection.retryDelay(): Long {
    val raw = getHeaderField("Retry-After")?.trim() ?: return 0L
    raw.toLongOrNull()?.let { return if (it in 1..Long.MAX_VALUE / 2000L) it * 1000L else 0L }
    return try {
        val retryAt = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
        (retryAt.toEpochMilli() - (date.takeIf { it > 0L } ?: System.currentTimeMillis())).coerceAtLeast(0L)
    } catch (_: DateTimeParseException) {
        0L
    }
}

internal fun HttpsURLConnection.driveFailure(status: Int): DriveFailure {
    val delay = retryDelay()
    val reason = try {
        errorStream?.use { stream ->
            val errors = JSONObject(stream.readAccountText()).optJSONObject("error")?.optJSONArray("errors")
            errors?.optJSONObject(0)?.optString("reason")?.takeIf { it in KNOWN_REASONS }
        }
    } catch (_: org.json.JSONException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    val temporary = status == 408 || status == 429 || status in 500..599 ||
        (status == 403 && reason in RATE_REASONS)
    return DriveFailure(status, temporary, delay, reason)
}

private val RATE_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded", "sharingRateLimitExceeded")
private val KNOWN_REASONS = RATE_REASONS + setOf(
    "storageQuotaExceeded", "dailyLimitExceeded", "dailyLimitExceededUnreg", "downloadQuotaExceeded",
    "domainPolicy", "activeItemCreationLimitExceeded", "numChildrenInNonRootLimitExceeded"
)

internal class DriveTransport(
    private val token: (force: Boolean) -> String,
    private val connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection },
    private val pause: (Long) -> Unit = Thread::sleep,
    private val queued: Boolean = false,
    private val gate: ServiceGate? = null
) {
    private val stopped = java.util.concurrent.atomic.AtomicReference<DriveFailure?>()

    internal fun checkService() {
        stopped.get()?.let { throw it }
        gate?.check()
    }

    internal fun bearer(force: Boolean): String {
        checkService()
        return token(force)
    }

    internal fun reject(failure: DriveFailure): Nothing {
        if (queued) stopped.compareAndSet(null, failure)
        gate?.report(failure)
        throw failure
    }

    internal fun forQueue() = DriveTransport(token, connect, pause, queued = true, gate = gate)

    fun json(
        path: String,
        query: Map<String, String>,
        configure: ((HttpsURLConnection) -> Unit)? = null
    ): JSONObject = request(path, query, configure) { connection, _ ->
        val text = connection.inputStream.use { it.boundedText(8 * 1024 * 1024) }
        driveData { JSONObject(text) }
    }

    internal fun <T> media(id: String, offset: Long, read: (HttpsURLConnection, Int) -> T): T =
        request("files/" + checkedDriveId(id), mapOf("alt" to "media", "supportsAllDrives" to "true"), {
            it.setRequestProperty("Accept", "*/*")
            it.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) it.setRequestProperty("Range", "bytes=$offset-")
        }, read)

    private fun <T> request(
        path: String,
        query: Map<String, String>,
        configure: ((HttpsURLConnection) -> Unit)?,
        read: (HttpsURLConnection, Int) -> T
    ): T {
        if (!PATH.matches(path)) throw Problem(R.string.drive_bad_path)
        val params = query.entries.joinToString("&") { (name, value) ->
            URLEncoder.encode(name, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }
        val url = URL("https://www.googleapis.com/drive/v3/$path?$params")
        var refreshed = false
        var bearer = bearer(false)
        var retries = 0
        while (true) {
            if (Thread.currentThread().isInterrupted) throw CancellationException()
            checkService()
            try {
                return exchange(url, bearer, configure, read)
            } catch (error: DriveFailure) {
                if (error.status == 401 && !refreshed) {
                    refreshed = true
                    bearer = this.bearer(true)
                    continue
                }
                reject(error)
            } catch (_: IOException) {
                if (Thread.currentThread().isInterrupted) throw CancellationException()
                if (queued || configure != null || retries >= 2) throw Problem(R.string.drive_network_error)
            }
            try {
                pause(250L shl retries++)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException()
            }
        }
    }

    private fun <T> exchange(
        url: URL,
        bearer: String,
        configure: ((HttpsURLConnection) -> Unit)?,
        read: (HttpsURLConnection, Int) -> T
    ): T {
        if (bearer.isBlank() || bearer.any { it !in '!'..'~' }) throw Problem(R.string.account_refresh_error)
        val connection = connect(url)
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $bearer")
            connection.setRequestProperty("Accept", "application/json")
            configure?.invoke(connection)
            val status = connection.responseCode
            if (status !in 200..299) {
                throw connection.driveFailure(status)
            }
            return read(connection, status)
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.boundedText(max: Int): String {
        val data = ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val read = read(block)
            if (read < 0) break
            if (read == 0 || data.size() + read > max) throw Problem(R.string.drive_bad_response)
            data.write(block, 0, read)
        }
        return data.toString("UTF-8")
    }

    private companion object {
        val PATH = Regex("files(?:/[A-Za-z0-9_-]+)*")
    }
}
