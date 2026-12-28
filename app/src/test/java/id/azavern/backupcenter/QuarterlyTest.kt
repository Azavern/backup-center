package id.azavern.backupcenter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.CancellationException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

class QuarterlyTest {
    private val drive = ToolDriveFixture()
    private val album = Local("album", "Album", 0, 100L, true)
    private val empty = Local("empty", "Kosong", 0, 100L, true)
    private val nested = Local("nested", "Folder", 0, 100L, true)
    private val data = ByteArray(140_003) { it.toByte() }
    private val file = Local("file", "Catatan.txt", data.size.toLong(), 100L, false)
    private val source = object : LocalSource {
        var reads = 0
        var closes = 0
        var second = data
        var members = listOf(nested, empty)
        var revision = file
        override fun pick(uri: String, tree: Boolean) = metadata(uri)
        override fun metadata(uri: String) = when (uri) {
            "album" -> album
            "empty" -> empty
            "nested" -> nested
            "file" -> revision
            else -> error("Unknown document")
        }

        override fun children(folder: Local) = when (folder) {
            album -> members
            nested -> listOf(revision)
            else -> emptyList()
        }

        override fun open(uri: String) = object : ByteArrayInputStream(if (reads++ == 0) data else second) {
            override fun close() {
                closes++
                super.close()
            }
        }
    }
    private val files = LocalFiles(source)
    private val progress = mutableListOf<Long>()
    private val meter = Meter(Reporter { _, _, _, sent, _, _ -> progress.add(sent) }, file.size)

    @Test fun usesSeasonAtLocalStartAndCompletionTimestampInUtc() {
        val seasons = listOf("Winter", "Spring", "Summer", "Fall")
        for (month in 1..12) {
            val date = LocalDate.of(2026, month, 1)
            assertEquals(seasons[(month - 1) / 3] + " 2026", quarterlySeason(date))
            assertEquals(quarterlySeason(date), quarterlySeason(date.withDayOfMonth(date.lengthOfMonth())))
        }
        val finish = Instant.parse("2026-12-31T16:01:02.003456Z")
        assertEquals("Winter 2027", quarterlySeason(finish.atOffset(ZoneOffset.ofHours(8)).toLocalDate()))
        assertEquals("Album-2026-12-31T16-01-02-003Z.zip", quarterlyName(album.name, finish))
        assertEquals("Album-1970-01-01T00-00-00-000Z.zip", quarterlyName(album.name, Instant.EPOCH))
    }

    @Test fun previewListsSourceWithoutBuildingZipOrWritingDrive() {
        val plan = planQuarterly(drive, "Akun", files, album, "target")
        assertEquals("Akun", plan.account)
        assertEquals("quarterly", plan.kind)
        assertEquals(R.string.create_folder, plan.lines.first().label)
        assertEquals(listOf("Album/", "Album/Folder/", "Album/Folder/Catatan.txt", "Album/Kosong/"),
            plan.lines.drop(1).dropLast(1).map { it.title })
        assertTrue(plan.lines.last().title.endsWith(".zip"))
        assertEquals(0, source.reads)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun storeWritesRootAndEmptyFoldersWithOriginalBytesAndCrc() {
        val output = ByteArrayOutputStream()
        storeQuarterly(files, files.scan(album), output, meter)
        val members = mutableListOf<String>()
        ZipInputStream(output.toByteArray().inputStream()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                members.add(entry.name)
                val bytes = if (entry.isDirectory) byteArrayOf() else data
                assertEquals(ZipEntry.STORED, entry.method)
                assertEquals(bytes.size.toLong(), entry.size)
                assertEquals(entry.size, entry.compressedSize)
                assertEquals(CRC32().apply { update(bytes) }.value, entry.crc)
                assertArrayEquals(bytes, input.readBytes())
                input.closeEntry()
            }
        }
        assertEquals(listOf("Album/", "Album/Folder/", "Album/Folder/Catatan.txt", "Album/Kosong/"), members)
        assertEquals(2, source.closes)
        assertEquals(file.size, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test fun verifiesSeasonNameTypeUniquenessAndLocationBeforeMutation() {
        val season = "Summer 2026"
        val missing = archiveDestination(drive, "target", season)
        drive.add("season", season, "target", FOLDER)
        problem(R.string.preview_changed) { missing.verify(drive) }
        val existing = archiveDestination(drive, "target", season)
        assertEquals("season", existing.existing?.id)
        drive.add("season", season, "target")
        problem(R.string.quarterly_collision) { existing.verify(drive) }
        drive.add("second", season, "target", FOLDER)
        problem(R.string.drive_ambiguous) { archiveDestination(drive, "target", season) }
        problem(R.string.drive_protected) { archiveDestination(drive, "daily", season) }
        problem(R.string.local_target_error) { archiveDestination(drive, "srcfile", season) }
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun protectsMembersFromUnsafeNamesAndStaleMetadata() {
        val before = files.scan(album)
        source.revision = file.copy(modified = file.modified + 1)
        problem(R.string.local_changed) { storeQuarterly(files, before, ByteArrayOutputStream(), meter) }
        source.members = listOf(file.copy(name = "../outside"))
        problem(R.string.local_name_error) { planQuarterly(drive, "Akun", files, album, "target") }
        problem(R.string.local_type_error) { planQuarterly(drive, "Akun", files, file, "target") }
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun rejectsContentChangeBetweenChecksumAndStoreWithoutMetadataChanges() {
        source.second = data.copyOf().apply { this[0] = 42 }
        assertThrows(ZipException::class.java) {
            storeQuarterly(files, files.scan(album), ByteArrayOutputStream(), meter)
        }
        assertEquals(source.reads, source.closes)
    }

    @Test fun cancellationDuringFirstPassClosesSource() {
        val cancel = Meter(Reporter { _, sent, _, _, _, _ -> if (sent > 0) throw CancellationException() }, file.size)
        assertThrows(CancellationException::class.java) {
            storeQuarterly(files, files.scan(album), ByteArrayOutputStream(), cancel)
        }
        assertEquals(1, source.reads)
        assertEquals(1, source.closes)
    }

    private fun problem(resource: Int, block: () -> Unit) {
        assertEquals(resource, assertThrows(Problem::class.java) { block() }.messageId)
    }
}
