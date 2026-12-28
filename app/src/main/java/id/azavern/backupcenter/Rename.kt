package id.azavern.backupcenter

fun planRename(
    drive: Drive,
    account: String,
    target: String,
    name: String?,
    find: String = "",
    replace: String = ""
): DrivePlan {
    if (name != null) {
        if (find.isNotEmpty() || replace.isNotEmpty()) throw Problem(R.string.rename_modes)
        requireRenameText(name)
    } else {
        requireRenameText(find)
        if (replace.hasControl()) throw Problem(R.string.rename_invalid)
        if (find == replace) throw Problem(R.string.rename_identical)
    }
    return RenameRequest(account, target, name, find, replace).preview(drive)
}

private fun String.hasControl() = any { it.code < 32 || it.code == 127 }

private fun requireRenameText(text: String) {
    if (text.isBlank() || text.hasControl()) throw Problem(R.string.rename_invalid)
}

private data class RenameStep(val item: Remote, val parents: List<Remote>, val next: String)

private data class RenamePlan(
    val request: RenameRequest,
    override val title: String,
    override val lines: List<PreviewLine>,
    val changes: List<RenameStep>
) : DrivePlan {
    override val account get() = request.account

    override fun apply(drive: WritableDrive): Int {
        if (changes.isEmpty()) return 0
        if (request.preview(drive) != this) changed()
        changes.forEachIndexed { index, step ->
            if (index != 0) Thread.sleep(300)
            val branch = drive.branch(step.item.id)
            protect(branch)
            if (branch.first() != step.item || branch.drop(1) != step.parents) changed()
            if (drive.children(step.parents.first().id).named(step.next) != null) changed()
            val result = drive.rename(step.item.id, step.next)
            if (result.id != step.item.id || result.name != step.next) changed()
        }
        return changes.size
    }
}

private data class RenameRequest(
    val account: String,
    val target: String,
    val name: String?,
    val find: String,
    val replace: String
) {
    fun preview(drive: Drive): RenamePlan {
        val branch = drive.branch(target)
        val item = branch.first()
        if (item.id == "root" || item.shortcut || branch.size < 2) throw Problem(R.string.rename_target)
        protect(branch)
        if (name == null) {
            if (!item.folder) throw Problem(R.string.rename_folder_only)
            return recursive(drive, branch)
        }
        val parents = branch.drop(1)
        val parent = parents.first()
        if (item.folder) {
            if (item.name == "Nihilism" || item.name == "BACKUP-CENTER" && parent.name == "Nihilism") {
                throw Problem(R.string.drive_protected)
            }
            protect(listOf(item.copy(name = name)) + parents)
        }
        val sibling = drive.children(parent.id).named(name)
        if (sibling != null && sibling.id != item.id) throw Problem(R.string.rename_collision)
        if (name == item.name) {
            val line = PreviewLine(item.name, R.string.rename_unchanged, skipped = true)
            return RenamePlan(this, parent.name, listOf(line), emptyList())
        }
        val step = RenameStep(item, parents, name)
        val line = PreviewLine(item.name, R.string.rename_to, name)
        return RenamePlan(this, parent.name, listOf(line), listOf(step))
    }

    private fun recursive(drive: Drive, root: List<Remote>): RenamePlan {
        val lines = mutableListOf<PreviewLine>()
        val changes = mutableListOf<RenameStep>()
        val visited = mutableSetOf<String>()
        val folders = ArrayDeque<List<Remote>>()
        folders.addLast(root)
        while (folders.isNotEmpty()) {
            val parents = folders.removeLast()
            val folder = parents.first()
            if (!visited.add(folder.id)) throw Problem(R.string.drive_bad_path)
            protect(parents)
            val prefix = parents.take(parents.size - root.size).asReversed()
                .joinToString("") { it.name + "/" }
            val items = drive.children(folder.id)
            val names = mutableMapOf<String, Int>()
            val firstStep = changes.size
            for (item in items) {
                if (item.parents != listOf(folder.id)) throw Problem(R.string.drive_bad_path)
                val next = if (item.folder || item.shortcut) item.name else item.name.replace(find, replace)
                names[next] = (names[next] ?: 0) + 1
                val path = prefix + item.name
                if (next != item.name) {
                    requireRenameText(next)
                    changes.add(RenameStep(item, parents, next))
                    lines.add(PreviewLine(path, R.string.rename_to, next))
                } else {
                    val reason = when {
                        item.shortcut -> R.string.rename_skip_shortcut
                        item.folder -> R.string.rename_skip_folder
                        else -> R.string.rename_no_match
                    }
                    lines.add(PreviewLine(path, reason, skipped = true))
                }
            }
            if (changes.subList(firstStep, changes.size).any { names[it.next] != 1 }) {
                throw Problem(R.string.rename_collision)
            }
            for (item in items.asReversed()) {
                if (item.folder) folders.addLast(listOf(item) + parents)
            }
        }
        return RenamePlan(this, root.first().name, lines, changes)
    }
}
