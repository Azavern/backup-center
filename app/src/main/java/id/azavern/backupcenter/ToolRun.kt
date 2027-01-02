package id.azavern.backupcenter

import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.FutureTask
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
    rate: Int
) : Drive by drive {
    private val workers = effectiveRate(files, rate)
    private val parallel = workers > 1
    private val failure = AtomicReference<Throwable?>()
    private val reads = ConcurrentHashMap<String, FutureTask<Remote>>()
    private fun checkActive() {
        failure.get()?.let { throw it }
        if (Thread.currentThread().isInterrupted) throw CancellationException()
    }

    private inline fun <T> guarded(action: () -> T): T {
        checkActive()
        return try {
            action()
        } catch (error: Throwable) {
            failure.compareAndSet(null, error)
            throw error
        }
    }

    // Concurrent paths often share several ancestors. Only join a read in flight,
    // never cache a completed path across writes that might have changed it.
    override fun get(id: String): Remote {
        checkActive()
        if (!parallel) return drive.get(id)
        val request = FutureTask { guarded { drive.get(id) } }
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

    override fun datedChildren(parent: String) = guarded { drive.datedChildren(parent) }
    override fun children(parent: String) = guarded { drive.children(parent) }
    override fun childNamed(parent: String, name: String) = guarded { drive.childNamed(parent, name) }
    fun rename(id: String, name: String) = guarded { drive.rename(id, name) }
    fun create(parent: String, name: String) = guarded { drive.create(parent, name) }
    fun copy(id: String, parent: String, name: String) = guarded { drive.copy(id, parent, name) }
    fun move(id: String, from: String, to: String) = guarded { drive.move(id, from, to) }
    fun renameAndMove(id: String, from: String, to: String, name: String) =
        guarded { drive.renameAndMove(id, from, to, name) }

    fun <T> forEach(items: List<T>, folder: (T) -> Boolean, action: (T) -> Unit) {
        if (!parallel) return items.forEach { item -> guarded { action(item) } }
        withDriveWorkers(workers) { pool ->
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
                        done.submit { guarded { action(item) } }
                        active++
                    }
                }
                repeat(active) { done.take().get() }
            } catch (e: ExecutionException) {
                throw failure.get() ?: e.cause ?: e
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException()
            }
        }
    }
}
