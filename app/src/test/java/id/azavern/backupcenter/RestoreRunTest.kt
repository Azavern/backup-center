package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import javax.crypto.KeyGenerator

class RestoreRunTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private val journal = RestoreJournal(vault)
    private val target = Local("phone", "Galeri", 0, 0, true)
    private val root = Remote("rootA", "Liburan", FOLDER, listOf("drive"))
    private val nested = Remote("b", "Pantai", FOLDER, listOf(root.id))
    private val empty = Remote("empty", "Kosong", FOLDER, listOf(root.id))
    private val cloud = mutableListOf(root, nested, file("one"), file("two"), empty)
    private val drive = object : Drive {
        override fun get(id: String) = cloud.single { it.id == id }
        override fun children(parent: String) = cloud.filter { it.parents == listOf(parent) }
    }
    private val locals = linkedMapOf(target.uri to target)
    private val data = mutableMapOf<String, ByteArray>()
    private val disk = object : RestoreStorage {
        override fun pick(treeUri: String) = target
        override fun check(root: Local) = check(root.uri == target.uri)
        override fun children(parent: Local) = locals.values.filter { it.uri.substringBeforeLast('/', "") == parent.uri }
        override fun open(file: Local) = data.getValue(file.uri).inputStream()
        override fun freeBytes(root: Local) = Long.MAX_VALUE
        override fun mkdir(parent: Local, name: String): Local {
            val uri = parent.uri + "/" + name
            check(uri !in locals)
            return Local(uri, name, 0, 0, true).also { locals[uri] = it }
        }
        override fun write(parent: Local, name: String, mime: String, amount: Long,
                           produce: (OutputStream) -> Unit, verify: (InputStream) -> Boolean): Local {
            val uri = parent.uri + "/" + name
            check(uri !in locals)
            val bytes = ByteArrayOutputStream().apply(produce).toByteArray()
            if (!verify(bytes.inputStream())) throw Problem(R.string.restore_storage_checksum)
            data[uri] = bytes
            return Local(uri, name, amount, 0, false).also { locals[uri] = it }
        }
    }
    private val job = RestoreRequest(RestoreMode.SMART, listOf(root), target)
    private val pair = Mapping("tes", "main", target, root)
    private val calls = mutableListOf<String>()

    private fun file(id: String): Remote {
        val bytes = id.toByteArray()
        return Remote(id, "$id.txt", "text/plain", listOf(nested.id), bytes.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(), canDownload = true)
    }

    private fun preview(request: RestoreRequest = job) = reviewRestore("A", drive, disk, request, listOf(pair))

    private fun execute(plan: RestorePlan, content: (String) -> String = { it }) {
        val meter = Meter(Reporter { _, _, _, sent, total, _ -> assertTrue(sent in 0..total) }, plan.bytes)
        runRestore(plan, drive, disk, journal, listOf(pair), meter, { true }) { item, output, _ ->
            assertEquals(plan.request.id, journal.read("A").single().id)
            calls += item.id
            output.write(content(item.id).toByteArray())
        }
        assertEquals(plan.bytes, meter.complete)
    }

    @Test fun interruptedThenReopenedVerifiesAlreadyRestoredContentAndSkipsIt() {
        val plan = preview()
        val failure = assertThrows(Problem::class.java) {
            execute(plan) { if (it == "two") "bad" else it }
        }
        assertEquals(R.string.restore_storage_checksum, failure.messageId)
        assertEquals(setOf("phone/Pantai/one.txt"), data.keys)
        assertTrue(journal.read("B").isEmpty())
        val pending = RestoreJournal(vault).read("A").single()
        val again = preview(pending)
        assertEquals(1, again.downloads)
        assertEquals(1, again.identical)
        execute(again)
        assertTrue(journal.read("A").isEmpty())
        assertEquals(listOf("one", "two", "two"), calls)
        assertEquals("two", data.getValue("phone/Pantai/two.txt").decodeToString())
        assertTrue(locals.getValue("phone/Kosong").folder)
        assertFalse(preview().actionable)
    }

    @Test fun verifiesCompletedRecordWithoutAnotherDownloadAndRefusesMissingSources() {
        val plan = preview()
        execute(plan)
        journal.save("A", job.copy(inventory = plan.inventory))
        val request = journal.read("A").single()
        val again = preview(request)
        assertTrue(again.finishing)
        cloud.remove(empty)
        assertFalse(preview(request).actionable)
        assertThrows(Problem::class.java) { execute(again) }
        assertEquals(1, journal.read("A").size)
        cloud += empty
        execute(preview(request))
        assertEquals(listOf("one", "two"), calls)
        assertTrue(journal.read("A").isEmpty())
    }

    @Test fun sourceChangedAfterPreviewDoesNotWriteAnything() {
        val plan = preview()
        cloud[2] = cloud[2].copy(name = "new")
        assertThrows(Problem::class.java) { execute(plan) }
        assertEquals(1, locals.size)
        assertTrue(journal.read("A").isEmpty())
    }

    @Test fun dateCandidateDoesNotStopTheApprovedDownloadOrChangeTheOldFile() {
        val day = 1_800_000_000_123L
        val parent = disk.mkdir(target, nested.name)
        val old = Local(parent.uri + "/other.txt", "other.txt", 4, day, false)
        locals[old.uri] = old
        data[old.uri] = "keep".toByteArray()
        cloud[2] = cloud[2].copy(modified = day)
        val plan = reviewRestore("A", drive, disk, job, listOf(pair),
            rules = DuplicateRules(custom = true, name = false, size = false, date = true, checksum = false))
        assertEquals("other.txt", plan.lines.single { it.title.endsWith("/one.txt") }.duplicate)
        assertNull(plan.lines.single { it.title.endsWith("/two.txt") }.duplicate)
        execute(plan)
        assertEquals("keep", data.getValue(old.uri).decodeToString())
        assertEquals(listOf("one", "two"), calls)
    }

    @Test fun localConflictCreatedAfterPreviewRejectsOldApproval() {
        val plan = preview()
        disk.mkdir(target, "pantai")
        assertThrows(Problem::class.java) { execute(plan) }
        assertTrue(calls.isEmpty())
        assertEquals(1, preview().skipped)
    }

    @Test fun manualKeepsFolderWhilePairMergesContentsAndRejectsMovedBindings() {
        val manual = RestoreForm(listOf(pair), emptyList(), RestoreMode.MANUAL, target = target)
            .select(root).select(root)
        assertEquals(1, manual.sources.size)
        execute(preview(manual.request()))
        assertTrue("phone/Liburan/Pantai/two.txt" in data)
        val request = RestoreRequest(RestoreMode.PAIR, listOf(root), target, pair.key)
        val form = RestoreForm(listOf(pair), listOf(request)).resume(request)
        assertEquals(pair, form.pair)
        assertThrows(Problem::class.java) { form.copy(pairs = emptyList()).resume(request) }
        assertThrows(Problem::class.java) { preview(request.copy(target = target.copy(uri = "other"))) }
        execute(preview(request))
        assertTrue("phone/Pantai/two.txt" in data)
    }

    @Test fun discardIsScopedAndDoesNotTouchFilesOrOtherJobs() {
        val second = job.copy(id = "another")
        journal.save("A", job)
        journal.save("A", second)
        journal.save("B", job)
        journal.save("A", job)
        assertEquals(2, journal.read("A").size)
        journal.discard("A", job.id)
        assertEquals(second, journal.read("A").single())
        journal.erase("A")
        assertEquals(job, journal.read("B").single())
        assertTrue(journal.read("A").isEmpty())
        assertEquals(1, locals.size)
    }
}
