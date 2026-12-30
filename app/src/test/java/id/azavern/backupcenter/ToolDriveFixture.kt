package id.azavern.backupcenter

internal class ToolDriveFixture : WritableDrive {
    private val nodes = linkedMapOf<String, Remote>()
    val writes = mutableListOf<Remote>()

    init {
        add("root", "My Drive", null, FOLDER)
        add("src", "Source", "root", FOLDER)
        add("target", "Target", "root", FOLDER)
        add("sub", "Sub", "src", FOLDER)
        add("srcfile", "[NEW] Angel Beats! - Episode 01.mp4", "src")
        add("subfile", "Prefix Notes.txt", "sub")
        add("nihilism", "Nihilism", "root", FOLDER)
        add("center", "BACKUP-CENTER", "nihilism", FOLDER)
        add("daily", "dailox", "center", FOLDER)
        add("dailyfile", "dailox-20261216.gpg", "daily")
        add("alt", "Other", "root", FOLDER)
        add("fakeDaily", "dailox", "alt", FOLDER)
    }

    fun add(id: String, name: String, parent: String?, mime: String = "application/octet-stream", origin: String? = null) {
        nodes[id] = Remote(id, name, mime, listOfNotNull(parent), cloneSource = origin)
    }

    override fun get(id: String) = nodes.getValue(id)
    override fun children(parent: String) = nodes.values.filter { parent in it.parents }.sortedBy { it.name }

    override fun rename(id: String, name: String) = record(get(id).copy(name = name))
    override fun create(parent: String, name: String) = record(Remote("folder-${writes.size}", name, FOLDER, listOf(parent)))

    override fun copy(id: String, parent: String, name: String) =
        record(get(id).copy(id = "file-${writes.size}", name = name, parents = listOf(parent), cloneSource = id))

    override fun move(id: String, from: String, to: String): Remote {
        val original = get(id)
        check(original.parents == listOf(from))
        return record(original.copy(parents = listOf(to)))
    }

    override fun renameAndMove(id: String, from: String, to: String, name: String): Remote {
        val original = get(id)
        check(original.parents == listOf(from))
        return record(original.copy(name = name, parents = listOf(to)))
    }

    private fun record(item: Remote): Remote {
        writes.add(item)
        nodes[item.id] = item
        return item
    }
}
