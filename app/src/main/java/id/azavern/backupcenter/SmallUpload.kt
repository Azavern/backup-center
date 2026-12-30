package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.URLConnection
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal const val SMALL_UPLOAD_LIMIT = 1_000_000L

internal fun GoogleDrive.reserveIds(count: Int): List<String> {
    require(count in 1..100)
    val result = transport.json(
        "files/generateIds", mapOf("count" to count.toString(), "space" to "drive", "type" to "files")
    )
    return driveData {
        val ids = result.getJSONArray("ids")
        require(ids.length() == count)
        val values = List(count) { checkedDriveId(ids.get(it) as String) }
        require(values.toSet().size == count)
        values
    }
}

internal class SmallUpload(
    private val connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    fun send(
        drive: GoogleDrive, local: Local, parent: String, expected: Remote?, reservedId: String,
        open: () -> InputStream, checkpoint: () -> Unit, beforePost: () -> Unit
    ): Remote {
        checkpoint()
        requireLocalName(local.name)
        if (local.folder || local.size !in 0L until SMALL_UPLOAD_LIMIT) throw Problem(R.string.resumable_local)
        val id = checkedDriveId(expected?.id ?: reservedId)
        val bytes = readSource(local.size.toInt(), open, checkpoint)
        checkpoint()
        val path = drive.branch(parent)
        protect(path)
        val folder = path.first()
        if (!folder.folder) throw Problem(R.string.drive_bad_path)
        checkpoint()
        val existing = drive.match(folder.id, local.name)
        if (expected != null && existing != expected) changed()
        // A lost response may leave our own reserved ID visible on the next attempt.
        if (existing != null && existing.id != id) changed()
        val result = existing ?: upload(drive, id, folder.id, local.name, bytes, checkpoint, beforePost)
        val remote = if (result == null || result.size == null || result.parents.isEmpty() ||
            (result.sha256 == null && result.md5 == null)
        ) {
            checkpoint()
            drive.get(id)
        } else result
        if (remote.id != id || remote.name != local.name || remote.parents != listOf(folder.id) ||
            remote.folder || remote.shortcut
        ) throw Problem(R.string.resumable_unverified)
        val algorithm = if (remote.sha256 != null) "SHA-256" else "MD5"
        val hash = MessageDigest.getInstance(algorithm).digest(bytes).toHexString()
        if (remote.size != local.size || hash != (remote.sha256 ?: remote.md5)) {
            throw Problem(R.string.resumable_conflict)
        }
        return remote
    }

    // Read once so that retries after token renewal and verification use exactly the bytes sent.
    private fun readSource(size: Int, open: () -> InputStream, checkpoint: () -> Unit): ByteArray {
        val bytes = ByteArray(size)
        try {
            open().use { source ->
                var offset = 0
                while (offset < size) {
                    checkpoint()
                    val read = source.read(bytes, offset, minOf(size - offset, BLOCK))
                    if (read <= 0) throw Problem(R.string.local_changed)
                    offset += read
                }
                if (source.read() != -1) throw Problem(R.string.local_changed)
            }
        } catch (_: IOException) {
            checkUploadActive()
            throw Problem(R.string.local_read_error)
        }
        return bytes
    }

    private fun upload(
        drive: GoogleDrive, id: String, parent: String, name: String, bytes: ByteArray,
        checkpoint: () -> Unit, beforePost: () -> Unit
    ): Remote? {
        val mime = URLConnection.guessContentTypeFromName(name)?.takeIf {
            !it.startsWith("application/vnd.google-apps.") && it.all { c -> c in '!'..'~' }
        } ?: "application/octet-stream"
        val metadata = JSONObject().put("id", id).put("name", name)
            .put("parents", JSONArray().put(parent)).put("mimeType", mime)
        val boundary = UUID.randomUUID().toString()
        val prefix = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
            "$metadata\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n").toByteArray()
        val suffix = "\r\n--$boundary--\r\n".toByteArray()

        for (attempt in 0..1) {
            checkpoint()
            val bearer = drive.transport.bearer(attempt == 1)
            if (bearer.isEmpty() || bearer.any { it !in '!'..'~' }) throw Problem(R.string.account_refresh_error)
            beforePost()
            checkUploadActive()
            try {
                val connection = connect(URL(ENDPOINT))
                try {
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 60_000
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Authorization", "Bearer $bearer")
                    connection.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                    connection.setFixedLengthStreamingMode(prefix.size + bytes.size + suffix.size)
                    connection.outputStream.use { stream ->
                        stream.write(prefix)
                        for (offset in bytes.indices step BLOCK) {
                            checkUploadActive()
                            stream.write(bytes, offset, minOf(BLOCK, bytes.size - offset))
                        }
                        stream.write(suffix)
                    }
                    val status = connection.responseCode
                    if (status == 401 && attempt == 0) continue
                    if (status == 409) return null
                    if (status !in 200..299) {
                        val retry = when (status) {
                            403 -> connection.isDriveRateLimit()
                            408, 429, 500, 502, 503, 504 -> true
                            else -> false
                        }
                        throw DriveFailure(status, retry, if (retry) connection.rateLimitDelayMillis() else 0L)
                    }
                    return driveData {
                        val item = connection.inputStream.use { JSONObject(it.readAccountText()) }
                        if (item.has("id") && item.get("id") != id) throw Problem(R.string.resumable_unverified)
                        if (item.has("id") && item.has("name") && item.has("mimeType")) item.toRemote() else null
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: IOException) {
                checkUploadActive()
                throw Problem(R.string.drive_network_error)
            }
        }
        throw DriveFailure(401)
    }

    private companion object {
        const val BLOCK = 64 * 1024
        const val ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files" +
            "?uploadType=multipart&supportsAllDrives=true&fields=$DRIVE_FIELDS"
    }
}
