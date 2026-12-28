package id.azavern.backupcenter

private data class CloneStep(val item: Remote, val existing: Remote?, val path: String) {
    fun preview(): PreviewLine {
        val label = when {
            item.shortcut -> R.string.clone_skip_shortcut
            item.folder && existing != null -> R.string.reuse_folder
            item.folder -> R.string.create_folder
            existing != null -> R.string.clone_skip_existing
            else -> R.string.clone_file
        }
        return PreviewLine(path, label, skipped = item.shortcut || existing != null)
    }
}

private data class ClonePlan(
    override val account: String,
    val source: List<Remote>,
    val target: List<Remote>,
    val steps: List<CloneStep>
) : DrivePlan {
    override val title = target.first().name
    override val lines = steps.map { it.preview() }

    override fun apply(drive: WritableDrive): Int {
        val sourceId = source.first().id
        if (planClone(drive, account, sourceId, target.first().id) != this) changed()
        val sources = mutableMapOf(sourceId to source)
        val destinations = mutableMapOf(sourceId to target)
        var count = 0
        for ((item, existing) in steps) {
            if (item.shortcut || (!item.folder && existing != null)) continue
            val from = item.parents.single()
            val sourcePath = listOf(item) + sources.getValue(from)
            if (drive.branch(item.id) != sourcePath) changed()
            val expected = destinations.getValue(from)
            val parent = expected.first().id
            val live = drive.branch(parent)
            protect(live)
            if (live != expected || drive.children(parent).named(item.name) != existing) changed()
            if (item.folder) {
                protect(listOf(item) + live)
                val folder = existing ?: drive.create(parent, item.name)
                if (!folder.folder || folder.name != item.name || folder.parents != listOf(parent)) changed()
                sources[item.id] = sourcePath
                destinations[item.id] = listOf(folder) + live
            } else {
                val copy = drive.copy(item.id, parent, item.name)
                if (copy.id.isBlank() || copy.name != item.name || copy.parents != listOf(parent) ||
                    copy.folder || copy.shortcut || copy.cloneSource != item.id
                ) throw Problem(R.string.clone_unverified)
            }
            if (existing == null) count++
        }
        return count
    }
}

fun planClone(drive: Drive, account: String, source: String, target: String): DrivePlan {
    val from = drive.branch(source)
    val to = drive.branch(target)
    if (!from.first().folder || !to.first().folder) throw Problem(R.string.clone_folders)
    if (from.any { it.id == to.first().id } || to.any { it.id == from.first().id }) {
        throw Problem(R.string.clone_nested)
    }
    val steps = mutableListOf<CloneStep>()
    val visited = mutableSetOf<String>()

    fun scan(sourceId: String, destination: Remote?, branch: List<Remote>, prefix: String) {
        if (!visited.add(sourceId)) throw Problem(R.string.drive_bad_path)
        protect(branch)
        val items = drive.children(sourceId)
        if (items.map { it.name }.toSet().size != items.size) throw Problem(R.string.clone_duplicate)
        val matches = destination?.let { drive.children(it.id).groupBy(Remote::name) }.orEmpty()
        for (item in items) {
            if (item.parents != listOf(sourceId)) throw Problem(R.string.drive_bad_path)
            val path = prefix + item.name
            val existing = if (item.shortcut) null else matches[item.name]?.named(item.name)
            steps += CloneStep(item, existing, path)
            if (item.folder) {
                if (existing != null && !existing.folder) throw Problem(R.string.clone_conflict)
                scan(item.id, existing, listOf(existing ?: item) + branch, "$path/")
            } else if (existing != null && (existing.folder || existing.shortcut ||
                    (existing.cloneSource != null && existing.cloneSource != item.id))) {
                throw Problem(R.string.clone_conflict)
            }
        }
    }

    scan(from.first().id, to.first(), to, "")
    return ClonePlan(account, from, to, steps)
}
