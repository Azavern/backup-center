package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeTest {
    private val drive = AnimeDrive()
    private val first = "[NEW] Angel Beats! - Episode 01.mp4"

    private fun preview(score: Double = 90.0, source: String = "src", target: String = "dest") =
        planAnime(drive, "Akun", source, target, score, "Movie", "Anime Movie", "Anime 0-9")

    private fun problem(expected: Int, call: () -> Unit) {
        assertEquals(expected, assertThrows(Problem::class.java) { call() }.messageId)
        assertTrue(drive.moved.isEmpty())
    }

    @Test fun parserOnlyRecognisesEpisodePatternAndRemovesOneFolderSuffix() {
        assertEquals("Angel Beats!", parseSourceFileName(first))
        assertEquals("Judul", parseSourceFileName("Judul - Episode 03.mkv"))
        assertEquals("Judul", parseSourceFileName("Judul - Episode 12 [END].MP4"))
        assertNull(parseSourceFileName("Judul - episode 12.mp4"))
        assertNull(parseSourceFileName("Judul - Episode X.mp4"))
        assertNull(parseSourceFileName("    - Episode 2.mp4"))
        assertEquals("Judul (2009)", cleanFolderName(" Judul (2009) (Batch - 720p) "))
    }

    @Test fun groupUsesFirstAsciiLetterOrDigitAfterExactMovieKeyword() {
        val groups = AnimeGroups("Movie", "Film", "Angka")
        assertEquals("Film H", groups.resolve(".hack"))
        assertEquals("Angka", groups.resolve("!2.5-jigen"))
        assertEquals("Film", groups.resolve("2 Movie!"))
        assertEquals("Film A", groups.resolve("A movie"))
        assertEquals("Film A", groups.resolve("A Movie2"))
        assertNull(groups.resolve("映画!"))
        problem(R.string.anime_plan_keyword) { AnimeGroups("A+","Film", "Angka") }
        problem(R.string.anime_plan_group) { AnimeGroups("Movie"," ", "Angka") }
        problem(R.string.anime_plan_threshold) { preview(Double.NaN) }
    }

    @Test fun filmGroupsTakePriorityAndLegacyFoldersKeepWorking() {
        val form = ToolForm(Tool.ANIME)
        assertEquals("Film Movie", form.group)
        assertEquals("Film 0-9", form.digits)
        drive.add("one", first, "src")
        fun plan() = planAnime(drive, "Akun", "src", "dest", 90.0, form.movie, form.group, form.digits)
        assertEquals("Anime A/Angel Beats! (Batch)", plan().lines.single().note)
        drive.folder("newGroup", "Film A", "dest")
        drive.folder("newTitle", "Angel Beats!", "newGroup")
        assertEquals("Film A/Angel Beats!", plan().lines.single().note)
        assertEquals(1, plan().apply(drive))
        assertEquals(listOf("newTitle"), drive.get("one").parents)
    }

    @Test fun similarityNormalisesLevenshteinDistanceByLongerLength() {
        assertEquals(100.0, similarity("", ""), 0.0)
        assertEquals(100.0, similarity("ABC", "abc"), 0.0)
        assertEquals(0.0, similarity("", "x"), 0.0)
        assertEquals(90.0, similarity("Abcdefghij", "Abcdefghik"), 0.0)
        assertEquals(100.0 * 4 / 7, similarity("kitten", "sitting"), 1e-8)
    }

    @Test fun thresholdIsStrictAndTiesNeverMove() {
        drive.add("episode", "Abcdefghij - Episode 1.mp4", "src")
        drive.folder("other", "Abcdefghik", "group")
        val exact = preview()
        assertFalse(exact.actionable)
        assertEquals(R.string.anime_plan_low, exact.lines.single().label)
        assertTrue(preview(89.99).actionable)
        drive.folder("second", "Abcdefghil", "group")
        val tied = preview(89.99)
        assertEquals(R.string.anime_plan_tie, tied.lines.single().label)
        assertEquals(0, tied.apply(drive))
        assertTrue(drive.moved.isEmpty())
    }

    @Test fun previewDoesNotWriteAndMovePreservesName() {
        drive.add("one", first, "src")
        drive.add("copy", first, "src")
        val plan = preview()
        assertTrue(drive.moved.isEmpty())
        assertEquals("Akun", plan.account)
        assertEquals("Anime A/Angel Beats! (Batch)", plan.lines.first().note)
        assertEquals(R.string.anime_plan_duplicate, plan.lines.last().label)
        assertEquals(1, plan.apply(drive))
        assertEquals(listOf("one"), drive.moved)
        assertEquals(first, drive.get("one").name)
        assertEquals(listOf("title"), drive.get("one").parents)
        assertEquals(R.string.anime_plan_duplicate, preview().lines.single().label)
    }

    @Test fun explainsEachUnrecognisedOrNonFileEntry() {
        drive.folder("nested", "Nested", "src")
        drive.add("shortcut", first, "src", SHORTCUT)
        drive.add("text", "notes.txt", "src")
        drive.add("symbols", "!!! - Episode 1.mp4", "src")
        drive.add("missing", "Other - Episode 2.mp4", "src")
        drive.folder("empty", " aNime B ", "dest")
        drive.add("emptyGroup", "Beta - Episode 1.mkv", "src")
        val plan = preview()
        assertFalse(plan.actionable)
        assertEquals(listOf(R.string.anime_plan_folder, R.string.anime_plan_shortcut,
            R.string.anime_plan_pattern, R.string.anime_plan_initial, R.string.anime_plan_no_group,
            R.string.anime_plan_no_titles), plan.lines.map { it.label })
    }

    @Test fun rejectsAmbiguousNestedAndProtectedPaths() {
        drive.add("one", first, "src")
        drive.folder("duplicate", " anime A ", "dest")
        problem(R.string.drive_ambiguous) { preview() }
        problem(R.string.anime_plan_paths) { preview(target = "src") }
        problem(R.string.anime_plan_paths) { preview(source = "title") }
        drive.folder("n", "Nihilism", "root")
        drive.folder("b", "BACKUP-CENTER", "n")
        drive.folder("d", "dailox", "b")
        problem(R.string.drive_protected) { preview(source = "d") }
        problem(R.string.drive_protected) { preview(target = "d") }
    }

    @Test fun applyRejectsChangedSourceAndNewDestinationConflict() {
        drive.add("one", first, "src")
        val plan = preview()
        drive.add("one", "Angel Beats! - Episode 02.mp4", "src")
        problem(R.string.preview_changed) { plan.apply(drive) }
        drive.add("one", first, "src")
        drive.add("later", first, "title")
        problem(R.string.preview_changed) { plan.apply(drive) }
    }
}

