package id.azavern.backupcenter

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.InputStream
import java.text.Collator
import java.util.concurrent.CancellationException

data class Local(
    val uri: String,
    val name: String,
    val size: Long,
    val modified: Long,
    val folder: Boolean,
    val children: List<Local> = emptyList()
)

internal interface LocalSource {
    fun pick(uri: String, tree: Boolean): Local
    fun metadata(uri: String): Local
    fun children(folder: Local): List<Local>
    fun open(uri: String): InputStream
}

internal fun requireLocalName(name: String) {
    if (name.isBlank() || name == "." || name == ".." ||
        name.any { it == '/' || it == '\\' || it.isISOControl() } ||
        (name.length >= 2 && name[0].isLetter() && name[1] == ':')
    ) throw Problem(R.string.local_name_error)
}

class LocalFiles internal constructor(private val source: LocalSource) {
    constructor(context: Context) : this(DocumentSource(context.applicationContext.contentResolver))

    fun pick(uri: String, tree: Boolean): Local = reading { measure(selected(uri, tree)) }

    private fun selected(uri: String, tree: Boolean): Local {
        checkInterruption()
        val root = source.pick(uri, tree)
        if (root.folder != tree) throw Problem(R.string.local_type_error)
        requireLocalName(root.name)
        return root
    }

    fun select(uris: List<String>, tree: Boolean): UploadSelection = reading {
        if (tree && uris.size != 1) throw Problem(R.string.local_type_error)
        if (uris.toSet().size != uris.size) throw Problem(R.string.local_ambiguous)
        UploadSelection.from(uris.map { uri ->
            val picked = selected(uri, tree)
            if (tree) scan(picked, deep = true, measureUnknown = false) { true } else picked
        })
    }

    fun scan(selection: UploadSelection): List<Local> = reading {
        val roots = selection.checked { root, keep -> scan(root, deep = true, measureUnknown = false, keep = keep) }
        // Reading a document without a known length can download its entire contents.
        // Defer that work until preview, after excluded branches have been removed.
        if (selection.rows.none { it.item.size < 0 }) return@reading roots
        val resolve = DeepRecursiveFunction<Local, Local> { item ->
            if (item.folder) item.copy(children = item.children.map { callRecursive(it) })
            else measure(item)
        }
        roots.map { resolve(it) }
    }

    fun scan(root: Local, deep: Boolean = true): Local = scan(root, deep, measureUnknown = true) { true }

    private fun scan(root: Local, deep: Boolean, measureUnknown: Boolean, keep: (String) -> Boolean): Local = reading {
        val selected = current(root, measureUnknown)
        if (!selected.folder) return@reading selected
        val visited = mutableSetOf(selected.uri)
        val byName = compareBy<Local, String>(Collator.getInstance()) { it.name }.thenBy { it.uri }
        val walk = DeepRecursiveFunction<Local, Local> { folder ->
            checkInterruption()
            val names = mutableSetOf<String>()
            val children = source.children(folder).sortedWith(byName).mapNotNull { child ->
                checkInterruption()
                if (!visited.add(child.uri) || !names.add(child.name)) throw Problem(R.string.local_ambiguous)
                if (!keep(child.uri)) return@mapNotNull null
                val measured = measure(child, measureUnknown)
                if (deep && measured.folder) callRecursive(measured) else measured
            }
            folder.copy(children = children)
        }
        walk(selected)
    }

    fun verify(local: Local) = reading {
        val item = current(local)
        if (!item.folder && (item.size != local.size || item.modified != local.modified)) {
            throw Problem(R.string.local_changed)
        }
    }

    // Reopen only the original selection. Siblings excluded by the user are never added.
    internal fun verifySnapshot(roots: List<Local>) = reading {
        val visit = DeepRecursiveFunction<Pair<Local, Local>, Unit> { (saved, actual) ->
            checkInterruption()
            if (saved.uri != actual.uri || saved.name != actual.name || saved.folder != actual.folder) {
                throw Problem(R.string.upload_selection_changed)
            }
            if (saved.folder) {
                val children = source.children(actual)
                val byUri = children.associateBy { it.uri }
                if (byUri.size != children.size) throw Problem(R.string.local_ambiguous)
                for (item in saved.children) {
                    val child = byUri[item.uri] ?: throw Problem(R.string.upload_selection_changed)
                    callRecursive(item to child)
                }
            } else if (saved.modified != actual.modified || saved.size != measure(actual).size) {
                throw Problem(R.string.local_changed)
            }
        }
        for (root in roots) visit(root to source.metadata(root.uri))
    }

