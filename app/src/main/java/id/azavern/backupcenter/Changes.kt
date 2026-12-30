package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject

interface DrivePlan : Plan {
    fun apply(drive: WritableDrive): Int
}

interface WritableDrive : Drive {
    fun rename(id: String, name: String): Remote
    fun create(parent: String, name: String): Remote
    fun copy(id: String, parent: String, name: String): Remote
    fun move(id: String, from: String, to: String): Remote
    fun renameAndMove(id: String, from: String, to: String, name: String): Remote
}

class Changes(private val drive: GoogleDrive) : WritableDrive, Drive by drive {
    override fun rename(id: String, name: String): Remote =
        drive.write("files/" + checkedDriveId(id), JSONObject().put("name", name), patch = true)
            .also { if (it.id != id || it.name != name) changed() }

    override fun create(parent: String, name: String) = drive.createFolder(parent, name)

    override fun copy(id: String, parent: String, name: String): Remote {
        val body = JSONObject().put("name", name)
            .put("parents", JSONArray().put(checkedDriveId(parent)))
            .put("appProperties", JSONObject().put("cloneSource", checkedDriveId(id)))
        val result = drive.write("files/$id/copy", body)
        if (result.name != name || result.parents != listOf(parent) || result.cloneSource != id) changed()
        return result
    }

    override fun move(id: String, from: String, to: String): Remote = relocate(id, from, to, null)

    override fun renameAndMove(id: String, from: String, to: String, name: String): Remote =
        relocate(id, from, to, name)

    // Keep the visible name and its destination together even if a later item fails.
    private fun relocate(id: String, from: String, to: String, name: String?): Remote {
        val params = mapOf("addParents" to checkedDriveId(to), "removeParents" to checkedDriveId(from))
        val body = JSONObject()
        if (name != null) body.put("name", name)
        return drive.write("files/" + checkedDriveId(id), body, params, patch = true)
            .also { if (it.id != id || it.parents != listOf(to) || (name != null && it.name != name)) changed() }
    }
}

enum class Tool(val title: Int, val subtitle: Int, val icon: Int) {
    RENAME(R.string.tool_rename, R.string.tool_rename_hint, R.drawable.ic_rename),
    CLONE(R.string.tool_clone, R.string.tool_clone_hint, R.drawable.ic_copy),
    ANIME(R.string.tool_anime, R.string.tool_anime_hint, R.drawable.ic_anime)
}

data class ToolForm(
    val type: Tool,
    val source: Remote? = null,
    val target: Remote? = null,
    val recursive: Boolean = true,
    val renameMode: RenameMode = RenameMode.ONE,
    val scope: RenameScope = RenameScope.FILES,
    val pattern: NamePattern = NamePattern(),
    val grouping: Grouping = Grouping.TYPE,
    val renameOnMove: Boolean = false,
    val name: String = "",
    val find: String = "",
    val replacement: String = "",
    val threshold: String = "90",
    val movie: String = "Movie",
    val group: String = "Anime Movie",
    val digits: String = "Anime 0-9",
    val sharedInput: SharedFolderInput? = null
) {
    val ready: Boolean get() = source != null && when (type) {
        Tool.RENAME -> when (renameMode) {
            RenameMode.ONE -> name.isNotBlank()
            RenameMode.REPLACE -> source.folder && find.isNotBlank()
            RenameMode.PATTERN -> source.folder
        }
        Tool.CLONE -> target != null
        Tool.ANIME -> target != null && (grouping != Grouping.ANIME ||
            movie.isNotBlank() && group.isNotBlank() && digits.isNotBlank() && threshold.isNotBlank())
    }

    fun withRenameMode(mode: RenameMode): ToolForm {
        val next = source?.takeIf { mode == RenameMode.ONE || it.folder }
        return copy(renameMode = mode, source = next, name = if (next == null) "" else name)
    }

    fun plan(drive: Drive, account: String): DrivePlan {
        val origin = source ?: changed()
        if (type != Tool.CLONE && (drive.get(origin.id) != origin || target?.let { drive.get(it.id) != it } == true)) changed()
        return when (type) {
            Tool.RENAME -> when (renameMode) {
                RenameMode.ONE -> planRename(drive, account, origin.id, name)
                RenameMode.REPLACE -> planRename(drive, account, origin.id, null, find, replacement, recursive, scope)
                RenameMode.PATTERN -> planRename(drive, account, origin.id, null,
                    recursive = recursive, scope = scope, pattern = pattern)
            }
            Tool.CLONE -> planClone(drive, account, origin, target ?: changed())
            Tool.ANIME -> {
                val destination = target?.id ?: changed()
                val naming = pattern.takeIf { renameOnMove }
                if (grouping == Grouping.ANIME) planAnime(drive, account, origin.id, destination,
                    threshold.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                        ?: throw Problem(R.string.tool_score_error), movie, group, digits, naming)
                else planOrganize(drive, account, origin.id, destination, grouping, naming)
            }
        }
    }
}

data class Outcome(val plan: Plan, val count: Int, val error: Int? = null, val advice: RetryAdvice? = null)

fun Operations.perform(plan: DrivePlan): Outcome {
    val drive = Changes(drive(plan.account))
    var done = 0
    val recorded = object : WritableDrive, Drive by drive {
        override fun rename(id: String, name: String) = drive.rename(id, name).also { done++ }
        override fun renameAndMove(id: String, from: String, to: String, name: String) =
            drive.renameAndMove(id, from, to, name).also { done++ }
        override fun move(id: String, from: String, to: String) = drive.move(id, from, to).also { done++ }
        override fun copy(id: String, parent: String, name: String) = drive.copy(id, parent, name).also { done++ }
        override fun create(parent: String, name: String) = drive.create(parent, name).also { done++ }
    }
    return try {
        Outcome(plan, plan.apply(recorded))
    } catch (e: Exception) {
        Outcome(plan, done, e.userMessage(), e.adviceOrNull)
    }
}