private class AnimeDrive : WritableDrive {
    private val entries = linkedMapOf("root" to Remote("root", "Drive", FOLDER))
    val moved = mutableListOf<String>()

    init {
        folder("src", "Episode", "root")
        folder("dest", "Anime", "root")
        folder("group", "Anime A", "dest")
        folder("title", "Angel Beats! (Batch)", "group")
    }

    fun add(id: String, name: String, parent: String, mime: String = "video/mp4") {
        entries[id] = Remote(id, name, mime, listOf(parent))
    }
    fun folder(id: String, name: String, parent: String) = add(id, name, parent, FOLDER)
    override fun get(id: String) = entries.getValue(id)
    override fun children(parent: String) = entries.values.filter { parent in it.parents }

    override fun move(id: String, from: String, to: String): Remote {
        check(get(id).parents == listOf(from))
        moved.add(id)
        return get(id).copy(parents = listOf(to)).also { entries[id] = it }
    }
    override fun rename(id: String, name: String): Remote = error("Unexpected rename")
    override fun renameAndMove(id: String, from: String, to: String, name: String): Remote =
        move(id, from, to).copy(name = name).also { entries[id] = it }
    override fun copy(id: String, parent: String, name: String): Remote = error("Unexpected copy")
    override fun create(parent: String, name: String): Remote = error("Unexpected creation")
}
