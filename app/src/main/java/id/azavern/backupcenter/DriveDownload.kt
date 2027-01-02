package id.azavern.backupcenter

import java.io.IOException
import java.io.OutputStream
import javax.net.ssl.HttpsURLConnection

// A failed write belongs to the destination, not to the network retry loop.
private class DestinationFailure(val failure: IOException) : Exception(failure)

internal fun GoogleDrive.download(item: Remote, output: OutputStream, meter: Meter) {
    if (item.mime.startsWith("application/vnd.google-apps.")) throw Problem(R.string.restore_network_format)
    if (item.canDownload != true) throw Problem(R.string.restore_network_denied)
    val size = item.size?.takeIf { it >= 0 } ?: throw Problem(R.string.restore_network_size)
    val buffer = ByteArray(64 * 1024)
    var copied = 0L
    var reported = 0L
    do {
        // Never park a paused transfer with a live socket. After a pause ask
        // only for the suffix. The caller verifies the entire saved file.
        meter.checkpoint()
        val finished = try {
            transport.media(item.id, copied) { connection, status ->
                connection.verifyMedia(status, copied, size)
                connection.inputStream.use { input ->
                    while (true) {
                        if (meter.checkpoint(wait = false) && copied < size) return@media false
                        val count = input.read(buffer)
                        if (count == -1) break
                        if (count <= 0 || count.toLong() > size - copied) throw Problem(R.string.restore_network_size)
                        if (meter.checkpoint(wait = false)) return@media false
                        try {
                            output.write(buffer, 0, count)
                        } catch (error: IOException) {
                            throw DestinationFailure(error)
                        }
                        copied += count
                        if (copied - reported >= 256 * 1024 && copied < size) {
                            meter.report(copied)
                            reported = copied
                        }
                    }
                }
                if (copied != size) throw Problem(R.string.restore_network_size)
                true
            }
        } catch (error: DestinationFailure) {
            throw error.failure
        }
    } while (!finished)
}

private fun HttpsURLConnection.verifyMedia(status: Int, offset: Long, size: Long) {
    val range = getHeaderField("Content-Range")
    if (offset == 0L) {
        if (status != 200 || range != null) throw Problem(R.string.drive_bad_response)
    } else if (status != 206 || range != "bytes $offset-${size - 1}/$size") {
        // A full response to a range request must never be appended.
        throw Problem(R.string.drive_bad_response)
    }
    val length = getHeaderField("Content-Length")
    if (length != null && length.toLongOrNull() != size - offset) throw Problem(R.string.restore_network_size)
    val encoding = getHeaderField("Content-Encoding")
    if (encoding != null && !encoding.equals("identity", ignoreCase = true)) throw Problem(R.string.drive_bad_response)
}
