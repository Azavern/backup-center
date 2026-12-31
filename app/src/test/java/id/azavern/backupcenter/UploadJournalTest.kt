package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator

class UploadJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private val journal = UploadJournal(vault)
    private val target = Remote("target", "Album", FOLDER)
    private val empty = Local("empty", "Kosong", 0, 5, true)
    private val photo = Local("photo", "foto é.jpg", 127, 6, false)
    private val tree = Local("tree", "Foto", 0, 4, true, listOf(photo, empty))
    private val album = Remote("album", tree.name, FOLDER, listOf(target.id))
    private val uploaded = Remote("image", photo.name, "image/jpeg", listOf(album.id), photo.size,
        "a".repeat(64), "b".repeat(32), "origin")

    @Test fun resumingRetainsTheOriginalThroughput() {
        val roots = List(16) { photo.copy(uri = "item$it", name = "$it.jpg") }
        val record = journal.open("A", target, roots, parallel = true, rate = 3)
        val restart = UploadJournal(vault)
        assertEquals(3, restart.list("A").single().rate)
        assertEquals(record.id, restart.open("A", target, roots, parallel = true, rate = 7).id)
        assertEquals(3, restart.list("A").single().rate)
    }

    @Test fun processRestartRestoresInitialSelectionModeAndPartialProgressUntilExplicitRemoval() {
        val roots = listOf(tree, Local("zero", "Nol", 0, Long.MAX_VALUE, false))
        val initial = journal.open("Alice", target, roots, parallel = false)
        vault.write(initial.sessionKey, "progress")
        initial.mark(tree.uri, album)
        initial.reserve(mapOf(photo.uri to uploaded.id))
        val restarted = UploadJournal(vault)
        val pending = restarted.list("Alice").single()
        assertEquals(PendingUpload(initial.id, target.name, 1, 4, pending.started, false), pending)
        assertEquals(target.id to roots, restarted.recover("Alice", initial.id))
        val record = restarted.open("Alice", target.copy(name = "Renamed"), roots, parallel = true)
        assertEquals(initial.id, record.id)
        assertEquals("progress", vault.read(record.sessionKey))
        assertFalse(record.parallel)
        assertEquals(target.name, record.targetName)
        assertEquals(album, record.completed(tree.uri))
        assertEquals(uploaded.id, record.reserved(photo.uri))
        assertNull(record.completed(photo.uri))
        record.mark(photo.uri, uploaded)
        record.mark(photo.uri, uploaded)
        record.mark(empty.uri, Remote("emptyDir", empty.name, FOLDER, listOf(album.id)))
        record.mark("zero", Remote("zeroFile", "Nol", "text/plain", listOf(target.id), 0L))
        val final = UploadJournal(vault)
        assertEquals(4, final.list("Alice").single().completed)
        assertEquals(uploaded, final.open("Alice", target, roots).completed(photo.uri))
        assertTrue(folder.root.listFiles()!!.none { it.readBytes().decodeToString().contains(photo.name) })
        final.discard("Alice", initial.id)
        assertNull(vault.read(record.sessionKey))
        assertTrue(final.list("Alice").isEmpty())
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun changesGetIndependentRecordsAndRemovalDoesNotTouchOtherProfilesOrResumableSessions() {
        vault.write("uploads.v1.A", "keep")
        val roots = listOf(tree)
        val original = journal.open("A", target, roots)
        val changed = journal.open("A", target, listOf(tree.copy(children = listOf(photo.copy(modified = 99), empty))))
        val moved = journal.open("A", target.copy(id = "other"), roots)
        val subset = journal.open("A", target, listOf(tree.copy(children = listOf(empty))))
        val another = journal.open("B", target, roots)
        vault.write(original.sessionKey, "original")
        vault.write(changed.sessionKey, "changed")
        vault.write(another.sessionKey, "other")
        assertEquals(5, setOf(original.id, changed.id, moved.id, subset.id, another.id).size)
        assertEquals(original.id, journal.open("A", target, roots).id)
        assertThrows(Problem::class.java) { journal.recover("B", original.id) }
        journal.discard("A", another.id)
        journal.discard("A", original.id)
        assertNull(vault.read(original.sessionKey))
        assertEquals("changed", vault.read(changed.sessionKey))
        assertThrows(Problem::class.java) { original.mark(tree.uri, album) }
        assertEquals(3, journal.list("A").size)
        journal.eraseAccount("A")
        assertNull(vault.read(changed.sessionKey))
        assertEquals("other", vault.read(another.sessionKey))
        assertTrue(UploadJournal(vault).list("A").isEmpty())
        assertEquals(target.id to roots, journal.recover("B", another.id))
        assertEquals("keep", vault.read("uploads.v1.A"))
    }

    @Test fun reservationsSurviveParallelAcknowledgementsAcrossSnapshotAndProgressPages() {
        val files = List(257) { Local("file$it", "shot-$it", it.toLong(), 2, false) }
        val roots = listOf(tree.copy(children = files + empty))
        val record = journal.open("A", target, roots)
        record.reserve(files.associate { it.uri to "reserved-${it.uri}" })
        val workers = Executors.newFixedThreadPool(4)
        val start = CountDownLatch(1)
        try {
            val tasks = files.filterIndexed { i, _ -> i < 70 || i == files.lastIndex }.map { file ->
                workers.submit {
                    start.await()
                    record.mark(file.uri, Remote("reserved-${file.uri}", file.name,
                        "image/png", listOf(album.id), file.size))
                }
            }
            start.countDown()
            tasks.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            workers.shutdownNow()
        }
        val restarted = UploadJournal(vault)
        assertEquals(71, restarted.list("A").single().completed)
        assertEquals(target.id to roots, restarted.recover("A", record.id))
        val restored = restarted.open("A", target, roots)
        files.forEachIndexed { i, file ->
            assertEquals("reserved-${file.uri}", restored.reserved(file.uri))
            assertEquals(i < 70 || i == files.lastIndex, restored.completed(file.uri) != null)
        }
        restarted.eraseAccount("A")
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun reservationHasOnlyOneOwnerEvenAcrossBatchesAndRestart() {
        val files = List(130) { photo.copy(name = "shot$it.jpg", uri = "image$it") }
        val initial = journal.open("A", target, files)
        val id = "reservedId"
        assertThrows(Problem::class.java) {
            initial.reserve(mapOf(files.first().uri to id, files.last().uri to id))
        }
        assertNull(initial.reserved(files.first().uri))
        initial.reserve(mapOf(files.first().uri to id))
        val restored = UploadJournal(vault).open("A", target, files)
        assertThrows(Problem::class.java) { restored.reserve(mapOf(files.last().uri to id)) }
        assertThrows(Problem::class.java) {
            restored.mark(files.last().uri, uploaded.copy(id = id, name = files.last().name))
        }
        assertNull(restored.reserved(files.last().uri))
        val result = uploaded.copy(id = id, name = files.first().name)
        restored.mark(files.first().uri, result)
        restored.mark(files.first().uri, result)
        assertEquals(1, restored.completedCount())
    }

    @Test fun failedWriteOrConflictingReservationCannotPublishAnAcknowledgement() {
        var fail = false
        val store = UploadJournal(AccountVault({ folder.root }) { writing ->
            check(!fail || !writing)
            secret
        })
        val record = store.open("A", target, listOf(photo))
        record.reserve(mapOf(photo.uri to uploaded.id))
        assertThrows(Problem::class.java) { record.reserve(mapOf(photo.uri to "other")) }
        assertThrows(Problem::class.java) { record.mark(photo.uri, uploaded.copy(id = "different")) }
        assertThrows(Problem::class.java) { record.mark("unknown", uploaded) }
        fail = true
        assertThrows(Problem::class.java) { record.mark(photo.uri, uploaded) }
        assertNull(record.completed(photo.uri))
        assertEquals(0, UploadJournal(vault).list("A").single().completed)
        fail = false
        record.mark(photo.uri, uploaded)
        assertEquals(1, UploadJournal(vault).list("A").single().completed)
    }

    @Test fun interruptedCreationAndRemovalReplayWithoutLosingAnotherSnapshot() {
        val keep = journal.open("A", target, listOf(tree))
        val keepFiles = folder.root.listFiles()!!.size
        fun failWrite(number: Int): UploadJournal {
            var writes = 0
            return UploadJournal(AccountVault({ folder.root }) { writing ->
                if (writing) check(++writes != number)
                secret
            })
        }
        // Stop after writing the source page, before publishing the new index.
        assertThrows(Problem::class.java) { failWrite(3).open("A", target, listOf(empty)) }
        assertEquals(keep.id, UploadJournal(vault).list("A").single().id)
        assertEquals(keepFiles, folder.root.listFiles()!!.size)
        val other = journal.open("A", target, listOf(photo))
        other.mark(photo.uri, uploaded)
        // Stop after erasing the pages but before removing the index entry.
        assertThrows(Problem::class.java) { failWrite(2).discard("A", other.id) }
        val restarted = UploadJournal(vault)
        assertEquals(keep.id, restarted.list("A").single().id)
        assertEquals(target.id to listOf(tree), restarted.recover("A", keep.id))
        assertEquals(keepFiles, folder.root.listFiles()!!.size)
    }
}
