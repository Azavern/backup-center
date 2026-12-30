package id.azavern.backupcenter

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.Locale

enum class ArchivePeriod(val label: Int) {
    DAILY(R.string.archive_daily),
    WEEKLY(R.string.archive_weekly),
    MONTHLY(R.string.archive_monthly),
    QUARTERLY(R.string.archive_quarterly),
    HALF_YEAR(R.string.archive_half_year);

    fun folder(date: LocalDate): String = when (this) {
        DAILY -> date.toString()
        WEEKLY -> {
            val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString().padStart(2, '0')
            "${date.get(IsoFields.WEEK_BASED_YEAR)}-W$week"
        }
        MONTHLY -> YearMonth.from(date).toString()
        QUARTERLY -> quarterlySeason(date)
        HALF_YEAR -> "${date.year}-S${if (date.monthValue <= 6) 1 else 2}"
    }
}

internal const val REGULAR_ARCHIVE_BYTES = 5_000_000_000L
internal const val MAX_ARCHIVE_BYTES = 15_000_000_000L

internal data class ArchiveSize(val contents: Long, val zip: Long)

internal data class ArchiveSpace(val device: Long, val drive: Long?) {
    constructor(device: Long, quota: Quota) : this(device, quota.limit?.let { (it - quota.used).coerceAtLeast(0L) })

    fun issue(bytes: Long): Int? = when {
        bytes > MAX_ARCHIVE_BYTES -> R.string.archive_too_large
        device < bytes -> R.string.archive_device_full
        drive != null && drive < bytes -> R.string.archive_drive_full
        else -> null
    }

    fun check(bytes: Long, allowLarge: Boolean) {
        issue(bytes)?.let { throw Problem(it) }
        if (bytes > REGULAR_ARCHIVE_BYTES && !allowLarge) throw Problem(R.string.archive_force_required)
    }
}

// The archive limits use decimal GB. Use the same unit convention in the preview.
private val archiveUnits = listOf("B", "kB", "MB", "GB", "TB", "PB", "EB")
private val archiveFormatter = ThreadLocal.withInitial {
    NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply { maximumFractionDigits = 3 }
}

internal fun archiveSizeLabel(bytes: Long): String {
    var unit = 0
    var amount = bytes.toDouble()
    while (amount >= 1000 && unit < archiveUnits.lastIndex) {
        amount /= 1000
        unit++
    }
    return checkNotNull(archiveFormatter.get()).format(amount) + " " + archiveUnits[unit]
}

// STORED entries need no data descriptor. A local header and a central header each
// carry the UTF-8 path and (for out-of-range dates) an extended timestamp.
internal class StoredZipEstimate {
    private val zone = ZoneId.systemDefault()
    private var entries = 0
    private var contents = 0L
    private var localHeaders = 0L
    private var directory = 0L

    fun add(item: Local, path: String) {
        val length = if (item.folder) 0L else item.size
        if (length < 0) throw Problem(R.string.local_read_error)
        val offset = plus(contents, localHeaders)
        val year = Instant.ofEpochMilli(item.modified).atZone(zone).year
        val timestamp = when {
            year < 1980 -> 9
            year > 2099 -> 36
            else -> 0
        }
        val wideSize = length >= ZIP64_SENTINEL
        val wideOffset = offset >= ZIP64_SENTINEL
        val localExtra = if (wideSize) 20 else 0
        val directoryExtra = (if (wideSize || wideOffset) 4 else 0) +
            (if (wideSize) 16 else 0) + (if (wideOffset) 8 else 0)
        val pathBytes = path.toByteArray(Charsets.UTF_8).size
        if (pathBytes > 65_535 - 46 - timestamp - directoryExtra) throw Problem(R.string.archive_path_too_long)
        entries++
        contents = plus(contents, length)
        localHeaders = plus(localHeaders, 30L + pathBytes + timestamp + localExtra)
        directory = plus(directory, 46L + pathBytes + timestamp + directoryExtra)
    }

    fun total(): ArchiveSize {
        val offset = plus(contents, localHeaders)
        val zip64 = offset >= ZIP64_SENTINEL || directory >= ZIP64_SENTINEL || entries >= 65_535
        // End record (22) plus the ZIP64 end record (56) and its locator (20).
        return ArchiveSize(contents, plus(plus(offset, directory), if (zip64) 98L else 22L))
    }

    private fun plus(left: Long, right: Long): Long {
        if (Long.MAX_VALUE - left < right) throw Problem(R.string.archive_too_large)
        return left + right
    }

    private companion object {
        const val ZIP64_SENTINEL = 0xffff_ffffL
    }
}
