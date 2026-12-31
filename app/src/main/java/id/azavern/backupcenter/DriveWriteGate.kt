package id.azavern.backupcenter

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Job

/** One writer per application, even when two local profiles point at the same Drive. */
internal class DriveWriteGate {
    private val held = AtomicBoolean(false)

    private fun acquire() {
        if (!held.compareAndSet(false, true)) throw Problem(R.string.job_busy)
    }

    fun <T> run(block: () -> T): T {
        acquire()
        try {
            return block()
        } finally {
            held.set(false)
        }
    }

    // Keep the permit while paused and until cancellation drains in-flight workers.
    fun launch(start: () -> Job) {
        acquire()
        val job = try {
            start()
        } catch (failure: Throwable) {
            held.set(false)
            throw failure
        }
        job.invokeOnCompletion { held.set(false) }
    }
}
