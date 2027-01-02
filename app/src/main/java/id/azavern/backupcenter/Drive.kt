package id.azavern.backupcenter

import org.json.JSONObject
import java.text.Collator
import java.time.Instant
import java.time.format.DateTimeParseException

const val FOLDER = "application/vnd.google-apps.folder"
const val SHORTCUT = "application/vnd.google-apps.shortcut"
internal const val DRIVE_FIELDS = "id,name,mimeType,parents,trashed,size,sha256Checksum,md5Checksum,appProperties"
private const val SHORTCUT_FIELDS = "shortcutDetails(targetId,targetMimeType,targetResourceKey)"
private val RESOURCE_KEY = Regex("[A-Za-z0-9_-]{1,256}")

@ConsistentCopyVisibility
data class ShortcutDetails internal constructor(
    val id: String,
    val mime: String,
    private val resourceKey: String? = null
) {
    internal val link get() = resourceKey?.let { SharedFolderLink(id, it) }
    // The resource key stays inside the live route and out of display text.
    override fun toString() = "ShortcutDetails(id=$id, mime=$mime)"
}

data class Remote(
    val id: String,
    val name: String,
    val mime: String,
    val parents: List<String> = emptyList(),
    val size: Long? = null,
    val sha256: String? = null,
    val md5: String? = null,
    val cloneSource: String? = null,
    val sharedLink: SharedFolderLink? = null,
    val canDownload: Boolean? = null,
    val shortcutDetails: ShortcutDetails? = null,
    val modified: Long? = null
) {
    val folder: Boolean get() = mime == FOLDER
    val shortcut: Boolean get() = mime == SHORTCUT
    val folderShortcut: Boolean get() = shortcut && shortcutDetails?.mime == FOLDER
}

interface Drive {
    val cloneAccess: CloneAccess? get() = null
    fun get(id: String): Remote
    fun children(parent: String): List<Remote>
    fun datedChildren(parent: String): List<Remote> = children(parent)
    fun childNamed(parent: String, name: String): Remote? = children(parent).named(name)
}

class GoogleDrive internal constructor(
    val account: String,
    internal val transport: DriveTransport,
    private val restoring: Boolean = false,
    private val duplicateDates: Boolean = false
) : Drive {
    override val cloneAccess = CloneAccess()
    private val fields get() = buildString {
        append(if (restoring) "$DRIVE_FIELDS,capabilities(canDownload)" else cloneAccess.fields)
        append(",")
        append(SHORTCUT_FIELDS)
        if (duplicateDates) append(",modifiedTime")
    }

    internal fun forRestore() = if (restoring) this else GoogleDrive(account, transport, restoring = true,
        duplicateDates = duplicateDates)

    internal fun withDuplicateDates() = if (duplicateDates) this else
        GoogleDrive(account, transport, restoring = restoring, duplicateDates = true)

    constructor(accounts: Accounts, account: String) : this(
        account, DriveTransport(token = { force -> accounts.access(account, force) }, gate = accounts.gateFor(account))
    )

    override fun get(id: String): Remote {
        val item = transport.json(
            "files/" + checkedDriveId(id),
            mapOf("fields" to fields, "supportsAllDrives" to "true"),
            configure = cloneAccess.header(id)
        ).let(cloneAccess::read)
        if (id == "root") {
            if (!item.folder || item.parents.isNotEmpty()) throw Problem(R.string.drive_bad_path)
        } else if (item.id != id) throw Problem(R.string.drive_bad_response)
        return item
    }

    override fun children(parent: String): List<Remote> {
        val collation = Collator.getInstance()
        return listChildren(parent, null).sortedWith(compareBy<Remote, String>(collation) { it.name }.thenBy { it.id })
    }

    override fun datedChildren(parent: String): List<Remote> = withDuplicateDates().children(parent)

    override fun childNamed(parent: String, name: String) = listChildren(parent, name).named(name)

    private fun listChildren(parent: String, name: String?): List<Remote> {
        val folderId = if (parent == "root") get(parent).id else checkedDriveId(parent)
        val filter = name?.let {
            val escaped = it.replace("\\", "\\\\").replace("'", "\\'")
            " and name = '$escaped'"
        }.orEmpty()
        val query = mutableMapOf(
            "q" to "'$folderId' in parents and trashed = false$filter",
            "fields" to "nextPageToken,incompleteSearch,files($fields)",
            "pageSize" to "1000",
            "spaces" to "drive",
            "supportsAllDrives" to "true",
            "includeItemsFromAllDrives" to "true"
        )
        val tokens = mutableSetOf<String>()
        val seen = mutableSetOf<String>()
        val items = mutableListOf<Remote>()
        do {
            val page = transport.json("files", query, configure = cloneAccess.header(folderId))
            val next = driveData {
                if (page.has("incompleteSearch") && page.get("incompleteSearch") != false) {
                    throw Problem(R.string.drive_incomplete_list)
                }
                val files = page.getJSONArray("files")
                for (i in 0 until files.length()) {
                    val item = cloneAccess.read(files.getJSONObject(i))
                    if (folderId !in item.parents || !seen.add(item.id) || (name != null && item.name != name)) {
                        throw Problem(R.string.drive_incomplete_list)
                    }
                    if (name != null && items.isNotEmpty()) throw Problem(R.string.drive_ambiguous)
                    items.add(item)
                }
                if (page.has("nextPageToken")) page.get("nextPageToken") as String else null
            } ?: break
            if (next.isBlank() || !tokens.add(next)) throw Problem(R.string.drive_incomplete_list)
            query["pageToken"] = next
        } while (true)
        return items
    }
}

