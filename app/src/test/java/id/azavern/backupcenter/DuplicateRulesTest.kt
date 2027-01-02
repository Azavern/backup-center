package id.azavern.backupcenter

import java.time.Instant
import java.time.ZoneId
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DuplicateRulesTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").generateKey()

    @Test fun policyIsSavedPerFeatureAndProfileAndEmptyCustomIsRejected() {
        val store = DuplicatePreferences(AccountVault({ folder.root }) { secret })
        val custom = DuplicateRules(custom = true, name = false, date = true)
        store.save("A", DuplicateFeature.CLONE, custom)
        assertEquals(custom, store.get("A", DuplicateFeature.CLONE))
        assertEquals(DuplicateRules(), store.get("B", DuplicateFeature.CLONE))
        assertEquals(DuplicateRules(), store.get("A", DuplicateFeature.UPLOAD))
        assertThrows(Problem::class.java) {
            store.save("A", DuplicateFeature.CLONE, DuplicateRules(true, false, false, false, false))
        }
        store.erase("A")
        assertEquals(DuplicateRules(), store.get("A", DuplicateFeature.CLONE))
    }

    @Test fun allSelectedCriteriaMustMatchAndStrongHashMismatchCannotUseMd5() {
        val src = DuplicateFile("one", 100, 1000, sha256 = "strong", md5 = "weak")
        val other = src.copy(name = "two", sha256 = "different")
        val rules = DuplicateRules(custom = true, name = false)
        assertNull(DuplicateIndex(rules, listOf(other)).match(src))
        val older = other.copy(sha256 = null)
        assertSame(older, DuplicateIndex(rules, listOf(older)).match(src))
        assertNull(DuplicateIndex(rules.copy(name = true), listOf(older)).match(src))
        assertNull(DuplicateIndex(rules, listOf(src)).match(src))
    }

    @Test fun missingMetadataDoesNotCountAndDayUsesOneZone() {
        val src = DuplicateFile("one", null, Instant.parse("2027-01-01T23:00:00Z").toEpochMilli())
        val other = src.copy(name = "two", modified = Instant.parse("2027-01-02T01:00:00Z").toEpochMilli())
        val dateOnly = DuplicateRules(true, false, false, true, false)
        assertNull(DuplicateIndex(dateOnly, listOf(other), ZoneId.of("UTC")).match(src))
        assertSame(other, DuplicateIndex(dateOnly, listOf(other), ZoneId.of("Asia/Makassar")).match(src))
        assertNull(DuplicateIndex(dateOnly.copy(size = true), listOf(other), ZoneId.of("Asia/Makassar")).match(src))
        assertNull(DuplicateIndex(dateOnly, listOf(other.copy(modified = null))).match(src.copy(modified = null)))
    }
}
