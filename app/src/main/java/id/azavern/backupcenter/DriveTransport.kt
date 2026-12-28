package id.azavern.backupcenter

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection

class DriveFailure(val status: Int, val retryable: Boolean = false) : Exception()

internal class DriveTransport(
    private val token: (force: Boolean) -> String,
    private val connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection },
    private val pause: (Long) -> Unit = Thread::sleep
) {
    fun json(
        path: String,
        query: Map<String, String>,
        configure: ((HttpsURLConnection) -> Unit)? = null
    ): JSONObject {
        if (!PATH.matches(path)) throw Problem(R.string.drive_bad_path)
        val params = query.entries.joinToString("&") { (name, value) ->
            URLEncoder.encode(name, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }
        val url = URL("https://www.googleapis.com/drive/v3/$path?$params")
        var refreshed = false
        var bearer = token(false)
        var retries = 0
        while (true) {
            if (Thread.currentThread().isInterrupted) throw CancellationException()
            try {
                return exchange(url, bearer, configure)
            } catch (error: DriveFailure) {
                if (error.status == 401 && !refreshed) {
                    refreshed = true
                    bearer = token(true)
                    continue
                }
                if (configure != null || !error.retryable || retries >= 2) throw error
            } catch (_: IOException) {
                if (configure != null || retries >= 2) throw Problem(R.string.drive_network_error)
            }
            try {
                pause(250L shl retries++)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException()
            }
        }
    }

    private fun exchange(
        url: URL,
        bearer: String,
        configure: ((HttpsURLConnection) -> Unit)?
    ): JSONObject {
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
                val retryable = when (status) {
                    403 -> limited(connection)
                    408, 429, 500, 502, 503, 504 -> true
                    else -> false
                }
                throw DriveFailure(status, retryable)
            }
            val text = connection.inputStream.use { it.boundedText(8 * 1024 * 1024) }
            return driveData { JSONObject(text) }
        } finally {
            connection.disconnect()
        }
    }

    private fun limited(connection: HttpsURLConnection): Boolean {
        val reason = try {
            val body = connection.errorStream?.use { it.boundedText(64 * 1024) } ?: return false
            JSONObject(body).optJSONObject("error")?.optJSONArray("errors")
                ?.optJSONObject(0)?.optString("reason")
        } catch (_: org.json.JSONException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: Problem) {
            null
        }
        return reason == "rateLimitExceeded" || reason == "userRateLimitExceeded"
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
