package id.azavern.backupcenter

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.Os
import android.system.OsConstants
import androidx.core.net.toUri
import java.io.InputStream
import java.io.OutputStream
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException

internal interface RestoreStorage {
    fun pick(treeUri: String): Local
    fun pick(treeUri: String, expected: Local?): Local = pick(treeUri).also { it.requireTarget(expected) }
    fun check(root: Local)
    fun children(parent: Local): List<Local>
    fun open(file: Local): InputStream
    fun mkdir(parent: Local, name: String): Local
    fun write(
        parent: Local, name: String, mime: String, amount: Long,
        produce: (OutputStream) -> Unit, verify: (InputStream) -> Boolean
    ): Local
    fun freeBytes(root: Local): Long?
}

internal fun Local.requireTarget(expected: Local?) {
    if (expected != null && (uri != expected.uri || name != expected.name || !folder || !expected.folder)) {
        throw Problem(R.string.restore_wrong_pair)
    }
}

internal fun restoreNameKey(name: String): String =
    Normalizer.normalize(name.uppercase(Locale.ROOT), Normalizer.Form.NFC)

internal fun canRestoreName(name: String): Boolean {
    try {
        requireLocalName(name)
    } catch (_: Problem) {
        return false
    }
    if (name.endsWith('.') || name.endsWith(' ') || name.any {
            it in "<>:\"|?*" || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069'
        }
    ) return false
    return name.toByteArray().size <= 255 && Charsets.UTF_8.newEncoder().canEncode(name)
}

// Only the system local provider uses the volume:directory/child IDs checked here.
internal fun checkRestoreId(tree: String, id: String) {
    val path = id.substringAfter(':', "")
    val volume = tree.substringBefore(':')
    if (tree.substringAfter(':', "").isBlank() || volume.isBlank() ||
        volume.any { !it.isLetterOrDigit() && it != '-' } ||
        (id != tree && !id.startsWith("$tree/")) || path.split('/').any { !canRestoreName(it) }
    ) throw Problem(R.string.restore_storage_local)
}

internal interface RestoreDocuments {
    fun select(uri: String, expected: Local?): Local
    fun writable(folder: Local, root: Boolean)
    fun children(parent: Local): List<Local>
    fun contains(parent: Local, key: String): Boolean = children(parent).any { restoreNameKey(it.name) == key }
    fun open(file: Local): InputStream
    fun mkdir(parent: Local, name: String): Local
    fun stage(parent: Local, name: String): RestoreStage
    fun freeBytes(root: Local): Long?
}

internal interface RestoreStage {
    fun output(): OutputStream
    fun input(amount: Long): InputStream
    fun publish(name: String): Local
    fun discard()
}

internal class AndroidRestoreStorage(private val docs: RestoreDocuments) : RestoreStorage {
    constructor(context: Context) : this(DeviceDocuments(context.applicationContext))

    override fun pick(treeUri: String): Local = pick(treeUri, null)
    override fun pick(treeUri: String, expected: Local?): Local = guarded {
        docs.select(treeUri, expected).also(::check)
    }
    override fun check(root: Local) = guarded { docs.writable(root, root = true) }
    override fun children(parent: Local) = guarded { docs.children(parent) }
    override fun open(file: Local) = guarded { docs.open(file) }
    override fun freeBytes(root: Local) = guarded { docs.freeBytes(root) }

    private fun vacant(parent: Local, name: String) {
        if (!parent.folder || !canRestoreName(name)) throw Problem(R.string.restore_storage_name)
        docs.writable(parent, root = false)
        if (docs.contains(parent, restoreNameKey(name))) changed()
    }

    override fun mkdir(parent: Local, name: String): Local = guarded {
        vacant(parent, name)
        docs.mkdir(parent, name).also { if (!it.folder || it.name != name) changed() }
    }

    override fun write(
        parent: Local, name: String, mime: String, amount: Long,
        produce: (OutputStream) -> Unit, verify: (InputStream) -> Boolean
    ): Local = guarded {
        vacant(parent, name)
        if (amount < 0 || mime == Document.MIME_TYPE_DIR) changed()
        if ((freeBytes(parent) ?: Long.MAX_VALUE) < amount) throw Problem(R.string.restore_storage_full)
        val stage = docs.stage(parent, "BC-" + UUID.randomUUID() + ".part.bin")
        var published = false
        try {
            stage.output().use { output -> produce(output) }
            interrupted()
            if (!stage.input(amount).use(verify)) throw Problem(R.string.restore_storage_checksum)
            // A different application may have created the destination while we streamed.
            vacant(parent, name)
            interrupted()
            val result = stage.publish(name)
            published = true
            if (result.folder || result.name != name || result.size != amount) changed()
            result
        } finally {
            if (!published) {
                // A cleanup failure must not replace a service limit or a cancellation.
                try { stage.discard() } catch (_: Exception) { /* Grant or device no longer available. */ }
            }
        }
    }

