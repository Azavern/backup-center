package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

class Resumable internal constructor(
    val accounts: Accounts,
    val vault: AccountVault,
    private val connect: (URL) -> HttpsURLConnection,
    private val pause: (Long) -> Unit
) {
    constructor(accounts: Accounts, vault: AccountVault) :
        this(accounts, vault, { it.openConnection() as HttpsURLConnection }, Thread::sleep)

    fun upload(
        drive: GoogleDrive,
        local: Local,
        parent: String,
        name: String,
        open: () -> InputStream,
        checkpoint: (wait: Boolean) -> Boolean,
        progress: (Long) -> Unit,
        expected: UploadItem? = null,
        sessionKey: String? = null
    ): Remote = synchronized(locks.computeIfAbsent(drive.account) { Any() }) {
        checkpoint(true)
        progress(0L)
        if (local.folder || local.size < 0) throw Problem(R.string.resumable_local)
        if (name.isBlank() || name == "." || name == ".." || name.any { it == '/' || it.isISOControl() }) {
            throw Problem(R.string.resumable_name)
        }
        val hashes = sourceHashes(open, local.size, checkpoint)
        checkpoint(true)
        val path = drive.branch(parent)
        protect(path)
        val folder = path.first()
        if (!folder.folder) throw Problem(R.string.drive_bad_path)
        val destination = folder.id
        val legacy = "uploads.v1." + drive.account
        val store = sessionKey ?: legacy
        val entry = destination + ":" + name
        val sessions = driveData { vault.read(store)?.let { JSONObject(it) } ?: JSONObject() }
        // Adopt a matching session left by an older version before creating a new ID.
        if (store != legacy && !sessions.has(entry)) {
            val old = driveData { vault.read(legacy)?.let { JSONObject(it) } }
            val prior = old?.optJSONObject(entry)
            if (old != null && prior != null && prior.optString("sha256") == hashes.sha256 &&
                prior.optLong("size", -1L) == local.size) {
                sessions.put(entry, prior)
                vault.write(store, sessions.toString())
                old.remove(entry)
                if (old.length() == 0) vault.erase(legacy) else vault.write(legacy, old.toString())
            }
        }
        // Use the exact-name query for preview validation, not a full sibling listing per file.
        val existing = drive.match(destination, name)
        if (expected != null && existing != expected.existing) {
            // The final response of our own transfer may have been lost before a retry.
            val reserved = sessions.optJSONObject(entry)?.optString("id")
            if (expected.existing != null || existing == null || existing.id != reserved) changed()
        }
        val id = if (existing != null) {
            existing.id
        } else {
            val saved = driveData {
                if (sessions.has(entry)) sessions.getJSONObject(entry) else null
            }
            val record = saved ?: JSONObject()
                .put("id", drive.generateFileId())
                .put("size", local.size)
                .put("sha256", hashes.sha256)
            if (saved == null) {
                sessions.put(entry, record)
                vault.write(store, sessions.toString())
            }
            if (record.optLong("size", -1L) != local.size || record.optString("sha256") != hashes.sha256) {
                throw Problem(R.string.resumable_session_conflict)
            }
            val pending = checkedDriveId(record.optString("id"))
            val previous = try {
                drive.get(pending)
            } catch (failure: DriveFailure) {
                if (failure.status != 404) throw failure
                null
            }
            if (previous == null) {
                val metadata = JSONObject()
                    .put("id", pending)
                    .put("name", name)
                    .put("parents", JSONArray().put(destination))
                    .put("mimeType", "application/octet-stream")
                val session = ResumableSession(
                    gate = accounts.gateFor(drive.account),
                    token = { force -> accounts.access(drive.account, force) },
                    connect = connect, pause = pause, checkpoint = { wait ->
                        val resumed = checkpoint(wait)
                        if (wait && resumed) {
                            // Never append bytes from a replacement file to the stored prefix.
                            if (sourceHashes(open, local.size, checkpoint) != hashes) {
                                throw Problem(R.string.local_changed)
                            }
                            val current = drive.branch(parent)
                            protect(current)
                            if (current != path) changed()
                            val collision = drive.match(destination, name)
                            if (collision != null && collision.id != pending) changed()
                        }
                        resumed
                    }
                )
                try {
                    session.transfer(
                        metadata, local.size, open, record.opt("uri") as? String, progress
                    ) { uri ->
                        record.put("uri", uri)
                        vault.write(store, sessions.toString())
                    }
                } catch (failure: DriveFailure) {
                    // A lost final response can result in a conflict for the reserved ID.
                    if (failure.status != 409) throw failure
                }
            }
            pending
        }

        checkpoint(true)
        val remote = drive.get(id)
        if (remote.id != id || remote.name != name || remote.parents != listOf(destination)
            || remote.folder || remote.shortcut
        ) throw Problem(R.string.resumable_unverified)
        val identical = if (remote.sha256 != null) remote.sha256 == hashes.sha256 else remote.md5 == hashes.md5
        if (remote.size != local.size || !identical) throw Problem(R.string.resumable_conflict)
        if (existing == null && drive.match(destination, name)?.id != id) {
            throw Problem(R.string.resumable_unverified)
        }
        if (sessions.remove(entry) != null) {
            if (sessions.length() == 0) vault.erase(store) else vault.write(store, sessions.toString())
        }
        progress(local.size)
        remote
    }

    private fun GoogleDrive.generateFileId(): String {
        val result = transport.json(
            "files/generateIds", mapOf("count" to "1", "space" to "drive", "type" to "files")
        )
        return driveData { checkedDriveId(result.getJSONArray("ids").get(0) as String) }
    }

    private companion object {
        val locks = ConcurrentHashMap<String, Any>()
    }
}

