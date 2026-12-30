package id.azavern.backupcenter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator

class AccountsTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private var clock = 1_000L
    private val api = FakeDrive()
    private val documents = mapOf(
        "installed" to """{"installed":{"client_id":"fixture-client","client_secret":"fixture-value"}}""",
        "web" to """{"web":{"client_id":"fixture-client"}}""",
        "A" to """{"refresh_token":"A","access_token":"ignored"}""",
        "B" to """{"refresh_token":"B"}""",
        "invalid" to """{"refresh_token":123}"""
    )
    private val accounts = Accounts(vault, documents::getValue, api) { clock }

    @Test fun importRequiresTwoDistinctDocumentsAndAName() {
        val draft = ImportDraft(name = "Alpha", manual = true)
        assertFalse(draft.ready)
        assertFalse(draft.copy(client = "installed").ready)
        assertFalse(draft.copy(token = "A").ready)
        val repeated = draft.copy(client = "installed", token = "installed")
        assertTrue(repeated.duplicateDocument)
        assertFalse(repeated.ready)
        val complete = repeated.copy(token = "A")
        assertTrue(complete.ready)
        assertFalse(complete.copy(name = " ").ready)
        assertFalse(complete.copy(manual = false).ready)
        assertFalse(complete.copy(reconnect = "Beta").ready)
    }

    @Test fun firstAccountIsDefaultButSwitchDoesNotChangeDefault() {
        assertEquals(Registry(), accounts.registry())
        accounts.add("Alpha", "installed", "A", false)
        accounts.add("Beta", "web", "B", false)
        assertEquals("Alpha", accounts.registry().active)
        assertEquals("Alpha", accounts.registry().primary)
        assertEquals(Quota(72, null), accounts.quota("Alpha"))
        assertEquals(Quota(72, 10_000_000_000L), accounts.quota("Beta"))
        accounts.select("Beta")
        assertEquals("Beta", accounts.registry().active)
        assertEquals("Alpha", accounts.registry().primary)
        accounts.setPrimary("Beta")
        assertEquals("Beta", accounts.registry().primary)
        accounts.remove("Beta")
        assertEquals("Alpha", accounts.registry().primary)
        assertEquals("Alpha", accounts.registry().active)
        accounts.remove("Alpha")
        assertEquals(Registry(), accounts.registry())
        problem(R.string.account_missing) { accounts.access("Alpha") }
    }

    @Test fun invalidInputNeverReplacesAnAccountOrSendsBadData() {
        problem(R.string.account_name_error) { accounts.add("0bad", "web", "A", false) }
        problem(R.string.account_client_error) { accounts.add("Alpha", "invalid", "A", false) }
        problem(R.string.account_token_error) { accounts.add("Alpha", "web", "invalid", false) }
        assertEquals(0, api.counter.get())
        accounts.add("Alpha", "web", "A", false)
        problem(R.string.account_duplicate) { accounts.add("Alpha", "installed", "B", true) }
        assertEquals(1, api.counter.get())
        assertEquals("A-1", accounts.access("Alpha"))
    }

    @Test fun mismatchedRefreshedIdentityIsNeverPublished() {
        accounts.add("Alpha", "web", "A", false)
        accounts.add("Beta", "web", "B", true)
        val original = accounts.registry()
        api.wrongIdentity = true
        problem(R.string.account_identity_changed) { accounts.access("Alpha", force = true) }
        assertEquals(original, accounts.registry())
        assertEquals("A-1", accounts.access("Alpha"))
        assertEquals("B-2", accounts.access("Beta"))
        api.wrongIdentity = false
        clock += 3_600_000
        assertEquals("A-4", accounts.access("Alpha"))
        assertEquals(7_201_000L, accounts.registry().profiles.first().expiresAt)
        assertEquals(3_601_000L, accounts.registry().profiles.last().expiresAt)
    }

    @Test fun revokedAccessIsRetriedOnceThenFailsWithoutChangingTheAccount() {
        accounts.add("Alpha", "web", "A", false)
        api.unauthorized = true
        problem(R.string.account_refresh_error) { accounts.quota("Alpha") }
        assertEquals(2, api.counter.get())
        assertEquals("A-1", accounts.access("Alpha"))
    }

    @Test fun slowRefreshDoesNotBlockAnotherAccountOrLoseItsUpdates() {
        accounts.add("Alpha", "web", "A", true)
        accounts.add("Beta", "web", "B", false)
        clock += 3_600_000
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(3)
        api.onRefresh = { token ->
            if (token == "A") {
                started.countDown()
                check(resume.await(10, TimeUnit.SECONDS))
            }
        }
        try {
            val first = pool.submit<String> { accounts.access("Alpha") }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val second = pool.submit<String> { accounts.access("Alpha") }
            val beta = pool.submit<String> { accounts.access("Beta") }
            assertTrue(beta.get(5, TimeUnit.SECONDS).startsWith("B-"))
            resume.countDown()
            assertEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS))
            assertEquals(4, api.counter.get())
            assertTrue(accounts.registry().profiles.all { it.expiresAt > clock })
        } finally {
            resume.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun vaultNamesAreOpaqueAndRecordsAreBoundToTheirKeys() {
        val key = "../item/one"
        val text = "fixture for storage"
        vault.write(key, text)
        val file = folder.root.listFiles()!!.single()
        val initial = file.readBytes()
        assertFalse(initial.decodeToString().contains(text))
        vault.write(key, text)
        assertFalse(file.readBytes().contentEquals(initial))
        assertEquals(text, vault.read(key))
        vault.write("two", "second")
        val other = folder.root.listFiles()!!.single { it != file }
        other.writeBytes(initial)
        problem(R.string.account_vault_error) { vault.read("two") }
        vault.erase(key)
        assertNull(vault.read(key))
    }

    @Test fun accountInputIsBoundedAndAcceptsUtf8Bom() {
        assertEquals("{}", "\uFEFF{}".byteInputStream().use { it.readAccountText() })
        val oversized = ByteArray(128 * 1024 + 1)
        assertThrows(IllegalArgumentException::class.java) {
            oversized.inputStream().use { it.readAccountText() }
        }
    }

    @Test fun googleAndImportedProfilesCanShareAnAddressWithoutOverwritingEachOther() {
        accounts.add("A", "installed", "A", false)
        accounts.connectGoogle("A-device", false)
        val registry = accounts.registry()
        assertEquals(listOf("A", "A_2"), registry.profiles.map { it.name })
        assertEquals(listOf(false, true), registry.profiles.map { it.google })
        assertEquals("A", registry.active)
        assertEquals("A", registry.primary)
        val row = JSONObject(vault.read("accounts.v1")!!).getJSONObject("profiles").getJSONObject("A_2")
        assertEquals(setOf("google", "email"), row.keys().asSequence().toSet())
        accounts.select("A_2")
        assertEquals("A_2", accounts.registry().active)
        assertEquals("A", accounts.registry().primary)
        assertEquals("A-device", accounts.access("A_2"))
        accounts.select("A")
        accounts.remove("A_2")
        assertEquals("A-1", accounts.access("A"))
        assertEquals(1, api.counter.get())
    }

    @Test fun googleRestartRequiresNewAuthorizationAndRechecksPeriodically() {
        accounts.connectGoogle("A-device", false)
        assertEquals("A", accounts.registry().primary)
        assertEquals("A", accounts.registry().active)
        val rejected = mutableListOf<String?>()
        val provider = DeviceTokens { email, previous ->
            assertEquals("A@example.test", email)
            rejected.add(previous)
            "A-next" + rejected.size
        }
        val reopened = Accounts(vault, documents::getValue, api, provider) { clock }
        assertEquals("A-next1", reopened.access("A"))
        assertEquals("A-next1", reopened.access("A"))
        assertEquals("A-next2", reopened.access("A", force = true))
        clock += 45 * 60_000L
        assertEquals(Quota(72, null), reopened.quota("A"))
        assertEquals("A-next3", reopened.access("A"))
        assertEquals(listOf(null, "A-next1", null), rejected)
        assertEquals(0, api.counter.get())
    }

    @Test fun googleReconnectMustMatchTheOriginalIdentityAndKeepsTheProfile() {
        accounts.connectGoogle("A-first", false)
        accounts.add("Beta", "web", "B", true)
        val before = accounts.registry()
        problem(R.string.account_identity_changed) { accounts.connectGoogle("B-wrong", true, "A") }
        assertEquals(before, accounts.registry())
        assertEquals("A-first", accounts.access("A"))
        accounts.connectGoogle("A-second", false, "A")
        assertEquals(before, accounts.registry())
        assertEquals("A-second", accounts.access("A"))
        accounts.connectGoogle("A-third", false)
        assertEquals(before, accounts.registry())
        assertEquals("A-third", accounts.access("A"))
    }

    @Test fun googleRejectionCannotResurrectACachedTokenOrChangeIdentity() {
        var granted = "B-wrong"
        val app = Accounts(vault, documents::getValue, api, DeviceTokens { _, _ -> granted }) { clock }
        app.connectGoogle("A-old", false)
        problem(R.string.account_identity_changed) { app.access("A", force = true) }
        granted = "A-new"
        assertEquals("A-new", app.access("A"))
        assertEquals("A@example.test", app.registry().profiles.single().email)
    }

    @Test fun googleDenialLeavesRegistryIntactAndLimitsRetries() {
        api.unauthorized = true
        problem(R.string.google_reconnect) { accounts.connectGoogle("A-blocked", false) }
        assertEquals(Registry(), accounts.registry())
        api.unauthorized = false
        accounts.connectGoogle("A-first", true)
        val before = accounts.registry()
        val previous = mutableListOf<String?>()
        val app = Accounts(vault, documents::getValue, api, DeviceTokens { _, rejected ->
            previous.add(rejected)
            "A-denied"
        }) { clock }
        api.unauthorized = true
        problem(R.string.google_reconnect) { app.access("A") }
        assertEquals(listOf(null, "A-denied"), previous)
        assertEquals(before, app.registry())
    }

    private fun problem(id: Int, operation: () -> Unit) {
        val error = assertThrows(Problem::class.java) { operation() }
        assertEquals(id, error.messageId)
    }

    private class FakeDrive : AccountApi {
        val counter = AtomicInteger()
        var wrongIdentity = false
        var unauthorized = false
        var onRefresh: (String) -> Unit = {}

        override fun refresh(client: String, secret: String?, refreshToken: String): JSONObject {
            assertEquals("fixture-client", client)
            onRefresh(refreshToken)
            return JSONObject()
                .put("access_token", refreshToken + "-" + counter.incrementAndGet())
                .put("expires_in", 3600)
        }

        override fun about(accessToken: String): JSONObject? {
            if (unauthorized) return null
            val user = if (wrongIdentity) "Other" else accessToken.substringBefore("-")
            val storage = JSONObject().put("usage", "72")
            if (user == "B") storage.put("limit", "10000000000")
            return JSONObject()
                .put("user", JSONObject().put("emailAddress", user + "@example.test"))
                .put("storageQuota", storage)
        }
    }
}
