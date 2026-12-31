package id.azavern.backupcenter

import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class DriveWriteGateTest {
    private val gate = DriveWriteGate()

    private fun busy(block: () -> Unit) {
        assertEquals(R.string.job_busy, assertThrows(Problem::class.java) { block() }.messageId)
    }

    @Test fun concurrentToolsAndTransfersNeverStartASecondWriter() {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val task = FutureTask {
            gate.run {
                started.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
            }
        }
        Thread(task).start()
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            busy { gate.run { fail("overlap") } }
            busy { gate.launch { error("overlap") } }
        } finally {
            finish.countDown()
            task.get(5, TimeUnit.SECONDS)
        }
        assertEquals(1, gate.run { 1 })
    }

    @Test fun pausedOrFinishingTransferRetainsThePermitUntilWorkersExit() {
        val transfer = Job()
        val worker = Job(transfer)
        gate.launch { transfer }
        busy { gate.run { fail() } }
        busy { gate.launch { error("overlap") } }
        transfer.complete()
        busy { gate.run { fail() } }
        worker.complete()
        assertEquals(2, gate.run { 2 })
    }

    @Test fun startupFailureCancellationAndToolExceptionReleasePermit() {
        assertThrows(IllegalStateException::class.java) { gate.launch { error("launch failed") } }
        val pending = Job()
        gate.launch { pending }
        pending.cancel()
        assertThrows(IllegalStateException::class.java) { gate.run { error("tool failed") } }
        gate.launch { Job().apply { complete() } }
        assertEquals(3, gate.run { 3 })
    }

    @Test fun previewRejectsDuplicateIdsBeforeDispatchEvenWithDifferentNames() {
        val drive = ToolDriveFixture()
        val duplicate = object : Drive by drive {
            override fun children(parent: String): List<Remote> {
                val real = drive.children(parent)
                return if (parent == "src") real + drive.get("srcfile").copy(name = "Duplicate.txt") else real
            }
        }
        assertThrows(Problem::class.java) { planClone(duplicate, "test", "src", "target") }
        assertThrows(Problem::class.java) { planRename(duplicate, "test", "src", null, "e", "Z") }
        val files = duplicate.children("src").filterNot { it.folder }
            .map { Local(it.name, it.name, 4L, 0L, false) }
        assertThrows(Problem::class.java) { planUpload(duplicate, "src", files) }
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun renamedCopyDoesNotTriggerAnotherCopyOnRerun() {
        val drive = ToolDriveFixture()
        val plan = planClone(drive, "test", "src", "target")
        plan.apply(drive)
        val copy = drive.children("target").single { it.cloneSource == "srcfile" }
        drive.rename(copy.id, "Already organized.mp4")
        val conflict = assertThrows(Problem::class.java) { planClone(drive, "test", "src", "target") }
        assertEquals(R.string.clone_already_copied, conflict.messageId)
        assertEquals(1, drive.children("target").count { it.cloneSource == "srcfile" })
    }
}
