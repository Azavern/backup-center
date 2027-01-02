package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CancellationException

class RestoreStorageTest {
    private val folder = Local("target", "A", 0, 0, true)
    private val contents = "bukti".toByteArray()
    private val photos = mutableListOf<Local>()
    private val events = mutableListOf<String>()
    private val stagedNames = mutableListOf<String>()
    private var available: Long? = contents.size.toLong()
    private var writable = true
    private var cleanupFailure = false
    private var publishedName: String? = null

    private val storage = AndroidRestoreStorage(object : RestoreDocuments {
        override fun select(uri: String, expected: Local?): Local {
            folder.requireTarget(expected)
            events += "grant"
            return folder
        }
        override fun writable(folder: Local, root: Boolean) {
            if (!writable) throw SecurityException()
        }

        override fun children(parent: Local) = photos.toList()
        override fun open(file: Local): InputStream = error("No existing file should be opened")
        override fun freeBytes(root: Local) = available

        override fun mkdir(parent: Local, name: String) =
            Local("new", name, 0, 0, true).also(photos::add)

        override fun stage(parent: Local, name: String): RestoreStage {
            stagedNames += name
            events += "create"
            return object : RestoreStage {
                private val bytes = object : ByteArrayOutputStream() {
                    override fun close() {
                        events += "finish"
                        super.close()
                    }
                }

                override fun output(): OutputStream = bytes

                override fun input(amount: Long): InputStream {
                    if (bytes.size().toLong() != amount) changed()
                    return object : ByteArrayInputStream(bytes.toByteArray()) {
                        override fun close() {
                            events += "verified"
                            super.close()
                        }
                    }
                }

                override fun publish(name: String): Local {
                    events += "publish"
                    return Local("new", publishedName ?: name, bytes.size().toLong(), 0, false).also(photos::add)
                }

                override fun discard() {
                    events += "discard"
                    if (cleanupFailure) throw IOException()
                }
            }
        }
    })

    private fun save(
        name: String = "Café.jpg",
        amount: Long = contents.size.toLong(),
        produce: (OutputStream) -> Unit = { it.write(contents) },
        verify: (InputStream) -> Boolean = { it.readBytes().contentEquals(contents) }
    ) = storage.write(folder, name, "image/jpeg", amount, produce, verify)

    private fun fails(message: Int, block: () -> Unit) {
        assertEquals(message, assertThrows(Problem::class.java) { block() }.messageId)
    }

    @Test fun namesAreSafeSingleComponentsAndUseFatAndUtf8Limits() {
        val rejected = listOf("", ".", "..", "a/b", "a\\b", "c:", "\u0000", "a\u007F", "\uD800",
            "a.", "a ", "a:b", "a*?", "a|", "<a>", "a\"b", "📁\u202Egpj.apk", "\u2069", "😃".repeat(64))
        for (name in rejected) {
            assertFalse(name, canRestoreName(name))
            fails(R.string.restore_storage_name) { save(name) }
        }
        assertTrue(canRestoreName("😃".repeat(63) + "123"))
        assertTrue(canRestoreName(".cadangan"))
        assertTrue(events.isEmpty())
    }

    @Test fun documentIdsStayInsideTheChosenFolder() {
        val root = "primary:DCIM/Album"
        checkRestoreId(root, root)
        checkRestoreId(root, "$root/satu/dua.jpg")
        checkRestoreId("0123-4567:Tes", "0123-4567:Tes/Anak")
        for (other in listOf("primary:DCIM", "primary:DCIM/album", "primary:DCIM/Album2",
            "$root/../x", "$root//item", "$root/./item", "$root/.", "$root/abc\\def", "other:DCIM/Album")
        ) fails(R.string.restore_storage_local) { checkRestoreId(root, other) }
        for (invalid in listOf("primary:", ":aaa", "primary:..", "../:aaa", "primary:/A", "a:b:c")) {
            fails(R.string.restore_storage_local) { checkRestoreId(invalid, invalid) }
        }
    }

    @Test fun verifiedAndClosedBeforePublicationEvenForEmptyFiles() {
        available = null
        val first = save()
        assertEquals("Café.jpg", first.name)
        assertEquals(listOf("create", "finish", "verified", "publish"), events)
        assertEquals(0L, save("empty", 0, {}, { it.read() == -1 }).size)
        assertEquals(2, stagedNames.toSet().size)
        assertTrue(stagedNames.none { it in photos.map(Local::name) })
    }

    @Test fun lowSpaceTypeConflictsAndAliasesPreventCreation() {
        available = 4
        fails(R.string.restore_storage_full) { save() }
        val existing = storage.mkdir(folder, "CaFe\u0301.JPG")
        fails(R.string.preview_changed) { save() }
        fails(R.string.preview_changed) { storage.mkdir(folder, "Café.jpg") }
        assertEquals(listOf(existing), photos)
        assertTrue(events.isEmpty())
    }

    @Test fun noPublicationIfDestinationAppearsWhileDownloading() {
        val other = Local("foreign", "CAFÉ.jpg", 100, 200, false)
        fails(R.string.preview_changed) {
            save(produce = { it.write(contents); photos += other })
        }
        assertEquals(listOf(other), photos)
        assertEquals(listOf("create", "finish", "verified", "discard"), events)
    }

    @Test fun rejectedContentIsNeverPublished() {
        fails(R.string.restore_storage_checksum) { save(verify = { false }) }
        fails(R.string.preview_changed) { save(produce = { it.write(1) }) }
        fails(R.string.restore_storage_failed) { save(produce = { throw IOException() }) }
        assertEquals(3, events.count { it == "discard" })
        assertEquals(3, events.count { it == "finish" })
        assertTrue(photos.isEmpty())
    }

    @Test fun interruptionAndServiceLimitSurviveCleanupFailure() {
        cleanupFailure = true
        val limit = DriveFailure(429)
        assertSame(limit, assertThrows(DriveFailure::class.java) { save(produce = { throw limit }) })
        fails(R.string.drive_network_error) { save(produce = { throw Problem(R.string.drive_network_error) }) }
        assertThrows(CancellationException::class.java) { save(verify = { throw CancellationException() }) }
        assertEquals(3, events.count { it == "discard" })
        assertTrue(photos.isEmpty())
    }

    @Test fun permissionLossRequiresReselectionAndNeverPublishes() {
        val picked = storage.pick("tree")
        fails(R.string.storage_denied) { save(verify = { writable = false; true }) }
        fails(R.string.storage_denied) { storage.check(picked) }
        fails(R.string.storage_denied) { storage.mkdir(picked, "Foto") }
        assertEquals("discard", events.last())
        assertTrue(photos.isEmpty())
    }

    @Test fun wrongPairedFolderIsRejectedBeforePersistingAccess() {
        fails(R.string.restore_wrong_pair) { storage.pick("tree", folder.copy(uri = "wrong")) }
        fails(R.string.restore_wrong_pair) { storage.pick("tree", folder.copy(name = "B")) }
        fails(R.string.restore_wrong_pair) { storage.pick("tree", folder.copy(folder = false)) }
        assertTrue(events.isEmpty())
        assertEquals(folder, storage.pick("tree", folder.copy(modified = 18L)))
        assertEquals(listOf("grant"), events)
    }

    @Test fun providerRenamingTheOutputCannotMasqueradeAsSuccess() {
        publishedName = "Café (1).jpg"
        fails(R.string.preview_changed) { save() }
        assertEquals("publish", events.last())
    }
}
