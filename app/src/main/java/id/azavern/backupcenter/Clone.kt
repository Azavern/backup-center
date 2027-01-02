package id.azavern.backupcenter

import java.time.ZoneId

enum class CloneDuplicateMode { INCLUDE, EXCLUDE }

data class CloneDuplicateGroup(val path: String, val count: Int)

class CloneDuplicateChoice(val groups: List<CloneDuplicateGroup>) : Exception()

private data class CloneStep(
    val item: Remote,
    val existing: Remote?,
    val path: String,
    val next: String = item.name,
    val reason: Int? = null,
    val duplicate: String? = null
) {
    val copyFile get() = !item.folder && !item.shortcut && existing == null && reason == null

    fun preview(): PreviewLine {
        val label = reason ?: when {
            item.shortcut -> R.string.clone_skip_shortcut
            item.folder && existing != null -> R.string.reuse_folder
            item.folder -> R.string.create_folder
            existing != null -> R.string.clone_same_content
            next != item.name -> R.string.clone_copy_with_name
            else -> R.string.clone_file
        }
        val note = when {
            next != item.name && reason == null -> next
            reason == R.string.clone_excluded_name -> item.size?.let(::formatBytes).orEmpty()
            else -> ""
        }
        return PreviewLine(path, label, note, skipped = item.shortcut || existing != null || reason != null,
            duplicate = duplicate)
    }
}

private data class ClonePlan(
    override val account: String,
    val source: List<Remote>,
    val target: List<Remote>,
    val steps: List<CloneStep>,
    val links: List<SharedFolderLink>,
    val duplicates: CloneDuplicateMode?,
    val rules: DuplicateRules,
    val zone: ZoneId
) : ParallelToolPlan {
    override val title = target.first().name
    override val lines = steps.map { it.preview() }
    override val parallelFiles = steps.count { it.copyFile }

    override fun execute(drive: ToolRun) = drive.inClone(links) {
        val sourceId = source.first().id
        val fresh = try {
            buildClone(drive, account, sourceId, target.first().id, links, duplicates, rules, zone)
        } catch (_: CloneDuplicateChoice) {
            changed()
        }
        if (fresh != this) changed()
        val sources = mutableMapOf(sourceId to source)
        val destinations = mutableMapOf(sourceId to target)
        val work = steps.filter { it.item.folder || it.copyFile }
        drive.forEach(work, { it.item.folder }) { (item, existing, _, next) ->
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
            if (live != expected || drive.childNamed(parent, next) != existing) changed()
            if (item.folder) {
                protect(listOf(item) + live)
                val folder = existing ?: drive.create(parent, next)
                if (!folder.folder || folder.name != next || folder.parents != listOf(parent)) changed()
                sources[item.id] = sourcePath
                destinations[item.id] = listOf(folder) + live
            } else {
                val copy = drive.copy(item.id, parent, next)
                if (copy.id.isBlank() || copy.name != next || copy.parents != listOf(parent) ||
                    copy.mime != item.mime || copy.cloneSource != item.id ||
                    copy.cloneContentReason(item) == R.string.clone_different_content
                ) throw Problem(R.string.clone_unverified)
            }
        }
        work.count { it.existing == null }
    }
}

private fun <T : Any> Drive.inClone(links: List<SharedFolderLink>, action: () -> T): T =
    cloneAccess?.withLinks(links, action) ?: action()

fun planClone(
    drive: Drive, account: String, source: String, target: String, duplicates: CloneDuplicateMode? = null,
    rules: DuplicateRules = DuplicateRules()
): DrivePlan = drive.inClone(emptyList()) {
    buildClone(drive, account, source, target, emptyList(), duplicates, rules, ZoneId.systemDefault())
}

internal fun planClone(
    drive: Drive, account: String, source: Remote, target: Remote, duplicates: CloneDuplicateMode? = null,
    rules: DuplicateRules = DuplicateRules()
): DrivePlan {
    val links = listOfNotNull(source.sharedLink, target.sharedLink)
    return drive.inClone(links) {
        val plan = buildClone(drive, account, source.id, target.id, links, duplicates, rules, ZoneId.systemDefault())
        if (plan.source.first() != source.copy(sharedLink = null) ||
            plan.target.first() != target.copy(sharedLink = null)) changed()
        plan
    }
}

// A copied item can retain its origin tag after its content has been changed.
private fun Remote.cloneContentReason(source: Remote): Int? {
    if (source.mime != mime || source.size != null && size != null && source.size != size)
        return R.string.clone_different_content
    val equal = when {
        source.sha256 != null && sha256 != null -> source.sha256 == sha256
        source.md5 != null && md5 != null -> source.md5 == md5
        else -> null
    }
    return when {
        equal == false -> R.string.clone_different_content
        equal == true && source.size != null && size == source.size -> null
        cloneSource == source.id -> R.string.clone_prior_unverified
        else -> R.string.clone_unknown_content
    }
}

