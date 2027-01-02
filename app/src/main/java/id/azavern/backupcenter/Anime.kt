package id.azavern.backupcenter

fun planAnime(
    drive: Drive,
    account: String,
    source: String,
    target: String,
    threshold: Double,
    movieKeyword: String,
    movieGroup: String,
    digitGroup: String,
    pattern: NamePattern? = null,
    rules: DuplicateRules = DuplicateRules()
): DrivePlan {
    if (threshold !in 0.0..100.0) throw Problem(R.string.anime_plan_threshold)
    val groups = AnimeGroups(movieKeyword, movieGroup, digitGroup)
    return OrganizerRequest(account, source, target, Grouping.ANIME, pattern, groups, threshold, rules).preview(drive)
}

internal fun planOrganize(
    drive: Drive, account: String, source: String, target: String, grouping: Grouping, pattern: NamePattern?,
    rules: DuplicateRules = DuplicateRules()
): DrivePlan {
    require(grouping != Grouping.ANIME)
    return OrganizerRequest(account, source, target, grouping, pattern, rules = rules).preview(drive)
}

private data class Route(val directory: Remote, val group: Remote? = null) {
    val create get() = directory.id.isEmpty()
    val path get() = if (group != null) "${group.name}/${directory.name}" else directory.name
    fun parents(target: List<Remote>) = if (group != null) listOf(group) + target else target
}

private sealed interface OrganizerStep
private data class PrepareFolder(val route: Route, val first: Remote) : OrganizerStep
private data class FileMove(val file: Remote, val route: Route, val next: String) : OrganizerStep

private data class OrganizerPlan(
    val request: OrganizerRequest,
    val source: List<Remote>,
    val target: List<Remote>,
    override val lines: List<PreviewLine>,
    val steps: List<OrganizerStep>
) : ParallelToolPlan {
    override val account get() = request.account
    override val title get() = target.first().name
    override val parallelFiles = steps.count { it is FileMove }

    override fun execute(drive: ToolRun): Int {
        if (steps.isEmpty()) return 0
        if (request.preview(drive) != this) changed()
        // Only the owner creates folders, after all prior workers have drained.
        // Files never race to resolve a missing route or assign a sequence number.
        val created = mutableMapOf<Route, Remote>()
        drive.forEach(steps, { it is PrepareFolder }) { step ->
            if (step is PrepareFolder) {
                val route = step.route
                val parent = target.first().id
                if (route in created || drive.branch(step.first.id) != listOf(step.first) + source ||
                    drive.branch(parent) != target) changed()
                protect(listOf(route.directory) + target)
                if (drive.children(parent).any { it.name.trim().equals(route.path, ignoreCase = true) }) changed()
                val folder = drive.create(parent, route.path)
                if (!folder.folder || folder.id.isBlank() || folder.name != route.path ||
                    folder.parents != listOf(parent)) changed()
                created[route] = folder
                return@forEach
            }
            val (file, route, next) = step as FileMove
            val from = drive.branch(file.id)
            protect(from)
            if (from != listOf(file) + source) changed()
            val destination = if (route.create) created.getValue(route) else route.directory
            val to = drive.branch(destination.id)
            protect(to)
            if (to != listOf(destination) + route.parents(target)) changed()
            if (drive.childNamed(destination.id, next) != null) changed()
            val moved = if (next == file.name) drive.move(file.id, source.first().id, destination.id)
                else drive.renameAndMove(file.id, source.first().id, destination.id, next)
            if (moved.id != file.id || moved.name != next || moved.parents != listOf(destination.id)) changed()
        }
        return steps.size
    }
}

