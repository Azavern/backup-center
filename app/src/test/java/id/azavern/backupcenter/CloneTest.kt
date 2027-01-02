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
        assertEquals(setOf(R.string.clone_unknown_content, R.string.clone_skip_shortcut, R.string.reuse_folder),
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

    @Test fun asksAboutNestedSameNameFilesBeforeCopying() {
        drive.add("extra", "Prefix Notes.txt", "sub")
        val prompt = assertThrows(CloneDuplicateChoice::class.java) { planClone(drive, "A", "src", "target") }
        assertEquals("Sub/Prefix Notes.txt", prompt.groups.single().path)
        assertEquals(2, prompt.groups.single().count)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun rejectsAmbiguousDestinationFoldersEvenAfterUserChooses() {
        drive.add("another", "Sub", "target", FOLDER)
        drive.add("more", "Sub", "target", FOLDER)
        reject(R.string.drive_ambiguous) { planClone(drive, "A", "src", "target", CloneDuplicateMode.INCLUDE) }
    }

    @Test fun keepsOriginalNamesOnSourceAndNumbersExtraCopiesWithoutCollisions() {
        drive.add("srcfile", "Video-0.mp4", "src")
        drive.add("z1", "Video-0.mp4", "src")
        drive.add("z2", "Video-0.mp4", "src")
        drive.add("z3", "Video-0 (2).mp4", "src")
        drive.add("old", "Video-0 (3).mp4", "target")
        val plan = planClone(drive, "A", "src", "target", CloneDuplicateMode.INCLUDE)
        assertEquals(setOf("Video-0 (4).mp4", "Video-0 (5).mp4"),
            plan.lines.filter { it.label == R.string.clone_copy_with_name }.map { it.note }.toSet())
        assertEquals(6, plan.apply(drive))
        assertEquals("Video-0.mp4", drive.get("z1").name)
        assertEquals("Video-0.mp4", drive.get("z2").name)
        assertEquals(listOf("Video-0 (4).mp4", "Video-0 (5).mp4"),
            drive.children("target").filter { it.cloneSource == "z1" || it.cloneSource == "z2" }.map { it.name })
        val repeat = planClone(drive, "A", "src", "target", CloneDuplicateMode.INCLUDE)
        assertFalse(repeat.actionable)
        assertEquals(0, repeat.apply(drive))
        assertEquals(6, drive.writes.size)
    }

    @Test fun excludesEveryExtraInTheSameNameGroup() {
        drive.add("srcfile", "Video-0.mp4", "src")
        drive.add("z2", "Video-0.mp4", "src")
        drive.add("z1", "Video-0.mp4", "src")
        val plan = planClone(drive, "A", "src", "target", CloneDuplicateMode.EXCLUDE)
        val excluded = plan.lines.filter { it.label == R.string.clone_excluded_name }
        assertEquals(2, excluded.size)
        assertTrue(excluded.all { it.skipped && it.title == "Video-0.mp4" })
        assertEquals(3, plan.apply(drive))
        assertEquals("srcfile", drive.children("target").single { !it.folder }.cloneSource)
        assertEquals(3, drive.children("src").count { it.name == "Video-0.mp4" })
    }

    @Test fun siblingFolderRemainsAndSameNameFileGetsNumbered() {
        drive.add("similar", "Sub", "src")
        val plan = planClone(drive, "A", "src", "target", CloneDuplicateMode.INCLUDE)
        assertEquals("Sub (2)", plan.lines.single { it.label == R.string.clone_copy_with_name }.note)
        assertEquals(4, plan.apply(drive))
        assertEquals(FOLDER, drive.children("target").single { it.name == "Sub" }.mime)
    }

    @Test fun priorOriginOrEqualSizeCannotHideDifferentChecksums() {
        val source = drive.get("srcfile")
        drive.add("old", source.name, "target", origin = source.id)
        val fixture = object : Drive by drive {
            override fun children(parent: String): List<Remote> = drive.children(parent).map {
                when (it.id) {
                    source.id -> it.copy(size = 4, sha256 = "f".repeat(64), md5 = "1".repeat(32))
                    "old" -> it.copy(size = 4, sha256 = "e".repeat(64), md5 = "1".repeat(32))
                    else -> it
                }
            }
        }
        val plan = planClone(fixture, "A", "src", "target")
        assertTrue(plan.lines.single { it.title == source.name }.skipped)
        assertEquals(R.string.clone_different_content, plan.lines.single { it.title == source.name }.label)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun matchingSizeAndChecksumVerifyUnmarkedDestinationContents() {
        val source = drive.get("srcfile")
        drive.add("old", source.name, "target")
        val fixture = object : Drive by drive {
            override fun children(parent: String): List<Remote> = drive.children(parent).map {
                if (it.id == source.id || it.id == "old") it.copy(size = 4, md5 = "1".repeat(32)) else it
            }
        }
        val plan = planClone(fixture, "A", "src", "target")
        assertEquals(R.string.clone_same_content, plan.lines.single { it.title == source.name }.label)
    }

    @Test fun customMatchUnderAnotherNameAnnotatesButKeepsCopyAction() {
        val source = drive.get("srcfile")
        drive.add("old", "Another name", "target")
        val fixture = object : Drive by drive {
            override fun children(parent: String): List<Remote> = drive.children(parent).map {
                if (it.id in setOf(source.id, "old")) it.copy(size = 4) else it
            }
        }
        val rules = DuplicateRules(custom = true, name = false, size = true, checksum = false)
        val plan = planClone(fixture, "A", "src", "target", rules = rules)
        val line = plan.lines.single { it.title == source.name }
        assertEquals("Another name", line.duplicate)
        assertFalse(line.skipped)
        assertEquals(R.string.clone_file, line.label)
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
