package id.azavern.backupcenter

import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

internal interface ParallelToolPlan : DrivePlan {
    override fun apply(drive: WritableDrive) = apply(drive, 1)
    override fun apply(drive: WritableDrive, rate: Int) = execute(ToolRun(drive, parallelFiles, rate))
    fun execute(drive: ToolRun): Int
}

/** One confirmed plan. Folder steps run alone, between completed groups of independent files. */
internal class ToolRun(
    private val drive: WritableDrive,
    files: Int,
    rate: Int,
    private val now: () -> Long = System::nanoTime,
    private val sleep: (Long) -> Unit = TimeUnit.NANOSECONDS::sleep
) : Drive by drive {
    private val workers = effectiveRate(files, rate)
    private val parallel = workers > 1
    private val failure = AtomicReference<Throwable?>()
    private val reads = ConcurrentHashMap<String, FutureTask<Remote>>()
    private val starts = Pacer()
    private val writes = Pacer()

    private fun checkActive() {
        failure.get()?.let { throw it }
        if (Thread.currentThread().isInterrupted) throw CancellationException()
    }

    // Concurrent paths often share several ancestors. Only join a read in flight,
    // never cache a completed path across writes that might have changed it.
    override fun get(id: String): Remote {
        checkActive()
        if (!parallel) return drive.get(id)
        val request = FutureTask { drive.get(id) }
        val pending = reads.putIfAbsent(id, request)
        if (pending == null) {
            try {
                request.run()
            } finally {
                reads.remove(id, request)
            }
        }
        return try {
            (pending ?: request).get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    override fun children(parent: String): List<Remote> {
        checkActive()
        return drive.children(parent)
    }

    override fun childNamed(parent: String, name: String): Remote? {
        checkActive()
        return drive.childNamed(parent, name)
    }

    private inner class Pacer {
        private val interval = TimeUnit.MILLISECONDS.toNanos(startIntervalMillis(workers))
        private var last: Long? = null

        @Synchronized
        fun await() {
            checkActive()
            last?.let {
                val remaining = interval - (now() - it)
                if (remaining > 0) sleep(remaining)
            }
            checkActive()
            last = now()
        }
    }

    private fun beforeWrite() {
        if (parallel) writes.await() else checkActive()
    }

    fun rename(id: String, name: String): Remote {
        beforeWrite()
        return drive.rename(id, name)
    }

    fun create(parent: String, name: String): Remote {
        beforeWrite()
        return drive.create(parent, name)
    }

    fun copy(id: String, parent: String, name: String): Remote {
        beforeWrite()
        return drive.copy(id, parent, name)
    }

    fun move(id: String, from: String, to: String): Remote {
        beforeWrite()
        return drive.move(id, from, to)
    }

    fun renameAndMove(id: String, from: String, to: String, name: String): Remote {
        beforeWrite()
        return drive.renameAndMove(id, from, to, name)
    }

    fun <T> forEach(items: List<T>, folder: (T) -> Boolean, serialDelayMs: Long = 0, action: (T) -> Unit) {
        if (!parallel) return items.forEachIndexed { index, item ->
            checkActive()
            if (index > 0 && serialDelayMs > 0) sleep(TimeUnit.MILLISECONDS.toNanos(serialDelayMs))
            action(item)
        }
        val pool = Executors.newFixedThreadPool(workers)
        val done = ExecutorCompletionService<Unit>(pool)
        var active = 0
        try {
            for (item in items) {
                val serial = folder(item)
                while (active >= workers || serial && active > 0) {
                    done.take().get()
                    active--
                }
                checkActive()
                if (serial) {
                    action(item)
                } else {
                    starts.await()
                    done.submit {
                        try {
                            checkActive()
                            action(item)
                        } catch (error: Throwable) {
                            failure.compareAndSet(null, error)
                            throw error
                        }
                    }
                    active++
                }
            }
            repeat(active) { done.take().get() }
        } catch (e: ExecutionException) {
            throw failure.get() ?: e.cause ?: e
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException()
        } finally {
            pool.shutdownNow()
            // Drain in-flight requests before clearing sharing keys or reporting the final count.
            var interrupted = false
            while (!pool.isTerminated) {
                try {
                    pool.awaitTermination(1, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
            if (interrupted) Thread.currentThread().interrupt()
        }
    }
}
