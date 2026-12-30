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
    private val queue = SmallUploadQueue(now = clock::get, sleep = { clock.addAndGet(it) }, jitter = { 17L })
    private val active: (Boolean) -> Boolean = { checkUploadActive(); false }
    private val items = List(24) { UploadItem(Local("uri$it", "item$it", 12L, 0L, false), null) }

    @Test fun bothStartAndPostLimitsSurviveFolderBoundariesAndIdleTime() {
        val starts = mutableListOf<Long>()
        val posts = mutableListOf<Long>()
        for (item in items) {
            queue.run(listOf(item), active) { _, beforePost ->
                starts.add(clock.get())
                beforePost()
                posts.add(clock.get())
            }
        }
        val expected = List(7) { 500L } + List(8) { 250L } + List(8) { 125L }
        assertEquals(expected, starts.zipWithNext { a, b -> b - a })
        assertEquals(starts, posts)
        clock.addAndGet(60_000L)
        val idleEnd = clock.get()
        queue.run(items.take(1), active) { _, beforePost ->
            // A renewed bearer token needs a second permit for the same item.
            beforePost()
            assertEquals(idleEnd, clock.get())
            beforePost()
            assertEquals(idleEnd + 125L, clock.get())
        }
    }

    @Test fun successfulTransfersCanRaiseTheWorkerLimitToFour() {
        repeat(16) { queue.run(items.take(1), active) { _, post -> post() } }
        val started = CountDownLatch(4)
        val release = CountDownLatch(1)
        val count = AtomicInteger()
        val job = FutureTask {
            queue.run(items, active) { _, post ->
                post()
                count.incrementAndGet()
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
        }
        val owner = Thread(job).apply { start() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertEquals(4, count.get())
            release.countDown()
            job.get(5, TimeUnit.SECONDS)
            assertEquals(items.size, count.get())
        } finally {
            release.countDown()
            owner.interrupt()
        }
    }

    @Test fun throttlingAppliesRetryAfterThenRampsUpAgainFromOnePerSecond() {
        repeat(16) { queue.run(items.take(1), active) { _, post -> post() } }
        val times = mutableListOf<Long>()
        for (item in items.take(10)) {
            queue.run(listOf(item), active) { _, post ->
                post()
                times.add(clock.get())
                if (times.size == 1) throw DriveFailure(429, true, 3_100L)
            }
        }
        val gaps = times.zipWithNext { a, b -> b - a }
        assertEquals(listOf(3_100L) + List(7) { 1_000L } + List(2) { 500L }, gaps)
    }

    @Test fun throttlingOnePostAlsoHoldsTheOtherWorkersPost() {
        val secondStarted = CountDownLatch(1)
        val throttled = CountDownLatch(1)
        val shared = SmallUploadQueue(
            now = clock::get, sleep = { clock.addAndGet(it) },
            jitter = { throttled.countDown(); 17L }
        )
        val failedAt = AtomicLong(-1L)
        val completed = AtomicInteger()
        shared.run(items.take(2), active) { item, post ->
            if (item == items.first() && failedAt.get() < 0L) {
                post()
                check(secondStarted.await(5, TimeUnit.SECONDS))
                failedAt.set(clock.get())
                throw DriveFailure(429, true, 4_000L)
            }
            secondStarted.countDown()
            check(throttled.await(5, TimeUnit.SECONDS))
            post()
            assertTrue(clock.get() - failedAt.get() >= 4_000L)
            completed.incrementAndGet()
        }
        assertEquals(2, completed.get())
    }

    @Test fun retryBudgetIncludesNetworkAndRateErrorsAndSurfacesLastFailure() {
        val times = mutableListOf<Long>()
        val last = DriveFailure(503, true)
        val failure = assertThrows(DriveFailure::class.java) {
            queue.run(items.take(1), active) { _, post ->
                post()
                times.add(clock.get())
                when (times.size) {
                    1 -> throw DriveFailure(403, true)
                    2 -> throw IOException()
                    3 -> throw Problem(R.string.drive_network_error)
                    4 -> throw DriveFailure(500, true)
                    else -> throw last
                }
            }
        }
        assertSame(last, failure)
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
            queue.run(items.take(4), pause::checkpoint) { _, post ->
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
            assertEquals(4, count.get())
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
}
