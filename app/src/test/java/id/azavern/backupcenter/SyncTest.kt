package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest
import javax.crypto.KeyGenerator

class SyncTest {
    @get:Rule val temp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ temp.root }) { key }
    private val fixture = ToolDriveFixture()
    private val checksums = mutableMapOf<String, String>()
    private var content = ByteArray(12)
    private val drive = object : WritableDrive by fixture {
        private fun Remote.withChecksum() = checksums[id]?.let { copy(size = 12, sha256 = it) } ?: this
        override fun get(id: String) = fixture.get(id).withChecksum()
        override fun children(parent: String) = fixture.children(parent).map { it.withChecksum() }
        override fun childNamed(parent: String, name: String) = children(parent).named(name)
    }
    private val root = Local("album", "Album", 0, 0, true)
    private val other = Local("books", "Books", 0, 0, true)
    private val old = Local("a", "original.txt", 12, 8_012, false)
    private val renamed = old.copy(name = "renamed.txt", modified = 8_999)
    private val mapping = Mapping("Camera", "main", root, Remote("target", "Target", FOLDER))
    private val second = Mapping("Books", "other", other, Remote("alt", "Other", FOLDER))
    private var items = listOf(old)
    private val visited = mutableListOf<String>()
    private val files = LocalFiles(object : LocalSource {
        override fun pick(uri: String, tree: Boolean) = metadata(uri)
        override fun open(uri: String) = content.inputStream()
        override fun metadata(uri: String) = when (uri) {
            root.uri -> root
            other.uri -> other
            else -> items.single { it.uri == uri }
        }
        override fun children(folder: Local): List<Local> {
            visited += folder.uri
            return when (folder.uri) {
                root.uri -> items
                other.uri -> listOf(old.copy(uri = "other", name = "book.txt"))
                else -> error("Unexpected recursion into a nested folder")
            }
        }
    })

    private fun plan(
        account: String = "A", mappings: List<Mapping> = listOf(mapping), scope: String = "main"
    ) = planSync(drive, account, files, vault, mappings, scope)

    private fun firstSync() {
        val first = plan()
        first.verify(drive, files, vault, listOf(mapping))
        first.applyGroups(drive, files, vault) { parent, pending ->
            pending.map { item ->
                val local = item.local
                val id = "remote-" + local.uri
                fixture.add(id, local.name, parent, if (local.folder) FOLDER else "text/plain")
                if (!local.folder) checksums[id] = MessageDigest.getInstance("SHA-256").digest(content).toHexString()
                drive.get(id)
            }
        }
    }

    @Test fun previewUsesOnlyDirectChildrenOfSelectedScopeWithoutWriting() {
        items = listOf(old, Local("nested", "Nested", 0, 50_000, true))
        val mappings = listOf(second, mapping)
        val main = plan(mappings = mappings)
        assertEquals(2, main.lines.size)
        assertTrue(main.lines.any { it.label == R.string.create_folder })
        assertEquals(listOf("album"), visited)
        visited.clear()
        assertEquals(1, plan(mappings = mappings, scope = "other").lines.size)
        assertEquals(listOf("books"), visited)
        visited.clear()
        assertEquals(3, plan(mappings = mappings, scope = "all").lines.size)
        assertEquals(listOf("album", "books"), visited)
        assertThrows(Problem::class.java) { plan(scope = "other") }
        assertTrue(fixture.writes.isEmpty())
        assertNull(vault.read("indexes.v1.A"))
    }

    @Test fun renameIsOptInAndReplacesOnlyTheChosenUpload() {
        firstSync()
        items = listOf(renamed)
        val preview = plan()
        assertEquals(listOf(RenameCandidate("remote-a", old.name, renamed.name)), preview.candidates)
        assertNull(preview.selected)
        assertTrue(preview.lines.any { it.label == R.string.send_file })
        val chosen = preview.select("remote-a")
        assertEquals(R.string.sync_rename_only, chosen.lines.single().label)
        assertEquals(preview.lines, chosen.select(null).lines)
        assertThrows(Problem::class.java) { preview.select("wrong") }
        assertTrue(fixture.writes.isEmpty())
        chosen.verify(drive, files, vault, listOf(mapping))
        chosen.applyGroups(drive, files, vault) { _, pending ->
            assertTrue(pending.isEmpty())
            emptyList()
        }
        assertEquals(renamed.name, drive.get("remote-a").name)
        assertEquals(1, fixture.writes.size)
        assertTrue(plan().candidates.isEmpty())
        items = listOf(renamed.copy(name = "third.txt"))
        assertEquals(renamed.name, plan().candidates.single().from)
    }

    @Test fun missingLocalFileNeverDeletesTheRemote() {
        firstSync()
        items = emptyList()
        val empty = plan()
        assertFalse(empty.actionable)
        assertEquals(R.string.sync_keep_remote, empty.lines.single().label)
        assertEquals(old.name, drive.get("remote-a").name)
        assertTrue(fixture.writes.isEmpty())
    }

    @Test fun indexesAreScopedToAccountMappingDestinationAndLocalSource() {
        firstSync()
        items = listOf(renamed)
        assertTrue(plan(account = "B").candidates.isEmpty())
        assertTrue(plan(mappings = listOf(mapping.copy(key = "New"))).candidates.isEmpty())
        assertTrue(plan(mappings = listOf(mapping.copy(target = second.target))).candidates.isEmpty())
        assertTrue(plan(mappings = listOf(mapping.copy(local = other))).candidates.isEmpty())
        assertEquals(1, plan().candidates.size)
    }

    @Test fun ambiguousSizesTimesAndMissingTimestampsAreNotSuggested() {
        firstSync()
        for (item in listOf(renamed.copy(size = 99), renamed.copy(modified = 9_000),
            renamed.copy(modified = 0), renamed.copy(folder = true, size = 0))) {
            items = listOf(item)
            assertTrue(plan().candidates.isEmpty())
        }
        items = listOf(renamed, renamed.copy(uri = "b", name = "second.txt"))
        assertTrue(plan().candidates.isEmpty())
        items = listOf(old, old.copy(uri = "b", name = "original2.txt"))
        firstSync()
        items = listOf(renamed)
        assertTrue(plan().candidates.isEmpty())
    }

    @Test fun identicalSizeAndTimestampNeedMatchingContentAndAvailableChecksum() {
        firstSync()
        items = listOf(renamed)
        assertEquals(1, plan().candidates.size)
        content = ByteArray(12) { 1 }
        assertTrue(plan().candidates.isEmpty())
        content = ByteArray(12)
        checksums.clear()
        assertTrue(plan().candidates.isEmpty())
        assertTrue(fixture.writes.isEmpty())
    }

    @Test fun changingTheTargetOrSourceInvalidatesThePreview() {
        val preview = plan()
        items = listOf(renamed)
        assertThrows(Problem::class.java) { preview.verify(drive, files, vault, listOf(mapping)) }
        fixture.add("target", "Moved", "root", FOLDER)
        assertThrows(Problem::class.java) { plan() }
        assertThrows(Problem::class.java) { plan(mappings = listOf(mapping.copy(target = drive.get("daily")))) }
        assertTrue(fixture.writes.isEmpty())
    }

    @Test fun staleCandidateNeverRenamesAChangedRemote() {
        firstSync()
        items = listOf(renamed)
        val chosen = plan().select("remote-a")
        fixture.add("remote-a", "Other.txt", "target")
        assertThrows(Problem::class.java) {
            chosen.applyGroups(drive, files, vault) { _, _ -> error("Should not transfer") }
        }
        assertTrue(fixture.writes.isEmpty())
    }
}
