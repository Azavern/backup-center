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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator

class ProfileDataTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private val day = 86_400_000L
    private var wall = 1_000_000_000L
    private var uptime = 10_000L
    private var server = 1_900_000_000_000L
    private var online = true
    private var photoError = false
    private var permission = true
    private var quota = true
    private var profileError = false
    private var newName = "Nama Awal"
    private val calls = AtomicInteger()
    private val downloads = AtomicInteger()
    private val aboutCalls = AtomicInteger()
    private val accounts = client()

    private fun client(): Accounts {
        val api = object : AccountApi {
            override val profileClock = ProfileClock { uptime }

            override fun refresh(client: String, secret: String?, refreshToken: String) =
                JSONObject().put("access_token", refreshToken).put("expires_in", 3600)

            override fun about(accessToken: String): JSONObject {
                aboutCalls.incrementAndGet()
                if (!online) throw Problem(R.string.account_network_error)
                profileClock.observe(server)
                val email = accessToken.substringBefore('-') + "@example.test"
                val result = JSONObject().put("user", JSONObject().put("emailAddress", email))
                if (quota) result.put("storageQuota", JSONObject().put("usage", 42))
                return result
            }

            override fun profile(accessToken: String): JSONObject {
                calls.incrementAndGet()
                if (profileError) throw Problem(R.string.account_network_error)
                return about(accessToken).also {
                    it.getJSONObject("user").put("displayName", newName)
                        .put("photoLink", "https://lh3.googleusercontent.com/photo")
                }
            }
        }
        return Accounts(vault, { it }, api, DeviceTokens { email, _ ->
            if (!permission) throw Problem(R.string.google_reconnect)
            email.substringBefore('@') + "-device"
        }, readImage = { "thumb" }, downloadImage = {
            if (photoError) throw Problem(R.string.profile_download_error)
            "image-" + downloads.incrementAndGet()
        }) { wall }
    }

    private fun advance(duration: Long) {
        server += duration
        uptime += duration
    }

    private fun fails(message: Int, action: () -> Unit) {
        assertEquals(message, assertThrows(Problem::class.java) { action() }.messageId)
    }

    @Test fun googleDefaultsLoadedOnceAndSessionChecksDoNotFetchProfiles() {
        accounts.connectGoogle("A-device", true)
        val row = accounts.registry().profiles.single()
        assertEquals("Nama Awal", row.displayName)
        assertEquals("image-1", row.photo)
        assertEquals(uptime + day, row.refreshAtElapsed)
        repeat(3) {
            accounts.registry()
            accounts.quota("A")
            accounts.access("A", true)
            accounts.connectGoogle("A-reconnect", false, "A")
        }
        assertEquals(1, calls.get())
        assertEquals(1, downloads.get())
        assertFalse(vault.read("accounts.v1")!!.contains("A-device"))
        assertFalse(vault.read("accounts.v1")!!.contains("googleusercontent"))
    }

    @Test fun legacyGoogleAccountGetsDefaultsOnFirstAuthorizationWithStableId() {
        val legacy = JSONObject().put("google", true).put("email", "A@example.test")
        val data = JSONObject().put("version", 1).put("active", "A_2").put("primary", "A_2")
            .put("profiles", JSONObject().put("A_2", legacy))
        vault.write("accounts.v1", data.toString())
        assertEquals("A_2", accounts.registry().display("A_2"))
        assertEquals(0, calls.get())
        accounts.access("A_2")
        assertEquals("Nama Awal", accounts.registry().display("A_2"))
        val other = client()
        other.access("A_2")
        assertEquals("A_2", other.registry().active)
        assertEquals("image-1", other.registry().profiles.single().photo)
        assertEquals(1, calls.get())
    }

    @Test fun firstManualRefreshOfLegacyAccountDoesNotDoubleFetchWhileAuthorizing() {
        val row = JSONObject().put("google", true).put("email", "A@example.test")
        vault.write("accounts.v1", JSONObject().put("version", 1).put("active", "A").put("primary", "A")
            .put("profiles", JSONObject().put("A", row)).toString())
        accounts.refreshProfile("A")
        assertEquals(1, calls.get())
        assertEquals("Nama Awal", accounts.registry().display("A"))
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
    }

    @Test fun localOverridesSurviveReconnectAndRefreshUntilExplicitReset() {
        accounts.connectGoogle("A-device", false)
        val local = accounts.readPhoto("sample")
        accounts.saveProfile("A", ProfileChanges("  Nama saya  ", local))
        accounts.connectGoogle("A-again", false, "A")
        newName = "Nama Baru"
        advance(day)
        accounts.refreshProfile("A")
        val registry = accounts.registry()
        val row = registry.profiles.single()
        assertEquals("A", registry.primary)
        assertEquals("A", registry.active)
        assertEquals("Nama saya", registry.display("A"))
        assertEquals(local, row.photo)
        assertEquals("Nama Baru", row.defaultName)
        assertEquals("image-2", row.defaultPhoto)
        accounts.saveProfile("A", ProfileChanges(row.defaultName, row.defaultPhoto))
        assertEquals("Nama Baru", accounts.registry().display("A"))
        assertEquals("image-2", accounts.registry().profiles.single().photo)
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
        assertEquals(2, calls.get())
    }

    @Test fun oldImportedProfilesRetainIdentityTokensAndSeparateDefaults() {
        accounts.add("A", """{"installed":{"client_id":"fixture"}}""", """{"refresh_token":"A"}""", true)
        assertEquals(0, calls.get())
        accounts.saveProfile("A", ProfileChanges("Contoh 🏠", "local"))
        accounts.connectGoogle("A-device", false)
        val registry = accounts.registry()
        assertEquals("Contoh 🏠", registry.display("A"))
        assertEquals("Nama Awal", registry.display("A_2"))
        assertEquals("local", registry.profiles.first().photo)
        assertEquals("A", accounts.access("A", force = true))
        assertEquals("A", accounts.registry().active)
        fails(R.string.account_identity_error) { accounts.refreshProfile("A") }
        for (text in listOf("", "    ", "A\nB", "A\u202eB", "A".repeat(81))) {
            fails(R.string.profile_bad_name) { accounts.saveProfile("A", ProfileChanges(text, null)) }
        }
        assertEquals("Contoh 🏠", accounts.registry().display("A"))
    }

    @Test fun systemClockChangesAndRestartsDoNotBypassTwentyFourHours() {
        accounts.connectGoogle("A-device", false)
        val before = aboutCalls.get()
        wall += 40 * day
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
        wall -= 70 * day
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
        assertEquals(before, aboutCalls.get())
        uptime = 100L
        val reopened = client()
        assertNull(reopened.registry().profiles.single().refreshAtElapsed)
        advance(day - 1)
        fails(R.string.profile_wait) { reopened.refreshProfile("A") }
        assertEquals(1, calls.get())
        advance(1)
        reopened.refreshProfile("A")
        assertEquals(2, calls.get())
    }

    @Test fun cooldownIsIndependentAndConcurrentRequestsReserveOneSlot() {
        accounts.connectGoogle("A-device", false)
        advance(day)
        accounts.connectGoogle("B-device", false)
        fails(R.string.profile_wait) { accounts.refreshProfile("B") }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val results = List(2) {
                pool.submit<Int> {
                    try {
                        accounts.refreshProfile("A")
                        0
                    } catch (failure: Problem) {
                        failure.messageId
                    }
                }
            }
            assertEquals(setOf(0, R.string.profile_wait), results.map { it.get(5, TimeUnit.SECONDS) }.toSet())
        } finally {
            pool.shutdownNow()
        }
        assertEquals(3, calls.get())
    }

    @Test fun failedPhotoKeepsNameAndRepeatedAuthorizationDoesNotRetry() {
        photoError = true
        accounts.connectGoogle("A-device", false)
        accounts.connectGoogle("A-again", false)
        val row = accounts.registry().profiles.single()
        assertEquals("Nama Awal", row.defaultName)
        assertNull(row.photo)
        assertEquals(1, calls.get())
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
        advance(day)
        profileError = true
        fails(R.string.account_network_error) { accounts.refreshProfile("A") }
        fails(R.string.profile_wait) { accounts.refreshProfile("A") }
        assertEquals(2, calls.get())
    }

    @Test fun onlyLostGoogleAuthorizationLocksEditingAndSurvivesRestart() {
        accounts.connectGoogle("A-device", false)
        online = false
        fails(R.string.account_network_error) { accounts.quota("A") }
        assertTrue(accounts.disconnected.value.isEmpty())
        online = true
        permission = false
        fails(R.string.google_reconnect) { accounts.access("A", force = true) }
        assertEquals(setOf("A"), accounts.disconnected.value)
        val reopened = client()
        reopened.registry()
        assertEquals(setOf("A"), reopened.disconnected.value)
        fails(R.string.google_reconnect) { reopened.saveProfile("A", ProfileChanges("Nama", null)) }
        permission = true
        reopened.connectGoogle("A-reconnected", false, "A")
        assertTrue(reopened.disconnected.value.isEmpty())
        reopened.saveProfile("A", ProfileChanges("Baru", null))
        assertEquals("Baru", reopened.registry().display("A"))
    }

    @Test fun selectionReturnsExistingQuotaAndCanProceedWithoutOne() {
        accounts.connectGoogle("A-device", false)
        accounts.connectGoogle("B-device", false)
        val before = aboutCalls.get()
        assertEquals(Quota(42, null), accounts.select("B"))
        assertEquals(before + 1, aboutCalls.get())
        quota = false
        assertNull(accounts.select("A"))
        assertEquals("A", accounts.registry().active)
    }

    @Test fun photoSourcesMustBeBoundedAndCannotRedirectToArbitraryDomains() {
        val host = "lh3.googleusercontent.com"
        assertEquals(host, profilePhotoUrl("https://$host/photo").host)
        for (link in listOf("http://$host/photo", "https://$host.evil.test/photo", "https://localhost/photo",
            "https://badgoogleusercontent.com/photo", "https://me@$host/c", "https://$host:80/path")) {
            assertThrows(IllegalArgumentException::class.java) { profilePhotoUrl(link) }
        }
        assertEquals(8, ByteArray(8).inputStream().use { it.boundedImageBytes(8) }.size)
        assertThrows(IllegalArgumentException::class.java) { ByteArray(9).inputStream().use { it.boundedImageBytes(8) } }
        assertThrows(IllegalArgumentException::class.java) { ByteArray(0).inputStream().use { it.boundedImageBytes(8) } }
    }
}
