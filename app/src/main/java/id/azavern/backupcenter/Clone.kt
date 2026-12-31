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
    val steps: List<CloneStep>,
    val links: List<SharedFolderLink>
) : ParallelToolPlan {
    override val title = target.first().name
    override val lines = steps.map { it.preview() }
    override val parallelFiles = steps.count { !it.item.folder && !it.item.shortcut && it.existing == null }

    override fun execute(drive: ToolRun) = drive.inClone(links) {
        val sourceId = source.first().id
        if (buildClone(drive, account, sourceId, target.first().id, links) != this) changed()
        val sources = mutableMapOf(sourceId to source)
        val destinations = mutableMapOf(sourceId to target)
        val work = steps.filter { !it.item.shortcut && (it.item.folder || it.existing == null) }
        drive.forEach(work, { it.item.folder }) { (item, existing) ->
            val from = item.parents.single()
            val sourcePath = listOf(item) + sources.getValue(from)
            if (drive.branch(item.id) != sourcePath) changed()
            if (item.folder) drive.cloneAccess?.requireFolder(item.id, target = false)
            else drive.cloneAccess?.requireCopy(item.id)
            val expected = destinations.getValue(from)
            val parent = expected.first().id
            val live = drive.branch(parent)
            protect(live)
            drive.cloneAccess?.requireFolder(parent, target = true)
            if (live != expected || drive.childNamed(parent, item.name) != existing) changed()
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
        }
        work.count { it.existing == null }
    }
}

private fun <T : Any> Drive.inClone(links: List<SharedFolderLink>, action: () -> T): T =
    cloneAccess?.withLinks(links, action) ?: action()

fun planClone(drive: Drive, account: String, source: String, target: String): DrivePlan =
    drive.inClone(emptyList()) { buildClone(drive, account, source, target, emptyList()) }

internal fun planClone(drive: Drive, account: String, source: Remote, target: Remote): DrivePlan {
    val links = listOfNotNull(source.sharedLink, target.sharedLink)
    return drive.inClone(links) {
        val plan = buildClone(drive, account, source.id, target.id, links)
        if (plan.source.first() != source.copy(sharedLink = null) ||
            plan.target.first() != target.copy(sharedLink = null)) changed()
        plan
    }
}

private fun buildClone(drive: Drive, account: String, source: String, target: String,
                       links: List<SharedFolderLink>): ClonePlan {
    val from = drive.branch(source)
    val to = drive.branch(target)
    if (!from.first().folder || !to.first().folder) throw Problem(R.string.clone_folders)
    if (from.any { it.id == to.first().id } || to.any { it.id == from.first().id }) {
        throw Problem(R.string.clone_nested)
    }
    val steps = mutableListOf<CloneStep>()
    val visited = mutableSetOf(from.first().id)

    fun scan(sourceId: String, destination: Remote?, branch: List<Remote>, prefix: String) {
        protect(branch)
        drive.cloneAccess?.requireFolder(sourceId, target = false)
        if (destination != null) drive.cloneAccess?.requireFolder(destination.id, target = true)
        val items = drive.children(sourceId)
        if (items.map { it.name }.toSet().size != items.size) throw Problem(R.string.clone_duplicate)
        val children = destination?.let { drive.children(it.id) }.orEmpty()
        val matches = children.groupBy(Remote::name)
        val origins = children.filter { it.cloneSource != null }.groupBy(Remote::cloneSource)
        for (item in items) {
            if (!visited.add(item.id) || item.parents != listOf(sourceId)) throw Problem(R.string.drive_bad_path)
            if (item.id == to.first().id) throw Problem(R.string.clone_nested)
            val path = prefix + item.name
            val existing = if (item.shortcut) null else matches[item.name]?.named(item.name)
            // Renaming a prior copy should never make a second copy appear on rerun.
            if (!item.folder && !item.shortcut && origins[item.id].orEmpty().any { it.id != existing?.id }) {
                throw Problem(R.string.clone_already_copied)
            }
            steps += CloneStep(item, existing, path)
            if (item.folder) {
                if (existing != null && !existing.folder) throw Problem(R.string.clone_conflict)
                scan(item.id, existing, listOf(existing ?: item) + branch, "$path/")
            } else if (existing != null && (existing.folder || existing.shortcut ||
                    (existing.cloneSource != null && existing.cloneSource != item.id))) {
                throw Problem(R.string.clone_conflict)
            } else if (existing == null && !item.shortcut) {
                drive.cloneAccess?.requireCopy(item.id)
            }
        }
    }

    scan(from.first().id, to.first(), to, "")
    return ClonePlan(account, from, to, steps, links)
}
