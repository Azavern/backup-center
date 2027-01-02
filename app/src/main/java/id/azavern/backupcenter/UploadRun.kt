package id.azavern.backupcenter

/** The upload tab owns one manifest and one worker pool across all selected folders. */
internal class UploadRun(
    private val drive: GoogleDrive,
    private val files: LocalFiles,
    private val journal: UploadJournal,
    private val resumable: Resumable,
    private val meter: Meter,
    private val connected: () -> Boolean,
    private val small: SmallUpload = SmallUpload()
) {
    private val queuedDrive = GoogleDrive(drive.account, drive.transport.forQueue())
    private lateinit var queue: SmallUploadQueue
    private lateinit var record: UploadRecord

    fun execute(selection: UploadSelection?, target: Remote, items: List<UploadItem>,
                parallel: Boolean, pendingId: String? = null, requestedRate: Int = MAX_PARALLEL_RATE) {
        val roots = items.map { it.local }
        // Older journals can contain reserved multipart IDs for fewer than 16 files.
        // Keep that wire format, but send those files one at a time.
        val rate = effectiveRate(items.eligibleCount(), if (parallel) requestedRate else 1)
        record = journal.open(drive.account, target, roots, parallel, rate)
        if (pendingId != null && record.id != pendingId || record.targetName != target.name) changed()
        if (record.parallel != parallel) throw Problem(R.string.pending_mode_changed)
        val workers = effectiveRate(items.eligibleCount(record.multipartMax), rate)
        queue = SmallUploadQueue(connected, onWaiting = { meter.report(waiting = it) }, maxRate = workers)
        meter.online(connected) {
            if (selection == null) files.verifySnapshot(roots)
            else if (files.scan(selection) != roots) changed()
            if (drive.get(target.id) != target || planUpload(drive, target.id, roots) != items) changed()
        }
        if (record.parallel) queue.withWorkers { applyLevel(target.id, items) }
        else applyLevel(target.id, items)
        meter.tick()
        // No cached UI results. Even a manifest with all items marked must pass this fresh scan.
        meter.online(connected) {
            files.verifySnapshot(roots)
            verifyDestination(drive, target, roots, record) { meter.checkpoint() }
        }
        meter.checkpoint()
        journal.discard(drive.account, record.id)
    }

    private fun applyLevel(parent: String, items: List<UploadItem>) {
        val group = mutableListOf<UploadItem>()
        fun flush() {
            if (group.isEmpty()) return
            sendSmall(parent, group)
            group.clear()
        }
        for (item in items) {
            meter.checkpoint()
            val local = item.local
            val done = record.completed(local.uri)
            if (done != null && done != item.existing) throw Problem(R.string.pending_changed)
            if (!local.folder && done != null) {
                // The initial scan matched the saved ID, parent, size and checksums.
                meter.acknowledge(local)
                continue
            }
            if (record.parallel && local.multipartEligible && local.size <= record.multipartMax) {
                group.add(item)
                if (group.size == RESERVATION_SIZE) flush()
                continue
            }
            flush()
            files.verify(local)
            meter.begin(local.name, local.size)
            if (local.folder) {
                val child = done ?: meter.online(connected) {
                    protect(drive.branch(parent))
                    if (drive.match(parent, local.name) != item.existing) changed()
                    item.existing ?: drive.createFolder(parent, local.name)
                }.also { record.mark(local.uri, it) }
                applyLevel(child.id, item.nested)
            } else {
                val result = meter.online(connected) {
                    resumable.upload(drive, local, parent, local.name, { files.open(local) },
                        meter::checkpoint, { meter.report(it) }, item, record.sessionKey)
                }
                files.verify(local)
                record.mark(local.uri, result)
                meter.acknowledge(local)
            }
        }
        flush()
    }

    private fun sendSmall(parent: String, items: List<UploadItem>) {
        val missing = items.filter { it.existing == null && record.reserved(it.local.uri) == null }
        if (missing.isNotEmpty()) {
            val ids = meter.online(connected) { drive.reserveIds(missing.size) }
            record.reserve(missing.map { it.local.uri }.zip(ids).toMap())
        }
        queue.run(items, meter::checkpoint) { item, beforePost ->
            val local = item.local
            val reserved = record.reserved(local.uri) ?: item.existing?.id ?: changed()
            if (item.existing != null && item.existing.id != reserved) changed()
            meter.startSmall(local)
            files.verify(local)
            val result = small.send(queuedDrive, local, parent, item.existing, reserved,
                { files.open(local) }, ::checkUploadActive, beforePost)
            files.verify(local)
            record.mark(local.uri, result)
            meter.acknowledge(local)
        }
    }

    private companion object {
        const val RESERVATION_SIZE = 100
    }
}

internal fun verifyDestination(
    drive: Drive, target: Remote, roots: List<Local>, record: UploadRecord, checkpoint: () -> Unit
) {
    if (drive.get(target.id) != target) throw Problem(R.string.pending_changed)
    val checked = object : Drive {
        override fun get(id: String): Remote {
            checkpoint()
            return drive.get(id)
        }

        override fun children(parent: String): List<Remote> {
            checkpoint()
            return drive.children(parent)
        }
    }
    for (root in planUpload(checked, target.id, roots)) {
        for (item in root.walk()) {
            checkpoint()
            val remote = item.existing ?: throw Problem(R.string.pending_changed)
            val saved = record.completed(item.local.uri) ?: throw Problem(R.string.pending_changed)
            if (remote != saved || !remote.folder && (remote.size != item.local.size ||
                remote.sha256 == null && remote.md5 == null)) throw Problem(R.string.pending_changed)
        }
    }
}