private data class OrganizerRequest(
    val account: String,
    val source: String,
    val target: String,
    val grouping: Grouping,
    val pattern: NamePattern?,
    val groups: AnimeGroups? = null,
    val threshold: Double = 90.0,
    val rules: DuplicateRules = DuplicateRules()
) {
    fun preview(drive: Drive): OrganizerPlan {
        pattern?.validate()
        val from = drive.branch(source)
        val to = drive.branch(target)
        if (!from.first().folder || !to.first().folder ||
            from.any { it.id == to.first().id } || to.any { it.id == from.first().id }
        ) throw Problem(R.string.anime_plan_paths)
        protect(from)
        protect(to)
        val folders = drive.children(to.first().id).filter { groups == null || it.folder }
            .groupBy { it.name.trim().lowercase() }
        val titles = mutableMapOf<String, List<Remote>>()
        val names = mutableMapOf<Route, MutableSet<String>>()
        val duplicates = mutableMapOf<Route, DuplicateIndex>()
        val steps = mutableListOf<OrganizerStep>()
        val lines = mutableListOf<PreviewLine>()
        var serial = 0

        fun line(file: Remote): PreviewLine {
            fun skip(reason: Int) = PreviewLine(file.name, reason, skipped = true)
            if (file.folder) return skip(R.string.anime_plan_folder)
            if (file.shortcut) return skip(R.string.anime_plan_shortcut)
            if (file.parents != listOf(from.first().id)) throw Problem(R.string.drive_bad_path)
            // Resolve from the original name before generating any new label or sequence.
            val route = if (groups == null) {
                val key = groupLabel(file, grouping)
                val matches = folders[key.lowercase()].orEmpty()
                if (matches.size > 1) throw Problem(R.string.drive_ambiguous)
                val group = matches.singleOrNull() ?: Remote("", key, FOLDER, listOf(to.first().id))
                if (!group.folder) return skip(R.string.organize_blocked)
                Route(group)
            } else {
                val title = parseSourceFileName(file.name) ?: return skip(R.string.anime_plan_pattern)
                val key = groups.resolve(title) ?: return skip(R.string.anime_plan_initial)
                val matches = folders[key.lowercase()]
                    ?: groups.resolve(title, legacy = true)?.let { folders[it.lowercase()] }
                    ?: return skip(R.string.anime_plan_no_group)
                val group = matches.singleOrNull() ?: throw Problem(R.string.drive_ambiguous)
                val candidates = titles.getOrPut(group.id) { drive.children(group.id).filter { it.folder } }
                val scores = candidates.map { it to similarity(title, cleanFolderName(it.name)) }
                val best = scores.maxByOrNull { it.second } ?: return skip(R.string.anime_plan_no_titles)
                if (best.second <= threshold) return skip(R.string.anime_plan_low)
                if (scores.count { it.second == best.second } > 1) return skip(R.string.anime_plan_tie)
                Route(best.first, group)
            }
            val destination = route.directory
            val parents = route.parents(to)
            if (destination.parents != listOf(parents.first().id) ||
                route.group?.let { it.parents != listOf(to.first().id) } == true
            ) throw Problem(R.string.drive_bad_path)
            protect(listOf(destination) + parents)
            val next = pattern?.render(file.name, false, serial++) ?: file.name
            val normalized = file.copy(modified = null)
            val reserved = names.getOrPut(route) {
                if (route.create) {
                    steps.add(PrepareFolder(route, normalized))
                    lines.add(PreviewLine(route.path, R.string.create_folder))
                    mutableSetOf()
                } else {
                    val children = drive.duplicateChildren(destination.id, rules)
                    if (rules.custom) duplicates[route] = DuplicateIndex(rules,
                        children.filterNot { it.folder || it.shortcut }.map(Remote::duplicateFile))
                    children.mapTo(mutableSetOf()) { it.name }
                }
            }
            if (!reserved.add(next)) return skip(R.string.anime_plan_duplicate)
            steps.add(FileMove(normalized, route, next))
            val possible = duplicates[route]?.match(file.duplicateFile())?.name
            return if (file.name == next) PreviewLine(file.name, R.string.anime_plan_move, route.path, duplicate = possible)
                else PreviewLine(file.name, R.string.organize_rename_move, "${route.path}/$next", duplicate = possible)
        }

        val children = drive.duplicateChildren(from.first().id, rules)
        val seen = mutableSetOf<String>()
        if (children.any { !seen.add(it.id) }) throw Problem(R.string.drive_incomplete_list)
        val ordered = if (pattern == null) children else children.inNamingOrder()
        for (item in ordered) lines.add(line(item))
        return OrganizerPlan(this, from, to, lines, steps)
    }
}

// These stable names identify real folders in Drive, regardless of the device's language.
private val extensionPattern = Regex("[A-Za-z0-9]{1,16}")
private fun groupLabel(file: Remote, grouping: Grouping): String {
    val extension = file.name.drop(stemEnd(file.name)).removePrefix(".").lowercase()
    if (grouping == Grouping.EXTENSION) return when {
        extension.isEmpty() -> "Tanpa ekstensi"
        extension.matches(extensionPattern) -> extension.uppercase()
        else -> "Lainnya"
    }
    return when (file.mime.substringBefore('/')) {
        "image" -> "Gambar"
        "audio" -> "Audio"
        "video" -> "Video"
        "text" -> "Dokumen"
        else -> when (extension) {
            "png", "jpg", "jpeg", "webp", "gif", "heic", "heif", "avif", "svg" -> "Gambar"
            "mp3", "wav", "aac", "m4a", "opus", "ogg", "flac" -> "Audio"
            "mp4", "mkv", "webm", "mov", "avi", "m4v" -> "Video"
            "zip", "7z", "rar", "tar", "gz", "xz" -> "Arsip"
            "pdf", "doc", "docx", "txt", "xlsx", "xls", "ppt", "pptx", "odt", "csv", "md" -> "Dokumen"
            else -> if (file.mime.startsWith("application/vnd.google-apps.") || file.mime == "application/pdf")
                "Dokumen" else "Lainnya"
        }
    }
}
