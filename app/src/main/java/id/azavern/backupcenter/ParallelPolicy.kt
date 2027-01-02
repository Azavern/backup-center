package id.azavern.backupcenter

internal const val MIN_PARALLEL_FILES = 16
internal const val MAX_PARALLEL_RATE = 16
internal const val DEFAULT_PARALLEL_WORKERS = 8
internal const val LEGACY_MULTIPART_MAX = 999_999L
internal val parallelRates = 2..MAX_PARALLEL_RATE

internal fun effectiveRate(files: Int, rate: Int): Int =
    if (files >= MIN_PARALLEL_FILES && rate in parallelRates) rate else 1

internal val Local.multipartEligible get() = !folder && size in 0L..SMALL_UPLOAD_LIMIT

internal fun List<UploadItem>.eligibleCount(limit: Long = SMALL_UPLOAD_LIMIT) =
    asSequence().flatMap { it.walk() }.count { it.local.multipartEligible && it.local.size <= limit }
