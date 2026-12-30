package id.azavern.backupcenter

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import javax.net.ssl.HttpsURLConnection

class ResumableTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val vault = AccountVault({ folder.root }) { key }
    private val location = "https://www.googleapis.com/upload/drive/v3/files?upload_id=fixture"
    private val file = """{"id":"reserved"}"""
    private val replies = ArrayDeque<Reply>()
    private val calls = mutableListOf<Call>()
    private val pauses = mutableListOf<Long>()
    private val progress = mutableListOf<Long>()
    private val drive = GoogleDrive("Test", DriveTransport({ "fixture" }, ::connect, {}))
    private val data = "abcdef"
    private var refreshes = 0
    private val accounts = Accounts(vault, { it }, object : AccountApi {
        override fun refresh(client: String, secret: String?, refreshToken: String) = JSONObject()
            .put("access_token", "fixture" + ++refreshes)
            .put("expires_in", 3600)
        override fun about(accessToken: String) = JSONObject()
            .put("user", JSONObject().put("emailAddress", "fixture@example.test"))
    })

    @Before fun prepare() {
        accounts.add("Test", """{"installed":{"client_id":"fixture"}}""", """{"refresh_token":"fixture"}""", true)
    }

    private fun connect(url: URL): HttpsURLConnection {
        val call = Call(url, replies.removeFirst())
        calls.add(call)
        return call
    }

    private fun enqueue(status: Int, body: String = "{}", url: String? = null, range: String? = null) {
        replies.add(Reply(status, body, url, range))
    }

    private fun begin(resume: Boolean = false) {
        enqueue(200, """{"id":"dest","name":"Destination","mimeType":"$FOLDER"}""")
        enqueue(200, """{"files":[]}""")
        if (!resume) enqueue(200, """{"ids":["reserved"]}""")
        enqueue(404)
    }

    private fun remote(bytes: String = data, algorithm: String = "SHA-256"): JSONObject {
        val checksum = MessageDigest.getInstance(algorithm).digest(bytes.toByteArray()).toHexString()
        return JSONObject(file)
            .put("name", "item")
            .put("mimeType", "application/octet-stream")
            .put("parents", JSONArray().put("dest"))
            .put("size", bytes.length.toString())
            .put(if (algorithm == "MD5") "md5Checksum" else "sha256Checksum", checksum)
    }

    private fun verifyRemote(item: JSONObject = remote()) {
        enqueue(200, item.toString())
        enqueue(200, JSONObject().put("files", JSONArray().put(item)).toString())
    }

    private fun upload(
        bytes: String = data,
        checkpoint: (Boolean) -> Boolean = { checkUploadActive(); false },
        open: () -> InputStream = { bytes.byteInputStream() },
        notify: (Long) -> Unit = { progress.add(it) }
    ): Remote {
        val local = Local("fixture", "source", bytes.length.toLong(), 1L, false)
        return Resumable(accounts, vault, ::connect) { pauses.add(it) }.upload(
            drive, local, "dest", "item", open, checkpoint, notify
        )
    }

    @Test fun pauseMidPutClosesConnectionThenResumeProbesTheSameSessionAndSendsOnlyTheSuffix() {
        val bytes = "a".repeat(64 * 1024) + "b".repeat(32 * 1024)
        val accepted = 32 * 1024
        begin()
        enqueue(200, url = location)
        enqueue(308) // first PUT is closed before reading this response
        enqueue(200, """{"id":"dest","name":"Destination","mimeType":"$FOLDER"}""")
        enqueue(200, """{"files":[]}""")
        enqueue(308, range = "bytes=0-${accepted - 1}")
        enqueue(201, file)
        verifyRemote(remote(bytes))

        val stopped = CountDownLatch(1)
        val states = mutableListOf<PauseState>()
        val pause = TransferPause { state ->
            states.add(state)
            if (state == PauseState.PAUSED) stopped.countDown()
        }
        var requested = false
        val job = FutureTask {
            upload(bytes, checkpoint = { wait ->
                if (!wait && !requested && calls.last().let { it.requestMethod == "PUT" && it.sent.size() > 0 }) {
                    requested = true
                    pause.setPaused(true)
                    pause.setPaused(true)
                }
                pause.checkpoint(wait)
            })
        }
        val worker = Thread(job).apply { start() }
        try {
            assertTrue(stopped.await(5, TimeUnit.SECONDS))
            assertFalse(job.isDone)
            val partial = calls.single { it.requestMethod == "PUT" }
            assertTrue(partial.closed)
            assertEquals(64 * 1024, partial.sent.size())
            val saved = JSONObject(vault.read("uploads.v1.Test")!!).getJSONObject("dest:item")
            assertEquals(location, saved.getString("uri"))
            pause.setPaused(false)
            pause.setPaused(false)
            assertEquals("reserved", job.get(5, TimeUnit.SECONDS).id)
        } finally {
            worker.interrupt()
        }
        val puts = calls.filter { it.requestMethod == "PUT" }
        assertEquals(listOf("bytes 0-98303/98304", "bytes */98304", "bytes 32768-98303/98304"), puts.map { it.range })
        assertEquals(bytes.substring(accepted), puts.last().sent.toString("UTF-8"))
        assertEquals(listOf(PauseState.PAUSING, PauseState.PAUSED, PauseState.ACTIVE), states)
        assertTrue(puts.all { it.url.toString() == location && it.closed })
        assertEquals(1, calls.count { it.requestMethod == "POST" })
        assertTrue(pauses.isEmpty())
        assertNull(vault.read("uploads.v1.Test"))
    }

    @Test fun cancellationInterruptsPausedWorkerAndRetainsTheEncryptedSessionForAnotherPreview() {
        begin()
        enqueue(200, url = location)
        val stopped = CountDownLatch(1)
        val pause = TransferPause { if (it == PauseState.PAUSED) stopped.countDown() }
        val job = FutureTask {
            upload(checkpoint = { wait ->
                if (!wait && calls.last().requestMethod == "POST") pause.setPaused(true)
                pause.checkpoint(wait)
            })
        }
        val worker = Thread(job).apply { start() }
        try {
            assertTrue(stopped.await(5, TimeUnit.SECONDS))
            worker.interrupt()
            val failure = assertThrows(ExecutionException::class.java) { job.get(5, TimeUnit.SECONDS) }
            assertTrue(failure.cause is CancellationException)
            assertTrue(calls.none { it.requestMethod == "PUT" })
            assertNotNull(vault.read("uploads.v1.Test"))
        } finally {
            worker.interrupt()
        }
    }

    @Test fun resumeRejectsChangedSourceEvenIfItsLengthIsUnchanged() {
        begin()
        enqueue(200, url = location)
        var replaced = false
        val failure = assertThrows(Problem::class.java) {
            upload(checkpoint = { wait ->
                val stop = !replaced && calls.lastOrNull()?.requestMethod == "POST"
                if (stop && wait) replaced = true
                stop
            }, open = { (if (replaced) "ABCDEF" else data).byteInputStream() })
        }
        assertEquals(R.string.local_changed, failure.messageId)
        assertTrue(calls.none { it.requestMethod == "PUT" })
        assertNotNull(vault.read("uploads.v1.Test"))
    }

    @Test fun resumeBeforeCheckpointClearsTheRequestWithoutParkingTheWorker() {
        val states = mutableListOf<PauseState>()
        val gate = TransferPause { states.add(it) }
        gate.setPaused(true)
        assertTrue(gate.checkpoint(false))
        gate.setPaused(false)
        assertFalse(gate.checkpoint())
        assertEquals(listOf(PauseState.PAUSING, PauseState.ACTIVE), states)
    }

    @Test fun serviceTimeoutCanCancelAPausedCoroutineWithoutResumingItFirst() = runBlocking {
        val stopped = CompletableDeferred<Unit>()
        val pause = TransferPause { if (it == PauseState.PAUSED) stopped.complete(Unit) }
        pause.setPaused(true)
        val worker = launch {
            runInterruptible(Dispatchers.IO) {
                pause.checkpoint()
                throw AssertionError("A cancelled transfer must not send another chunk")
            }
        }
        try {
            withTimeout(5_000L) {
                stopped.await()
                worker.cancelAndJoin()
            }
            assertTrue(worker.isCancelled)
        } finally {
            pause.setPaused(false)
        }
    }

    @Test fun rateLimitStopsAfterTheFirstPutAndKeepsItsCheckpoint() {
        begin()
        enqueue(200, url = location)
        enqueue(429)
        val failure = assertThrows(DriveFailure::class.java) { upload() }
        assertEquals(429, failure.status)
        assertTrue(pauses.isEmpty())
        assertEquals(1, calls.count { it.requestMethod == "PUT" })
        assertNotNull(vault.read("uploads.v1.Test"))
        assertThrows(DriveFailure::class.java) { accounts.quota("Test") }
    }

    @Test fun partialServerWriteIsProbedBeforeContinuingWithRemainingBytes() {
        begin()
        enqueue(200, url = location)
        enqueue(0)
        enqueue(308, range = "bytes=0-2")
        enqueue(201, file)
        verifyRemote(remote(algorithm = "MD5"))
        assertEquals("reserved", upload().id)
        val sent = calls.filter { it.requestMethod == "PUT" }
        assertEquals(listOf("bytes 0-5/6", "bytes */6", "bytes 3-5/6"), sent.map { it.range })
        assertEquals(listOf("abcdef", "", "def"), sent.map { it.sent.toString("UTF-8") })
        assertEquals(listOf(0L, 3L, 6L), progress)
        assertTrue(calls.all { it.closed && !it.instanceFollowRedirects })
        assertEquals(listOf(1000L), pauses)
        assertNull(vault.read("uploads.v1.Test"))
    }

    @Test fun appRestartUsesEncryptedSessionWithoutCreatingAnotherFile() {
        begin()
        enqueue(200, url = location)
        enqueue(308, range = "bytes=0-1")
        assertThrows(CancellationException::class.java) {
            upload { if (it == 2L) throw CancellationException() }
        }
        assertNotNull(vault.read("uploads.v1.Test"))
        begin(resume = true)
        enqueue(308, range = "bytes=0-1")
        enqueue(200, file)
        verifyRemote()
        upload()
        val sent = calls.filter { it.requestMethod == "PUT" }
        assertEquals(listOf("bytes 0-5/6", "bytes */6", "bytes 2-5/6"), sent.map { it.range })
        assertEquals(1, calls.count { it.requestMethod == "POST" })
        assertEquals(1, calls.count { it.url.path.endsWith("generateIds") })
        assertNull(vault.read("uploads.v1.Test"))
    }

    @Test fun untrustedUploadLocationsAreRejectedBeforeSendingFileOrToken() {
        val unsafe = listOf(
            location.replace("https:", "http:"),
            location.replace("www.googleapis.com", "www.googleapis.com.example.test"),
            location.replace("www.", "user@www."),
            location.replace(".com/", ".com:8443/"),
            location.replace("/files", "/files/other"),
            "$location#fragment"
        )
        for (url in unsafe) {
            begin(resume = calls.isNotEmpty())
            enqueue(200, url = url)
            assertEquals(R.string.resumable_location, assertThrows(Problem::class.java) { upload() }.messageId)
        }
        assertFalse(calls.any { it.requestMethod == "PUT" })
        assertTrue(calls.all { it.url.host == "www.googleapis.com" })
    }

    @Test fun expiredSessionRestartsOnceWithSameIdAndAuthCanBeRefreshed() {
        begin()
        enqueue(200, url = location)
        enqueue(410)
        enqueue(200, url = location + "2")
        enqueue(401)
        enqueue(200, file)
        verifyRemote()
        upload()
        assertEquals(2, refreshes)
        val posts = calls.filter { it.requestMethod == "POST" }
        assertEquals(listOf("reserved", "reserved"), posts.map { JSONObject(it.sent.toString("UTF-8")).getString("id") })
        val sent = calls.filter { it.requestMethod == "PUT" }
        assertEquals("Bearer fixture2", sent.last().getRequestProperty("Authorization"))
        assertEquals(location + "2", sent.last().url.toString())
    }

    @Test fun impossibleRangeFailsWithoutSeekingPastFile() {
        begin()
        enqueue(200, url = location)
        enqueue(308, range = "bytes=0-6")
        assertEquals(R.string.resumable_offset, assertThrows(Problem::class.java) { upload() }.messageId)
        assertEquals(1, calls.count { it.requestMethod == "PUT" })
    }

    @Test fun emptyUploadUsesZeroLengthAndConflictStillRequiresHashVerification() {
        begin()
        enqueue(200, url = location)
        enqueue(409)
        verifyRemote(remote(""))
        assertEquals(0L, upload("").size)
        assertEquals("bytes */0", calls.single { it.requestMethod == "PUT" }.range)
        assertNull(vault.read("uploads.v1.Test"))
    }

    @Test fun previewChecksExactNameBeforeUploadWithoutListingEverySibling() {
        val source = Local("fixture", "item", data.length.toLong(), 1L, false)
        enqueue(200, """{"id":"dest","name":"Destination","mimeType":"$FOLDER"}""")
        enqueue(200, JSONObject().put("files", JSONArray().put(remote())).toString())
        val failure = assertThrows(Problem::class.java) {
            Resumable(accounts, vault, ::connect) { }.upload(
                drive, source, "dest", "item", { data.byteInputStream() }, { false }, {},
                expected = UploadItem(source, null)
            )
        }
        assertEquals(R.string.preview_changed, failure.messageId)
        assertEquals(2, calls.size)
        assertTrue(calls.all { it.requestMethod == "GET" })
        val query = java.net.URLDecoder.decode(calls.last().url.query, "UTF-8")
        assertTrue("name = 'item'" in query && "'dest' in parents" in query)
    }

    @Test fun identicalNameCannotOverwriteDifferentContents() {
        enqueue(200, """{"id":"dest","name":"Destination","mimeType":"$FOLDER"}""")
        val different = remote("ABCDEF")
        enqueue(200, JSONObject().put("files", JSONArray().put(different)).toString())
        enqueue(200, different.toString())
        assertEquals(R.string.resumable_conflict, assertThrows(Problem::class.java) { upload() }.messageId)
        assertTrue(calls.all { it.requestMethod == "GET" })
    }

    @Test fun lostNetworkRetainsCheckpointAndReportsRecoverableError() {
        begin()
        enqueue(200, url = location)
        repeat(5) { enqueue(0) }
        assertEquals(R.string.drive_network_error, assertThrows(Problem::class.java) { upload() }.messageId)
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L), pauses)
        assertNotNull(vault.read("uploads.v1.Test"))
    }

    private data class Reply(val status: Int, val body: String, val location: String?, val range: String?)

    private class Call(url: URL, private val reply: Reply) : HttpsURLConnection(url) {
        val sent = ByteArrayOutputStream()
        var closed = false
        val range: String? get() = getRequestProperty("Content-Range")
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun connect() = Unit
        override fun getResponseCode() = if (reply.status == 0) throw IOException() else reply.status
        override fun getInputStream(): InputStream = reply.body.byteInputStream()
        override fun getErrorStream(): InputStream = reply.body.byteInputStream()
        override fun getOutputStream() = sent
        override fun getHeaderField(name: String?): String? = when (name) {
            "Location" -> reply.location
            "Range" -> reply.range
            else -> null
        }
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }
}
