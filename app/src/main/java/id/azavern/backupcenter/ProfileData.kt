package id.azavern.backupcenter

import org.json.JSONObject

data class Profile(
    val name: String,
    val email: String,
    val expiresAt: Long,
    val google: Boolean = false,
    val defaultName: String = name,
    val defaultPhoto: String? = null,
    val displayName: String = defaultName,
    val photo: String? = defaultPhoto,
    val refreshAtElapsed: Long? = null
)

data class ProfileChanges(val displayName: String, val photo: String?)

internal const val MAX_DISPLAY_NAME = 80

// Anchor only to the HTTPS origin's Date header and a clock that counts deep sleep.
// The encrypted timestamp survives process death. A new process must obtain a fresh anchor.
internal class ProfileClock(private val elapsed: () -> Long) {
    @Volatile private var origin: Anchor? = null
    private data class Anchor(val server: Long, val elapsed: Long)

    fun observe(server: Long) {
        if (server > 0) origin = Anchor(server, elapsed())
    }

    fun now(): Long? = origin?.let { it.server + (elapsed() - it.elapsed) }

    fun deadline(updated: Long): Long? =
        if (updated == 0L) 0L else origin?.let { it.elapsed + (updated - it.server) + DAY_MS }

    fun check(updated: Long) {
        val deadline = deadline(updated) ?: throw Problem(R.string.profile_time_error)
        if (elapsed() < deadline) throw Problem(R.string.profile_wait)
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

internal fun JSONObject.toProfile(name: String, clock: ProfileClock?): Profile {
    val google = optBoolean("google", false)
    val defaults = optJSONObject("defaults")
    val display = defaults?.opt("name") as? String ?: name
    val photo = defaults?.opt("photo") as? String
    return Profile(
        name, getString("email"), if (google) 0L else getLong("expiry_date"), google,
        display, photo, opt("display") as? String ?: display, opt("photo") as? String ?: photo,
        if (google) clock?.deadline(optLong("profileUpdated")) else null
    )
}

internal fun JSONObject.applyChanges(name: String, changes: ProfileChanges) {
    val current = toProfile(name, null)
    val label = changes.displayName.trim()
    if (!label.validProfileLabel()) throw Problem(R.string.profile_bad_name)
    put("display", label.takeUnless { it == current.defaultName })
    put("photo", changes.photo?.takeUnless { it == current.defaultPhoto })
}

internal fun String.validProfileLabel() = isNotBlank() && length <= MAX_DISPLAY_NAME &&
    none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
