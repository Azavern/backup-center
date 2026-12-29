package id.azavern.backupcenter

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class GoogleAuthorization(private val app: Context) : DeviceTokens {
    private val client by lazy { Identity.getAuthorizationClient(app) }

    // All calls that wait on Play services run on a worker thread.
    fun request(email: String?): AuthorizationResult = guarded {
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE)))
        if (email == null) builder.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
        else builder.setAccount(Account(email, "com.google"))
        Tasks.await(client.authorize(builder.build()), TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    fun result(data: Intent): String = guarded {
        token(client.getAuthorizationResultFromIntent(data))
    }

    fun token(result: AuthorizationResult): String {
        if (result.hasResolution()) throw Problem(R.string.google_reconnect)
        if (DRIVE !in result.grantedScopes) throw Problem(R.string.google_permission)
        return result.accessToken?.takeIf { it.isNotBlank() } ?: throw Problem(R.string.google_reconnect)
    }

    override fun authorize(email: String, rejectedToken: String?): String = guarded {
        if (rejectedToken != null) {
            val clear = ClearTokenRequest.builder().setToken(rejectedToken).build()
            Tasks.await(client.clearToken(clear), TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        token(request(email))
    }

    private inline fun <T> guarded(action: () -> T): T = try {
        action()
    } catch (e: Problem) {
        throw e
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw e
    } catch (e: Exception) {
        val failure = if (e is ExecutionException) e.cause else e
        val message = when ((failure as? ApiException)?.statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR -> R.string.google_setup
            CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT -> R.string.account_network_error
            CommonStatusCodes.SIGN_IN_REQUIRED -> R.string.google_reconnect
            CommonStatusCodes.CANCELED -> R.string.google_cancelled
            else -> if (failure is TimeoutException) R.string.account_network_error else R.string.google_unavailable
        }
        throw Problem(message)
    }

    private companion object {
        const val DRIVE = "https://www.googleapis.com/auth/drive"
        const val TIMEOUT_SECONDS = 45L
    }
}
