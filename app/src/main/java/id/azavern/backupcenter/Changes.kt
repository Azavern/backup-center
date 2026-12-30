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

    override fun move(id: String, from: String, to: String): Remote {
        val params = mapOf("addParents" to checkedDriveId(to), "removeParents" to checkedDriveId(from))
        return drive.write("files/" + checkedDriveId(id), JSONObject(), params, patch = true)
            .also { if (it.id != id || it.parents != listOf(to)) changed() }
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
    val recursive: Boolean = false,
    val name: String = "",
    val find: String = "",
    val replacement: String = "",
    val threshold: String = "90",
    val movie: String = "Movie",
    val group: String = "Anime Movie",
    val digits: String = "Anime 0-9"
) {
    val ready: Boolean get() = source != null && when (type) {
        Tool.RENAME -> if (recursive) source.folder && find.isNotBlank() else name.isNotBlank()
        Tool.CLONE -> target != null
        Tool.ANIME -> target != null && movie.isNotBlank() && group.isNotBlank() && digits.isNotBlank() && threshold.isNotBlank()
    }

    fun plan(drive: Drive, account: String): DrivePlan {
        val origin = source ?: changed()
        if (drive.get(origin.id) != origin || target?.let { drive.get(it.id) != it } == true) changed()
        return when (type) {
            Tool.RENAME -> if (recursive) planRename(drive, account, origin.id, null, find, replacement)
                else planRename(drive, account, origin.id, name)
            Tool.CLONE -> planClone(drive, account, origin.id, target?.id ?: changed())
            Tool.ANIME -> planAnime(drive, account, origin.id, target?.id ?: changed(),
                threshold.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                    ?: throw Problem(R.string.tool_score_error), movie, group, digits)
        }
    }
}

data class Outcome(val plan: Plan, val count: Int, val error: Int? = null, val advice: RetryAdvice? = null)

fun Operations.perform(plan: DrivePlan): Outcome {
    val drive = Changes(drive(plan.account))
    var done = 0
    val recorded = object : WritableDrive, Drive by drive {
        override fun rename(id: String, name: String) = drive.rename(id, name).also { done++ }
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
