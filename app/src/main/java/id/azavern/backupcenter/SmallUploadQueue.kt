package id.azavern.backupcenter

import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/** Keep a single bounded pool for all folders in one job, and drain it before releasing the job. */
internal fun <T> withDriveWorkers(count: Int, run: (ExecutorService) -> T): T {
    val pool = Executors.newFixedThreadPool(count)
    try {
        return run(pool)
    } finally {
        pool.shutdownNow()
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

internal class SmallUploadQueue(
    private val connected: () -> Boolean = { true },
    private val onWaiting: (Boolean) -> Unit = {},
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val jitter: () -> Long = { Random.nextLong(1_000L) },
    private val maxRate: Int = MAX_PARALLEL_RATE
) {
    private data class Attempt(val item: UploadItem, val retries: Int = 0)
    private class DeferredPost : Exception()

    init { require(maxRate in 1..MAX_PARALLEL_RATE) }
    private var workers: ExecutorService? = null
    @Volatile private var blockedUntil = Long.MIN_VALUE

    fun <T> withWorkers(block: () -> T): T = withDriveWorkers(maxRate) { pool ->
        check(workers == null)
        workers = pool
        try {
            block()
        } finally {
            workers = null
        }
    }

    private fun retryWait(): Long {
        val deadline = blockedUntil
        if (deadline == Long.MIN_VALUE) return 0L
        return (deadline - now()).coerceAtLeast(0L)
    }

    @Synchronized
    private fun backOff(attempt: Int) {
        val delay = (1_000L shl attempt) + jitter()
        val current = now()
        blockedUntil = maxOf(blockedUntil, current + minOf(delay, Long.MAX_VALUE - maxOf(0L, current)))
    }

    fun run(
        items: List<UploadItem>, checkpoint: (Boolean) -> Boolean,
        task: (UploadItem, beforePost: () -> Unit) -> Unit
    ) {
        if (items.isEmpty()) return
        val pool = workers ?: return withWorkers { run(items, checkpoint, task) }
        val done = ExecutorCompletionService<Attempt?>(pool)
        val group = Group(checkpoint, task)
        val retry = ArrayDeque<Attempt>()
        var index = 0
        var active = 0
        fun collectResult(wait: Long): Boolean {
            val result = done.poll(wait, TimeUnit.MILLISECONDS) ?: return false
            active--
            result.get()?.let { retry.addLast(it) }
            return true
        }
        try {
            while (index < items.size || retry.isNotEmpty() || active > 0) {
                group.failure.get()?.let { throw it }
                group.paused = checkpoint(false)
                if (collectResult(0L)) continue
                if (group.paused || group.offline) {
                    // Only the owner may publish PAUSED, after all in-flight writes drain.
                    if (active == 0) {
                        checkpoint(true)
                        if (group.offline) group.awaitNetwork()
                        continue
                    }
                } else if (active < maxRate && (index < items.size || retry.isNotEmpty())) {
                    val delay = retryWait()
                    if (delay > 0L) {
                        sleep(minOf(delay, POLL_MS))
                    } else {
                        val next = retry.removeFirstOrNull() ?: Attempt(items[index++])
                        done.submit { group.execute(next) }
                        active++
                    }
                    continue
                }
                collectResult(POLL_MS)
            }
            checkpoint(true)
        } catch (e: ExecutionException) {
            throw group.failure.get() ?: e.cause ?: e
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException()
        }
    }

    private inner class Group(
        private val checkpoint: (Boolean) -> Boolean,
        private val task: (UploadItem, () -> Unit) -> Unit
    ) {
        val failure = AtomicReference<Throwable?>()
        @Volatile var paused = false
        @Volatile var offline = false

        fun awaitNetwork() {
            onWaiting(true)
            try {
                while (!connected()) {
                    sleep(1_000L)
                    checkpoint(true)
                }
                offline = false
            } finally {
                onWaiting(false)
            }
        }

        private fun beforePost() {
            checkUploadActive()
            failure.get()?.let { throw it }
            // Never wait with stale folder metadata or a file buffer held by a worker.
            if (paused || offline || checkpoint(false) || retryWait() > 0L) throw DeferredPost()
        }

        fun execute(next: Attempt): Attempt? {
            try {
                beforePost()
                task(next.item, ::beforePost)
                return null
            } catch (_: DeferredPost) {
                return next
            } catch (error: Throwable) {
                val network = error is IOException || error is Problem &&
                    (error.messageId == R.string.drive_network_error || error.messageId == R.string.account_network_error)
                if (network && !connected()) {
                    offline = true
                    return next
                }
                if (network && next.retries < MAX_RETRIES) {
                    backOff(next.retries)
                    return next.copy(retries = next.retries + 1)
                }
                failure.compareAndSet(null, error)
                throw error
            }
        }
    }

    private companion object {
        const val POLL_MS = 100L
        const val MAX_RETRIES = 4
    }
}
