package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class SmallUploadQueueTest {
    private val clock = AtomicLong()
    private val queue = SmallUploadQueue(now = clock::get, sleep = { clock.addAndGet(it) }, jitter = { 17L }, maxRate = 2)
    private val active: (Boolean) -> Boolean = { checkUploadActive(); false }
    private val items = List(24) { UploadItem(Local("uri$it", "item$it", 12L, 0L, false), null) }

    @Test fun noSuccessDelayAndOnePoolAcrossFolderBatches() {
        val threadIds = mutableSetOf<Thread>()
        queue.withWorkers {
            for (item in items) {
                queue.run(listOf(item), active) { _, beforePost ->
                    threadIds.add(Thread.currentThread())
                    beforePost()
                    beforePost()
                    assertEquals(0L, clock.get())
                }
            }
        }
        assertEquals(2, threadIds.size)
        threadIds.forEach { it.join(5_000L) }
        assertTrue(threadIds.none(Thread::isAlive))
    }

    @Test fun aServiceErrorStopsTheQueueWithoutRetryingEvenAfterTheAdvertisedTime() {
        for (status in listOf(403, 429, 500, 503)) {
            val calls = AtomicInteger()
            val first = DriveFailure(status, true, 3100L)
            val failure = assertThrows(DriveFailure::class.java) {
                queue.run(items.take(1), active) { _, post ->
                    post()
                    calls.incrementAndGet()
                    throw first
                }
            }
            assertSame(first, failure)
            assertEquals(1, calls.get())
        }
    }

    @Test fun throttlingOnePostPreventsTheOtherWorkerFromPosting() {
        val secondStarted = CountDownLatch(1)
        val posted = AtomicInteger()
        val failure = assertThrows(DriveFailure::class.java) {
            queue.run(items, active) { item, post ->
                if (item == items.first()) {
                    post()
                    posted.incrementAndGet()
                    check(secondStarted.await(5, TimeUnit.SECONDS))
                    throw DriveFailure(429, true, 4000L)
                }
                secondStarted.countDown()
                check(CountDownLatch(1).await(5, TimeUnit.SECONDS))
                post()
                posted.incrementAndGet()
            }
        }
        assertEquals(429, failure.status)
        assertEquals(1, posted.get())
    }

    @Test fun connectionLossStillUsesTheBoundedNetworkBudget() {
        val times = mutableListOf<Long>()
        assertThrows(IOException::class.java) {
            queue.run(items.take(1), active) { _, post ->
                post()
                times.add(clock.get())
                throw IOException()
            }
        }
        assertEquals(listOf(1017L, 2017L, 4017L, 8017L), times.zipWithNext { a, b -> b - a })
    }

    @Test fun offlineWaitingDoesNotExhaustTheRetryBudgetOrStartAnotherPost() {
        val waiting = mutableListOf<Boolean>()
        val offline = SmallUploadQueue(
            connected = { clock.get() >= 60_000L }, onWaiting = { waiting.add(it) },
            now = clock::get, sleep = { clock.addAndGet(it) }
        )
        val attempts = mutableListOf<Long>()
        offline.run(items.take(1), active) { _, post ->
            post()
            attempts.add(clock.get())
            if (attempts.size == 1) throw Problem(R.string.drive_network_error)
        }
        assertEquals(listOf(true, false), waiting)
        assertEquals(listOf(0L, 60_000L), attempts)
    }

    @Test fun pauseWaitsForBothInitialPostsToDrainAndStopsNewWork() {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val parked = CountDownLatch(1)
        val count = AtomicInteger()
        val pause = TransferPause { if (it == PauseState.PAUSED) parked.countDown() }
        val job = FutureTask {
            queue.run(items.take(8), pause::checkpoint) { _, post ->
                post()
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                count.incrementAndGet()
            }
        }
        val owner = Thread(job).apply { start() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            pause.setPaused(true)
            assertFalse(parked.await(150, TimeUnit.MILLISECONDS))
            release.countDown()
            assertTrue(parked.await(5, TimeUnit.SECONDS))
            assertEquals(2, count.get())
            assertFalse(job.isDone)
            pause.setPaused(false)
            job.get(5, TimeUnit.SECONDS)
            assertEquals(8, count.get())
        } finally {
            release.countDown()
            pause.setPaused(false)
            owner.interrupt()
        }
    }

    @Test fun permissionDeniedStopsOtherWorkersBeforeTheQueueReturns() {
        val entered = CountDownLatch(2)
        val completed = AtomicInteger()
        val denied = DriveFailure(403)
        val failure = assertThrows(DriveFailure::class.java) {
            queue.run(items, active) { item, _ ->
                try {
                    entered.countDown()
                    check(entered.await(5, TimeUnit.SECONDS))
                    if (item == items.first()) throw denied
                    CountDownLatch(1).await(5, TimeUnit.SECONDS)
                } finally {
                    completed.incrementAndGet()
                }
            }
        }
        assertSame(denied, failure)
        assertEquals(2, completed.get())
    }

    @Test fun cancellingTheOwnerInterruptsAndJoinsAllWorkers() {
        val entered = CountDownLatch(2)
        val completed = AtomicInteger()
        val job = FutureTask {
            queue.run(items, active) { _, _ ->
                try {
                    entered.countDown()
                    CountDownLatch(1).await(5, TimeUnit.SECONDS)
                } finally {
                    completed.incrementAndGet()
                }
            }
        }
        val owner = Thread(job).apply { start() }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            owner.interrupt()
            val failure = assertThrows(ExecutionException::class.java) { job.get(5, TimeUnit.SECONDS) }
            assertTrue(failure.cause is CancellationException)
            assertEquals(2, completed.get())
        } finally {
            owner.interrupt()
        }
    }

    @Test fun smallUploadQueueReachesSelectedCeilingFrom2Through16WithoutWarmup() {
        assertThrows(IllegalArgumentException::class.java) { SmallUploadQueue(maxRate = 0) }
        assertThrows(IllegalArgumentException::class.java) { SmallUploadQueue(maxRate = 17) }

        val activeCheck: (Boolean) -> Boolean = { checkUploadActive(); false }
        for (ceiling in 2..16) {
            clock.set(0L)
            val queue = SmallUploadQueue(maxRate = ceiling, now = clock::get, sleep = { clock.addAndGet(it) })
            val batch = List(ceiling + 4) { UploadItem(Local("q-$ceiling-$it", "q$it.bin", 8L, 0L, false), null) }
            val running = AtomicInteger()
            val peak = AtomicInteger()
            val completed = AtomicInteger()
            val reached = CountDownLatch(ceiling)
            val release = CountDownLatch(1)

            val task = FutureTask {
                queue.run(batch, activeCheck) { _, post ->
                    post()
                    val nowActive = running.incrementAndGet()
                    peak.accumulateAndGet(nowActive, Math::max)
                    reached.countDown()
                    try {
                        if (completed.get() < ceiling) {
                            check(release.await(5, TimeUnit.SECONDS))
                        }
                    } finally {
                        completed.incrementAndGet()
                        running.decrementAndGet()
                    }
                }
            }
            val owner = Thread(task).apply { start() }
            try {
                assertTrue(reached.await(5, TimeUnit.SECONDS))
                assertEquals(ceiling, running.get())
                assertEquals(0L, clock.get())
                release.countDown()
                task.get(5, TimeUnit.SECONDS)
                assertEquals(ceiling, peak.get())
                assertEquals(batch.size, completed.get())
            } finally {
                release.countDown()
                owner.interrupt()
            }
        }
    }
}
