package id.azavern.backupcenter

import android.content.ContentResolver
import androidx.core.net.toUri
import android.os.SystemClock
import org.json.JSONObject
import java.io.InputStream
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

internal interface AccountApi {
    fun refresh(client: String, secret: String?, refreshToken: String): JSONObject
    fun about(accessToken: String): JSONObject?
    val profileClock: ProfileClock? get() = null
    fun profile(accessToken: String): JSONObject? = about(accessToken)
}

internal class GoogleAccountApi : AccountApi {
    override val profileClock = ProfileClock(SystemClock::elapsedRealtime)

    override fun refresh(client: String, secret: String?, refreshToken: String): JSONObject =
        accountAttempt(R.string.account_refresh_error) {
            val form = mapOf(
                "client_id" to client, "client_secret" to secret,
                "refresh_token" to refreshToken, "grant_type" to "refresh_token"
            ).filterValues { it != null }
                .entries.joinToString("&") { (key, value) -> key + "=" + URLEncoder.encode(value, "UTF-8") }
            request("https://oauth2.googleapis.com/token", body = form.toByteArray())
                ?: throw Problem(R.string.account_refresh_error)
        }

    override fun about(accessToken: String): JSONObject? = accountAttempt(R.string.account_identity_error) {
        request(
            "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress),storageQuota(usage,limit)",
            bearer = accessToken
        )
    }

    override fun profile(accessToken: String): JSONObject? = accountAttempt(R.string.account_identity_error) {
        request(
            "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress,displayName,photoLink)",
            bearer = accessToken
        )
    }

    private fun request(url: String, bearer: String? = null, body: ByteArray? = null): JSONObject? {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer " + bearer)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                connection.errorStream?.close()
                if (status == 401) return null
                throw Problem(
                    when {
                        status == 429 || status >= 500 -> R.string.account_network_error
                        body != null -> R.string.account_refresh_error
                        else -> R.string.account_identity_error
                    }
                )
            }
            profileClock.observe(connection.date)
            return JSONObject(connection.inputStream.use { it.readAccountText() })
        } catch (_: java.io.IOException) {
            throw Problem(R.string.account_network_error)
        } finally {
            connection.disconnect()
        }
    }
}

internal class AccountDocuments(private val resolver: ContentResolver) {
    fun read(value: String): String = accountAttempt(R.string.account_document_error) {
        val uri = value.toUri()
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        requireNotNull(resolver.openInputStream(uri)).use { it.readAccountText() }
    }
}

internal fun InputStream.readAccountText(): String {
    val buffer = ByteArray(128 * 1024 + 1)
    var length = 0
    while (length < buffer.size) {
        val count = read(buffer, length, buffer.size - length)
        if (count < 0) break
        require(count > 0)
        length += count
    }
    require(length in 1 until buffer.size)
    return buffer.decodeToString(0, length, throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

internal inline fun <T> accountAttempt(messageId: Int, action: () -> T): T = try {
    action()
} catch (error: Problem) {
    throw error
} catch (error: java.util.concurrent.CancellationException) {
    throw error
} catch (_: Exception) {
    throw Problem(messageId)
}
