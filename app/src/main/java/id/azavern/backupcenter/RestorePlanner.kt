package id.azavern.backupcenter

import java.io.InputStream
import java.security.MessageDigest

internal enum class RestoreAction(val label: Int) {
    DOWNLOAD(R.string.restore_plan_download),
    CREATE(R.string.create_folder),
    REUSE(R.string.reuse_folder),
    IDENTICAL(R.string.restore_plan_identical),
    CONFLICT(R.string.restore_plan_conflict),
    UNSUPPORTED(R.string.restore_plan_unsupported)
}

internal data class RestoreStep(
    val item: Remote,
    val path: List<String>,
    val action: RestoreAction,
    val existing: Local? = null,
    val label: Int = action.label,
    val duplicate: String? = null
)

private data class RestoreLevel(
    val sources: List<Remote>,
    val parent: String?,
    val destination: Local?,
    val path: List<String>
)

/** Scan only the selected Drive branches and corresponding local folders. No media requests. */
internal fun planRestore(
    drive: Drive,
    storage: RestoreStorage,
    sources: List<Remote>,
    target: Local,
    contentsOnly: Boolean,
    rules: DuplicateRules = DuplicateRules(),
    checkpoint: () -> Unit = ::checkUploadActive
): List<RestoreStep> {
    checkpoint()
    if (!target.folder) throw Problem(R.string.local_type_error)
    if (sources.isEmpty() || contentsOnly && sources.singleOrNull()?.folder != true) {
        throw Problem(R.string.restore_plan_selection)
    }
    storage.check(target)
    val seenLocal = mutableSetOf(target.uri)
    val seenRemote = mutableSetOf<String>()
    val steps = mutableListOf<RestoreStep>()
    var required = 0L

    fun register(item: Remote, parent: String?) {
        if (item.id == "root" || item.parents.size != 1 || item.id == item.parents.single() ||
            parent != null && item.parents.single() != parent
        ) throw Problem(R.string.drive_bad_path)
        if (!seenRemote.add(item.id)) throw Problem(R.string.restore_plan_overlap)
    }

    val walk = DeepRecursiveFunction<RestoreLevel, Unit> { level ->
        checkpoint()
        val counts = level.sources.groupingBy { restoreNameKey(it.name) }.eachCount()
        val children = level.destination?.let { storage.children(it) }.orEmpty()
        val matches = children.groupBy {
            if (!seenLocal.add(it.uri)) throw Problem(R.string.local_ambiguous)
            restoreNameKey(it.name)
        }
        val duplicates = if (rules.custom && !rules.name && children.isNotEmpty()) {
            val downloads = level.sources.filter { item ->
                val key = restoreNameKey(item.name)
                !item.folder && item.restoreIssue() == null && counts[key] == 1 && key !in matches
            }
            restoreDuplicates(rules, downloads, children, storage, checkpoint)
        } else null
        for (item in level.sources) {
            checkpoint()
            register(item, level.parent)
            val path = level.path + item.name
            val key = restoreNameKey(item.name)
            val candidates = matches[key].orEmpty()
            val local = candidates.singleOrNull()
            val reason = item.restoreIssue()
            val action = when {
                reason != null -> RestoreAction.UNSUPPORTED
                counts[key] != 1 || candidates.size > 1 -> RestoreAction.CONFLICT
                local != null && (local.name != item.name || local.folder != item.folder) -> RestoreAction.CONFLICT
                item.folder -> if (local == null) RestoreAction.CREATE else RestoreAction.REUSE
                local == null -> RestoreAction.DOWNLOAD
                local.size >= 0 && local.size != item.size -> RestoreAction.CONFLICT
                storage.open(local).use { item.restoredContentMatches(it, checkpoint) } -> RestoreAction.IDENTICAL
                else -> RestoreAction.CONFLICT
            }
            val label = when {
                reason != null -> reason
                action == RestoreAction.CONFLICT && counts[key] == 1 && local != null && local.name == item.name ->
                    if (local.folder != item.folder) R.string.local_type_conflict else R.string.restore_plan_different
                action == RestoreAction.DOWNLOAD &&
                    (item.mime == "application/zip" || item.name.endsWith(".zip", ignoreCase = true)) ->
                    R.string.restore_plan_zip
                else -> action.label
            }
            val duplicate = if (action == RestoreAction.DOWNLOAD) duplicates?.match(item.duplicateFile())?.name
                else null
            steps += RestoreStep(item.copy(modified = null), path, action, local, label, duplicate)
            if (action == RestoreAction.CREATE || action == RestoreAction.REUSE) {
                checkpoint()
                callRecursive(RestoreLevel(drive.children(item.id), item.id, local, path))
            } else if (action == RestoreAction.DOWNLOAD) {
                val size = checkNotNull(item.size)
                if (size > Long.MAX_VALUE - required) throw Problem(R.string.restore_plan_space)
                required += size
            }
        }
    }
    if (contentsOnly) {
        val root = sources.single()
        register(root, null)
        walk(RestoreLevel(drive.children(root.id), root.id, target, emptyList()))
    } else {
        walk(RestoreLevel(sources, null, target, emptyList()))
    }
    if (required > 0 && required > (storage.freeBytes(target) ?: Long.MAX_VALUE)) {
        throw Problem(R.string.restore_plan_space)
    }
    return steps
}

private fun restoreDuplicates(
    rules: DuplicateRules, downloads: List<Remote>, children: List<Local>, storage: RestoreStorage,
    checkpoint: () -> Unit
): DuplicateIndex? {
    if (downloads.isEmpty()) return null
    val metadataRules = rules.copy(checksum = false)
    val metadata = if (rules.checksum && metadataRules.valid)
        DuplicateIndex(metadataRules, downloads.map(Remote::duplicateFile)) else null
    val candidates = children.mapNotNull { child ->
        checkpoint()
        if (child.folder || rules.checksum && child.size < 0L) return@mapNotNull null
        val details = child.duplicateFile(false, storage::open)
        if (!rules.checksum) details
        else if (metadata != null && metadata.match(details) == null) null
        else try {
            child.duplicateFile(true, storage::open)
        } catch (_: Problem) {
            null
        }
    }
    return DuplicateIndex(rules, candidates)
}

private fun Remote.restoreIssue(): Int? = when {
    !canRestoreName(name) -> R.string.restore_plan_name
    folder -> null
    shortcut -> R.string.restore_plan_shortcut
    mime.startsWith("application/vnd.google-apps.") -> R.string.restore_network_format
    canDownload != true -> R.string.restore_network_denied
    size == null || size < 0 || sha256 == null && md5 == null -> R.string.restore_plan_unverified
    else -> null
}

/** The caller owns the stream. Never fall back to MD5 after a SHA-256 mismatch. */
internal fun Remote.restoredContentMatches(
    input: InputStream,
    checkpoint: () -> Unit = ::checkUploadActive
): Boolean {
    val length = size ?: return false
    val expected = sha256 ?: md5 ?: return false
    val digest = MessageDigest.getInstance(if (sha256 != null) "SHA-256" else "MD5")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    while (true) {
        checkpoint()
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0 || read > length - bytes) return false
        digest.update(buffer, 0, read)
        bytes += read
    }
    return bytes == length && digest.digest().toHexString().equals(expected, ignoreCase = true)
}
