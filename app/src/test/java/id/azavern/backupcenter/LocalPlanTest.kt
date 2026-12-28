package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalPlanTest {
    private val root = Remote("dest", "Drive", FOLDER)
    private val album = Remote("album", "Album", FOLDER, listOf(root.id))
    private val file = Local("photo", "Photo.jpg", 42, 1_600, false)

    private class ReadOnlyDrive(vararg entries: Remote) : Drive {
        val items = entries.toList()
        val reads = mutableListOf<String>()

        override fun get(id: String) = items.single { it.id == id }

        override fun children(parent: String): List<Remote> {
            reads.add(parent)
            return items.filter { parent in it.parents }
        }
    }

    private fun folder(name: String, vararg items: Local) =
        Local(name, name, 0, 3_000, true, items.toList())

    @Test fun previewIncludesRootEmptyDirectoriesAndExistingFilesWithoutWriting() {
        val existing = Remote("f", file.name, "image/jpeg", listOf(album.id), file.size)
        val drive = ReadOnlyDrive(root, album, existing)
        val picked = folder("Album", file, folder("Sub", folder("Empty")))
        val plan = planUpload(drive, root.id, listOf(picked)).single()
        assertEquals(album, plan.existing)
        assertEquals(existing, plan.nested.first().existing)
        val sub = plan.nested.last()
        assertNull(sub.existing)
        assertEquals("Empty", sub.nested.single().local.name)
        assertEquals(listOf(root.id, album.id), drive.reads)
    }

    @Test fun blocksExistingAndPlannedProtectedBranches() {
        val collection = Remote("n", "Nihilism", FOLDER, listOf(root.id))
        val center = Remote("bc", "BACKUP-CENTER", FOLDER, listOf(collection.id))
        val daily = Remote("d", "dailox", FOLDER, listOf(center.id))
        val drive = ReadOnlyDrive(root, collection, center, daily)
        problem(R.string.drive_protected) { planUpload(drive, daily.id, listOf(file)) }
        problem(R.string.drive_protected) {
            planUpload(ReadOnlyDrive(root, collection), collection.id,
                listOf(folder(center.name, folder(daily.name, file))))
        }
        problem(R.string.drive_protected) {
            planUpload(ReadOnlyDrive(root), root.id,
                listOf(folder(collection.name, folder(center.name, folder(daily.name)))))
        }
    }

    @Test fun rejectsNonFolderTargetsAndNameConflicts() {
        val link = Remote("s", file.name, SHORTCUT, listOf(root.id))
        problem(R.string.local_target_error) { planUpload(ReadOnlyDrive(root, link), link.id, listOf(file)) }
        problem(R.string.local_type_conflict) { planUpload(ReadOnlyDrive(root, link), root.id, listOf(file)) }
        problem(R.string.local_type_conflict) {
            planUpload(ReadOnlyDrive(root, album), root.id, listOf(file.copy(name = album.name)))
        }
        problem(R.string.drive_ambiguous) {
            planUpload(ReadOnlyDrive(root, album, album.copy(id = "other")), root.id, listOf(folder("Album")))
        }
        problem(R.string.local_size_conflict) {
            val remote = link.copy(mime = "image/jpeg", size = file.size + 1)
            planUpload(ReadOnlyDrive(root, remote), root.id, listOf(file))
        }
    }

    @Test fun rejectsUnsafeNamesAndDuplicateSources() {
        for (name in listOf("", " ", ".", "..", "a/b", "a\\b", "a\nb", "A:bad")) {
            problem(R.string.local_name_error) {
                planUpload(ReadOnlyDrive(root), root.id, listOf(file.copy(name = name)))
            }
        }
        problem(R.string.local_ambiguous) {
            planUpload(ReadOnlyDrive(root), root.id, listOf(file, file.copy(uri = "same-name")))
        }
    }

    private fun problem(id: Int, operation: () -> Unit) {
        assertEquals(id, assertThrows(Problem::class.java) { operation() }.messageId)
    }
}
