package id.azavern.backupcenter

import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/** One instance per job. Both pacing clocks survive moving to another folder. */
internal class SmallUploadQueue(
    private val connected: () -> Boolean = { true },
    private val onWaiting: (Boolean) -> Unit = {},
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val jitter: () -> Long = { Random.nextLong(1_000L) }
) {
    private data class Attempt(val item: UploadItem, val retries: Int = 0)
    private class DeferredPost : Exception()

    private var level = 1
    private var successes = 0
    private var lastStart: Long? = null
    private var lastPost: Long? = null
    private var blockedUntil = Long.MIN_VALUE

    // The four levels allow 1, 2, 4 or 8 starts/s with 1, 2, 3 or 4 workers.
    // Charge each permit at use, never accumulate credits while idle or paused.
    @Synchronized
    private fun permit(post: Boolean, active: Int = 0): Long? {
        if (!post && active >= level + 1) return null
        val current = now()
        // Recheck the destination after a shared cooldown instead of holding
        // already-read bytes and acting on stale folder metadata.
        if (post && current < blockedUntil) throw DeferredPost()
        val last = if (post) lastPost else lastStart
        val earliest = maxOf(blockedUntil, last?.plus(1_000L shr level) ?: current)
        if (earliest > current) return earliest - current
        if (post) lastPost = current else lastStart = current
        return 0L
    }

    @Synchronized
    private fun success() {
        if (level < MAX_WORKERS - 1 && now() >= blockedUntil && ++successes >= 8) {
            successes = 0
            level++
        }
    }

    @Synchronized
    private fun backOff(attempt: Int, failure: DriveFailure?) {
        val limited = failure?.status == 429 || failure?.status == 403
        level = if (limited) 0 else maxOf(0, level - 1)
        successes = 0
        val delay = maxOf(failure?.retryAfterMillis ?: 0L, (1_000L shl attempt) + jitter())
        val current = now()
        blockedUntil = maxOf(blockedUntil, current + minOf(delay, Long.MAX_VALUE - maxOf(0L, current)))
    }

    fun run(
        items: List<UploadItem>, checkpoint: (Boolean) -> Boolean,
        task: (UploadItem, beforePost: () -> Unit) -> Unit
    ) {
        if (items.isEmpty()) return
        val workers = Executors.newFixedThreadPool(minOf(items.size, MAX_WORKERS))
        val done = ExecutorCompletionService<Attempt?>(workers)
        val group = Group(task)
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
                        if (group.offline) group.awaitNetwork(checkpoint)
                        continue
                    }
                } else if (index < items.size || retry.isNotEmpty()) {
                    val delay = permit(post = false, active = active)
                    if (delay != null) {
                        if (delay > 0L) {
                            sleep(minOf(delay, POLL_MS))
                        } else {
                            val next = retry.removeFirstOrNull() ?: Attempt(items[index++])
                            done.submit { group.execute(next) }
                            active++
                        }
                        continue
                    }
                }
                collectResult(POLL_MS)
            }
            checkpoint(true)
        } catch (e: ExecutionException) {
            throw group.failure.get() ?: e.cause ?: e
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException()
        } finally {
            workers.shutdownNow()
            // Never let a cancelled worker write to the journal of a later job.
            var interrupted = false
            while (!workers.isTerminated) {
                try {
                    workers.awaitTermination(1, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private inner class Group(private val task: (UploadItem, () -> Unit) -> Unit) {
        val failure = AtomicReference<Throwable?>()
        @Volatile var paused = false
        @Volatile var offline = false

        fun awaitNetwork(checkpoint: (Boolean) -> Boolean) {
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
            while (true) {
                checkUploadActive()
                if (paused || offline || failure.get() != null) throw DeferredPost()
                val delay = requireNotNull(permit(post = true))
                if (delay == 0L) return
                sleep(minOf(delay, POLL_MS))
            }
        }

        fun execute(next: Attempt): Attempt? {
            if (paused || offline || failure.get() != null) return next
            try {
                task(next.item, ::beforePost)
                success()
                return null
            } catch (_: DeferredPost) {
                return next
            } catch (error: Throwable) {
                val network = error is IOException || error is Problem &&
                    (error.messageId == R.string.drive_network_error || error.messageId == R.string.account_network_error)
                val drive = error as? DriveFailure
                if (network && !connected()) {
                    offline = true
                    return next
                }
                if ((network || drive?.retryable == true) && next.retries < MAX_RETRIES) {
                    backOff(next.retries, drive)
                    return next.copy(retries = next.retries + 1)
                }
                failure.compareAndSet(null, error)
                throw error
            }
        }
    }

    private companion object {
        const val POLL_MS = 100L
        const val MAX_WORKERS = 4
        const val MAX_RETRIES = 4
    }
}
