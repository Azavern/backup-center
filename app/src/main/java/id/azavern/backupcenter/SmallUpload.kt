package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.net.URLConnection
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal const val SMALL_UPLOAD_LIMIT = 5_000_000L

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
        if (!local.multipartEligible) throw Problem(R.string.resumable_local)
        val id = checkedDriveId(expected?.id ?: reservedId)
        val source = Source(local.size.toInt(), open) {
            checkpoint()
            drive.transport.checkService()
        }
        val folder: Remote
        val result = source.use {
            source.begin()
            checkpoint()
            val path = drive.branch(parent)
            protect(path)
            folder = path.first()
            if (!folder.folder) throw Problem(R.string.drive_bad_path)
            checkpoint()
            val existing = drive.match(folder.id, local.name)
            if (expected != null && existing != expected) changed()
            // A lost response may leave our own reserved ID visible on the next attempt.
            if (existing != null && existing.id != id) changed()
            if (existing == null) upload(drive, id, folder.id, local.name, source, checkpoint, beforePost)
            else {
                source.consume(null)
                existing
            }
        }
        val remote = if (result == null || result.size == null || result.parents.isEmpty() ||
            (result.sha256 == null && result.md5 == null)
        ) {
            checkpoint()
            drive.get(id)
        } else result
        if (remote.id != id || remote.name != local.name || remote.parents != listOf(folder.id) ||
            remote.folder || remote.shortcut
        ) throw Problem(R.string.resumable_unverified)
        val hash = if (remote.sha256 != null) source.sha256 else source.md5
        if (remote.size != local.size || hash != (remote.sha256 ?: remote.md5)) {
            throw Problem(R.string.resumable_conflict)
        }
        return remote
    }

    // One buffer per worker. On the single allowed 401 replay, validate each block
    // before writing it. At 5 MB the 77 SHA-256 block digests occupy 2,464 bytes.
    private class Source(
        val size: Int, private val open: () -> InputStream, private val checkpoint: () -> Unit
    ) : AutoCloseable {
        private val buffer = ByteArray(BLOCK)
        private val blocks = mutableListOf<ByteArray>()
        private val blockHash = MessageDigest.getInstance("SHA-256")
        private var input: InputStream? = null
        lateinit var sha256: String
            private set
        lateinit var md5: String
            private set

        fun begin() {
            checkpoint()
            input = reading { open() }
            readBlock(0)
        }

        private fun readBlock(offset: Int) = reading {
            val stream = checkNotNull(input)
            val length = minOf(BLOCK, size - offset)
            var filled = 0
            while (filled < length) {
                checkpoint()
                val read = stream.read(buffer, filled, length - filled)
                if (read !in 1..(length - filled)) throw Problem(R.string.local_changed)
                filled += read
            }
            if (offset + length == size && stream.read() != -1) throw Problem(R.string.local_changed)
            blockHash.update(buffer, 0, length)
            val digest = blockHash.digest()
            if (!::sha256.isInitialized) blocks.add(digest)
            else if (!digest.contentEquals(blocks[offset / BLOCK])) throw Problem(R.string.local_changed)
        }

        fun consume(output: OutputStream?) {
            val sha = MessageDigest.getInstance("SHA-256")
            val legacy = MessageDigest.getInstance("MD5")
            for (offset in 0 until size step BLOCK) {
                if (offset != 0) readBlock(offset)
                checkpoint()
                val length = minOf(BLOCK, size - offset)
                sha.update(buffer, 0, length)
                legacy.update(buffer, 0, length)
                output?.write(buffer, 0, length)
            }
            close()
            checkpoint()
            sha256 = sha.digest().toHexString()
            md5 = legacy.digest().toHexString()
        }

        override fun close() {
            val stream = input ?: return
            input = null
            reading { stream.close() }
        }

        private inline fun <T> reading(action: () -> T): T = try {
            action()
        } catch (_: IOException) {
            checkUploadActive()
            throw Problem(R.string.local_read_error)
        }
    }

    private fun upload(
        drive: GoogleDrive, id: String, parent: String, name: String, source: Source,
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
            if (attempt == 1) source.begin()
            beforePost()
            drive.transport.checkService()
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
                    connection.setFixedLengthStreamingMode(prefix.size + source.size + suffix.size)
                    connection.outputStream.use { stream ->
                        stream.write(prefix)
                        source.consume(stream)
                        stream.write(suffix)
                    }
                    val status = connection.responseCode
                    if (status == 401 && attempt == 0) continue
                    if (status == 409) return null
                    if (status !in 200..299) {
                        drive.transport.reject(connection.driveFailure(status))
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
