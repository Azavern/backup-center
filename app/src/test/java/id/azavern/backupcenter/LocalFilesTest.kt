package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class LocalFilesTest {
    private val album = Local("a", "Album", 0, 800L, true)
    private val folder = Local("b", "Folder", 0, 700L, true)
    private val file = Local("c", "Video", -1, 600L, false)
    private val source = object : LocalSource {
        val metadata = mutableMapOf("a" to album, "b" to folder, "c" to file)
        val tree = mutableMapOf("a" to listOf(folder), "b" to listOf(file))
        val visited = mutableListOf<String>()
        var streamClosed = false
        var revoked = false
        var damaged = false

        override fun pick(uri: String, tree: Boolean) = metadata(uri)

        override fun metadata(uri: String): Local {
            if (revoked) throw SecurityException()
            return metadata.getValue(uri)
        }

        override fun children(folder: Local): List<Local> {
            visited.add(folder.uri)
            return tree[folder.uri].orEmpty()
        }

        override fun open(uri: String): InputStream = object : ByteArrayInputStream(ByteArray(32_777)) {
            override fun read(buffer: ByteArray, offset: Int, size: Int): Int {
                if (damaged) throw IOException()
                return super.read(buffer, offset, size)
            }

            override fun close() {
                streamClosed = true
                super.close()
            }
        }
    }
    private val files = LocalFiles(source)

    @Test fun pickingTreeReadsNoDescendantsAndShallowScanOnlyOpensRoot() {
        val choice = files.pick("a", tree = true)
        assertTrue(source.visited.isEmpty())
        val shallow = files.scan(choice, deep = false)
        assertEquals(listOf(folder), shallow.children)
        assertEquals(listOf("a"), source.visited)
        val deep = files.scan(choice)
        assertEquals(listOf("a", "a", "b"), source.visited)
        assertEquals(32_777L, deep.children.single().children.single().size)
        assertTrue(source.streamClosed)
    }

    @Test fun fileSizeIsResolvedEvenWithoutMetadataAndStreamClosedOnError() {
        val standalone = files.pick("c", tree = false)
        assertEquals(32_777L, standalone.size)
        assertTrue(source.streamClosed)
        source.streamClosed = false
        source.damaged = true
        problem(R.string.local_read_error) { files.scan(standalone) }
        assertTrue(source.streamClosed)
    }

    @Test fun verifiesSizeTypeTimeAndAccessBeforeUpload() {
        val input = files.pick("c", tree = false)
        files.verify(input)
        source.metadata["c"] = input.copy(size = input.size + 1)
        problem(R.string.local_changed) { files.verify(input) }
        source.metadata["c"] = input.copy(modified = input.modified + 1)
        problem(R.string.local_changed) { files.verify(input) }
        source.metadata["c"] = input.copy(folder = true)
        problem(R.string.local_changed) { files.verify(input) }
        source.revoked = true
        problem(R.string.storage_denied) { files.verify(input) }
    }

    @Test fun duplicateAndCircularDocumentsDoNotLoop() {
        source.tree["b"] = listOf(album)
        problem(R.string.local_ambiguous) { files.scan(album) }
        source.tree["a"] = listOf(folder, folder.copy(uri = "another"))
        problem(R.string.local_ambiguous) { files.scan(album, deep = false) }
    }

    private fun problem(id: Int, operation: () -> Unit) {
        assertEquals(id, assertThrows(Problem::class.java) { operation() }.messageId)
    }
}
