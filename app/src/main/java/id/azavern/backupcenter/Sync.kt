package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class RenameCandidate(val id: String, val from: String, val to: String)

private data class Fingerprint(val folder: Boolean, val size: Long, val second: Long)

private fun Local.fingerprint() = Fingerprint(folder, size, modified / 1000)

private data class PriorItem(val id: String, val name: String, val fingerprint: Fingerprint)

private class SyncIndex(private val vault: AccountVault, account: String) {
    private val key = "indexes.v1.$account"
    private val records = vault.read(key)?.let { JSONObject(it) } ?: JSONObject()

    fun read(mapping: Mapping): List<PriorItem> {
        val record = records.optJSONObject(mapping.key) ?: return emptyList()
        if (record.getString("destination") != mapping.target.id ||
            record.getString("source") != mapping.local.uri
        ) return emptyList()
        val rows = record.getJSONArray("items")
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            PriorItem(
                checkedDriveId(row.getString("id")),
                row.getString("name"),
                Fingerprint(row.getBoolean("folder"), row.getLong("size"), row.getLong("second"))
            )
        }
    }

    fun save(mapping: Mapping, matches: List<Pair<Local, Remote>>) {
        val rows = JSONArray()
        for ((local, remote) in matches) {
            if (remote.name != local.name || remote.folder != local.folder ||
                remote.parents != listOf(mapping.target.id) || remote.shortcut
            ) changed()
            rows.put(JSONObject().put("id", checkedDriveId(remote.id)).put("name", local.name)
                .put("folder", local.folder).put("size", local.size)
                .put("second", if (local.modified > 0) local.modified / 1000 else -1))
        }
        records.put(mapping.key, JSONObject().put("destination", mapping.target.id)
            .put("source", mapping.local.uri).put("items", rows))
        vault.write(key, records.toString())
    }
}

internal data class SyncGroup(
    val mapping: Mapping,
    val destination: List<Remote>,
    val items: List<UploadItem>,
    val candidates: List<RenameCandidate>,
    val absent: List<String>,
    val duplicates: Map<String, String> = emptyMap()
) {
    fun chosen(id: String?) = candidates.singleOrNull { it.id == id }

    fun pending(id: String?): List<UploadItem> {
        val choice = chosen(id) ?: return items
        return items.filterNot { it.local.name == choice.to }
    }

    fun preview(id: String?) = buildList {
        val prefix = mapping.key + " → " + destination.first().name + "/"
        val choice = chosen(id)
        if (choice != null) add(PreviewLine(prefix + choice.from, R.string.sync_rename_only, choice.to))
        addAll(pending(id).describe().map { line ->
            line.copy(title = prefix + line.title, duplicate = duplicates[line.title])
        })
        for (name in absent) {
            if (name != choice?.from) add(PreviewLine(prefix + name, R.string.sync_keep_remote, skipped = true))
        }
        if (items.isEmpty() && absent.isEmpty()) {
            add(PreviewLine(mapping.key, R.string.sync_local_empty, skipped = true))
        }
    }
}

