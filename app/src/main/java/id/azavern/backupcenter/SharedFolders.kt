package id.azavern.backupcenter

import org.json.JSONObject
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

// A sharing key stays in the in-memory selection. Do not stringify it in a Remote or Plan.
class SharedFolderLink internal constructor(internal val id: String, internal val key: String?)

private val component = Regex("[A-Za-z0-9_-]{1,256}")
private val folderPath = Regex("/(?:drive/(?:u/[0-9]+/)?)?folders/([A-Za-z0-9_-]+)/?")

internal fun parseSharedFolder(input: String): SharedFolderLink {
    fun invalid(): Nothing = throw Problem(R.string.clone_link_invalid)
    val raw = input.trim()
    if (raw.length !in 1..4096) invalid()
    if (component.matches(raw) && raw != "root") return SharedFolderLink(raw, null)
    val uri = try {
        URI(raw)
    } catch (_: URISyntaxException) {
        invalid()
    }
    if (!"https".equals(uri.scheme, true) || !"drive.google.com".equals(uri.rawAuthority, true)) invalid()
    val query = uri.rawQuery.orEmpty().split('&')
    fun value(field: String): String? {
        val matches = query.filter { it.substringBefore('=').equals(field, ignoreCase = true) }
        if (matches.size > 1) invalid()
        return matches.singleOrNull()?.substringAfter('=', "")?.also { if (!component.matches(it)) invalid() }
    }
    val queryId = value("id")
    val id = when (val path = uri.rawPath) {
        "/open", "/folderview" -> queryId ?: invalid()
        else -> {
            if (queryId != null) invalid()
            folderPath.matchEntire(path)?.groupValues?.get(1) ?: invalid()
        }
    }
    if (!component.matches(id) || id == "root") invalid()
    return SharedFolderLink(id, value("resourcekey"))
}

/** Scoped to one GoogleDrive operation. Ordinary browsing, uploads and persisted
 * snapshots never include capabilities or resource keys. */
class CloneAccess internal constructor() {
    private data class Rights(val list: Boolean, val add: Boolean, val copy: Boolean)
    private val rights = ConcurrentHashMap<String, Rights>()
    private val keys = ConcurrentHashMap<String, String>()
    private var active = false

    internal val fields get() = if (active)
        "$DRIVE_FIELDS,resourceKey,capabilities(canListChildren,canAddChildren,canCopy)" else DRIVE_FIELDS

    internal fun <T> withLinks(links: List<SharedFolderLink>, operation: () -> T): T {
        check(!active)
        active = true
        return try {
            for (link in links) link.key?.let { keys[link.id] = it }
            operation()
        } finally {
            keys.clear()
            rights.clear()
            active = false
        }
    }

    internal fun read(json: JSONObject): Remote {
        val item = json.toRemote()
        if (active) {
            val caps = json.optJSONObject("capabilities")
            rights[item.id] = Rights(caps?.opt("canListChildren") == true,
                caps?.opt("canAddChildren") == true, caps?.opt("canCopy") == true)
            val key = json.opt("resourceKey") as? String
            if (!key.isNullOrEmpty()) {
                if (!component.matches(key)) throw Problem(R.string.drive_bad_response)
                keys[item.id] = key
            }
        }
        return item
    }

    internal fun requireFolder(id: String, target: Boolean) {
        val access = rights[id]
        if (access == null || !access.list) throw Problem(R.string.clone_list_denied)
        if (target && !access.add) throw Problem(R.string.clone_add_denied)
    }

    internal fun requireCopy(id: String) {
        if (rights[id]?.copy != true) throw Problem(R.string.clone_copy_denied)
    }

    internal fun header(vararg ids: String?): ((HttpsURLConnection) -> Unit)? {
        if (!active || keys.isEmpty()) return null
        val entries = ids.filterNotNull().distinct().mapNotNull { id -> keys[id]?.let { "$id/$it" } }
        if (entries.isEmpty()) return null
        return { connection ->
            if (connection.url.protocol != "https" || connection.url.authority != "www.googleapis.com")
                throw Problem(R.string.drive_bad_path)
            connection.setRequestProperty("X-Goog-Drive-Resource-Keys", entries.joinToString(","))
        }
    }
}

internal fun GoogleDrive.applyCloneKeys(connection: HttpsURLConnection, id: String?, parent: String?) {
    cloneAccess.header(id, parent)?.invoke(connection)
}

internal fun GoogleDrive.resolveSharedFolder(link: String, target: Boolean): Remote {
    val parsed = parseSharedFolder(link)
    return cloneAccess.withLinks(listOf(parsed)) {
        val item = get(parsed.id)
        if (!item.folder) throw Problem(R.string.clone_folders)
        cloneAccess.requireFolder(item.id, target)
        if (parsed.key == null) item else item.copy(sharedLink = parsed)
    }
}
