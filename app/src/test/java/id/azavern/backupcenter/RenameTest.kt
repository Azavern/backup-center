package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RenameTest {
    private val drive = ToolDriveFixture()

    @Test fun recursivePreviewKeepsAccountAndNeverWrites() {
        for (account in listOf("Lataveash", "Azavel", "Iben")) {
            val plan = planRename(drive, account, "src", null, "Prefix ", "")
            assertEquals(account, plan.account)
            assertEquals(PreviewLine("Sub/Prefix Notes.txt", R.string.rename_to, "Notes.txt"),
                plan.lines.single { !it.skipped })
        }
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun manualFileAndFolderKeepTheirIdsAndContents() {
        val file = planRename(drive, "A", "subfile", "Catatan.txt")
        assertTrue(drive.writes.isEmpty())
        assertEquals(1, file.apply(drive))
        val folder = planRename(drive, "A", "sub", "Buku")
        assertEquals(1, folder.apply(drive))
        assertEquals(listOf("subfile", "sub"), drive.writes.map { it.id })
        assertEquals("Buku", drive.get("sub").name)
        assertEquals("Catatan.txt", drive.children("sub").single().name)
        val same = planRename(drive, "A", "sub", "Buku")
        assertFalse(same.actionable)
        assertEquals(0, same.apply(drive))
        assertEquals(2, drive.writes.size)
    }

    @Test fun replaceIsLiteralAndSkipsFoldersAndShortcuts() {
        drive.add("sub", "[x] Sub", "src", FOLDER)
        drive.add("subfile", "[x] Notes[x] .txt", "sub")
        drive.add("link", "[x] Link", "sub", SHORTCUT)
        val plan = planRename(drive, "A", "src", null, "[x] ", "")
        assertEquals(1, plan.apply(drive))
        assertEquals("Notes.txt", drive.get("subfile").name)
        assertEquals("[x] Sub", drive.get("sub").name)
        assertEquals("[x] Link", drive.get("link").name)
        assertEquals(setOf(R.string.rename_skip_folder, R.string.rename_skip_shortcut, R.string.rename_no_match),
            plan.lines.filter { it.skipped }.map { it.label }.toSet())
    }

    @Test fun protectsRealArchiveItsAncestorsAndProspectivePath() {
        drive.add("next", "other", "center", FOLDER)
        for (id in listOf("nihilism", "center", "daily", "dailyfile")) {
            reject(R.string.drive_protected) { planRename(drive, "A", id, "Wrong") }
        }
        reject(R.string.drive_protected) { planRename(drive, "A", "next", "dailox") }
        reject(R.string.drive_protected) { planRename(drive, "A", "nihilism", null, "dailox", "") }
        assertTrue(planRename(drive, "A", "fakeDaily", "Other name").actionable)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun collisionsAreCheckedPerFolderIncludingShortcuts() {
        drive.add("another", "Notes.txt", "src")
        assertTrue(planRename(drive, "A", "src", null, "Prefix ", "").actionable)
        drive.add("link", "Notes.txt", "sub", SHORTCUT)
        reject(R.string.rename_collision) { planRename(drive, "A", "src", null, "Prefix ", "") }
        reject(R.string.rename_collision) { planRename(drive, "A", "subfile", "Notes.txt") }
    }

    @Test fun rejectsInvalidAndAmbiguousRequests() {
        drive.add("link", "Notes", "src", SHORTCUT)
        for (id in listOf("root", "link")) reject(R.string.rename_target) { planRename(drive, "A", id, "X") }
        reject(R.string.rename_folder_only) { planRename(drive, "A", "srcfile", null, "X", "") }
        reject(R.string.rename_modes) { planRename(drive, "A", "src", "New", "Prefix ", "") }
        reject(R.string.rename_identical) { planRename(drive, "A", "src", null, "x", "x") }
        reject(R.string.rename_invalid) { planRename(drive, "A", "src", null, "Prefix Notes.txt", "") }
        reject(R.string.rename_invalid) { planRename(drive, "A", "src", "New\nName") }
    }

    @Test fun staleSourceOrNewSiblingRequiresAnotherPreview() {
        val plan = planRename(drive, "A", "src", null, "Prefix ", "")
        drive.add("subfile", "Prefix Other.txt", "sub")
        reject(R.string.preview_changed) { plan.apply(drive) }
        drive.add("subfile", "Prefix Notes.txt", "sub")
        drive.add("intruder", "Notes.txt", "sub")
        reject(R.string.rename_collision) { plan.apply(drive) }
    }

    private fun reject(message: Int, action: () -> Unit) {
        assertEquals(message, assertThrows(Problem::class.java) { action() }.messageId)
        assertTrue(drive.writes.isEmpty())
    }
}
