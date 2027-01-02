package id.azavern.backupcenter

import java.io.OutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class RestoreMode(val title: Int, val hint: Int) {
    SMART(R.string.restore_smart, R.string.restore_smart_hint),
    MANUAL(R.string.restore_manual, R.string.restore_manual_hint),
    PAIR(R.string.restore_pair, R.string.restore_pair_hint)
}

data class RestoreRequest(
    val mode: RestoreMode,
    val sources: List<Remote>,
    val target: Local,
    val pairKey: String? = null,
    val id: String = UUID.randomUUID().toString(),
    val inventory: String? = null
) {
    internal fun validate(pairs: List<Mapping>) {
        if (sources.isEmpty() || !target.folder || sources.distinctBy { it.id }.size != sources.size) changed()
        if (mode != RestoreMode.MANUAL && sources.singleOrNull()?.folder != true) changed()
        if (mode == RestoreMode.PAIR) {
            val pair = pairs.singleOrNull { it.key == pairKey } ?: throw Problem(R.string.restore_pair_changed)
            if (pair.local.uri != target.uri || pair.local.name != target.name ||
                pair.target.id != sources.single().id || pair.target.name != sources.single().name)
                throw Problem(R.string.restore_pair_changed)
        }
    }
}

data class RestoreForm(
    val pairs: List<Mapping>,
    val pending: List<RestoreRequest>,
    val mode: RestoreMode = RestoreMode.SMART,
    val sources: List<Remote> = emptyList(),
    val target: Local? = null,
    val pair: Mapping? = null,
    val resumeId: String? = null
) {
    val ready get() = sources.isNotEmpty() && target != null

    fun select(item: Remote) = if (mode == RestoreMode.MANUAL)
        copy(sources = (sources + item).distinctBy { it.id }, resumeId = null)
    else copy(sources = listOf(item), resumeId = null)

    fun resume(entry: RestoreRequest): RestoreForm {
        entry.validate(pairs)
        return copy(mode = entry.mode, sources = entry.sources, target = entry.target,
            pair = pairs.singleOrNull { it.key == entry.pairKey }, resumeId = entry.id)
    }

    internal fun request() = RestoreRequest(mode, sources, target ?: changed(), pair?.key,
        resumeId ?: UUID.randomUUID().toString(), pending.singleOrNull { it.id == resumeId }?.inventory)
}

// Store only the approved roots. A restart always lists the two trees again and
// verifies local content. A record is never authority to write without review.
internal class RestoreJournal(private val vault: AccountVault) {
    private fun key(account: String) = "restore.v1.$account"

    @Synchronized
    fun read(account: String): List<RestoreRequest> {
        val raw = vault.read(key(account)) ?: return emptyList()
        return accountAttempt(R.string.restore_record_error) {
            val rows = JSONArray(raw)
            List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val entries = row.getJSONArray("sources")
                val sources = List(entries.length()) { j ->
                    val item = entries.getJSONObject(j)
                    Remote(checkedDriveId(item.getString("id")), item.getString("name"), item.getString("mime"),
                        listOf(checkedDriveId(item.getString("parent"))))
                }
                RestoreRequest(RestoreMode.valueOf(row.getString("mode")), sources,
                    Local(row.getString("uri"), row.getString("target"), 0, 0, true),
                    row.opt("pair") as? String, row.getString("id"), row.opt("inventory") as? String)
            }
        }
    }

    @Synchronized
    fun save(account: String, request: RestoreRequest) =
        write(account, read(account).filterNot { it.id == request.id } + request)

    @Synchronized
    fun discard(account: String, id: String) = write(account, read(account).filterNot { it.id == id })

    @Synchronized
    fun erase(account: String) = vault.erase(key(account))

    private fun write(account: String, items: List<RestoreRequest>) {
        if (items.isEmpty()) return erase(account)
        val rows = JSONArray()
        items.forEach { job ->
            val sources = JSONArray()
            job.sources.forEach { item ->
                sources.put(JSONObject().put("id", item.id).put("name", item.name).put("mime", item.mime)
                    .put("parent", item.parents.singleOrNull() ?: changed()))
            }
            rows.put(JSONObject().put("id", job.id).put("mode", job.mode.name).put("sources", sources)
                .put("target", job.target.name).put("uri", job.target.uri).put("pair", job.pairKey).put("inventory", job.inventory))
        }
        vault.write(key(account), rows.toString())
    }
}

