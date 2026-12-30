package id.azavern.backupcenter

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class RetryAdvice(val atMillis: Long, val fromServer: Boolean)

class DriveFailure(
    val status: Int,
    val retryable: Boolean = status == 408 || status == 429 || status in 500..599,
    val retryAfterMillis: Long = 0L,
    val reason: String? = null,
    val advice: RetryAdvice? = when {
        retryAfterMillis > 0 -> RetryAdvice(System.currentTimeMillis() + retryAfterMillis, true)
        retryable -> RetryAdvice(System.currentTimeMillis() + 60_000L, false)
        else -> null
    }
) : Exception() {
    val messageId get() = when {
        status == 401 -> R.string.drive_sign_in
        reason == "storageQuotaExceeded" -> R.string.drive_storage_full
        reason == "dailyLimitExceeded" || reason == "dailyLimitExceededUnreg" -> R.string.drive_daily_limit
        reason == "downloadQuotaExceeded" -> R.string.drive_download_limit
        reason == "activeItemCreationLimitExceeded" || reason == "numChildrenInNonRootLimitExceeded" ->
            R.string.drive_item_limit
        reason == "domainPolicy" -> R.string.drive_policy
        status == 429 || status == 403 && retryable -> R.string.drive_limited
        status == 403 -> R.string.drive_no_access
        status == 404 || status == 410 -> R.string.drive_missing
        status == 409 || status == 412 -> R.string.drive_conflict
        status == 413 -> R.string.drive_too_big
        status == 408 || status in 500..599 -> R.string.drive_busy
        status == 400 -> R.string.drive_rejected
        else -> R.string.drive_failed
    }
}

internal val Exception.adviceOrNull get() = (this as? DriveFailure)?.advice

// One gate per local profile. Elapsed time guards the active process against clock changes.
// Save only the category and deadline, never the body of the response or the request.
internal class ServiceGate(
    private val vault: AccountVault,
    account: String,
    private val elapsed: () -> Long = { System.nanoTime() / 1_000_000L },
    private val now: () -> Long = System::currentTimeMillis
) {
    private val key = "service.wait.v1.$account"
    private var loaded = false
    private var failure: DriveFailure? = null
    private var until = 0L

    @Synchronized
    fun check() {
        if (!loaded) {
            vault.read(key)?.let { raw ->
                val data = JSONObject(raw)
                val advice = RetryAdvice(data.getLong("at"), data.getBoolean("server"))
                until = elapsed() + (advice.atMillis - now()).coerceAtLeast(0L)
                failure = DriveFailure(data.getInt("status"), data.getBoolean("temporary"),
                    reason = data.optString("reason"), advice = advice)
            }
            loaded = true
        }
        val active = failure ?: return
        if (elapsed() < until) throw active
        clear()
    }

    @Synchronized
    fun report(error: DriveFailure) {
        val advice = error.advice ?: return
        if (error === failure) return
        val deadline = elapsed() + (advice.atMillis - now()).coerceAtLeast(0L)
        if (failure != null && deadline <= until) return
        loaded = true
        failure = error
        until = deadline
        vault.write(key, JSONObject().put("at", advice.atMillis).put("server", advice.fromServer)
            .put("status", error.status).put("temporary", error.retryable).put("reason", error.reason).toString())
    }

    @Synchronized
    fun clear() {
        vault.erase(key)
        failure = null
        loaded = true
    }
}

internal fun Context.serviceText(message: Int, advice: RetryAdvice?): String {
    val base = getString(message)
    if (advice == null) return base
    val time = DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm.ss z", Locale.forLanguageTag("id-ID"))
        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(advice.atMillis))
    return base + "\n" + getString(if (advice.fromServer) R.string.drive_retry_after else R.string.drive_retry_guess, time)
}

@Composable
internal fun serviceMessage(message: Int, advice: RetryAdvice?) = LocalContext.current.serviceText(message, advice)
