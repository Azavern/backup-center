package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject

data class Mapping(val key: String, val scope: String, val local: Local, val target: Remote)
data class FolderSettings(val entries: List<Mapping> = emptyList(), val quarterly: Remote? = null)
enum class Edit { SET, MOVE, REMOVE, QUARTERLY }

data class ConfigPlan(
    override val account: String,
    override val title: String,
    override val lines: List<PreviewLine>,
    val previous: FolderSettings,
    val next: FolderSettings,
    val edit: Edit,
    val mapping: Mapping?
) : Plan

class Mappings(private val vault: AccountVault) {
    private fun key(account: String) = "settings.v1.$account"

    fun read(account: String): FolderSettings {
        val saved = vault.read(key(account)) ?: return FolderSettings()
        return accountAttempt(R.string.config_invalid) {
            val root = JSONObject(saved)
            require(root.getInt("version") == 1)
            val array = root.getJSONArray("entries")
            val entries = List(array.length()) { i ->
                val row = array.getJSONObject(i)
                Mapping(row.getString("key"), row.getString("scope"),
                    Local(row.getString("uri"), row.getString("name"), 0, 0, true),
                    row.getJSONObject("target").folder())
            }
            require(entries.map { it.key }.toSet().size == entries.size)
            entries.forEach { validate(it) }
            FolderSettings(entries, root.optJSONObject("quarterly")?.folder())
        }
    }

    private fun validate(mapping: Mapping) {
        if (!mapping.key.matches(Regex("[A-Za-z][A-Za-z0-9_-]{0,31}"))) throw Problem(R.string.config_key_error)
        if (mapping.scope !in listOf("main", "other") || !mapping.local.folder || !mapping.target.folder ||
            mapping.local.uri.isBlank()) throw Problem(R.string.config_invalid)
    }

    private fun JSONObject.folder() = Remote(checkedDriveId(getString("id")), getString("name"), FOLDER)
    private fun Remote.json() = JSONObject().put("id", checkedDriveId(id)).put("name", name)
    fun erase(account: String) {
        vault.erase(key(account))
        vault.erase("indexes.v1.$account")
    }

    fun preview(account: String, current: FolderSettings, action: Edit, mapping: Mapping? = null,
                target: Remote? = null): ConfigPlan {
        if (read(account) != current) changed()
        if (action == Edit.QUARTERLY) {
            val folder = target?.takeIf { it.folder } ?: changed()
            return ConfigPlan(account, folder.name, listOf(PreviewLine(folder.name, R.string.config_set_archive)),
                current, current.copy(quarterly = folder), action, null)
        }
        val row = mapping ?: changed()
        validate(row)
        val existing = current.entries.singleOrNull { it.key == row.key }
        val rest = current.entries.filterNot { it.key == row.key }
        val modified = when (action) {
            Edit.SET -> row
            Edit.MOVE -> existing?.copy(scope = row.scope) ?: changed()
            Edit.REMOVE -> if (existing == row) null else changed()
            Edit.QUARTERLY -> changed()
        }
        val lines = buildList {
            if (existing != null && action == Edit.SET) {
                add(PreviewLine(existing.key, R.string.config_previous, existing.local.name + " → " + existing.target.name))
            }
            val label = when {
                modified == null -> R.string.config_remove_hint
                modified.scope == "main" -> R.string.config_main
                else -> R.string.config_other
            }
            val item = modified ?: row
            add(PreviewLine(item.key, label, item.local.name + " → " + item.target.name))
        }
        val next = current.copy(entries = if (modified == null) rest else rest + modified)
        return ConfigPlan(account, row.key, lines, current, next, action, modified)
    }

    @Synchronized
    fun commit(plan: ConfigPlan) {
        if (read(plan.account) != plan.previous) changed()
        val rows = JSONArray()
        plan.next.entries.forEach { entry ->
            validate(entry)
            rows.put(JSONObject().put("key", entry.key).put("scope", entry.scope)
                .put("name", entry.local.name).put("uri", entry.local.uri).put("target", entry.target.json()))
        }
        val data = JSONObject().put("version", 1).put("entries", rows).put("quarterly", plan.next.quarterly?.json())
        vault.write(key(plan.account), data.toString())
    }
}

enum class Backup(val title: Int, val hint: Int, val icon: Int) {
    SYNC(R.string.job_sync, R.string.sync_description, R.drawable.ic_sync),
    QUARTERLY(R.string.job_archive, R.string.quarter_description, R.drawable.ic_archive),
    CONFIG(R.string.config_title, R.string.config_hint, R.drawable.ic_folder)
}

data class BackupForm(
    val type: Backup,
    val settings: FolderSettings,
    val editing: Boolean = false,
    val key: String = "",
    val scope: String = "main",
    val local: Local? = null,
    val target: Remote? = null,
    val period: ArchivePeriod = ArchivePeriod.QUARTERLY
) {
    val ready get() = when (type) {
        Backup.SYNC -> settings.entries.any { scope == "all" || it.scope == scope }
        Backup.QUARTERLY -> local != null && target != null
        Backup.CONFIG -> local != null && target != null && key.isNotBlank()
    }
}

fun Operations.validateFolder(account: String, target: Remote) {
    val path = drive(account).branch(target.id)
    val folder = path.first()
    if (!folder.folder || target.name != folder.name || target.id != folder.id) changed()
    protect(path)
}

fun Operations.validateConfig(plan: ConfigPlan) {
    when (plan.edit) {
        Edit.SET -> {
            val row = plan.mapping ?: changed()
            files.verify(row.local)
            validateFolder(plan.account, row.target)
        }
        Edit.QUARTERLY -> validateFolder(plan.account, plan.next.quarterly ?: changed())
        Edit.MOVE, Edit.REMOVE -> Unit
    }
}

fun Operations.reviewBackup(account: String, form: BackupForm): Plan {
    if (config.read(account) != form.settings) changed()
    return when (form.type) {
        Backup.CONFIG -> config.preview(account, form.settings, Edit.SET,
            Mapping(form.key.trim(), form.scope, form.local ?: changed(), form.target ?: changed())).also(::validateConfig)
        Backup.SYNC -> planSync(drive(account), account, files, vault, form.settings.entries, form.scope,
            rules = duplicates.get(account, DuplicateFeature.SYNC))
        Backup.QUARTERLY -> {
            val folder = form.target ?: changed()
            validateFolder(account, folder)
            planQuarterly(drive(account), account, files, form.local ?: changed(), folder.id, form.period,
                ArchiveSpace(archiveSpace(), accounts.quota(account)))
        }
    }
}
