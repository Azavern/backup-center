package id.azavern.backupcenter

import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject

enum class DuplicateFeature(val label: Int, val recommendation: Int) {
    UPLOAD(R.string.tab_upload, R.string.duplicates_upload),
    RESTORE(R.string.restore_title, R.string.duplicates_restore),
    SYNC(R.string.job_sync, R.string.duplicates_sync),
    CLONE(R.string.tool_clone, R.string.duplicates_clone),
    RENAME(R.string.tool_rename, R.string.duplicates_rename),
    ORGANIZE(R.string.tool_anime, R.string.duplicates_organize)
}

data class DuplicateRules(
    val custom: Boolean = false,
    val name: Boolean = true,
    val size: Boolean = true,
    val date: Boolean = false,
    val checksum: Boolean = true
) {
    val valid get() = !custom || name || size || date || checksum
}

internal class DuplicatePreferences(private val vault: AccountVault) {
    private fun key(account: String) = "duplicates.v1.$account"

    fun get(account: String, feature: DuplicateFeature) = read(account)[feature] ?: DuplicateRules()

    private fun read(account: String): Map<DuplicateFeature, DuplicateRules> = accountAttempt(R.string.duplicates_load_error) {
        val raw = vault.read(key(account)) ?: return emptyMap()
        val root = JSONObject(raw)
        DuplicateFeature.entries.mapNotNull { feature ->
            val row = root.optJSONObject(feature.name) ?: return@mapNotNull null
            val rules = DuplicateRules(row.getBoolean("custom"), row.getBoolean("name"),
                row.getBoolean("size"), row.getBoolean("date"), row.getBoolean("checksum"))
            if (!rules.valid) throw Problem(R.string.duplicates_load_error)
            feature to rules
        }.toMap()
    }

    fun save(account: String, feature: DuplicateFeature, rules: DuplicateRules) {
        if (!rules.valid) throw Problem(R.string.duplicates_pick)
        val json = JSONObject()
        (read(account) + (feature to rules)).forEach { (kind, flags) ->
            json.put(kind.name, JSONObject().put("custom", flags.custom).put("name", flags.name)
                .put("size", flags.size).put("date", flags.date).put("checksum", flags.checksum))
        }
        vault.write(key(account), json.toString())
    }

    fun erase(account: String) = vault.erase(key(account))
}

internal data class DuplicateFile(
    val name: String, val size: Long?, val modified: Long?, val sha256: String? = null, val md5: String? = null
)

internal class DuplicateIndex(
    private val rules: DuplicateRules,
    candidates: List<DuplicateFile>,
    private val zone: ZoneId = ZoneId.systemDefault()
) {
    private data class Key(val name: String?, val size: Long?, val day: Long?, val hash: String?)
    private fun key(file: DuplicateFile, hash: String?): Key? {
        val size = if (rules.size) file.size?.takeIf { it >= 0L } ?: return null else null
        val day = if (rules.date) file.modified?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay()
        } ?: return null else null
        return Key(file.name.takeIf { rules.name }, size, day, hash)
    }

    private fun index(candidates: List<DuplicateFile>, hash: (DuplicateFile) -> String?): Map<Key, List<DuplicateFile>> =
        candidates.mapNotNull { file ->
            val digest = hash(file)
            if (rules.checksum && digest == null) null else key(file, digest)?.let { it to file }
        }.groupBy({ it.first }, { it.second })

    private val strong = if (rules.checksum) index(candidates, DuplicateFile::sha256) else emptyMap()
    private val weakOnly = if (rules.checksum) index(candidates.filter { it.sha256 == null }, DuplicateFile::md5)
        else emptyMap()
    private val weak = index(candidates) { if (rules.checksum) it.md5 else null }
    val empty get() = strong.isEmpty() && weak.isEmpty()

    fun match(source: DuplicateFile): DuplicateFile? {
        if (!rules.custom || !rules.valid) return null
        fun find(index: Map<Key, List<DuplicateFile>>, digest: String?): DuplicateFile? =
            key(source, digest)?.let(index::get)?.firstOrNull { it !== source }
        return if (!rules.checksum) find(weak, null)
        else if (source.sha256 == null) source.md5?.let { find(weak, it) }
        else find(strong, source.sha256) ?: source.md5?.let { find(weakOnly, it) }
    }
}

internal fun Remote.duplicateFile() = DuplicateFile(name, size, modified, sha256, md5)

internal fun Local.duplicateFile(checksum: Boolean, open: (Local) -> InputStream): DuplicateFile {
    val modified = modified.takeIf { it > 0L }
    if (!checksum) return DuplicateFile(name, size, modified)
    val sha = MessageDigest.getInstance("SHA-256")
    val md5 = MessageDigest.getInstance("MD5")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    open(this).use { source ->
        while (true) {
            checkUploadActive()
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0 || count > size - bytes) changed()
            sha.update(buffer, 0, count)
            md5.update(buffer, 0, count)
            bytes += count
        }
    }
    if (bytes != size) changed()
    return DuplicateFile(name, size, modified, sha.digest().toHexString(), md5.digest().toHexString())
}

// Candidates affect the preview only. The approved transfer still checks its destination.
internal fun uploadDuplicates(
    drive: Drive, folder: String, entries: List<UploadItem>, rules: DuplicateRules, open: (Local) -> InputStream
): Map<String, String> {
    if (!rules.custom || entries.isEmpty()) return emptyMap()
    val zone = ZoneId.systemDefault()
    return buildMap {
        fun scan(parent: String, items: List<UploadItem>, prefix: String) {
            checkUploadActive()
            val files = items.filter { !it.local.folder && it.existing == null }
            if (files.isNotEmpty()) {
                val index = DuplicateIndex(rules, drive.duplicateChildren(parent, rules)
                    .filter { !it.folder && !it.shortcut }.map(Remote::duplicateFile), zone)
                if (!index.empty) for (file in files) {
                    val source = file.local.duplicateFile(rules.checksum, open)
                    index.match(source)?.let { put(prefix + file.local.name, it.name) }
                }
            }
            for (item in items) {
                if (item.local.folder && item.existing != null) {
                    scan(item.existing.id, item.nested, prefix + item.local.name + "/")
                }
            }
        }
        scan(folder, entries, "")
    }
}

internal fun Drive.duplicateChildren(parent: String, rules: DuplicateRules): List<Remote> =
    if (rules.custom && rules.date) datedChildren(parent) else children(parent)