private fun buildClone(
    drive: Drive, account: String, source: String, target: String, links: List<SharedFolderLink>,
    duplicates: CloneDuplicateMode?, rules: DuplicateRules, zone: ZoneId
): ClonePlan {
    val from = drive.branch(source)
    val to = drive.branch(target)
    if (!from.first().folder || !to.first().folder) throw Problem(R.string.clone_folders)
    if (from.any { it.id == to.first().id } || to.any { it.id == from.first().id }) {
        throw Problem(R.string.clone_nested)
    }
    val steps = mutableListOf<CloneStep>()
    val groups = mutableListOf<CloneDuplicateGroup>()
    val visited = mutableSetOf(from.first().id)

    fun scan(sourceId: String, destination: Remote?, branch: List<Remote>, prefix: String) {
        protect(branch)
        drive.cloneAccess?.requireFolder(sourceId, target = false)
        if (destination != null) drive.cloneAccess?.requireFolder(destination.id, target = true)
        val items = drive.duplicateChildren(sourceId, rules)
        val children = destination?.let { drive.duplicateChildren(it.id, rules) }.orEmpty()
        val index = if (rules.custom) DuplicateIndex(rules, children.asSequence()
            .filterNot { it.folder || it.shortcut }.map(Remote::duplicateFile).toList(), zone) else null
        val matches = children.groupBy(Remote::name)
        val origins = children.filter { it.cloneSource != null }.groupBy(Remote::cloneSource)
        val names = items.asSequence().filterNot { it.shortcut }.groupBy(Remote::name)
        val reserved = names.keys.toMutableSet()
        val renamed = mutableMapOf<String, String>()
        val excluded = mutableSetOf<String>()
        for ((name, siblings) in names) {
            if (siblings.size < 2) continue
            val folders = siblings.filter { it.folder }
            if (folders.size > 1) throw Problem(R.string.clone_folder_name_conflict)
            val ordered = siblings.sortedBy { it.id }
            val owner = matches[name]?.singleOrNull()?.cloneSource
            val first = folders.singleOrNull() ?: ordered.firstOrNull { it.id == owner } ?: ordered.first()
            if (duplicates == null) groups += CloneDuplicateGroup(prefix + name, siblings.size)
            var suffix = 2
            for (item in ordered) {
                if (item.id == first.id) continue
                if (duplicates != CloneDuplicateMode.INCLUDE) {
                    excluded += item.id
                    continue
                }
                val end = stemEnd(name)
                while (true) {
                    val next = name.take(end) + " (" + suffix++ + ")" + name.drop(end)
                    if (next in reserved) continue
                    val present = matches[next].orEmpty()
                    if (present.isNotEmpty() && present.singleOrNull()?.cloneSource != item.id) continue
                    reserved += next
                    renamed[item.id] = next
                    break
                }
            }
        }
        for (item in items) {
            if (!visited.add(item.id) || item.parents != listOf(sourceId)) throw Problem(R.string.drive_bad_path)
            if (item.id == to.first().id) throw Problem(R.string.clone_nested)
            val path = prefix + item.name
            if (item.id in excluded) {
                steps += CloneStep(item.copy(modified = null), null, path, reason = R.string.clone_excluded_name)
                continue
            }
            val next = renamed[item.id] ?: item.name
            val existing = if (item.shortcut) null else matches[next]?.named(next)
            // Keep one copy even when a previous run succeeded and the copy was later renamed.
            if (!item.folder && !item.shortcut && origins[item.id].orEmpty().any { it.id != existing?.id }) {
                throw Problem(R.string.clone_already_copied)
            }
            val reason = when {
                existing == null || item.folder -> null
                existing.folder || existing.shortcut || existing.cloneSource != null && existing.cloneSource != item.id ->
                    throw Problem(R.string.clone_conflict)
                else -> existing.cloneContentReason(item)
            }
            val duplicate = if (existing == null && !item.folder && !item.shortcut) {
                index?.match(item.duplicateFile())?.name
            } else null
            steps += CloneStep(item.copy(modified = null), existing?.copy(modified = null), path, next, reason, duplicate)
            if (item.folder) {
                if (existing != null && !existing.folder) throw Problem(R.string.clone_conflict)
                scan(item.id, existing, listOf((existing ?: item).copy(modified = null)) + branch, "$path/")
            } else if (existing == null && !item.shortcut) {
                drive.cloneAccess?.requireCopy(item.id)
            }
        }
    }

    scan(from.first().id, to.first(), to, "")
    if (groups.isNotEmpty()) throw CloneDuplicateChoice(groups.toList())
    return ClonePlan(account, from, to, steps, links, duplicates, rules, zone)
}