    private inline fun <T> guarded(action: () -> T): T = try {
        interrupted()
        action()
    } catch (error: Problem) {
        throw error
    } catch (error: DriveFailure) {
        throw error
    } catch (error: CancellationException) {
        throw error
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw CancellationException()
    } catch (_: SecurityException) {
        throw Problem(R.string.storage_denied)
    } catch (_: Exception) {
        interrupted()
        throw Problem(R.string.restore_storage_failed)
    }
}

private fun interrupted() {
    if (Thread.currentThread().isInterrupted) throw CancellationException()
}

private const val LOCAL_AUTHORITY = "com.android.externalstorage.documents"
private const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

private class DeviceDocuments(context: Context) : RestoreDocuments {
    private val resolver = context.contentResolver
    private val volumes = context.getSystemService(StorageManager::class.java)
    private val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS
    )

    private fun checked(uri: Uri, root: Boolean = false): Uri {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority != LOCAL_AUTHORITY ||
            !DocumentsContract.isTreeUri(uri)
        ) throw Problem(R.string.restore_storage_local)
        val tree = DocumentsContract.getTreeDocumentId(uri)
        val id = DocumentsContract.getDocumentId(uri)
        checkRestoreId(tree, id)
        if ((root && id != tree) || DocumentsContract.buildDocumentUriUsingTree(uri, id) != uri) changed()
        return uri
    }

    override fun select(uri: String, expected: Local?): Local {
        val selected = uri.toUri()
        if (!DocumentsContract.isTreeUri(selected) || selected.authority != LOCAL_AUTHORITY) {
            throw Problem(R.string.restore_storage_local)
        }
        val id = DocumentsContract.getTreeDocumentId(selected)
        val tree = DocumentsContract.buildTreeDocumentUri(LOCAL_AUTHORITY, id)
        val doc = checked(DocumentsContract.buildDocumentUriUsingTree(tree, id), root = true)
        if (selected != tree && selected != doc) changed()
        if (expected != null && expected.uri != doc.toString()) throw Problem(R.string.restore_wrong_pair)
        val folder = metadata(doc, Document.FLAG_DIR_SUPPORTS_CREATE)
        if (!folder.folder) changed()
        folder.requireTarget(expected)
        resolver.takePersistableUriPermission(tree, GRANT)
        return folder
    }

    override fun writable(folder: Local, root: Boolean) {
        val doc = checked(folder.uri.toUri(), root)
        val tree = DocumentsContract.buildTreeDocumentUri(LOCAL_AUTHORITY, DocumentsContract.getTreeDocumentId(doc))
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission }) {
            throw Problem(R.string.storage_denied)
        }
        val current = metadata(doc, Document.FLAG_DIR_SUPPORTS_CREATE)
        if (!folder.folder || !current.folder || current.name != folder.name) changed()
    }

    override fun children(parent: Local): List<Local> {
        if (!parent.folder) changed()
        val uri = checked(parent.uri.toUri())
        val id = DocumentsContract.getDocumentId(uri)
        return query(DocumentsContract.buildChildDocumentsUriUsingTree(uri, id)) { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    interrupted()
                    val name = cursor.getString(1) ?: changed()
                    val child = DocumentsContract.buildDocumentUriUsingTree(uri, "$id/$name")
                    add(cursor.read(checked(child), 0))
                }
            }
        }
    }

    // Recheck the name immediately before publication without loading sibling metadata.
    override fun contains(parent: Local, key: String): Boolean {
        val uri = checked(parent.uri.toUri())
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri))
        return query(list, arrayOf(Document.COLUMN_DISPLAY_NAME)) { cursor ->
            while (cursor.moveToNext()) {
                interrupted()
                if (restoreNameKey(cursor.getString(0) ?: changed()) == key) return@query true
            }
            false
        }
    }

    override fun open(file: Local): InputStream {
        val doc = checked(file.uri.toUri())
        if (file.folder || metadata(doc) != file) changed()
        return resolver.openInputStream(doc) ?: throw Problem(R.string.local_read_error)
    }

    override fun freeBytes(root: Local): Long? {
        val volume = DocumentsContract.getTreeDocumentId(checked(root.uri.toUri())).substringBefore(':')
        val directory = volumes?.storageVolumes?.firstOrNull {
            if (volume == "primary") it.isPrimary else it.uuid.equals(volume, ignoreCase = true)
        }?.directory ?: return null
        return try {
            StatFs(directory.path).availableBytes
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun child(parent: Local, name: String): Uri {
        val doc = checked(parent.uri.toUri())
        return checked(DocumentsContract.buildDocumentUriUsingTree(doc, DocumentsContract.getDocumentId(doc) + "/" + name))
    }

    private fun create(parent: Local, name: String, type: String): Uri {
        val expected = child(parent, name)
        val created = DocumentsContract.createDocument(resolver, parent.uri.toUri(), type, name)
            ?: throw Problem(R.string.restore_storage_failed)
        if (created != expected) changed()
        return created
    }

    override fun mkdir(parent: Local, name: String): Local =
        metadata(create(parent, name, Document.MIME_TYPE_DIR), Document.FLAG_DIR_SUPPORTS_CREATE)

    override fun stage(parent: Local, name: String): RestoreStage {
        val uri = create(parent, name, "application/octet-stream")
        val initial = metadata(uri, Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_DELETE)
        if (initial.folder || initial.size != 0L) changed()
        val identity = descriptor(uri, "r").use { it.identity() }
        return object : RestoreStage {
            private var beforeVerification: Local? = null

            private fun owned(mode: String, amount: Long? = null): ParcelFileDescriptor {
                val handle = descriptor(uri, mode)
                try {
                    if (handle.identity() != identity || (amount != null && handle.statSize != amount)) changed()
                    return handle
                } catch (error: Throwable) {
                    handle.close()
                    throw error
                }
            }

            // "rw" leaves existing content intact until we have checked the file identity.
            override fun output(): OutputStream = ParcelFileDescriptor.AutoCloseOutputStream(owned("rw", 0L))
            override fun input(amount: Long): InputStream {
                val current = metadata(uri)
                if (current.folder || current.size != amount) changed()
                beforeVerification = current
                return ParcelFileDescriptor.AutoCloseInputStream(owned("r", amount))
            }

            override fun publish(name: String): Local = owned("r").use {
                if (metadata(uri) != beforeVerification) changed()
                val expected = child(parent, name)
                val renamed = DocumentsContract.renameDocument(resolver, uri, name)
                    ?: throw Problem(R.string.restore_storage_failed)
                if (renamed != expected) changed()
                metadata(renamed)
            }

            override fun discard() {
                owned("r").use { DocumentsContract.deleteDocument(resolver, uri) }
            }
        }
    }

    private fun descriptor(uri: Uri, mode: String): ParcelFileDescriptor =
        resolver.openFileDescriptor(uri, mode) ?: throw Problem(R.string.restore_storage_failed)

    private fun ParcelFileDescriptor.identity(): Pair<Long, Long> {
        val stat = Os.fstat(fileDescriptor)
        if (!OsConstants.S_ISREG(stat.st_mode)) changed()
        return stat.st_dev to stat.st_ino
    }

    private fun metadata(uri: Uri, required: Int = 0): Local = query(uri) { cursor ->
        if (!cursor.moveToFirst()) changed()
        cursor.read(uri, required).also { if (cursor.moveToNext()) changed() }
    }

    private fun Cursor.read(uri: Uri, required: Int): Local {
        val id = DocumentsContract.getDocumentId(uri)
        val name = getString(1) ?: changed()
        if (id != getString(0) || id.substringAfter(':').substringAfterLast('/') != name) changed()
        val flags = getInt(5)
        if (flags and (Document.FLAG_PARTIAL or Document.FLAG_VIRTUAL_DOCUMENT) != 0) {
            throw Problem(R.string.local_incomplete)
        }
        if (flags and required != required) throw Problem(R.string.storage_denied)
        val folder = (getString(2) ?: changed()) == Document.MIME_TYPE_DIR
        val size = if (folder) 0L else if (isNull(3)) -1L else getLong(3)
        return Local(uri.toString(), name, size, getLong(4), folder)
    }

    private fun <T> query(uri: Uri, selection: Array<String> = columns, read: (Cursor) -> T): T {
        val cursor = resolver.query(uri, selection, null, null, null) ?: throw Problem(R.string.restore_storage_failed)
        return cursor.use {
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                it.extras.getString(DocumentsContract.EXTRA_ERROR) != null
            ) throw Problem(R.string.local_incomplete)
            read(it)
        }
    }
}
