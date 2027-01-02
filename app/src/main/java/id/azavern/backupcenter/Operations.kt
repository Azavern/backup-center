package id.azavern.backupcenter

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CancellationException

data class PreviewLine(val title: String, val label: Int, val note: String = "", val skipped: Boolean = false,
                       val duplicate: String? = null)

interface Plan {
    val account: String
    val lines: List<PreviewLine>
    val title: String
    val actionable get() = lines.any { !it.skipped }
}

interface TransferPlan : Plan {
    val kind: String
    fun execute(engine: Operations, reporter: Reporter)
}

fun UploadItem.walk(): Sequence<UploadItem> = sequence {
    yield(this@walk)
    for (item in nested) yieldAll(item.walk())
}

fun List<UploadItem>.bytes() = asSequence().flatMap { it.walk() }.filterNot { it.local.folder }.sumOf { it.local.size }

fun List<UploadItem>.describe(prefix: String = ""): List<PreviewLine> = buildList {
    for (item in this@describe) {
        val path = prefix + item.local.name
        val label = when {
            item.local.folder && item.existing != null -> R.string.reuse_folder
            item.local.folder -> R.string.create_folder
            item.existing != null -> R.string.verify_file
            else -> R.string.send_file
        }
        add(PreviewLine(path, label, if (item.local.folder) "" else formatBytes(item.local.size)))
        addAll(item.nested.describe("$path/"))
    }
}

class UploadPlan(
    override val account: String,
    private val root: UploadSelection?,
    private val folder: Remote,
    private val entries: List<UploadItem>,
    val parallel: Boolean,
    private val pendingId: String? = null,
    val rate: Int = 1,
    private val candidates: Map<String, String> = emptyMap()
) : TransferPlan {
    override val title = folder.name
    override val lines = entries.describe().map { it.copy(duplicate = candidates[it.title]) }
    override val kind = "upload"
    override fun execute(engine: Operations, reporter: Reporter) {
        val run = UploadRun(engine.drive(account), engine.files, engine.journal, engine.resumable,
            Meter(reporter, entries.bytes()), engine::connected)
        run.execute(root, folder, entries, parallel, pendingId, rate)
    }
}

fun changed(): Nothing = throw Problem(R.string.preview_changed)

fun GoogleDrive.createFolder(parent: String, name: String): Remote {
    val branch = branch(parent)
    if (!branch.first().folder) changed()
    protect(listOf(Remote("", name, FOLDER)) + branch)
    if (children(parent).named(name) != null) changed()
    val body = JSONObject().put("name", name).put("mimeType", FOLDER)
        .put("parents", JSONArray().put(checkedDriveId(parent)))
    val result = write("files", body)
    if (result.name != name || !result.folder || result.parents != listOf(parent)) changed()
    return result
}

fun GoogleDrive.write(path: String, body: JSONObject, params: Map<String, String> = emptyMap(),
                      patch: Boolean = false): Remote {
    val fields = mapOf("supportsAllDrives" to "true", "fields" to DRIVE_FIELDS)
    return transport.json(path, fields + params) { connection ->
        applyCloneKeys(connection, path.substringAfter('/').substringBefore('/'), body.optJSONArray("parents")?.optString(0))
        try {
            connection.requestMethod = if (patch) "PATCH" else "POST"
        } catch (error: java.net.ProtocolException) {
            if (!patch) throw error
            connection.requestMethod = "POST"
            connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        }
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        val data = body.toString().toByteArray()
        connection.setFixedLengthStreamingMode(data.size)
        connection.outputStream.use { it.write(data) }
    }.toRemote()
}

class Meter(private val reporter: Reporter, var total: Long) {
    fun checkpoint(wait: Boolean = true) = reporter.checkpoint(wait)

    var complete = 0L
    private var label = ""
    private var size = 0L
    private var sent = 0L

    fun begin(name: String, length: Long) {
        label = name
        size = length
        tick(0)
    }

    fun tick(bytes: Long = sent, waiting: Boolean = false) {
        report(bytes, waiting)
        checkpoint()
    }

    // In a resumable session only the protocol loop may park the worker. It must
    // observe the resume event so it can probe the server before sending more.
    fun report(bytes: Long = sent, waiting: Boolean = false) {
        if (Thread.currentThread().isInterrupted) throw CancellationException()
        sent = bytes
        reporter.update(label, sent, size, complete + sent, total, waiting)
    }

    @Synchronized
    internal fun startSmall(file: Local) {
        label = file.name
        size = file.size
        report(0L)
    }

