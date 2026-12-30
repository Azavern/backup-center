package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadSelectionTest {
    private fun file(id: String) = Local(id, "$id.mp4", 20L, 123L, folder = false)
    private fun folder(id: String) = Local(id, id, 0, 123L, folder = true)

    private val docs = object : LocalSource {
        val entries = mutableMapOf<String, Local>()
        val children = mutableMapOf<String, List<Local>>()
        val visited = mutableListOf<String>()
        val opened = mutableListOf<String>()

        override fun pick(uri: String, tree: Boolean) = metadata(uri)
        override fun metadata(uri: String) = entries[uri] ?: throw SecurityException()
        override fun children(folder: Local): List<Local> {
            visited += folder.uri
            return children[folder.uri].orEmpty()
        }
        override fun open(uri: String): java.io.InputStream {
            opened += uri
            return ByteArray(55).inputStream()
        }
    }
    private val files = LocalFiles(docs)

    private fun tree(root: Local, vararg items: Local): UploadSelection {
        docs.entries[root.uri] = root
        docs.children[root.uri] = items.toList()
        return files.select(listOf(root.uri), tree = true)
    }

    private fun UploadSelection.flip(uri: String) = toggle(rows.single { it.item.uri == uri })

    @Test fun eighteenVideosCanBeSplitBetweenDestinationsWithoutRepickingOrReadingDriveForEachToggle() {
        val videos = (1..18).map { file("video-$it") }
        val original = tree(folder("Album"), *videos.toTypedArray())
        val picked = original.flip("video-3").flip("video-17")
        assertEquals(18, original.count)
        assertEquals(16, picked.count)
        assertEquals(listOf("Album"), docs.visited)
        assertTrue(picked.included(picked.rows.first()))
        assertFalse(picked.complete(picked.rows.first()))

        val destination = Remote("dest", "Drive", FOLDER)
        val album = Remote("album", "Album", FOLDER, listOf("dest"))
        val conflict = Remote("existing", "video-3.mp4", "video/mp4", listOf("album"), size = 999)
        val reads = mutableListOf<String>()
        val drive = object : Drive {
            override fun get(id: String) = destination.also { assertEquals(destination.id, id) }
            override fun children(parent: String): List<Remote> {
                reads += parent
                return listOf(album, conflict).filter { parent in it.parents }
            }
        }
        val first = files.scan(picked)
        val plan = planUpload(drive, destination.id, first)
        assertEquals(16, plan.single().nested.size)
        assertEquals(320L, plan.bytes())
        assertEquals(listOf("dest", "album"), reads)
        assertEquals(first, files.scan(picked))
        val others = files.scan(picked.inverted()).single().children
        assertEquals(setOf("video-3", "video-17"), others.map { it.uri }.toSet())
        assertEquals(videos.toSet(), (first.single().children + others).toSet())
        assertTrue(docs.opened.isEmpty())
    }

    @Test fun unknownLengthsAreMeasuredOnlyForChosenDocumentsAtPreview() {
        val include = file("keep").copy(size = -1)
        val omit = file("omit").copy(size = -1)
        val picked = tree(folder("Album"), include, omit).flip(omit.uri)
        assertTrue(docs.opened.isEmpty())
        assertEquals(55L, files.scan(picked).single().children.single().size)
        assertEquals(listOf(include.uri), docs.opened)
    }

    @Test fun selectedEmptyFoldersSurviveButBranchesWithNoSelectedDescendantsDisappear() {
        val root = folder("Album")
        val sub = folder("Sub")
        val child = folder("Day")
        val empty = folder("Empty")
        val clip = file("one")
        docs.children[sub.uri] = listOf(child, empty)
        docs.children[child.uri] = listOf(clip)
        val picked = tree(root, sub)
        assertEquals(2, picked.total)
        docs.visited.clear()
        val filtered = picked.flip(clip.uri)
        assertEquals(root.copy(children = listOf(sub.copy(children = listOf(empty)))), files.scan(filtered).single())
        assertFalse(child.uri in docs.visited)
        assertEquals(2, filtered.flip(sub.uri).count)
        assertEquals(0, picked.flip(sub.uri).count)
        assertEquals(picked.count, picked.all(false).all(true).count)
        assertEquals(clip, files.scan(filtered.inverted()).single().children.single().children.single().children.single())
    }

    @Test fun multipleStandaloneFilesKeepPickerOrderWithoutAnExtraFolder() {
        val a = file("a")
        val b = file("b")
        docs.entries += mapOf("a" to a, "b" to b)
        val picked = files.select(listOf("b", "a"), tree = false)
        assertEquals(listOf(b, a), files.scan(picked))
        docs.entries.remove("a")
        assertEquals(listOf(b), files.scan(picked.flip("a")))
        problem(R.string.storage_denied) { files.scan(picked) }
    }

    @Test fun ambiguousAndEmptySelectionsCannotReachPlanning() {
        docs.entries += mapOf("a" to file("a"), "b" to file("a").copy(uri = "b"))
        problem(R.string.local_ambiguous) { files.select(listOf("a", "a"), tree = false) }
        problem(R.string.local_ambiguous) { files.select(listOf("a", "b"), tree = false) }
        problem(R.string.upload_none) { files.select(emptyList(), tree = false) }
        val none = tree(folder("Album"), file("a")).all(false)
        assertFalse(none.ready)
        problem(R.string.upload_none) { files.scan(none) }
        val empty = folder("Empty")
        assertEquals(listOf(empty), files.scan(tree(empty)))
    }

    @Test fun changedOrNewFilesAreNeverImplicitlyAcceptedAfterChoosing() {
        val root = folder("Album")
        val a = file("a")
        val b = file("b")
        val selection = tree(root, a, b).flip(b.uri)
        assertEquals(listOf(a), files.scan(selection).single().children)
        for (replacement in listOf(listOf(b), listOf(a.copy(modified = 456), b), listOf(a, b, file("new")))) {
            docs.children[root.uri] = replacement
            problem(R.string.upload_selection_changed) { files.scan(selection) }
        }
    }

    private fun problem(id: Int, block: () -> Unit) {
        assertEquals(id, assertThrows(Problem::class.java) { block() }.messageId)
    }
}
