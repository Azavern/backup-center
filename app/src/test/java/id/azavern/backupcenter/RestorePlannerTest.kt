package id.azavern.backupcenter

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlannerTest {
    private val target = Local("phone", "HP", 0, 0, true)
    private val source = Remote("source", "Cadangan", FOLDER, listOf("root"))
    private val image = Remote("image", "Foto.png", "image/png", listOf("source"), 3,
        digest("SHA-256", "abc"), digest("MD5", "abc"), canDownload = true)
    private val album = source.copy(id = "album", name = "Album", parents = listOf("source"))
    private val contents = mutableMapOf<String, List<Remote>>()
    private val queried = mutableListOf<String>()
    private val disk = mutableMapOf<String, List<Local>>()
    private val data = mutableMapOf<String, String>()
    private val opened = mutableListOf<String>()
    private var free: Long? = null
    private val drive = object : Drive {
        override fun get(id: String): Remote = error("Metadata already supplied")
        override fun children(parent: String): List<Remote> {
            queried += parent
            return contents[parent].orEmpty()
        }
    }
    private val storage = object : RestoreStorage {
        override fun pick(treeUri: String): Local = error("Already picked")
        override fun check(root: Local) = assertEquals(target, root)
        override fun children(parent: Local) = disk[parent.uri].orEmpty()
        override fun open(file: Local): InputStream {
            opened += file.uri
            return data.getValue(file.uri).byteInputStream()
        }
        override fun mkdir(parent: Local, name: String): Local = error("Preview may not write")
        override fun write(parent: Local, name: String, mime: String, amount: Long,
                           produce: (OutputStream) -> Unit, verify: (InputStream) -> Boolean): Local =
            error("Preview may not write")
        override fun freeBytes(root: Local) = free
    }

    private fun digest(algorithm: String, text: String) =
        MessageDigest.getInstance(algorithm).digest(text.toByteArray()).toHexString()

    private fun plan(vararg sources: Remote, merge: Boolean = false) =
        planRestore(drive, storage, sources.toList(), target, merge)

    private fun reject(message: Int, block: () -> Unit) =
        assertEquals(message, assertThrows(Problem::class.java) { block() }.messageId)

    @Test fun manualKeepsRootAndEmptyFoldersInParentFirstOrder() {
        contents["source"] = listOf(album, image)
        val steps = plan(source)
        assertEquals(listOf("Cadangan", "Cadangan/Album", "Cadangan/Foto.png"),
            steps.map { it.path.joinToString("/") })
        assertEquals(listOf(RestoreAction.CREATE, RestoreAction.CREATE, RestoreAction.DOWNLOAD),
            steps.map { it.action })
        assertEquals(listOf("source", "album"), queried)
        assertEquals(RestoreAction.DOWNLOAD, plan(image).single().action)
        assertTrue(plan(album, merge = true).isEmpty())
    }

    @Test fun mergeReusesOnlyExactFoldersAndVerifiesLocalDataOnRetry() {
        val folder = Local("albums", "Album", 0, 0, true)
        val local = Local("saved", "Foto.png", 3, 0, false)
        disk[target.uri] = listOf(folder)
        disk[folder.uri] = listOf(local)
        contents["source"] = listOf(album)
        contents["album"] = listOf(image.copy(parents = listOf("album")),
            image.copy(id = "new", name = "Baru.png", parents = listOf("album")))
        data[local.uri] = "abc"
        val steps = plan(source, merge = true)
        assertEquals(listOf(RestoreAction.REUSE, RestoreAction.IDENTICAL, RestoreAction.DOWNLOAD),
            steps.map { it.action })
        assertEquals(folder, steps.first().existing)
        assertEquals(listOf("Album", "Baru.png"), steps.last().path)
        data[local.uri] = "xyz"
        val conflict = plan(source, merge = true)[1]
        assertEquals(RestoreAction.CONFLICT, conflict.action)
        assertEquals(R.string.restore_plan_different, conflict.label)
    }

    @Test fun zipIsOneDownloadAndNotAnExtraction() {
        val step = plan(image.copy(name = "Arsip.ZIP", mime = "application/octet-stream")).single()
        assertEquals(RestoreAction.DOWNLOAD, step.action)
        assertEquals(R.string.restore_plan_zip, step.label)
        assertTrue(queried.isEmpty())
    }

    @Test fun customMatchingReadsOnlyComparableSiblingsAndLeavesActionsUnchanged() {
        val compatible = Local("copy", "Lama.png", 3, 0, false)
        val larger = Local("larger", "Video.mp4", 45, 0, false)
        disk[target.uri] = listOf(larger, compatible)
        data[compatible.uri] = "abc"
        val rules = DuplicateRules(custom = true, name = false, size = true, date = false, checksum = true)
        val custom = planRestore(drive, storage, listOf(image), target, false, rules).single()
        assertEquals("Lama.png", custom.duplicate)
        assertEquals(listOf("copy"), opened)
        assertEquals(plan(image).single(), custom.copy(duplicate = null))
        disk[target.uri] = listOf(larger, compatible.copy(name = image.name))
        data[compatible.uri] = "xyz"
        val conflict = planRestore(drive, storage, listOf(image), target, false, rules.copy(checksum = false)).single()
        assertEquals(RestoreAction.CONFLICT, conflict.action)
        assertEquals(null, conflict.duplicate)
    }

    @Test fun skipUnsupportedEntriesWithoutReadingBytesOrFollowingShortcuts() {
        val skip = listOf(image.copy(mime = SHORTCUT), image.copy(mime = "application/vnd.google-apps.document"),
            image.copy(canDownload = false), image.copy(canDownload = null), image.copy(size = null),
            image.copy(sha256 = null, md5 = null))
        contents["source"] = skip.mapIndexed { i, item -> item.copy(id = "s$i", name = "a$i") }
        val steps = plan(source, merge = true)
        assertEquals(skip.size, steps.size)
        assertTrue(steps.all { it.action == RestoreAction.UNSUPPORTED })
        assertEquals(R.string.restore_plan_unverified, steps.last().label)
        assertEquals(listOf("source"), queried)
        assertTrue(opened.isEmpty())
    }

    @Test fun blockUnsafeDriveComponentsAndNeverDescendThroughThem() {
        for (name in listOf(".", "..", "../nama", "C:\\a", "a/b", "b\\c", "\u0000", "a:", "a.", "x".repeat(256))) {
            val step = plan(source.copy(name = name)).single()
            assertEquals(name, RestoreAction.UNSUPPORTED, step.action)
            assertEquals(R.string.restore_plan_name, step.label)
        }
        assertTrue(queried.isEmpty())
    }

    @Test fun caseAndUnicodeAliasesConflictOnBothSidesWithoutArbitraryWinner() {
        val duplicates = plan(image, image.copy(id = "other", name = "foto.PNG"),
            album.copy(name = "É"), source.copy(name = "e\u0301"))
        assertTrue(duplicates.all { it.action == RestoreAction.CONFLICT })
        val local = Local("one", "foto.png", 3, 0, false)
        disk[target.uri] = listOf(local)
        assertEquals(RestoreAction.CONFLICT, plan(image).single().action)
        disk[target.uri] = listOf(local, local.copy(uri = "two", name = image.name))
        assertEquals(RestoreAction.CONFLICT, plan(image).single().action)
        disk[target.uri] = listOf(local.copy(name = source.name))
        assertEquals(RestoreAction.CONFLICT, plan(source).single().action)
        assertTrue(queried.isEmpty())
        assertTrue(opened.isEmpty())
    }

    @Test fun badBranchesAndOverlappingSelectionsAreRejected() {
        reject(R.string.restore_plan_selection) { plan() }
        reject(R.string.restore_plan_selection) { plan(image, merge = true) }
        reject(R.string.restore_plan_selection) { plan(source, album, merge = true) }
        reject(R.string.drive_bad_path) { plan(source.copy(id = "root")) }
        reject(R.string.drive_bad_path) { plan(source.copy(parents = emptyList())) }
        contents["source"] = listOf(image.copy(parents = listOf("other")))
        reject(R.string.drive_bad_path) { plan(source) }
        contents["source"] = listOf(album)
        reject(R.string.restore_plan_overlap) { plan(source, album) }
        contents["album"] = listOf(source.copy(parents = listOf("album")))
        reject(R.string.restore_plan_overlap) { plan(source, merge = true) }
        disk[target.uri] = listOf(target.copy(name = album.name))
        reject(R.string.local_ambiguous) { plan(album) }
    }

    @Test fun compareOnlyNewBytesToCapacityAndRejectOverflow() {
        free = 2
        reject(R.string.restore_plan_space) { plan(image) }
        free = 3
        assertEquals(RestoreAction.DOWNLOAD, plan(image).single().action)
        free = null
        reject(R.string.restore_plan_space) { plan(image, image.copy(id = "huge", name = "Huge", size = Long.MAX_VALUE)) }
        disk[target.uri] = listOf(Local("same", image.name, 3, 0, false))
        data["same"] = "abc"
        free = 0
        assertEquals(RestoreAction.IDENTICAL, plan(image).single().action)
    }

    @Test fun digestChecksLengthAndPrefersSha256WithoutWeakFallback() {
        assertTrue(image.restoredContentMatches("abc".byteInputStream()))
        assertTrue(image.copy(sha256 = null).restoredContentMatches("abc".byteInputStream()))
        assertFalse(image.copy(sha256 = digest("SHA-256", "xyz")).restoredContentMatches("abc".byteInputStream()))
        assertFalse(image.copy(sha256 = null, md5 = null).restoredContentMatches("abc".byteInputStream()))
        assertFalse(image.copy(size = 2).restoredContentMatches("abc".byteInputStream()))
        assertFalse(image.copy(size = 4).restoredContentMatches("abc".byteInputStream()))
        assertTrue(image.copy(size = 0, sha256 = digest("SHA-256", "")).restoredContentMatches("".byteInputStream()))
        assertThrows(CancellationException::class.java) {
            image.restoredContentMatches("abc".byteInputStream()) { throw CancellationException() }
        }
    }
}
