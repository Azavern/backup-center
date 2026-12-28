package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneTest {
    private val drive = ToolDriveFixture()

    @Test fun previewForEachAccountListsTwoFilesAndOneFolderWithoutWriting() {
        for (account in listOf("Lataveash", "Azavel", "Iben")) {
            val plan = planClone(drive, account, "src", "target")
            assertEquals(account, plan.account)
            assertEquals("Target", plan.title)
            assertEquals(2, plan.lines.count { it.label == R.string.clone_file })
            assertEquals(1, plan.lines.count { it.label == R.string.create_folder })
            assertTrue(plan.lines.any { it.title == "Sub/Prefix Notes.txt" })
        }
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun copiesContentsAndRerunsWithoutDuplicates() {
        val first = planClone(drive, "A", "src", "target")
        assertEquals(3, first.apply(drive))
        val sub = drive.children("target").single { it.folder }
        assertEquals("Sub", sub.name)
        assertEquals("srcfile", drive.children("target").single { !it.folder }.cloneSource)
        assertEquals("subfile", drive.children(sub.id).single().cloneSource)
        val again = planClone(drive, "A", "src", "target")
        assertFalse(again.actionable)
        assertEquals(0, again.apply(drive))
        assertEquals(3, drive.writes.size)
    }

    @Test fun resumesPartialCopyAndSkipsShortcutsAndUnmarkedExistingFiles() {
        drive.add("old", drive.get("srcfile").name, "target")
        drive.add("dest", "Sub", "target", FOLDER)
        drive.add("link", "Link", "src", SHORTCUT)
        val plan = planClone(drive, "A", "src", "target")
        assertEquals(setOf(R.string.clone_skip_existing, R.string.clone_skip_shortcut, R.string.reuse_folder),
            plan.lines.filter { it.skipped }.map { it.label }.toSet())
        assertEquals(1, plan.apply(drive))
        assertEquals("subfile", drive.writes.single().cloneSource)
        assertEquals(listOf("dest"), drive.writes.single().parents)
    }

    @Test fun deniesNestedSourceOrTargetAndNonFolders() {
        for ((src, dst) in listOf("src" to "src", "src" to "sub", "sub" to "src")) {
            reject(R.string.clone_nested) { planClone(drive, "A", src, dst) }
        }
        reject(R.string.clone_folders) { planClone(drive, "A", "srcfile", "target") }
        reject(R.string.clone_folders) { planClone(drive, "A", "target", "srcfile") }
    }

    @Test fun protectsExistingAndNewlyPlannedArchiveBranches() {
        reject(R.string.drive_protected) { planClone(drive, "A", "src", "daily") }
        drive.add("daily", "Other", "center", FOLDER)
        reject(R.string.drive_protected) { planClone(drive, "A", "alt", "center") }
        assertTrue(planClone(drive, "A", "src", "fakeDaily").actionable)
    }

    @Test fun rejectsDuplicateSourceNamesAndAmbiguousTargets() {
        drive.add("another", "Sub", "src")
        reject(R.string.clone_duplicate) { planClone(drive, "A", "src", "target") }
        drive.add("another", "Sub", "target", FOLDER)
        drive.add("more", "Sub", "target", FOLDER)
        reject(R.string.drive_ambiguous) { planClone(drive, "A", "src", "target") }
    }

    @Test fun blocksTypeAndCloneOriginConflictsWithoutOverwrite() {
        val name = drive.get("srcfile").name
        drive.add("existing", "Sub", "target")
        reject(R.string.clone_conflict) { planClone(drive, "A", "src", "target") }
        for (mime in listOf(FOLDER, SHORTCUT)) {
            drive.add("existing", name, "target", mime)
            reject(R.string.clone_conflict) { planClone(drive, "A", "src", "target") }
        }
        drive.add("existing", name, "target", origin = "unknown")
        reject(R.string.clone_conflict) { planClone(drive, "A", "src", "target") }
    }

    @Test fun detectsTargetOrSourceChangesBeforeWriting() {
        val plan = planClone(drive, "A", "src", "target")
        drive.add("extra", drive.get("srcfile").name, "target")
        reject(R.string.preview_changed) { plan.apply(drive) }
        drive.add("extra", "new.txt", "sub")
        reject(R.string.preview_changed) { plan.apply(drive) }
        drive.add("target", "Target", "daily", FOLDER)
        reject(R.string.drive_protected) { plan.apply(drive) }
    }

    private fun reject(message: Int, action: () -> Unit) {
        assertEquals(message, assertThrows(Problem::class.java) { action() }.messageId)
        assertTrue(drive.writes.isEmpty())
    }
}
