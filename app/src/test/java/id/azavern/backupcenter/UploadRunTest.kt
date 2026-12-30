package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.URL
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.net.ssl.HttpsURLConnection

class UploadRunTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val vault = AccountVault({ folder.root }) { key }
    private val payload = "abc".toByteArray()
    private val checksum = MessageDigest.getInstance("SHA-256").digest(payload).toHexString()
    private val roots = listOf("a", "b").map { Local(it, "$it.png", 3, 10, false) }
    private val target = Remote("dest", "Album", FOLDER)
    private val remote = CopyOnWriteArrayList<JSONObject>()
    private val sent = AtomicInteger()
    private val reads = AtomicInteger()
    private val progress = mutableListOf<Long>()
    private var corrupt = false
    private var modified = false
    private val files = LocalFiles(object : LocalSource {
        override fun pick(uri: String, tree: Boolean) = metadata(uri)
        override fun metadata(uri: String) = roots.single { it.uri == uri }.let {
            if (modified) it.copy(modified = 99) else it
        }
        override fun children(folder: Local) = emptyList<Local>()
        override fun open(uri: String) = payload.inputStream().also { reads.incrementAndGet() }
    })
    private val accounts = Accounts(vault, { it }, object : AccountApi {
        override fun refresh(client: String, secret: String?, refreshToken: String): JSONObject = error("unexpected auth")
        override fun about(accessToken: String): JSONObject = error("unexpected auth")
    })
    private val drive = GoogleDrive("test", DriveTransport({ "fixture" }, ::connect, {}))

    private fun runUpload(id: String? = null) {
        val meter = Meter(Reporter { _, _, _, done, _, _ -> progress.add(done) }, 6L)
        val items = planUpload(drive, target.id, roots)
        val run = UploadRun(drive, files, UploadJournal(vault),
            Resumable(accounts, vault, { error("unexpected normal upload") }, {}), meter, { true }, SmallUpload(::connect))
        run.execute(if (id == null) UploadSelection.from(roots) else null, target, items, true, id)
    }

    @Test fun scanMismatchSurvivesRestartThenRecoversWithoutAnotherPostOrReopeningContents() {
        corrupt = true
        assertEquals(R.string.pending_changed, assertThrows(Problem::class.java) { runUpload() }.messageId)
        val journal = UploadJournal(vault)
        val pending = journal.list("test").single()
        assertEquals(2, pending.completed)
        assertEquals(2, sent.get())
        assertEquals(2, reads.get())
        assertEquals(target.id to roots, journal.recover("test", pending.id))
        assertEquals(6L, progress.max())
        modified = true
        assertEquals(R.string.local_changed, assertThrows(Problem::class.java) { runUpload(pending.id) }.messageId)
        assertEquals(pending, journal.list("test").single())
        modified = false
        corrupt = false
        runUpload(pending.id)
        assertEquals(2, sent.get())
        assertEquals(2, reads.get())
        assertTrue(journal.list("test").isEmpty())
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun verificationRequiresSelectedEmptyFoldersAndIgnoresUnrelatedFiles() {
        val empty = Local("empty", "Kosong", 0, 5, true)
        val tree = Local("root", "Utama", 0, 4, true, listOf(empty))
        val album = Remote("album", tree.name, FOLDER, listOf(target.id))
        val child = Remote("child", empty.name, FOLDER, listOf(album.id))
        val record = UploadJournal(vault).open("test", target, listOf(tree))
        record.mark(tree.uri, album)
        record.mark(empty.uri, child)
        var children = listOf(child)
        val fixture = object : Drive {
            override fun get(id: String) = target
            override fun children(parent: String) = if (parent == target.id)
                listOf(album, album.copy(id = "other", name = "Lain")) else children
        }
        fun verify() = verifyDestination(fixture, target, listOf(tree), record) {}
        verify()
        children = listOf(child.copy(id = "different"))
        assertThrows(Problem::class.java) { verify() }
        children = emptyList()
        assertThrows(Problem::class.java) { verify() }
        assertEquals(2, UploadJournal(vault).list("test").single().completed)
    }

    private fun connect(url: URL) = object : HttpsURLConnection(url) {
        private val body = ByteArrayOutputStream()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
        override fun getResponseCode() = 200
        override fun getOutputStream() = body
        override fun getInputStream() = when (url.path) {
            "/drive/v3/files/dest" -> JSONObject().put("id", target.id).put("name", target.name).put("mimeType", FOLDER)
            "/drive/v3/files/generateIds" -> JSONObject().put("ids", JSONArray(listOf("one", "two")))
            "/drive/v3/files" -> {
                val results = when {
                    url.query.contains("name+") -> emptyList()
                    corrupt && remote.size == 2 -> remote.map { JSONObject(it.toString()).put("sha256Checksum", "0".repeat(64)) }
                    else -> remote
                }
                JSONObject().put("files", JSONArray(results))
            }
            "/upload/drive/v3/files" -> {
                assertTrue(url.query.contains("uploadType=multipart"))
                val data = body.toString("UTF-8").substringAfter("\r\n\r\n").substringBefore("\r\n--")
                JSONObject(data).put("size", 3).put("sha256Checksum", checksum).also {
                    remote.add(it)
                    sent.incrementAndGet()
                }
            }
            else -> error("Unexpected Drive request")
        }.toString().byteInputStream()
    }
}
