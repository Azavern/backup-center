package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class ServiceLimitTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val vault = AccountVault({ folder.root }) { key }
    private var elapsed = 10L
    private var wall = 500_000L
    private fun gate(name: String = "A") = ServiceGate(vault, name, { elapsed }, { wall })

    @Test fun deadlineSurvivesRestartsAndRepeatedTapsDoNotExtendIt() {
        val first = gate()
        first.check()
        val failure = DriveFailure(429, advice = RetryAdvice(wall + 4000L, true))
        first.report(failure)
        gate("B").check()
        wall += 1000L
        val second = gate()
        val raised = assertThrows(DriveFailure::class.java) { second.check() }
        assertEquals(failure.advice, raised.advice)
        assertEquals(R.string.drive_limited, raised.userMessage())
        second.report(raised)
        wall += 86_400_000L
        elapsed += 2999L
        assertThrows(DriveFailure::class.java) { second.check() }
        elapsed++
        second.check()
        assertEquals(0, folder.root.listFiles()!!.size)
    }

    @Test fun rejectedRequestsStopBeforeAuthenticationAndBeforeWriting() {
        val gate = gate()
        gate.report(DriveFailure(503, advice = RetryAdvice(wall + 3000L, false)))
        val transport = DriveTransport(token = { error("token") }, connect = { error("network") }, gate = gate)
        assertThrows(DriveFailure::class.java) { transport.forQueue().json("files", emptyMap()) }
        assertThrows(DriveFailure::class.java) { transport.json("files", emptyMap()) { error("write") } }
        gate.clear()
        gate.check()
    }

    @Test fun onlyServerGuidanceIsPresentedAsAnExplicitMinimum() {
        assertTrue(DriveFailure(503).advice?.fromServer == false)
        assertTrue(DriveFailure(429, true, 12_000L).advice?.fromServer == true)
        assertNull(DriveFailure(403).advice)
        assertEquals(R.string.drive_storage_full, DriveFailure(403, reason = "storageQuotaExceeded").userMessage())
        assertEquals(R.string.drive_daily_limit, DriveFailure(403, reason = "dailyLimitExceeded").userMessage())
        assertEquals(R.string.drive_no_access, DriveFailure(403).userMessage())
    }
}
