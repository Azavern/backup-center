package id.azavern.backupcenter

private val episodeName = Regex(
    """(?:\[NEW]\s*)?(.+?) - Episode\s+[0-9]+(?:\s*\[END])?\.[A-Za-z0-9]+"""
)
private val folderSuffix = Regex("""\s*\([^)]*\)\s*$""")

internal fun parseSourceFileName(fileName: String): String? =
    episodeName.matchEntire(fileName)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

internal fun cleanFolderName(folderName: String): String = folderName.replace(folderSuffix, "").trim()

internal const val DEFAULT_MOVIE_GROUP = "Film Movie"
internal const val DEFAULT_DIGIT_GROUP = "Film 0-9"

internal data class AnimeGroups(val movieKeyword: String, val movieGroup: String, val digitGroup: String) {
    init {
        if (!movieKeyword.matches(Regex("[A-Za-z0-9]+"))) throw Problem(R.string.anime_plan_keyword)
        if (listOf(movieGroup, digitGroup).any { it.isBlank() || it.any(Char::isISOControl) }) {
            throw Problem(R.string.anime_plan_group)
        }
    }

    // JavaScript word boundaries here use ASCII letters, digits and the underscore.
    private val movie = Regex("(^|[^A-Za-z0-9_])$movieKeyword([^A-Za-z0-9_]|$)")

    // Older collections may still use the original group names. Never alias a custom group.
    fun resolve(title: String, legacy: Boolean = false): String? {
        if (movie.containsMatchIn(title)) {
            return if (legacy && movieGroup == DEFAULT_MOVIE_GROUP) "Anime Movie" else movieGroup
        }
        val first = title.firstOrNull { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } ?: return null
        if (first in '0'..'9') {
            return if (legacy && digitGroup == DEFAULT_DIGIT_GROUP) "Anime 0-9" else digitGroup
        }
        return (if (legacy) "Anime " else "Film ") + first.uppercaseChar()
    }
}

internal fun similarity(first: String, second: String): Double {
    val a = first.lowercase()
    val b = second.lowercase()
    if (a == b) return 100.0
    val row = IntArray(a.length + 1) { it }
    for (i in b.indices) {
        var diagonal = row[0]
        row[0] = i + 1
        for (j in a.indices) {
            val previous = row[j + 1]
            val replacement = if (a[j] == b[i]) diagonal else diagonal + 1
            row[j + 1] = minOf(previous + 1, row[j] + 1, replacement)
            diagonal = previous
        }
    }
    return (1.0 - row.last().toDouble() / maxOf(a.length, b.length)) * 100
}
