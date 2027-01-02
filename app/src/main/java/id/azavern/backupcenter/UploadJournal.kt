package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID

data class PendingUpload(
    val id: String,
    val targetName: String,
    val completed: Int,
    val total: Int,
    val started: Long,
    val parallel: Boolean = true,
    val rate: Int = if (parallel) MAX_PARALLEL_RATE else 1,
    val multipartMax: Long = SMALL_UPLOAD_LIMIT
)

// A snapshot is immutable. An acknowledgement only rewrites its small progress page.
private const val SNAPSHOT_PAGE = 256
private const val PROGRESS_PAGE = 64
private fun pages(count: Int, size: Int) = 0..((count - 1) / size)
private fun indexKey(account: String) = "journal.v1.$account"
private fun jobKey(account: String, id: String) = "${indexKey(account)}.$id"

private inline fun <T> journalData(action: () -> T) = accountAttempt(R.string.journal_error, action)

internal class UploadJournal(private val vault: AccountVault) {
    private val handles = mutableMapOf<String, WeakReference<UploadRecord>>()

    @Synchronized
    fun list(account: String): List<PendingUpload> = journalData {
        val index = load(account)
        index.keys().asSequence().map { id ->
            val row = index.getJSONObject(id)
            val total = row.getInt("total")
            val key = jobKey(account, id)
            val done = handles[key]?.get()?.completedCount() ?: pages(total, PROGRESS_PAGE).sumOf {
                readProgress(vault, key, it).values.count { state -> state.remote != null }
            }
            PendingUpload(id, row.getString("name"), done, total, row.getLong("started"),
                row.getBoolean("parallel"), row.optInt("rate", if (row.getBoolean("parallel")) DEFAULT_PARALLEL_WORKERS else 1),
                row.optLong("multipartMax", LEGACY_MULTIPART_MAX))
        }.sortedByDescending(PendingUpload::started).toList()
    }

    @Synchronized
    fun open(account: String, target: Remote, roots: List<Local>, parallel: Boolean = true,
             rate: Int = if (parallel) MAX_PARALLEL_RATE else 1): UploadRecord = journalData {
        val items = UploadSelection.from(roots).rows.map { it.item }
        val digest = MessageDigest.getInstance("SHA-256")
        val snapshot = items.chunked(SNAPSHOT_PAGE) { group ->
            val rows = JSONArray()
            for (item in group) {
                rows.put(JSONArray().put(item.uri).put(item.name).put(item.size).put(item.modified)
                    .put(item.folder).put(item.children.size))
            }
            rows.toString().also { digest.update(it.toByteArray()) }
        }
        val fingerprint = digest.digest().toHexString()
        val index = load(account)
        val match = index.keys().asSequence().firstOrNull {
            val row = index.getJSONObject(it)
            row.getString("target") == target.id && row.getString("fingerprint") == fingerprint
        }
        val id = match ?: UUID.randomUUID().toString()
        val key = jobKey(account, id)
        if (match == null) {
            // Publish only after the last snapshot page is durable. The index also
            // tells a new process which unfinished writes it may safely reclaim.
            val row = JSONObject().put("target", target.id).put("name", target.name)
                .put("fingerprint", fingerprint).put("total", items.size).put("parallel", parallel).put("rate", rate)
                .put("multipartMax", SMALL_UPLOAD_LIMIT).put("started", System.currentTimeMillis()).put("pending", true)
            index.put(id, row)
            save(account, index)
            snapshot.forEachIndexed { number, content -> vault.write("$key.source.$number", content) }
            row.remove("pending")
            save(account, index)
        }
        val row = index.getJSONObject(id)
        handles[key]?.get() ?: UploadRecord(
            id, row.getString("name"), row.getBoolean("parallel"), vault, key, items,
            row.optLong("multipartMax", LEGACY_MULTIPART_MAX)
        ).also { handles[key] = WeakReference(it) }
    }

    @Synchronized
    fun recover(account: String, id: String): Pair<String, List<Local>> = journalData {
        val row = load(account).getJSONObject(id)
        val key = jobKey(account, id)
        val total = row.getInt("total")
        val roots = ArrayDeque<Local>()
        // Preorder and child counts preserve empty folders, selection and order
        // without introducing a JSON or call-stack depth limit per folder.
        for (page in pages(total, SNAPSHOT_PAGE).reversed()) {
            val rows = JSONArray(requireNotNull(vault.read("$key.source.$page")))
            require(rows.length() == minOf(SNAPSHOT_PAGE, total - page * SNAPSHOT_PAGE))
            for (i in rows.length() - 1 downTo 0) {
                val item = rows.getJSONArray(i)
                val children = List(item.getInt(5)) { roots.removeFirst() }
                roots.addFirst(Local(item.getString(0), item.getString(1), item.getLong(2),
                    item.getLong(3), item.getBoolean(4), children))
            }
        }
        row.getString("target") to roots.toList()
    }

    @Synchronized
    fun discard(account: String, id: String) = journalData {
        val index = load(account)
        if (index.has(id)) {
            index.getJSONObject(id).put("pending", true)
            save(account, index)
            clean(account, index)
        }
    }

    @Synchronized
    fun eraseAccount(account: String) = journalData {
        val index = load(account)
        index.keys().forEach { index.getJSONObject(it).put("pending", true) }
        save(account, index)
        clean(account, index)
    }

    private fun load(account: String): JSONObject {
        val index = vault.read(indexKey(account))?.let { JSONObject(it) } ?: JSONObject()
        clean(account, index)
        return index
    }

