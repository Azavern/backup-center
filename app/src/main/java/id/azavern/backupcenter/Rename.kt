package id.azavern.backupcenter

fun planRename(
    drive: Drive,
    account: String,
    target: String,
    name: String?,
    find: String = "",
    replace: String = "",
    recursive: Boolean = true,
    scope: RenameScope = RenameScope.FILES,
    pattern: NamePattern? = null,
    rules: DuplicateRules = DuplicateRules()
): DrivePlan {
    if (pattern != null) {
        if (name != null || find.isNotEmpty() || replace.isNotEmpty()) throw Problem(R.string.rename_modes)
        pattern.validate()
    } else if (name != null) {
        if (find.isNotEmpty() || replace.isNotEmpty()) throw Problem(R.string.rename_modes)
        requireRenameText(name)
    } else {
        requireRenameText(find)
        if (replace.hasControl()) throw Problem(R.string.rename_invalid)
        if (find == replace) throw Problem(R.string.rename_identical)
    }
    return RenameRequest(account, target, name, find, replace, recursive, scope, pattern, rules).preview(drive)
}

private fun String.hasControl() = any { it.code < 32 || it.code == 127 }

private fun requireRenameText(text: String) {
    if (text.isBlank() || text.hasControl()) throw Problem(R.string.rename_invalid)
}

private fun validateFolderName(item: Remote, parents: List<Remote>, next: String) {
    val underArchiveParent = parents.first().name == "Nihilism"
    if (listOf(item.name, next).any { it == "Nihilism" || it == "BACKUP-CENTER" && underArchiveParent })
        throw Problem(R.string.drive_protected)
    protect(listOf(item.copy(name = next)) + parents)
}

private data class RenameStep(val item: Remote, val parents: List<Remote>, val next: String)

private data class RenamePlan(
    val request: RenameRequest,
    override val title: String,
    override val lines: List<PreviewLine>,
    val changes: List<RenameStep>
) : ParallelToolPlan {
    override val account get() = request.account
    override val parallelFiles = changes.count { !it.item.folder }

    override fun execute(drive: ToolRun): Int {
        if (changes.isEmpty()) return 0
        if (request.preview(drive) != this) changed()
        drive.forEach(changes, { it.item.folder }) { step ->
            val branch = drive.branch(step.item.id)
            protect(branch)
            if (branch.first() != step.item || branch.drop(1) != step.parents) changed()
            if (drive.childNamed(step.parents.first().id, step.next) != null) changed()
            val result = drive.rename(step.item.id, step.next)
            if (result.id != step.item.id || result.name != step.next || result.parents != step.item.parents) changed()
        }
        return changes.size
    }
}

private data class RenameRequest(
    val account: String,
    val target: String,
    val name: String?,
    val find: String,
    val replace: String,
    val recursive: Boolean,
    val scope: RenameScope,
    val pattern: NamePattern?,
    val rules: DuplicateRules
) {
    fun preview(drive: Drive): RenamePlan {
        val branch = drive.branch(target)
        val item = branch.first()
        if (item.id == "root" || item.shortcut || branch.size < 2) throw Problem(R.string.rename_target)
        protect(branch)
        if (name == null) {
            if (!item.folder) throw Problem(R.string.rename_folder_only)
            return bulk(drive, branch)
        }
        val parents = branch.drop(1)
        val parent = parents.first()
        if (item.folder) validateFolderName(item, parents, name)
        val sibling = drive.childNamed(parent.id, name)
        if (sibling != null && sibling.id != item.id) throw Problem(R.string.rename_collision)
        if (name == item.name) {
            val line = PreviewLine(item.name, R.string.rename_unchanged, skipped = true)
            return RenamePlan(this, parent.name, listOf(line), emptyList())
        }
        val step = RenameStep(item, parents, name)
        val possible = if (rules.custom && !item.folder) {
            val siblings = drive.duplicateChildren(parent.id, rules).fileMetadata()
            siblings[item.id]?.let { DuplicateIndex(rules, siblings.values.toList()).match(it)?.name }
        } else null
        val line = PreviewLine(item.name, R.string.rename_to, name, duplicate = possible)
        return RenamePlan(this, parent.name, listOf(line), listOf(step))
    }

    private fun bulk(drive: Drive, root: List<Remote>): RenamePlan {
        val lines = mutableListOf<PreviewLine>()
        val changes = mutableListOf<RenameStep>()
        val visited = mutableSetOf(root.first().id)
        val folders = ArrayDeque<List<Remote>>()
        var serial = 0
        folders.addLast(root)
        while (folders.isNotEmpty()) {
            val parents = folders.removeLast()
            val folder = parents.first()
            protect(parents)
            val prefix = parents.take(parents.size - root.size).asReversed()
                .joinToString("") { it.name + "/" }
            val items = drive.duplicateChildren(folder.id, rules).inNamingOrder()
            val metadata = if (rules.custom) items.fileMetadata() else emptyMap()
            val duplicates = if (rules.custom) DuplicateIndex(rules, metadata.values.toList()) else null
            // Never depend on another change freeing up a name at just the right time.
            val names = items.mapTo(mutableSetOf()) { it.name }
            for (item in items) {
                if (!visited.add(item.id) || item.parents != listOf(folder.id)) throw Problem(R.string.drive_bad_path)
                val eligible = !item.shortcut && when (scope) {
                    RenameScope.FILES -> !item.folder
                    RenameScope.FOLDERS -> item.folder
                    RenameScope.BOTH -> true
                }
                val matching = pattern?.matches(item.name, item.folder) != false
                val next = when {
                    !eligible || !matching -> item.name
                    pattern == null -> item.name.replace(find, replace)
                    else -> pattern.render(item.name, item.folder, serial++)
                }
                val path = prefix + item.name
                if (next != item.name) {
                    requireRenameText(next)
                    if (item.folder) validateFolderName(item, parents, next)
                    if (!names.add(next)) throw Problem(R.string.rename_collision)
                    changes.add(RenameStep(item.copy(modified = null), parents, next))
                    val possible = metadata[item.id]?.let { duplicates?.match(it)?.name }
                    lines.add(PreviewLine(path, R.string.rename_to, next, duplicate = possible))
                } else {
                    val reason = when {
                        item.shortcut -> R.string.rename_skip_shortcut
                        !eligible && item.folder && recursive -> R.string.rename_skip_folder
                        !eligible -> R.string.naming_skipped_type
                        !matching -> R.string.rename_no_match
                        pattern != null -> R.string.rename_unchanged
                        else -> R.string.rename_no_match
                    }
                    lines.add(PreviewLine(path, reason, skipped = true))
                }
            }
            if (recursive) for (item in items.asReversed()) {
                if (item.folder) folders.addLast(listOf(item.copy(modified = null)) + parents)
            }
        }
        // Rename descendants first so every parent path still matches the preview at execution.
        return RenamePlan(this, root.first().name, lines, changes.sortedByDescending { it.parents.size })
    }

    private fun List<Remote>.fileMetadata() =
        filterNot { it.folder || it.shortcut }.associate { it.id to it.duplicateFile() }
}
