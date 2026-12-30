package id.azavern.backupcenter

internal const val MIN_PARALLEL_FILES = 16
internal const val MAX_PARALLEL_RATE = 8
internal val parallelRates = 2..MAX_PARALLEL_RATE

internal fun effectiveRate(files: Int, rate: Int): Int =
    if (files >= MIN_PARALLEL_FILES && rate in parallelRates) rate else 1

internal val Local.multipartEligible get() = !folder && size in 0L until SMALL_UPLOAD_LIMIT

internal fun List<UploadItem>.eligibleCount() =
    asSequence().flatMap { it.walk() }.count { it.local.multipartEligible }

internal fun startIntervalMillis(rate: Int) = (1000L + rate - 1) / rate
