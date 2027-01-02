package id.azavern.backupcenter

enum class RenameMode { ONE, REPLACE, PATTERN }
enum class RenameScope { FILES, FOLDERS, BOTH }
enum class LabelOrder { NUMBER, LETTER, TEXT }
enum class LabelPosition { WHOLE, PREFIX, INFIX, SUFFIX, MATCH }
enum class MatchPosition { ANYWHERE, START, END }
enum class Grouping { TYPE, EXTENSION, ANIME }

data class NamePattern(
    val label: String = "",
    val order: LabelOrder = LabelOrder.NUMBER,
    val start: String = "1",
    val width: String = "3",
    val position: LabelPosition = LabelPosition.WHOLE,
    val offset: String = "1",
    val separator: String = "",
    val matchText: String = "",
    val matchPosition: MatchPosition = MatchPosition.END
) {
    internal fun validate() {
        if (order != LabelOrder.TEXT && ((start.toLongOrNull() ?: 0L) !in 1L..999_999_999L ||
                (width.toIntOrNull() ?: 0) !in 1..9)) throw Problem(R.string.naming_number_error)
        if (position == LabelPosition.INFIX && (offset.toIntOrNull() ?: -1) < 0)
            throw Problem(R.string.naming_position_error)
        if ((order == LabelOrder.TEXT && label.isBlank()) || label.any(Char::isISOControl) ||
            separator.any(Char::isISOControl)) throw Problem(R.string.naming_label_error)
        if (position == LabelPosition.MATCH && (matchText.isEmpty() || matchText.any(Char::isISOControl)))
            throw Problem(R.string.naming_match_error)
    }

    internal fun matches(original: String, folder: Boolean): Boolean {
        if (position != LabelPosition.MATCH) return true
        val stem = if (folder) original else original.take(stemEnd(original))
        return when (matchPosition) {
            MatchPosition.ANYWHERE -> stem.contains(matchText)
            MatchPosition.START -> stem.startsWith(matchText)
            MatchPosition.END -> stem.endsWith(matchText)
        }
    }

    internal fun render(original: String, folder: Boolean, index: Int): String {
        validate()
        if (!matches(original, folder)) return original
        val number = if (order == LabelOrder.TEXT) 0L else start.toLong() + index
        val token = label + when (order) {
            LabelOrder.NUMBER -> number.toString().padStart(width.toInt(), '0')
            LabelOrder.LETTER -> alphabetic(number, width.toInt())
            LabelOrder.TEXT -> ""
        }
        val end = if (folder) original.length else stemEnd(original)
        val stem = original.take(end)
        val renamed = when (position) {
            LabelPosition.WHOLE -> token
            LabelPosition.PREFIX -> token + separator + stem
            LabelPosition.SUFFIX -> stem + separator + token
            LabelPosition.INFIX -> {
                val point = offset.toInt().coerceAtMost(stem.codePointCount(0, stem.length))
                val split = stem.offsetByCodePoints(0, point)
                listOf(stem.take(split), token, stem.drop(split)).filter { it.isNotEmpty() }.joinToString(separator)
            }
            LabelPosition.MATCH -> when (matchPosition) {
                MatchPosition.ANYWHERE -> stem.replace(matchText, token)
                MatchPosition.START -> token + stem.drop(matchText.length)
                MatchPosition.END -> stem.dropLast(matchText.length) + token
            }
        }
        return renamed + original.drop(end)
    }

    internal fun example(original: String, folder: Boolean = false): String? = try {
        render(original, folder, 0)
    } catch (_: Problem) {
        null
    }

    // Bijective base 26, skipping the shorter words. The next value after zzz is aaaa.
    private fun alphabetic(number: Long, width: Int): String {
        var remaining = number
        var shorter = 1L
        repeat(width - 1) {
            shorter *= 26
            remaining += shorter
        }
        return buildString {
            while (remaining > 0L) {
                remaining--
                append('a' + (remaining % 26).toInt())
                remaining /= 26
            }
        }.reversed()
    }
}

internal fun stemEnd(name: String): Int =
    name.lastIndexOf('.').takeIf { it > 0 && it < name.lastIndex } ?: name.length

// Compare runs of digits by length and value, even when the number would overflow a Long.
private val namePart = Regex("[0-9]+|[^0-9]+")
internal fun List<Remote>.inNamingOrder(): List<Remote> {
    val parts = associate { item -> item.id to namePart.findAll(item.name.lowercase()).map { it.value }.toList() }
    return sortedWith { a, b ->
        val left = parts.getValue(a.id)
        val right = parts.getValue(b.id)
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            if (x == y) continue
            if (x[0] in '0'..'9' && y[0] in '0'..'9') {
                val first = x.trimStart('0')
                val second = y.trimStart('0')
                val magnitude = first.length.compareTo(second.length)
                if (magnitude != 0) return@sortedWith magnitude
                if (first != second) return@sortedWith first.compareTo(second)
            } else return@sortedWith x.compareTo(y)
        }
        val lengths = left.size.compareTo(right.size)
        if (lengths != 0) lengths else compareValuesBy(a, b, Remote::name, Remote::id)
    }
}
