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
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class JobEntry(val kind: String, val time: Long, val status: String, val error: String? = null)

data class Progress(
    val account: String,
    val job: JobEntry,
    val file: String = "",
    val sent: Long = 0,
    val size: Long = 0,
    val totalSent: Long = 0,
    val total: Long = 0,
    val waiting: Boolean = false
)

fun interface Reporter {
    fun update(file: String, sent: Long, size: Long, totalSent: Long, total: Long, waiting: Boolean)
}

class Transfers(context: Context, private val vault: AccountVault) {
    private class Session(val initial: Progress) {
        val id: String = UUID.randomUUID().toString()
        val ready = CompletableDeferred<Unit>()
        var failure: Int? = null
        var worker: Job? = null
    }

    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow<Progress?>(null)
    val state: StateFlow<Progress?> = mutable.asStateFlow()
    private var active: Session? = null

    fun start(account: String, kind: String, task: (Reporter) -> Unit) {
        if (active != null) throw Problem(R.string.job_busy)
        val initial = Progress(account, JobEntry(kind, System.currentTimeMillis(), "running"))
        val session = Session(initial)
        active = session
        mutable.value = initial
        val intent = Intent(app, TransferService::class.java).setAction(session.id)
        try {
            if (app.startForegroundService(intent) == null) session.failure = R.string.transfer_launch
        } catch (_: RuntimeException) {
            session.failure = R.string.transfer_launch
        }
        session.worker = scope.launch {
            val result = try {
                session.failure?.let { throw Problem(it) }
                withContext(Dispatchers.IO) { record(initial) }
                withTimeoutOrNull(30_000L) { session.ready.await() } ?: throw Problem(R.string.transfer_launch)
                runInterruptible(Dispatchers.IO) {
                    task(Reporter { file, sent, size, totalSent, total, waiting ->
                        ensureActive()
                        if (Thread.currentThread().isInterrupted) throw CancellationException()
                        mutable.value = Progress(account, initial.job, file, sent, size, totalSent, total, waiting)
                    })
                }
                initial.job.copy(status = "success")
            } catch (error: Exception) {
                val reason = session.failure ?: when (error) {
                    is CancellationException, is InterruptedException -> null
                    else -> if (session.worker?.isCancelled == true) null else error.userMessage()
                }
                if (reason == null) initial.job.copy(status = "cancelled")
                else initial.job.copy(status = "failed", error = app.getString(reason))
            }
            var final = (mutable.value ?: initial).copy(job = result, waiting = false)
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

    fun dismiss() {
        mutable.update { it?.takeIf { progress -> progress.job.status == "running" } }
    }

    @Synchronized
    fun erase(account: String) {
        val current = mutable.value
        if (current?.account == account && current.job.status == "running") throw Problem(R.string.job_busy)
        vault.erase(key(account))
        if (current?.account == account) mutable.compareAndSet(current, null)
    }

    @Synchronized
    fun history(account: String): List<JobEntry> {
        val live = mutable.value?.takeIf { it.account == account && it.job.status == "running" }?.job
        val records = JSONArray(vault.read(key(account)) ?: "[]")
        var repaired = false
        val entries = List(records.length()) { index ->
            val row = records.getJSONObject(index)
            val item = JobEntry(
                row.getString("kind"), row.getLong("time"), row.getString("status"),
                row.opt("error") as? String
            )
            if (item.status == "running" && item != live) {
                repaired = true
                item.copy(status = "failed", error = app.getString(R.string.transfer_interrupted))
            } else item
        }
        if (repaired) save(account, entries)
        return entries
    }

    @Synchronized
    private fun record(progress: Progress) {
        val previous = history(progress.account).filterNot { it.time == progress.job.time }
        save(progress.account, listOf(progress.job) + previous.take(19))
    }

    private fun save(account: String, jobs: List<JobEntry>) {
        val array = JSONArray()
        jobs.forEach { job ->
            array.put(JSONObject().put("kind", job.kind).put("time", job.time)
                .put("status", job.status).put("error", job.error))
        }
        vault.write(key(account), array.toString())
    }

    private fun key(account: String) = "history.v1.$account"
}
