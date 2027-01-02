package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Test

class NamingTest {
    private val drive = ToolDriveFixture()
    private val pattern = NamePattern(label = "anime-")

    @Test fun seriesAndPlacementKeepTheExtensionAndUnicode() {
        assertEquals("anime-001.mp4", pattern.render("file.mp4", false, 0))
        val letters = pattern.copy(order = LabelOrder.LETTER)
        assertEquals(listOf("anime-aaa", "anime-aab", "anime-aaz", "anime-aba", "anime-zzz", "anime-aaaa"),
            listOf(0, 1, 25, 26, 17575, 17576).map { letters.render("v1.0", true, it) })
        val fixed = NamePattern("Uji", LabelOrder.TEXT, separator = "-")
        assertEquals("Uji-asli.txt", fixed.copy(position = LabelPosition.PREFIX).render("asli.txt", false, 0))
        assertEquals("asli-Uji.txt", fixed.copy(position = LabelPosition.SUFFIX).render("asli.txt", false, 0))
        assertEquals("📁-Uji-X", fixed.copy(position = LabelPosition.INFIX).render("📁X", true, 0))
        assertEquals("010", pattern.copy(start = "10", label = "").render(".abc", false, 0))
        assertNull(pattern.copy(width = "0").example("a"))
        assertNull(pattern.copy(position = LabelPosition.INFIX, offset = "-1").example("a"))
    }

    @Test fun childChangesAreAppliedBeforeTheirFolderWithStableSerials() {
        val plan = planRename(drive, "A", "src", null, scope = RenameScope.BOTH, pattern = pattern)
        assertTrue(drive.writes.isEmpty())
        assertEquals(3, plan.apply(drive))
        assertEquals("subfile", drive.writes.first().id)
        assertEquals("anime-003.txt", drive.get("subfile").name)
        assertEquals(listOf("sub"), drive.get("subfile").parents)
        assertEquals("Source", drive.get("src").name)
    }

    @Test fun shallowAndFolderOnlyScopesLeaveFilesUntouched() {
        val plan = planRename(drive, "A", "src", null, recursive = false, scope = RenameScope.FOLDERS, pattern = pattern)
        assertEquals(1, plan.apply(drive))
        assertEquals("anime-001", drive.get("sub").name)
        assertEquals("Prefix Notes.txt", drive.get("subfile").name)
    }

    @Test fun naturalOrderDoesNotPutEpisodeTenBeforeTwo() {
        drive.add("ten", "episode 10.mp4", "sub")
        drive.add("two", "episode 2.mp4", "sub")
        val plan = planRename(drive, "A", "sub", null, pattern = pattern)
        assertEquals(3, plan.apply(drive))
        assertEquals("anime-001.mp4", drive.get("two").name)
        assertEquals("anime-002.mp4", drive.get("ten").name)
    }

    @Test fun matchingSuffixNumbersSameNamedFilesByIdAndSkipsUnrelatedNames() {
        drive.add("z", "Episode-0.mp4", "src")
        drive.add("a", "Episode-0.mp4", "src")
        drive.add("mid", "Episode-0-tambahan.mp4", "src")
        drive.add("link", "Link-0", "src", SHORTCUT)
        drive.add("nested", "Lain-0.jpeg", "sub")
        val replacement = NamePattern(width = "2", position = LabelPosition.MATCH, matchText = "-0")
        val plan = planRename(drive, "A", "src", null, pattern = replacement)

        assertTrue(drive.writes.isEmpty())
        assertEquals(listOf("Episode01.mp4", "Episode02.mp4"),
            plan.lines.filter { it.title == "Episode-0.mp4" }.map { it.note })
        assertEquals(R.string.rename_no_match, plan.lines.single { it.title == "Episode-0-tambahan.mp4" }.label)
        assertEquals(3, plan.apply(drive))
        assertEquals("Episode01.mp4", drive.get("a").name)
        assertEquals("Episode02.mp4", drive.get("z").name)
        assertEquals("Lain03.jpeg", drive.get("nested").name)
        assertEquals("Episode-0-tambahan.mp4", drive.get("mid").name)
        assertEquals("Link-0", drive.get("link").name)
    }

    @Test fun matchesLiteralTextBeforeExtensionAccordingToTheChosenPosition() {
        val replacement = NamePattern(label = "-", width = "2", position = LabelPosition.MATCH, matchText = "[0]")
        assertEquals("a-01.pdf", replacement.render("a[0].pdf", false, 0))
        assertEquals("a.[0]", replacement.render("a.[0]", false, 0))
        assertEquals("a.-01", replacement.render("a.[0]", true, 0))
        assertEquals("-01x[0].pdf",
            replacement.copy(matchPosition = MatchPosition.START).render("[0]x[0].pdf", false, 0))
        assertEquals("-01x-01.pdf",
            replacement.copy(matchPosition = MatchPosition.ANYWHERE).render("[0]x[0].pdf", false, 0))
        assertNull(replacement.copy(matchText = "").example("a"))
    }

    @Test fun generatedMatchNameCannotOverwriteAnExistingSibling() {
        drive.add("match", "Episode-0.mp4", "src")
        drive.add("existing", "Episode01.mp4", "src")
        val replacement = NamePattern(width = "2", position = LabelPosition.MATCH, matchText = "-0")
        val failure = assertThrows(Problem::class.java) {
            planRename(drive, "A", "src", null, pattern = replacement)
        }
        assertEquals(R.string.rename_collision, failure.messageId)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun textOnlyCollisionsRejectAllWrites() {
        drive.add("other", "another.mp4", "src")
        val failure = assertThrows(Problem::class.java) {
            planRename(drive, "A", "src", null, pattern = pattern.copy(order = LabelOrder.TEXT))
        }
        assertEquals(R.string.rename_collision, failure.messageId)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun organizeUsesOriginalTypeAndWritesEachFileOnce() {
        drive.add("picture", "a.jpeg", "src")
        drive.add("link", "link.jpg", "src", SHORTCUT)
        val plan = planOrganize(drive, "a", "src", "target", Grouping.TYPE, pattern)
        assertTrue(drive.writes.isEmpty())
        assertEquals(4, plan.apply(drive))
        for ((id, category) in mapOf("picture" to "Gambar", "srcfile" to "Video")) {
            val result = drive.writes.single { it.id == id }
            assertEquals(category, drive.get(result.parents.single()).name)
            assertTrue(result.name.startsWith("anime-"))
        }
        assertEquals(listOf("sub"), drive.get("subfile").parents)
        assertEquals(listOf("src"), drive.get("link").parents)
    }

    @Test fun organizeByExtensionReusesDestinationAndSkipsDuplicates() {
        drive.add("jpg", "JPG", "target", FOLDER)
        drive.add("before", "a.jpg", "jpg")
        drive.add("picture", "a.jpg", "sub")
        val plan = planOrganize(drive, "a", "sub", "target", Grouping.EXTENSION, null)
        assertEquals(2, plan.apply(drive))
        assertEquals(listOf("sub"), drive.get("picture").parents)
        assertEquals("TXT", drive.get(drive.get("subfile").parents.single()).name)
    }
}