internal fun GoogleDrive.match(parent: String, name: String): Remote? {
    val escaped = name.replace("\\", "\\\\").replace("'", "\\'")
    val params = mutableMapOf(
        "q" to "trashed = false and '$parent' in parents and name = '$escaped'",
        "fields" to "nextPageToken,incompleteSearch,files($DRIVE_FIELDS)",
        "pageSize" to "100", "spaces" to "drive", "supportsAllDrives" to "true",
        "includeItemsFromAllDrives" to "true"
    )
    val tokens = mutableSetOf<String>()
    var found: Remote? = null
    while (true) {
        val page = transport.json("files", params)
        val next = driveData {
            if (page.has("incompleteSearch") && page.get("incompleteSearch") != false) {
                throw Problem(R.string.drive_incomplete_list)
            }
            val files = page.getJSONArray("files")
            for (index in 0 until files.length()) {
                val item = files.getJSONObject(index).toRemote()
                if (item.name != name || parent !in item.parents) throw Problem(R.string.drive_incomplete_list)
                if (found != null) throw Problem(R.string.drive_ambiguous)
                found = item
            }
            if (page.has("nextPageToken")) page.get("nextPageToken") as String else null
        } ?: return found
        if (next.isBlank() || !tokens.add(next)) throw Problem(R.string.drive_incomplete_list)
        params["pageToken"] = next
    }
}

internal fun checkUploadActive() {
    if (Thread.currentThread().isInterrupted) throw CancellationException()
}

private data class SourceHashes(val sha256: String, val md5: String)

private fun sourceHashes(open: () -> InputStream, expected: Long, checkpoint: (Boolean) -> Boolean): SourceHashes {
    val sha = MessageDigest.getInstance("SHA-256")
    val md5 = MessageDigest.getInstance("MD5")
    var size = 0L
    try {
        open().use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkpoint(true)
                val count = source.read(buffer)
                if (count < 0) break
                if (count == 0 || count > expected - size) throw Problem(R.string.resumable_local)
                sha.update(buffer, 0, count)
                md5.update(buffer, 0, count)
                size += count
            }
        }
    } catch (_: IOException) {
        checkUploadActive()
        throw Problem(R.string.resumable_local)
    }
    if (size != expected) throw Problem(R.string.resumable_local)
    return SourceHashes(sha.digest().toHexString(), md5.digest().toHexString())
}
