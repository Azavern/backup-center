package id.azavern.backupcenter

import java.util.BitSet

/** A row covers the contiguous range of files and originally empty folders beneath it. */
internal class UploadRow(
    val item: Local,
    val depth: Int,
    val first: Int,
    val end: Int
)

class UploadSelection private constructor(
    private val roots: List<Local>,
    internal val rows: List<UploadRow>,
    private val selected: BitSet,
    val total: Int
) {
    val count = selected.cardinality()
    val smallFiles = rows.count { it.item.multipartEligible && selected[it.first] }
    val ready get() = count > 0
    internal val single get() = roots.singleOrNull()

    internal fun complete(row: UploadRow) = selected.nextClearBit(row.first) >= row.end

    internal fun included(row: UploadRow) = selected.nextSetBit(row.first) in row.first until row.end

    private inline fun update(edit: BitSet.() -> Unit): UploadSelection {
        val next = (selected.clone() as BitSet).apply(edit)
        return UploadSelection(roots, rows, next, total)
    }

    internal fun toggle(row: UploadRow) = update { set(row.first, row.end, !complete(row)) }
    internal fun all(value: Boolean) = update { set(0, total, value) }
    fun inverted() = update { flip(0, total) }

    /** Restrict both preview and execution to the original, explicitly selected documents. */
    internal fun checked(scan: (Local, (String) -> Boolean) -> Local): List<Local> {
        if (!ready) throw Problem(R.string.upload_none)
        val index = rows.associateBy { it.item.uri }
        val keep: (String) -> Boolean = { uri ->
            included(index[uri] ?: throw Problem(R.string.upload_selection_changed))
        }
        val trim = DeepRecursiveFunction<Local, Local> { item ->
            if (item.children.isEmpty()) item
            else item.copy(children = item.children.filter { keep(it.uri) }.map { callRecursive(it) })
        }
        return roots.filter { keep(it.uri) }.map { root ->
            val current = scan(root, keep)
            if (current != trim(root)) throw Problem(R.string.upload_selection_changed)
            current
        }
    }

    internal companion object {
        fun from(roots: List<Local>): UploadSelection {
            if (roots.isEmpty()) throw Problem(R.string.upload_none)
            if (roots.distinctBy { it.name }.size != roots.size) throw Problem(R.string.local_ambiguous)
            val rows = mutableListOf<UploadRow>()
            val seen = mutableSetOf<String>()
            var total = 0
            val visit = DeepRecursiveFunction<Pair<Local, Int>, Unit> { (item, depth) ->
                if (!seen.add(item.uri)) throw Problem(R.string.local_ambiguous)
                val index = rows.size
                val first = total
                rows.add(UploadRow(item, depth, first, first + 1))
                if (item.children.isEmpty()) total++
                else {
                    for (child in item.children) callRecursive(child to depth + 1)
                    rows[index] = UploadRow(item, depth, first, total)
                }
            }
            for (root in roots) visit(root to 0)
            return UploadSelection(roots, rows, BitSet(total).apply { set(0, total) }, total)
        }
    }
}
