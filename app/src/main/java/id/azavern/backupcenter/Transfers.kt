package id.azavern.backupcenter

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.CountDownLatch

data class JobEntry(val kind: String, val time: Long, val status: String, val error: String? = null)

enum class PauseState { ACTIVE, PAUSING, PAUSED }

data class Progress(
    val account: String,
    val job: JobEntry,
    val file: String = "",
    val sent: Long = 0,
    val size: Long = 0,
    val totalSent: Long = 0,
    val total: Long = 0,
    val waiting: Boolean = false,
    val pause: PauseState = PauseState.ACTIVE,
    val displayName: String = account
) {
    val paused get() = pause != PauseState.ACTIVE
    val pauseAction get() = if (paused) R.string.transfer_resume else R.string.transfer_pause
    val statusOverride get() = when {
        pause == PauseState.PAUSING -> R.string.transfer_pausing
        pause == PauseState.PAUSED -> R.string.transfer_paused
        waiting -> R.string.job_waiting
        else -> null
    }
}

fun interface Reporter {
    fun update(file: String, sent: Long, size: Long, totalSent: Long, total: Long, waiting: Boolean)

    fun checkpoint(wait: Boolean = true): Boolean {
        checkUploadActive()
        return false
    }
}

// The transfer runs in runInterruptible on IO. A paused worker sleeps without polling or
// keeping an HTTP request open. Cancelling the coroutine also interrupts the latch.
internal class TransferPause(private val publish: (PauseState) -> Unit) {
    @Volatile private var gate: CountDownLatch? = null

    @Synchronized
    fun setPaused(paused: Boolean) {
        val previous = gate
        if (paused == (previous != null)) return
        gate = if (paused) CountDownLatch(1) else null
        publish(if (paused) PauseState.PAUSING else PauseState.ACTIVE)
        previous?.countDown()
    }

    // In the middle of a PUT, first let the caller close the request, then wait.
    fun checkpoint(wait: Boolean = true): Boolean {
        checkUploadActive()
        if (!wait) return gate != null
        var resumed = false
        while (gate != null) {
            val pending = synchronized(this) {
                val current = gate ?: return resumed
                publish(PauseState.PAUSED)
                current
            }
            try {
                pending.await()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException()
            }
            checkUploadActive()
            resumed = true
        }
        return resumed
    }
}

class Transfers(context: Context, vault: AccountVault) {
    private inner class Session(val initial: Progress) {
        val id: String = UUID.randomUUID().toString()
        val ready = CompletableDeferred<Unit>()
        val pause = TransferPause { state -> mutable.update { it?.copy(pause = state) } }
        var finishing = false
        var failure: Int? = null
        var worker: Job? = null
    }

    private val app = context.applicationContext
    private val jobs = JobHistory(vault, app.getString(R.string.transfer_interrupted))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow<Progress?>(null)
    val state: StateFlow<Progress?> = mutable.asStateFlow()
    private var active: Session? = null

    internal fun start(account: String, kind: String, displayName: String, task: (Reporter) -> Unit): Job {
        if (active != null) throw Problem(R.string.job_busy)
        val initial = Progress(account, JobEntry(kind, System.currentTimeMillis(), "running"), displayName = displayName)
        val session = Session(initial)
        active = session
        mutable.value = initial
        val intent = Intent(app, TransferService::class.java).setAction(session.id)
        try {
            if (app.startForegroundService(intent) == null) session.failure = R.string.transfer_launch
        } catch (_: RuntimeException) {
            session.failure = R.string.transfer_launch
        }
        val worker = scope.launch {
            val result = try {
                session.failure?.let { throw Problem(it) }
                withContext(Dispatchers.IO) { record(initial) }
                withTimeoutOrNull(30_000L) { session.ready.await() } ?: throw Problem(R.string.transfer_launch)
                runInterruptible(Dispatchers.IO) {
                    val reporter = object : Reporter {
                        override fun checkpoint(wait: Boolean): Boolean {
                            ensureActive()
                            return session.pause.checkpoint(wait)
                        }

                        override fun update(file: String, sent: Long, size: Long, totalSent: Long, total: Long, waiting: Boolean) {
                            mutable.update {
                                it?.copy(file = file, sent = sent, size = size, totalSent = totalSent, total = total, waiting = waiting)
                            }
                            ensureActive()
                        }
                    }
                    reporter.checkpoint()
                    task(reporter)
                }
                initial.job.copy(status = "success")
            } catch (error: Exception) {
                val reason = session.failure ?: when (error) {
                    is CancellationException, is InterruptedException -> null
                    else -> if (session.worker?.isCancelled == true) null else error.userMessage()
                }
                if (reason == null) initial.job.copy(status = "cancelled")
                else initial.job.copy(status = "failed", error = app.serviceText(reason, error.adviceOrNull))
            }
            session.finishing = true
            var final = (mutable.value ?: initial).copy(job = result, waiting = false, pause = PauseState.ACTIVE)
            try {
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) { record(final) }
                }
            } catch (_: Exception) {
                final = final.copy(job = result.copy(error = app.getString(R.string.transfer_save_error)))
            }
            active = null
            mutable.value = final
        }
        session.worker = worker
        return worker
    }

    internal fun pending(id: String): Progress? = active?.takeIf { it.id == id }?.initial

    internal fun ready(id: String) {
        active?.takeIf { it.id == id }?.ready?.complete(Unit)
    }

    internal fun interrupt(id: String, reason: Int) {
        active?.takeIf { it.id == id && it.failure == null }?.let {
            it.failure = reason
            it.worker?.cancel()
        }
    }

    fun cancel() {
        active?.worker?.cancel()
    }

    fun setPaused(paused: Boolean) {
        val session = active ?: return
        if (!session.finishing && session.worker?.isActive == true) session.pause.setPaused(paused)
    }

    fun dismiss() {
        mutable.update { it?.takeIf { progress -> progress.job.status == "running" } }
    }

    @Synchronized
    fun erase(account: String) {
        val current = mutable.value
        if (current?.account == account && current.job.status == "running") throw Problem(R.string.job_busy)
        jobs.erase(account)
        if (current?.account == account) mutable.compareAndSet(current, null)
    }

    @Synchronized
    fun history(account: String, retention: Retention? = null, clear: Boolean = false): History {
        val progress = mutable.value?.takeIf { it.account == account }
        val live = progress?.job?.takeIf { it.status == "running" }
        if (live != null && (clear || retention != null)) throw Problem(R.string.job_busy)
        val result = jobs.update(account, live, retention = retention, clear = clear)
        if (progress != null && live == null && (clear || result.retention.expired(progress.job, System.currentTimeMillis()))) {
            mutable.compareAndSet(progress, null)
        }
        return result
    }

    @Synchronized
    private fun record(progress: Progress) {
        jobs.update(progress.account, null, record = progress.job)
    }
}
