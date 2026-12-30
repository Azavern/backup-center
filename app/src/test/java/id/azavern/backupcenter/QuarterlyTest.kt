package id.azavern.backupcenter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import java.util.zip.ZipOutputStream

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

    @Test fun periodsUseLocalCalendarAndIsoWeeksAcrossNewYear() {
        val january = LocalDate.of(2021, 1, 1)
        assertEquals("2021-01-01", ArchivePeriod.DAILY.folder(january))
        assertEquals("2020-W53", ArchivePeriod.WEEKLY.folder(january))
        assertEquals("2021-W01", ArchivePeriod.WEEKLY.folder(january.plusDays(3)))
        assertEquals("2021-01", ArchivePeriod.MONTHLY.folder(january))
        assertEquals("Winter 2021", ArchivePeriod.QUARTERLY.folder(january))
        assertEquals("2021-S1", ArchivePeriod.HALF_YEAR.folder(january.withMonth(6).withDayOfMonth(30)))
        assertEquals("2021-S2", ArchivePeriod.HALF_YEAR.folder(january.withMonth(7)))
        assertEquals(ArchivePeriod.QUARTERLY, BackupForm(Backup.QUARTERLY, FolderSettings()).period)
    }

    @Test fun estimateMatchesStoredArchiveIncludingOlderDatesAndEmptyFolders() {
        val preview = planQuarterly(drive, "Akun", files, album, "target")
        val output = ByteArrayOutputStream()
        assertEquals(0, source.reads)
        storeQuarterly(files, files.scan(album), output, meter)
        assertEquals(data.size.toLong(), preview.size.contents)
        assertEquals(output.size().toLong(), preview.size.zip)
        assertTrue(preview.actionable)
        assertFalse(preview.requiresOverride)
    }

    @Test fun estimateUsesEncodedNamesAndHandlesZip64SizesAndOffsetsWithoutLargeFixtures() {
        val stamp = Instant.parse("2026-06-08T13:02:27Z").toEpochMilli()
        val path = "arsip/猫-📷.txt"
        val estimate = StoredZipEstimate()
        estimate.add(file.copy(modified = stamp, size = 0), path)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(path).apply {
                method = ZipEntry.STORED
                time = stamp
                size = 0L
                compressedSize = 0L
                crc = 0L
            })
            zip.closeEntry()
        }
        assertEquals(output.size().toLong(), estimate.total().zip)
        val wide = StoredZipEstimate()
        val bytes = 0xffff_ffffL
        wide.add(file.copy(size = bytes, modified = stamp), "a")
        // Two one-byte names, two 20-byte ZIP64 size fields and 98 end bytes.
        assertEquals(bytes + 76 + 2 + 40 + 98, wide.total().zip)
        wide.add(file.copy(size = 0, modified = stamp), "b")
        // The second central header carries the 64-bit offset.
        assertEquals(bytes + 76 + 2 + 40 + 98 + 76 + 2 + 12, wide.total().zip)
        problem(R.string.archive_too_large) { wide.add(file.copy(size = Long.MAX_VALUE), "c") }
        problem(R.string.archive_path_too_long) { StoredZipEstimate().add(file, "é".repeat(32_768)) }
    }

    @Test fun zipOverheadCountsTowardLimitsAndOverrideOnlyAppliesToCurrentPreview() {
        source.revision = file.copy(size = 5_000_000_000L)
        fun review() = planQuarterly(drive, "Akun", files, album, "target", ArchivePeriod.WEEKLY)
        val preview = review()
        assertTrue(preview.size.zip > 5_000_000_000L)
        assertTrue(preview.requiresOverride)
        assertFalse(preview.actionable)
        assertTrue(preview.withLargeArchive(true).actionable)
        assertFalse(preview.withLargeArchive(true).withLargeArchive(false).actionable)
        assertFalse(review().actionable)
        source.revision = file.copy(size = 15_000_000_000L)
        val tooLarge = review()
        assertEquals(R.string.archive_too_large, tooLarge.issue)
        assertFalse(tooLarge.withLargeArchive(true).actionable)
        assertEquals(0, source.reads)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun limitsIncludeBothExactBoundariesAndRejectAnExtraByteAfterCreation() {
        val space = ArchiveSpace(20_000_000_000L, null)
        space.check(5_000_000_000L, false)
        problem(R.string.archive_force_required) { space.check(5_000_000_001L, false) }
        space.check(5_000_000_001L, true)
        space.check(15_000_000_000L, true)
        problem(R.string.archive_too_large) { space.check(15_000_000_001L, true) }
    }

    @Test fun neitherLowPhoneSpaceNorLowDriveSpaceCanBeOverridden() {
        val space = ArchiveSpace(10_000, Quota(80_000, 100_000))
        assertEquals(20_000L, space.drive)
        assertNull(space.issue(10_000))
        problem(R.string.archive_device_full) { space.check(10_001L, true) }
        problem(R.string.archive_drive_full) { space.copy(device = 30_000).check(20_001L, true) }
        assertEquals(0L, ArchiveSpace(30_000, Quota(80_000, 75_000)).drive)
        assertNull(ArchiveSpace(30_000, Quota(80_000, null)).drive)
        val plan = planQuarterly(drive, "Akun", files, album, "target", space = space)
        assertFalse(plan.actionable)
        assertFalse(plan.withLargeArchive(true).actionable)
        assertEquals(R.string.archive_device_full, plan.issue)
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