fun planSync(
    drive: Drive,
    account: String,
    files: LocalFiles,
    vault: AccountVault,
    mappings: List<Mapping>,
    scope: String,
    rules: DuplicateRules = DuplicateRules()
): SyncPlan {
    val selected = when (scope) {
        "main", "other" -> mappings.filter { it.scope == scope }
        "all" -> mappings.filter { it.scope == "main" } + mappings.filter { it.scope == "other" }
        else -> throw Problem(R.string.sync_no_mapping)
    }
    if (selected.isEmpty()) throw Problem(R.string.sync_no_mapping)
    val groups = try {
        val index = SyncIndex(vault, account)
        selected.map { mapping ->
            val path = drive.branch(mapping.target.id)
            protect(path)
            if (!path.first().folder || !mapping.local.folder) throw Problem(R.string.local_type_error)
            if (mapping.target.id != path.first().id || mapping.target.name != path.first().name) changed()
            val children = files.scan(mapping.local, deep = false).children
            val target = path.first().id
            var destinationItems: List<Remote>? = null
            val scan = object : Drive by drive {
                override fun children(parent: String): List<Remote> {
                    if (parent != target) return drive.children(parent)
                    return destinationItems ?: drive.children(parent).also { destinationItems = it }
                }
            }
            val items = planUpload(scan, target, children)
            val prior = index.read(mapping)
            val oldNames = prior.mapTo(hashSetOf()) { it.name }
            val localNames = children.mapTo(hashSetOf()) { it.name }
            val absent = prior.filterNot { it.name in localNames }
            val missing = absent.groupBy { it.fingerprint }
            val potential = items.mapNotNull { item ->
                val local = item.local
                if (item.existing != null || local.name in oldNames || local.modified <= 0L || local.folder)
                    return@mapNotNull null
                val priorItem = missing[local.fingerprint()]?.singleOrNull() ?: return@mapNotNull null
                priorItem to local
            }
            val contents = if (potential.isEmpty()) emptyMap() else destinationItems.orEmpty().groupBy(Remote::id)
            val possible = potential.groupBy { it.first.id }.values.mapNotNull { options ->
                val (priorItem, local) = options.singleOrNull() ?: return@mapNotNull null
                val remote = contents[priorItem.id]?.singleOrNull() ?: return@mapNotNull null
                if (remote.name != priorItem.name || remote.parents != listOf(target) || !remote.matchesLocal(local, files))
                    return@mapNotNull null
                RenameCandidate(priorItem.id, priorItem.name, local.name)
            }
            val duplicates = if (rules.custom) uploadDuplicates(scan, target, items, rules, files::open) else emptyMap()
            SyncGroup(mapping, path, items, possible, absent.map { it.name }, duplicates)
        }
    } catch (_: JSONException) {
        throw Problem(R.string.sync_index_error)
    }
    return SyncPlan(account, scope, groups, null)
}

private fun Remote.matchesLocal(local: Local, files: LocalFiles): Boolean =
    !folder && !shortcut && !local.folder && size == local.size && (sha256 != null || md5 != null) &&
        files.open(local).use { restoredContentMatches(it) }

class SyncPlan internal constructor(
    override val account: String,
    private val scope: String,
    private val groups: List<SyncGroup>,
    val selected: String?
) : TransferPlan {
    override val kind = "sync"
    override val title = groups.joinToString { it.destination.first().name }
    override val lines = groups.flatMap { it.preview(selected) }
    val candidates = groups.flatMap { it.candidates }.groupBy { it.id }.values.mapNotNull { it.singleOrNull() }

    fun select(id: String?): SyncPlan {
        if (id != null && candidates.none { it.id == id }) throw Problem(R.string.sync_candidate_invalid)
        return SyncPlan(account, scope, groups, id)
    }

    override fun execute(engine: Operations, reporter: Reporter) {
        val drive = engine.drive(account)
        val meter = Meter(reporter, groups.sumOf { it.pending(selected).bytes() })
        meter.online(engine) {
            verify(drive, engine.files, engine.vault, engine.config.read(account).entries)
        }
        applyGroups(Changes(drive), engine.files, engine.vault) { parent, items ->
            engine.apply(drive, parent, items, meter)
        }
    }

    internal fun verify(drive: Drive, files: LocalFiles, vault: AccountVault, mappings: List<Mapping>) {
        if (planSync(drive, account, files, vault, mappings, scope).groups !=
            groups.map { it.copy(duplicates = emptyMap()) }) changed()
    }

    internal fun applyGroups(
        drive: WritableDrive,
        files: LocalFiles,
        vault: AccountVault,
        upload: (String, List<UploadItem>) -> List<Remote>
    ) {
        val index = SyncIndex(vault, account)
        for (group in groups) {
            val target = group.destination.first().id
            if (drive.branch(target) != group.destination) changed()
            val matches = mutableListOf<Pair<Local, Remote>>()
            group.chosen(selected)?.let { choice ->
                val local = group.items.single { it.local.name == choice.to }.local
                val branch = drive.branch(choice.id)
                val current = branch.first()
                protect(branch)
                protect(listOf(current.copy(name = choice.to)) + group.destination)
                files.verify(local)
                if (current.name != choice.from || branch.drop(1) != group.destination ||
                    !current.matchesLocal(local, files) || drive.children(target).named(choice.to) != null
                ) changed()
                val plan = planRename(drive, account, choice.id, choice.to)
                if (drive.branch(choice.id) != branch) changed()
                if (plan.apply(drive) != 1) changed()
                matches += local to current.copy(name = choice.to)
            }
            val pending = group.pending(selected)
            val uploaded = upload(target, pending)
            if (uploaded.size != pending.size) changed()
            matches += pending.map { it.local }.zip(uploaded)
            index.save(group.mapping, matches)
        }
    }
}