    fun open(local: Local): InputStream = reading {
        if (local.folder) throw Problem(R.string.local_type_error)
        source.open(local.uri)
    }

    private fun current(local: Local, measureUnknown: Boolean = true): Local {
        val item = source.metadata(local.uri)
        if (item.uri != local.uri || item.name != local.name || item.folder != local.folder) {
            throw Problem(R.string.local_changed)
        }
        return measure(item, measureUnknown)
    }

    private fun measure(item: Local, measureUnknown: Boolean = true): Local {
        requireLocalName(item.name)
        if (item.folder || item.size >= 0 || !measureUnknown) return item
        val size = open(item).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                checkInterruption()
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) throw Problem(R.string.local_read_error)
                total = Math.addExact(total, count.toLong())
            }
            total
        }
        return item.copy(size = size)
    }

    private inline fun <T> reading(read: () -> T): T = try {
        checkInterruption()
        read()
    } catch (e: Problem) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecurityException) {
        throw Problem(R.string.storage_denied)
    } catch (_: Exception) {
        checkInterruption()
        throw Problem(R.string.local_read_error)
    }

    private fun checkInterruption() {
        if (Thread.currentThread().isInterrupted) throw CancellationException()
    }
}

private class DocumentSource(private val resolver: ContentResolver) : LocalSource {
    private val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS
    )

    override fun pick(uri: String, tree: Boolean): Local {
        val selected = contentUri(uri)
        val grant = if (tree) {
            DocumentsContract.buildTreeDocumentUri(
                requireNotNull(selected.authority), DocumentsContract.getTreeDocumentId(selected)
            )
        } else selected
        val document = if (tree) {
            DocumentsContract.buildDocumentUriUsingTree(grant, DocumentsContract.getTreeDocumentId(grant))
        } else selected
        val root = metadata(document.toString())
        if (root.folder != tree) throw Problem(R.string.local_type_error)
        requireLocalName(root.name)
        resolver.takePersistableUriPermission(grant, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return root
    }

    override fun metadata(uri: String): Local {
        val document = contentUri(uri)
        return query(document) { cursor ->
            if (!cursor.moveToFirst()) throw Problem(R.string.local_read_error)
            val result = cursor.local(document)
            if (cursor.moveToNext()) throw Problem(R.string.local_ambiguous)
            result
        }
    }

    override fun children(folder: Local): List<Local> {
        val parent = contentUri(folder.uri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            parent, DocumentsContract.getDocumentId(parent)
        )
        return query(children) { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.text(Document.COLUMN_DOCUMENT_ID)
                    val uri = DocumentsContract.buildDocumentUriUsingTree(parent, id)
                    add(cursor.local(uri))
                }
            }
        }
    }

    override fun open(uri: String): InputStream = resolver.openInputStream(contentUri(uri))
        ?: throw Problem(R.string.local_read_error)

    private fun contentUri(value: String): Uri = value.toUri().also {
        if (it.scheme != ContentResolver.SCHEME_CONTENT || it.authority.isNullOrEmpty()) {
            throw Problem(R.string.local_read_error)
        }
    }

    private fun <T> query(uri: Uri, read: (Cursor) -> T): T {
        val cursor = resolver.query(uri, columns, null, null, null) ?: throw Problem(R.string.local_read_error)
        return cursor.use {
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                it.extras.getString(DocumentsContract.EXTRA_ERROR) != null
            ) throw Problem(R.string.local_incomplete)
            read(it)
        }
    }

    private fun Cursor.local(uri: Uri): Local {
        val folder = text(Document.COLUMN_MIME_TYPE) == Document.MIME_TYPE_DIR
        val flags = number(Document.COLUMN_FLAGS)?.toInt() ?: 0
        if (flags and Document.FLAG_PARTIAL != 0) throw Problem(R.string.local_incomplete)
        if (flags and Document.FLAG_VIRTUAL_DOCUMENT != 0) throw Problem(R.string.local_virtual)
        return Local(
            uri.toString(),
            text(Document.COLUMN_DISPLAY_NAME),
            if (folder) 0 else number(Document.COLUMN_SIZE) ?: -1L,
            number(Document.COLUMN_LAST_MODIFIED) ?: 0L,
            folder
        )
    }

    private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column))
        ?.takeIf { it.isNotBlank() } ?: throw Problem(R.string.local_read_error)

    private fun Cursor.number(column: String): Long? {
        val index = getColumnIndex(column)
        return if (index < 0 || isNull(index)) null else getLong(index)
    }
}
