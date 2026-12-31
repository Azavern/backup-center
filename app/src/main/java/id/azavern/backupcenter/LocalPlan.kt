package id.azavern.backupcenter

data class UploadItem(
    val local: Local,
    val existing: Remote?,
    val nested: List<UploadItem> = emptyList()
)

fun planUpload(drive: Drive, target: String, items: List<Local>): List<UploadItem> {
    val destination = drive.branch(target)
    if (!destination.first().folder) throw Problem(R.string.local_target_error)
    protect(destination)
    val localUris = mutableSetOf<String>()
    val remoteIds = mutableSetOf<String>()

    fun plan(level: List<Local>, parent: Remote?, branch: List<Remote>): List<UploadItem> {
        val byName = parent?.let { drive.children(it.id).groupBy(Remote::name) }.orEmpty()
        val names = mutableSetOf<String>()
        return level.map { item ->
            requireLocalName(item.name)
            if (!names.add(item.name) || !localUris.add(item.uri)) throw Problem(R.string.local_ambiguous)
            val match = byName[item.name]?.named(item.name)
            if (match != null) {
                if (match.folder != item.folder || match.shortcut) throw Problem(R.string.local_type_conflict)
                if (!remoteIds.add(match.id) || match.parents != listOf(parent?.id) || branch.any { it.id == match.id }) {
                    throw Problem(R.string.drive_bad_path)
                }
                if (!item.folder && match.size != null && match.size != item.size) {
                    throw Problem(R.string.local_size_conflict)
                }
            }
            if (item.folder) {
                val nestedBranch = listOf(match ?: Remote("", item.name, FOLDER)) + branch
                protect(nestedBranch)
                UploadItem(item, match, plan(item.children, match, nestedBranch))
            } else {
                UploadItem(item, match)
            }
        }
    }

    return plan(items, destination.first(), destination)
}