    // Deletion is replayable if the OS kills the process partway through it.
    private fun clean(account: String, index: JSONObject) {
        val pending = index.keys().asSequence().filter { index.getJSONObject(it).optBoolean("pending") }.toList()
        if (pending.isEmpty()) return
        for (id in pending) {
            val key = jobKey(account, id)
            handles.remove(key)?.get()?.close()
            val total = index.getJSONObject(id).getInt("total")
            vault.erase("$key.sessions")
            for (page in pages(total, SNAPSHOT_PAGE)) vault.erase("$key.source.$page")
            for (page in pages(total, PROGRESS_PAGE)) vault.erase("$key.progress.$page")
            index.remove(id)
        }
        save(account, index)
    }

    private fun save(account: String, index: JSONObject) {
        if (index.length() == 0) vault.erase(indexKey(account)) else vault.write(indexKey(account), index.toString())
    }
}

private data class ItemState(val reserved: String? = null, val remote: Remote? = null)

private fun readProgress(vault: AccountVault, key: String, page: Int): Map<Int, ItemState> {
    val rows = vault.read("$key.progress.$page")?.let { JSONArray(it) } ?: return emptyMap()
    return buildMap {
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val remote = row.optJSONObject("remote")?.let { data ->
                val parents = data.getJSONArray("parents")
                Remote(data.getString("id"), data.getString("name"), data.getString("mime"),
                    List(parents.length()) { parents.getString(it) }, (data.opt("size") as? Number)?.toLong(),
                    data.opt("sha256") as? String, data.opt("md5") as? String, data.opt("clone") as? String)
            }
            put(row.getInt("position"), ItemState(row.opt("reserved") as? String, remote))
        }
    }
}

internal class UploadRecord(
    val id: String,
    val targetName: String,
    val parallel: Boolean,
    private val vault: AccountVault,
    private val key: String,
    private val items: List<Local>,
    val multipartMax: Long = SMALL_UPLOAD_LIMIT
) {
    internal val sessionKey get() = "$key.sessions"
    private val positions = items.indices.associateBy { items[it].uri }
    private val loaded = mutableMapOf<Int, Map<Int, ItemState>>()
    // The reverse index spans every 100-file reservation and survives recovery via the journal.
    private val owners = mutableMapOf<String, Int>()
    private var indexed = false
    private var closed = false

    private fun indexOwners() {
        if (indexed) return
        for (number in pages(items.size, PROGRESS_PAGE)) {
            for ((pos, state) in page(number)) {
                val id = state.reserved ?: state.remote?.id ?: continue
                if (state.remote != null && state.remote.id != id || owners.getOrPut(id) { pos } != pos) changed()
            }
        }
        indexed = true
    }

    @Synchronized
    internal fun close() {
        closed = true
        loaded.clear()
        owners.clear()
    }

    @Synchronized
    internal fun completedCount() = pages(items.size, PROGRESS_PAGE).sumOf {
        page(it).values.count { row -> row.remote != null }
    }

    @Synchronized
    fun reserved(uri: String): String? = journalData { state(position(uri))?.reserved }

    @Synchronized
    fun completed(uri: String): Remote? = journalData { state(position(uri))?.remote }

    @Synchronized
    fun reserve(ids: Map<String, String>) = journalData {
        indexOwners()
        if (ids.values.toSet().size != ids.size) changed()
        val changes = mutableMapOf<Int, ItemState>()
        for ((uri, reserved) in ids) {
            val pos = position(uri)
            val previous = state(pos)
            checkedDriveId(reserved)
            if (owners[reserved]?.let { it != pos } == true) changed()
            if (previous == null) changes[pos] = ItemState(reserved)
            else if (previous.reserved != reserved) changed()
        }
        changes.entries.groupBy { it.key / PROGRESS_PAGE }.forEach { (number, entries) ->
            save(number, page(number) + entries.associate { it.toPair() })
        }
    }

    @Synchronized
    fun mark(uri: String, remote: Remote) = journalData {
        val pos = position(uri)
        val local = items[pos]
        indexOwners()
        if (owners[remote.id]?.let { it != pos } == true) changed()
        val previous = state(pos) ?: ItemState()
        if (previous.remote != null && previous.remote != remote) changed()
        if (local.name != remote.name || local.folder != remote.folder ||
            previous.reserved != null && previous.reserved != remote.id) changed()
        if (previous.remote != remote) {
            val number = pos / PROGRESS_PAGE
            save(number, page(number) + (pos to previous.copy(remote = remote)))
        }
    }

    private fun position(uri: String) = positions[uri] ?: changed()

    private fun state(pos: Int) = page(pos / PROGRESS_PAGE)[pos]

    private fun page(number: Int): Map<Int, ItemState> {
        check(!closed)
        return loaded.getOrPut(number) { readProgress(vault, key, number) }
    }

    private fun save(number: Int, changes: Map<Int, ItemState>) {
        val rows = JSONArray()
        for ((pos, item) in changes) {
            val row = JSONObject().put("position", pos).put("reserved", item.reserved)
            item.remote?.let { remote ->
                row.put("remote", JSONObject().put("id", remote.id).put("name", remote.name)
                    .put("mime", remote.mime).put("parents", JSONArray(remote.parents))
                    .put("size", remote.size).put("sha256", remote.sha256)
                    .put("md5", remote.md5).put("clone", remote.cloneSource))
            }
            rows.put(row)
        }
        vault.write("$key.progress.$number", rows.toString())
        loaded[number] = changes
        for ((pos, item) in changes) (item.reserved ?: item.remote?.id)?.let { owners[it] = pos }
    }
}