fun Drive.branch(id: String): List<Remote> {
    val chain = mutableListOf<Remote>()
    val seen = mutableSetOf<String>()
    var current = get(id)
    while (true) {
        if (!seen.add(current.id) || current.parents.size > 1 || (chain.isNotEmpty() && !current.folder)) {
            throw Problem(R.string.drive_bad_path)
        }
        chain.add(current)
        val parent = current.parents.firstOrNull() ?: return chain
        if (parent in seen) throw Problem(R.string.drive_bad_path)
        current = get(parent)
    }
}

fun protect(branch: List<Remote>) {
    for (i in 0 until (branch.size - 2)) {
        if (branch[i].name == "dailox" &&
            branch[i + 1].name == "BACKUP-CENTER" &&
            branch[i + 2].name == "Nihilism"
        ) throw Problem(R.string.drive_protected)
    }
}

fun List<Remote>.named(name: String): Remote? {
    var result: Remote? = null
    for (item in this) {
        if (item.name != name) continue
        if (result != null) throw Problem(R.string.drive_ambiguous)
        result = item
    }
    return result
}

private val DRIVE_ID = Regex("[A-Za-z0-9_-]+")

internal fun checkedDriveId(value: String): String {
    if (!DRIVE_ID.matches(value)) throw Problem(R.string.drive_bad_response)
    return value
}

internal fun JSONObject.toRemote(): Remote = driveData {
    if (has("trashed") && get("trashed") != false) throw Problem(R.string.drive_trashed)
    val parentIds = if (has("parents")) {
        val values = getJSONArray("parents")
        List(values.length()) { checkedDriveId(values.get(it) as String) }
    } else emptyList()
    val properties = if (has("appProperties")) getJSONObject("appProperties") else null
    val origin = if (properties?.has("cloneSource") == true) {
        checkedDriveId(properties.get("cloneSource") as String)
    } else null
    Remote(
        id = checkedDriveId(get("id") as String),
        name = (get("name") as String).also { require(it.isNotEmpty()) },
        mime = (get("mimeType") as String).also { require(it.isNotBlank()) },
        parents = parentIds,
        size = if (has("size")) get("size").toString().toLong().also { require(it >= 0) } else null,
        sha256 = checksum("sha256Checksum", 64),
        md5 = checksum("md5Checksum", 32),
        cloneSource = origin,
        canDownload = optJSONObject("capabilities")?.opt("canDownload") as? Boolean,
        shortcutDetails = optJSONObject("shortcutDetails")?.let { target ->
            val id = checkedDriveId(target.getString("targetId")).also { require(it != "root") }
            val mime = target.getString("targetMimeType").also { require(it.isNotBlank()) }
            val key = (target.opt("targetResourceKey") as? String)?.takeIf { it.isNotEmpty() }
                ?.also { require(RESOURCE_KEY.matches(it)) }
            ShortcutDetails(id, mime, key)
        },
        modified = (opt("modifiedTime") as? String)?.let { Instant.parse(it).toEpochMilli() }
    )
}

private fun JSONObject.checksum(key: String, length: Int): String? {
    if (!has(key)) return null
    val value = (get(key) as String).lowercase()
    require(value.length == length && value.all { it in '0'..'9' || it in 'a'..'f' })
    return value
}

internal inline fun <T> driveData(block: () -> T): T = try {
    block()
} catch (error: Problem) {
    throw error
} catch (_: org.json.JSONException) {
    throw Problem(R.string.drive_bad_response)
} catch (_: ClassCastException) {
    throw Problem(R.string.drive_bad_response)
} catch (_: IllegalArgumentException) {
    throw Problem(R.string.drive_bad_response)
} catch (_: DateTimeParseException) {
    throw Problem(R.string.drive_bad_response)
} catch (_: ArithmeticException) {
    throw Problem(R.string.drive_bad_response)
}
