package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class JobHistoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private val day = 86_400_000L
    private var clock = 200 * day
    private fun store() = JobHistory(vault, "Terhenti") { clock }
    private val jobs = store()
    private fun job(time: Long, status: String = "success") = JobEntry("upload", time, status)

    @Test fun originalArrayAndErrorRemainReadableUntilExplicitChange() {
        val old = """[{"kind":"sync","time":50,"status":"failed","error":"Izin"}]"""
        vault.write("history.v1.A", old)
        assertEquals(History(listOf(JobEntry("sync", 50, "failed", "Izin"))), jobs.update("A", null))
        assertEquals(old, vault.read("history.v1.A"))
        assertEquals(History(emptyList(), Retention.MONTH), jobs.update("A", null, retention = Retention.MONTH))
        assertEquals(Retention.MONTH, store().update("A", null).retention)
    }

    @Test fun limitAppliesToAllStatusesAndFinishingReplacesRunning() {
        repeat(24) { jobs.update("A", null, record = job(it.toLong())) }
        jobs.update("A", null, record = job(24, "running"))
        jobs.update("A", null, record = job(24, "cancelled"))
        val rows = store().update("A", null).entries
        assertEquals((24L downTo 5L).toList(), rows.map { it.time })
        assertEquals("cancelled", rows.first().status)
    }

    @Test fun ageBoundaryAppliesOnReadAndDoesNotCrossAccounts() {
        for (policy in Retention.entries.filterNot { it == Retention.OFF }) {
            val key = policy.name
            jobs.update(key, null, record = job(clock, "failed"), retention = policy)
            clock += day * policy.days - 1
            assertEquals(1, store().update(key, null).entries.size)
            clock++
            assertTrue(store().update(key, null).entries.isEmpty())
            assertEquals(History(), store().update("B", null))
        }
    }

    @Test fun clearRetainsPolicyAndDoesNotEraseOtherRecordsOrSessions() {
        val sample = job(clock)
        jobs.update("A", null, record = sample, retention = Retention.WEEK)
        jobs.update("B", null, record = sample)
        vault.write("uploads.v1.A", "fixture")
        vault.write("accounts.v1", "registry")
        jobs.update("A", null, clear = true)
        assertEquals(History(emptyList(), Retention.WEEK), store().update("A", null))
        assertEquals(listOf(sample), store().update("B", null).entries)
        assertEquals("fixture", vault.read("uploads.v1.A"))
        assertEquals("registry", vault.read("accounts.v1"))
        jobs.erase("A")
        assertEquals(History(), store().update("A", null))
    }

    @Test fun runningRecordSurvivesPruningAndInterruptedRecordIsRepaired() {
        val live = job(clock, "running")
        jobs.update("A", null, record = live)
        clock += day
        assertEquals(listOf(live), jobs.update("A", live, retention = Retention.DAY).entries)
        assertEquals(listOf(live), jobs.update("A", live, clear = true).entries)
        jobs.update("A", live, retention = Retention.OFF)
        assertEquals(live.copy(status = "failed", error = "Terhenti"), store().update("A", null).entries.single())
    }

    @Test fun corruptDataIsNotOverwrittenByReadOrPolicyUpdate() {
        vault.write("history.v1.A", "{")
        assertThrows(Problem::class.java) { jobs.update("A", null, retention = Retention.DAY) }
        assertEquals("{", vault.read("history.v1.A"))
    }
}