    @Synchronized
    internal fun acknowledge(file: Local) {
        label = file.name
        size = file.size
        report(file.size)
        complete += file.size
        label = ""
        size = 0L
        sent = 0L
    }

    fun <T> online(engine: Operations, block: () -> T) = online(engine::connected, block)

    internal fun <T> online(connected: () -> Boolean, block: () -> T): T {
        var attempts = 0
        while (true) {
            tick()
            try {
                return block()
            } catch (e: Exception) {
                val interrupted = e is Problem && (e.messageId == R.string.drive_network_error ||
                    e.messageId == R.string.account_network_error)
                if (!interrupted) throw e
                if (++attempts > 4 && connected()) throw e
                do {
                    tick(waiting = true)
                    Thread.sleep(2000L)
                } while (!connected())
            }
        }
    }
}

class Operations internal constructor(
    val accounts: Accounts,
    val vault: AccountVault,
    val files: LocalFiles,
    val transfers: Transfers,
    internal val restoreStorage: RestoreStorage,
    private val connectivity: ConnectivityManager,
    val archiveSpace: () -> Long,
    val tempArchive: () -> java.io.File
) {
    internal val writes = DriveWriteGate()
    internal val resumable = Resumable(accounts, vault)
    internal val journal = UploadJournal(vault)
    internal val restores = RestoreJournal(vault)
    internal val duplicates = DuplicatePreferences(vault)
    val config = Mappings(vault)
    fun drive(name: String) = GoogleDrive(accounts, name)
    fun connected() = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    fun upload(name: String, root: UploadSelection, target: Remote, requestedRate: Int): UploadPlan {
        val drive = drive(name)
        val entries = planUpload(drive, target.id, files.scan(root))
        val rate = effectiveRate(entries.eligibleCount(), requestedRate)
        return UploadPlan(name, root, target, entries, rate > 1, rate = rate,
            candidates = uploadDuplicates(drive, target.id, entries, duplicates.get(name, DuplicateFeature.UPLOAD), files::open))
    }

    fun recover(name: String, pending: PendingUpload): UploadPlan {
        val (id, roots) = journal.recover(name, pending.id)
        files.verifySnapshot(roots)
        val drive = drive(name)
        val target = drive.get(id)
        if (target.name != pending.targetName) changed()
        val entries = planUpload(drive, id, roots)
        val rate = effectiveRate(entries.eligibleCount(pending.multipartMax), if (pending.parallel) pending.rate else 1)
        return UploadPlan(name, null, target, entries, pending.parallel, pending.id, rate,
            uploadDuplicates(drive, id, entries, duplicates.get(name, DuplicateFeature.UPLOAD), files::open))
    }

    fun discard(name: String, id: String) {
        if (transfers.state.value?.let { it.account == name && it.job.status == "running" } == true)
            throw Problem(R.string.job_busy)
        journal.discard(name, id)
    }

    fun start(plan: TransferPlan, displayName: String) {
        writes.launch {
            transfers.start(plan.account, plan.kind, displayName) { reporter -> plan.execute(this, reporter) }
        }
    }

    fun remove(name: String) {
        if (transfers.state.value?.let { it.account == name && it.job.status == "running" } == true)
            throw Problem(R.string.job_busy)
        transfers.erase(name)
        config.erase(name)
        journal.eraseAccount(name)
        restores.erase(name)
        duplicates.erase(name)
        vault.erase("uploads.v1.$name")
        accounts.remove(name)
    }

    fun apply(drive: GoogleDrive, parent: String, items: List<UploadItem>, meter: Meter): List<Remote> =
        items.map { item ->
            val local = item.local
            meter.begin(local.name, local.size)
            files.verify(local)
            if (local.folder) {
                val folder = meter.online(this) {
                    protect(drive.branch(parent))
                    if (drive.children(parent).named(local.name) != item.existing) changed()
                    item.existing ?: drive.createFolder(parent, local.name)
                }
                apply(drive, folder.id, item.nested, meter)
                folder
            } else {
                val file = send(drive, local, parent, local.name, meter, expected = item) { files.open(local) }
                files.verify(local)
                file
            }
        }

    fun send(drive: GoogleDrive, local: Local, parent: String, name: String, meter: Meter,
             expected: UploadItem? = null, open: () -> java.io.InputStream): Remote {
        meter.begin(name, local.size)
        val uploaded = meter.online(this) {
            resumable.upload(drive, local, parent, name, open, checkpoint = meter::checkpoint,
                progress = { meter.report(it) }, expected = expected)
        }
        meter.tick(local.size)
        meter.complete += local.size
        return uploaded
    }
}