internal fun reviewRestore(
    account: String, drive: Drive, storage: RestoreStorage, request: RestoreRequest, pairs: List<Mapping>,
    rules: DuplicateRules = DuplicateRules(),
    checkpoint: () -> Unit = ::checkUploadActive
): RestorePlan {
    request.validate(pairs)
    val scoped = if (rules.custom && rules.date && !rules.name && drive is GoogleDrive)
        drive.withDuplicateDates() else drive
    val sources = request.sources.map { selected ->
        checkpoint()
        val fresh = scoped.get(checkedDriveId(selected.id))
        if (fresh.id != selected.id || fresh.name != selected.name || fresh.mime != selected.mime ||
            fresh.parents.size != 1 || (selected.parents.isNotEmpty() && fresh.parents != selected.parents)) changed()
        fresh
    }
    val steps = planRestore(scoped, storage, sources, request.target, request.mode != RestoreMode.MANUAL, rules,
        checkpoint)
    return RestorePlan(account, request.copy(sources = sources.map { it.copy(modified = null) }), steps)
}

internal class RestorePlan(
    override val account: String, val request: RestoreRequest, val steps: List<RestoreStep>
) : TransferPlan {
    // A process can die between publishing the last file and clearing the record.
    // Require the same remote inventory, even when some files have since disappeared.
    val inventory = java.security.MessageDigest.getInstance("SHA-256").run {
        steps.sortedBy { it.item.id }.forEach { step ->
            val item = step.item
            val parts = listOf(item.id, item.parents.single(), item.name, item.mime, item.size, item.sha256, item.md5)
            update(JSONArray(parts).toString().toByteArray())
        }
        digest().toHexString()
    }
    val finishing = request.inventory == inventory && steps.isNotEmpty() &&
        steps.all { it.action == RestoreAction.REUSE || it.action == RestoreAction.IDENTICAL }
    override val actionable get() = finishing || lines.any { !it.skipped }
    override val kind = "restore"
    override val title = request.target.name
    override val lines = steps.map { step ->
        PreviewLine(step.path.joinToString("/"), step.label, step.item.size?.let(::formatBytes).orEmpty(),
            step.action != RestoreAction.DOWNLOAD && step.action != RestoreAction.CREATE, duplicate = step.duplicate)
    }
    val downloads = steps.count { it.action == RestoreAction.DOWNLOAD }
    val identical = steps.count { it.action == RestoreAction.IDENTICAL }
    val created = steps.count { it.action == RestoreAction.CREATE }
    val skipped = steps.count { it.action == RestoreAction.CONFLICT || it.action == RestoreAction.UNSUPPORTED }
    val bytes = steps.filter { it.action == RestoreAction.DOWNLOAD }.sumOf { it.item.size ?: changed() }

    override fun execute(engine: Operations, reporter: Reporter) {
        val drive = engine.drive(account).forRestore()
        runRestore(this, drive, engine.restoreStorage, engine.restores, engine.config.read(account).entries,
            Meter(reporter, bytes), engine::connected, drive::download)
    }
}

internal fun runRestore(
    plan: RestorePlan, drive: Drive, storage: RestoreStorage, journal: RestoreJournal, pairs: List<Mapping>,
    meter: Meter, connected: () -> Boolean, download: (Remote, OutputStream, Meter) -> Unit
) {
    val request = plan.request
    val current = meter.online(connected) {
        reviewRestore(plan.account, drive, storage, request, pairs) { meter.checkpoint() }
    }
    if (current.steps != plan.steps.map { it.copy(duplicate = null) } ||
        current.request.sources != request.sources || !plan.actionable) changed()
    if (plan.finishing) {
        if (!current.finishing || journal.read(plan.account).none { it.id == request.id && it.inventory == plan.inventory })
            changed()
        journal.discard(plan.account, request.id)
        return
    }
    journal.save(plan.account, request.copy(inventory = plan.inventory))
    val folders = mutableMapOf(emptyList<String>() to request.target)
    for (step in plan.steps) {
        meter.checkpoint()
        val item = step.item
        fun parent() = folders[step.path.dropLast(1)] ?: changed()
        when (step.action) {
            RestoreAction.REUSE -> folders[step.path] = step.existing ?: changed()
            RestoreAction.CREATE -> {
                if (meter.online(connected) { drive.get(item.id).copy(modified = null) } != item) changed()
                folders[step.path] = storage.mkdir(parent(), step.path.last())
            }
            RestoreAction.DOWNLOAD -> {
                val length = item.size ?: changed()
                val saved = meter.online(connected) {
                    meter.begin(item.name, length)
                    if (drive.get(item.id).copy(modified = null) != item) changed()
                    storage.write(parent(), step.path.last(), item.mime, length,
                        produce = { output -> download(item, output, meter) },
                        verify = { input -> item.restoredContentMatches(input) { meter.checkpoint() } })
                }
                meter.acknowledge(saved)
            }
            RestoreAction.IDENTICAL, RestoreAction.UNSUPPORTED, RestoreAction.CONFLICT -> Unit
        }
    }
    journal.discard(plan.account, request.id)
}
