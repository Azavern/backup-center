package id.azavern.backupcenter

import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val seasons = listOf("Winter", "Spring", "Summer", "Fall")
private val completionDate = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH-mm-ss-SSS'Z'", Locale.ROOT)
    .withZone(ZoneOffset.UTC)

internal fun quarterlySeason(date: LocalDate) = seasons[(date.monthValue - 1) / 3] + " " + date.year

internal fun quarterlyName(folder: String, finished: Instant) = "$folder-${completionDate.format(finished)}.zip"

internal fun planQuarterly(
    drive: Drive, account: String, files: LocalFiles, root: Local, target: String,
    period: ArchivePeriod = ArchivePeriod.QUARTERLY, space: ArchiveSpace = ArchiveSpace(Long.MAX_VALUE, null)
): ArchivePlan {
    if (!root.folder) throw Problem(R.string.local_type_error)
    val destination = archiveDestination(drive, target, period.folder(LocalDate.now()))
    val tree = files.scan(root)
    val estimate = StoredZipEstimate()
    val lines = buildList {
        add(PreviewLine(destination.season,
            if (destination.existing == null) R.string.create_folder else R.string.reuse_folder))
        for ((item, path) in tree.members()) {
            estimate.add(item, path)
            add(if (item.folder) PreviewLine(path, R.string.quarterly_pack_root)
                else PreviewLine(path, R.string.quarterly_pack_file, archiveSizeLabel(item.size)))
        }
        add(PreviewLine("${tree.name}-YYYY-MM-DDTHH-mm-ss-SSSZ.zip", R.string.quarterly_send,
            archiveSizeLabel(estimate.total().zip)))
    }
    return ArchivePlan(account, tree, destination, period, space, estimate.total(), lines)
}

internal data class ArchiveDestination(val branch: List<Remote>, val season: String, val existing: Remote?) {
    val parent get() = branch.first()

    fun verify(drive: Drive) {
        if (archiveDestination(drive, parent.id, season) != this) changed()
    }
}

internal fun archiveDestination(drive: Drive, target: String, season: String): ArchiveDestination {
    val branch = drive.branch(target)
    val parent = branch.first()
    if (!parent.folder) throw Problem(R.string.local_target_error)
    protect(branch)
    val existing = drive.children(parent.id).named(season)
    if (existing != null) {
        if (!existing.folder) throw Problem(R.string.quarterly_collision)
        if (existing.parents != listOf(parent.id)) throw Problem(R.string.drive_bad_path)
    }
    return ArchiveDestination(branch, season, existing)
}

private data class Member(val item: Local, val path: String)

private fun Local.members() = sequence {
    val queue = ArrayDeque<Member>()
    queue.add(Member(this@members, name + "/"))
    while (queue.isNotEmpty()) {
        val next = queue.removeLast()
        requireLocalName(next.item.name)
        yield(next)
        for (child in next.item.children.sortedByDescending { it.name }) {
            queue.add(Member(child, next.path + child.name + if (child.folder) "/" else ""))
        }
    }
}

internal class ArchivePlan(
    override val account: String,
    private val tree: Local,
    private val destination: ArchiveDestination,
    private val period: ArchivePeriod,
    val space: ArchiveSpace,
    val size: ArchiveSize,
    override val lines: List<PreviewLine>,
    val allowLarge: Boolean = false
) : TransferPlan {
    override val kind = "quarterly"
    override val title = "${destination.parent.name}/${destination.season}"
    val issue = space.issue(size.zip)
    val requiresOverride = issue == null && size.zip > REGULAR_ARCHIVE_BYTES
    override val actionable get() = issue == null && (!requiresOverride || allowLarge)

    fun withLargeArchive(allow: Boolean) = ArchivePlan(account, tree, destination, period, space, size,
        lines, requiresOverride && allow)

    override fun execute(engine: Operations, reporter: Reporter) {
        space.check(size.zip, allowLarge)
        val drive = engine.drive(account)
        val meter = Meter(reporter, size.contents)
        meter.online(engine) { destination.verify(drive) }
        if (period.folder(LocalDate.now()) != destination.season || engine.files.scan(tree) != tree) changed()
        space.copy(device = engine.archiveSpace()).check(size.zip, allowLarge)
        val archive = try {
            engine.tempArchive()
        } catch (_: IOException) {
            throw Problem(R.string.quarterly_zip_error)
        }
        try {
            storeQuarterly(engine.files, tree, archive.outputStream().buffered(), meter)
            val finished = Instant.now()
            val name = quarterlyName(tree.name, finished)
            val length = archive.length()
            // The ZIP encoder can vary between Android versions. Enforce both limits again
            // against the finished archive before any Drive mutation.
            space.check(length, allowLarge)
            if (engine.files.scan(tree) != tree) changed()
            val upload = Meter(reporter, length)
            upload.begin(name, length)
            upload.online(engine) {
                ArchiveSpace(space.device, engine.accounts.quota(account)).check(length, allowLarge)
                destination.verify(drive)
            }
            val folder = destination.existing ?: drive.createFolder(destination.parent.id, destination.season)
            val file = Local(name, name, length, finished.toEpochMilli(), false)
            engine.send(drive, file, folder.id, name, upload, expected = UploadItem(file, null)) { archive.inputStream() }
        } catch (_: IOException) {
            throw Problem(R.string.quarterly_zip_error)
        } finally {
            Files.deleteIfExists(archive.toPath())
        }
    }
}

internal fun storeQuarterly(files: LocalFiles, tree: Local, output: OutputStream, meter: Meter) {
    ZipOutputStream(output).use { zip ->
        if (!tree.folder) throw Problem(R.string.local_type_error)
        val buffer = ByteArray(64 * 1024)
        for ((item, path) in tree.members()) {
            meter.begin(item.name, item.size)
            files.verify(item)
            val entry = ZipEntry(path)
            entry.method = ZipEntry.STORED
            entry.time = item.modified
            entry.size = item.size
            entry.compressedSize = item.size
            val crc = CRC32()
            if (!item.folder) {
                // STORED requires the checksum in the entry header, before the first byte of data.
                readMember(files, item, buffer) { count, bytes ->
                    crc.update(buffer, 0, count)
                    meter.tick(bytes / 2)
                }
                files.verify(item)
            }
            entry.crc = crc.value
            zip.putNextEntry(entry)
            if (!item.folder) {
                readMember(files, item, buffer) { count, bytes ->
                    zip.write(buffer, 0, count)
                    meter.tick(item.size / 2 + (bytes + 1) / 2)
                }
                files.verify(item)
            }
            zip.closeEntry()
            meter.complete += item.size
        }
    }
}

private inline fun readMember(files: LocalFiles, item: Local, buffer: ByteArray, consume: (Int, Long) -> Unit) {
    files.open(item).use { input ->
        var bytes = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0 || count > item.size - bytes) throw Problem(R.string.local_changed)
            bytes += count
            consume(count, bytes)
        }
        if (bytes != item.size) throw Problem(R.string.local_changed)
    }
}
