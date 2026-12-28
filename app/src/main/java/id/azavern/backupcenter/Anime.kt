package id.azavern.backupcenter

fun planAnime(
    drive: Drive,
    account: String,
    source: String,
    target: String,
    threshold: Double,
    movieKeyword: String,
    movieGroup: String,
    digitGroup: String
): DrivePlan {
    if (threshold !in 0.0..100.0) throw Problem(R.string.anime_plan_threshold)
    val groups = AnimeGroups(movieKeyword, movieGroup, digitGroup)
    return AnimeRequest(account, source, target, threshold, groups).preview(drive)
}

private data class AnimeMove(val file: Remote, val group: Remote, val destination: Remote)

private data class AnimePlan(
    val request: AnimeRequest,
    val source: List<Remote>,
    val target: List<Remote>,
    override val lines: List<PreviewLine>,
    val moves: List<AnimeMove>
) : DrivePlan {
    override val account get() = request.account
    override val title get() = target.first().name

    override fun apply(drive: WritableDrive): Int {
        if (moves.isEmpty()) return 0
        if (request.preview(drive) != this) changed()
        moves.forEachIndexed { index, (file, group, destination) ->
            if (index > 0) Thread.sleep(300)
            val from = drive.branch(file.id)
            val to = drive.branch(destination.id)
            protect(from)
            protect(to)
            if (from != listOf(file) + source || to != listOf(destination, group) + target) changed()
            if (drive.children(destination.id).named(file.name) != null) changed()
            val moved = drive.move(file.id, source.first().id, destination.id)
            if (moved.id != file.id || moved.name != file.name || moved.parents != listOf(destination.id)) changed()
        }
        return moves.size
    }
}

private data class AnimeRequest(
    val account: String,
    val source: String,
    val target: String,
    val threshold: Double,
    val groups: AnimeGroups
) {
    fun preview(drive: Drive): AnimePlan {
        val from = drive.branch(source)
        val to = drive.branch(target)
        if (!from.first().folder || !to.first().folder ||
            from.any { it.id == to.first().id } || to.any { it.id == from.first().id }
        ) throw Problem(R.string.anime_plan_paths)
        protect(from)
        protect(to)
        val folders = drive.children(to.first().id).filter { it.folder }.groupBy { it.name.trim().lowercase() }
        val titles = mutableMapOf<String, List<Remote>>()
        val names = mutableMapOf<String, MutableSet<String>>()
        val moves = mutableListOf<AnimeMove>()

        fun line(file: Remote): PreviewLine {
            fun skip(reason: Int) = PreviewLine(file.name, reason, skipped = true)
            if (file.folder) return skip(R.string.anime_plan_folder)
            if (file.shortcut) return skip(R.string.anime_plan_shortcut)
            val title = parseSourceFileName(file.name) ?: return skip(R.string.anime_plan_pattern)
            val key = groups.resolve(title) ?: return skip(R.string.anime_plan_initial)
            val matches = folders[key.lowercase()] ?: return skip(R.string.anime_plan_no_group)
            val group = matches.singleOrNull() ?: throw Problem(R.string.drive_ambiguous)
            val candidates = titles.getOrPut(group.id) { drive.children(group.id).filter { it.folder } }
            val scores = candidates.map { it to similarity(title, cleanFolderName(it.name)) }
            val best = scores.maxByOrNull { it.second } ?: return skip(R.string.anime_plan_no_titles)
            if (best.second <= threshold) return skip(R.string.anime_plan_low)
            if (scores.count { it.second == best.second } > 1) return skip(R.string.anime_plan_tie)
            val destination = best.first
            if (file.parents != listOf(from.first().id) || group.parents != listOf(to.first().id) ||
                destination.parents != listOf(group.id)
            ) throw Problem(R.string.drive_bad_path)
            protect(listOf(destination, group) + to)
            val reserved = names.getOrPut(destination.id) {
                drive.children(destination.id).mapTo(mutableSetOf()) { it.name }
            }
            if (!reserved.add(file.name)) return skip(R.string.anime_plan_duplicate)
            moves.add(AnimeMove(file, group, destination))
            return PreviewLine(file.name, R.string.anime_plan_move, "${group.name}/${destination.name}")
        }

        val lines = drive.children(from.first().id).map(::line)
        return AnimePlan(this, from, to, lines, moves)
    }
}
