package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection

class SmallUploadTest {
    private val data = byteArrayOf(0, 1, 2, -1, 13, 10)
    private val local = Local("uri", "kopi 'é'.png", data.size.toLong(), 1L, false)
    private val replies = ArrayDeque<Pair<Int, JSONObject>>()
    private val calls = mutableListOf<Call>()
    private val posts get() = calls.filter { it.requestMethod == "POST" }
    private var permits = 0
    private val drive = GoogleDrive("Test", DriveTransport(
        token = { if (it) "renewed" else "initial" }, connect = ::connect, pause = {}
    ))
    private val small = SmallUpload(::connect)

    private fun connect(url: URL): Call {
        val (status, body) = replies.removeFirst()
        return Call(url, status, body.toString()).also { calls.add(it) }
    }

    private fun file(bytes: ByteArray = data, id: String = "saved", parent: String = "dest") =
        JSONObject().put("id", id).put("parents", JSONArray().put(parent)).put("name", local.name)
            .put("mimeType", "image/png").put("size", bytes.size)
            .put("sha256Checksum", MessageDigest.getInstance("SHA-256").digest(bytes).toHexString())

    private fun begin(vararg files: JSONObject) {
        replies.add(200 to JSONObject().put("id", "dest").put("name", "Tujuan").put("mimeType", FOLDER))
        replies.add(200 to JSONObject().put("files", JSONArray(files.toList())))
    }

    private fun send(
        expected: Remote? = null, bytes: ByteArray = data, length: Long = bytes.size.toLong(),
        beforePost: () -> Unit = { permits++ }
    ) = small.send(drive, local.copy(size = length), "dest", expected, "saved",
        { bytes.inputStream() }, { checkUploadActive() }, beforePost)

    private fun problem(message: Int, run: () -> Unit) =
        assertEquals(message, assertThrows(Problem::class.java) { run() }.messageId)

    @Test fun multipartSendsUtf8MetadataAndRawBytesAndUsesTheCreateResponse() {
        begin()
        replies.add(201 to file())
        assertEquals(file().toRemote(), send())
        assertEquals(1, permits)
        assertEquals(3, calls.size)
        assertTrue(calls.all { it.closed && !it.instanceFollowRedirects })
        val post = posts.single()
        assertEquals("https", post.url.protocol)
        assertEquals("www.googleapis.com", post.url.host)
        assertEquals("/upload/drive/v3/files", post.url.path)
        assertTrue("uploadType=multipart" in post.url.query && "sha256Checksum" in post.url.query)
        assertEquals("Bearer initial", post.getRequestProperty("Authorization"))
        val type = post.getRequestProperty("Content-Type")
        assertTrue(type.startsWith("multipart/related; boundary="))
        val boundary = type.substringAfter("boundary=")
        val raw = post.sent.toByteArray()
        assertEquals(raw.size, post.contentBytes)
        val text = raw.decodeToString()
        assertTrue(text.startsWith("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"))
        val json = JSONObject(text.substringAfter("\r\n\r\n").substringBefore("\r\n--"))
        assertEquals("saved", json.getString("id"))
        assertEquals(local.name, json.getString("name"))
        assertEquals("dest", json.getJSONArray("parents").getString(0))
        assertEquals("image/png", json.getString("mimeType"))
        val tail = "\r\n--$boundary\r\nContent-Type: image/png\r\n\r\n".toByteArray() +
            data + "\r\n--$boundary--\r\n".toByteArray()
        assertArrayEquals(tail, raw.copyOfRange(raw.size - tail.size, raw.size))
    }

    @Test fun exactlyOneRenewalAndEveryPostConsumesAPermit() {
        begin()
        replies.add(401 to JSONObject())
        replies.add(200 to file())
        send()
        assertEquals(2, permits)
        assertEquals("Bearer renewed", posts.last().getRequestProperty("Authorization"))
        assertArrayEquals(posts[0].sent.toByteArray(), posts[1].sent.toByteArray())
        begin()
        repeat(2) { replies.add(401 to JSONObject()) }
        assertEquals(401, assertThrows(DriveFailure::class.java) { send() }.status)
        assertEquals(4, permits)
        assertTrue(calls.all { it.closed })
    }

    @Test fun completedUploadWithLostResponseDoesNotCreateAnotherFile() {
        begin()
        replies.add(0 to JSONObject())
        problem(R.string.drive_network_error) { send() }
        begin(file())
        assertEquals("saved", send().id)
        assertEquals(1, posts.size)
        assertEquals(1, permits)
    }

    @Test fun missingMetadataAndConflictsRequireVerificationById() {
        begin()
        replies.add(200 to JSONObject().put("id", "saved"))
        replies.add(200 to file(byteArrayOf()))
        assertEquals(0L, send(bytes = byteArrayOf()).size)
        assertEquals("/drive/v3/files/saved", calls.last().url.path)
        begin()
        replies.add(409 to JSONObject())
        replies.add(200 to file(data.reversedArray()))
        problem(R.string.resumable_conflict) { send() }
        assertEquals("/drive/v3/files/saved", calls.last().url.path)
        begin()
        replies.add(409 to JSONObject())
        replies.add(200 to file())
        assertEquals("saved", send().id)
    }

    @Test fun successStillRequiresMatchingContentParentAndIdentifier() {
        begin()
        replies.add(200 to file(parent = "other"))
        problem(R.string.resumable_unverified) { send() }
        begin()
        replies.add(200 to file(id = "different"))
        problem(R.string.resumable_unverified) { send() }
        begin()
        replies.add(200 to file(data.reversedArray()))
        problem(R.string.resumable_conflict) { send() }
        begin()
        replies.add(200 to file().put("size", 1))
        problem(R.string.resumable_conflict) { send() }
    }

    @Test fun existingContentAndPreviewAreCheckedWithoutWriting() {
        val source = file(id = "known")
        begin(source)
        assertEquals("known", send(source.toRemote()).id)
        begin(source)
        problem(R.string.resumable_conflict) { send(source.toRemote(), data.reversedArray()) }
        begin(source)
        problem(R.string.preview_changed) { send() }
        begin()
        problem(R.string.preview_changed) { send(source.toRemote()) }
        begin(source, source)
        problem(R.string.drive_ambiguous) { send() }
        assertTrue(posts.isEmpty())
    }

    @Test fun sizeAndCancellationPreventStartingAnUpload() {
        problem(R.string.resumable_local) { send(length = 1_000_000) }
        problem(R.string.resumable_local) { send(length = -1) }
        problem(R.string.local_changed) { send(length = data.size + 1L) }
        problem(R.string.local_changed) { send(length = data.size - 1L) }
        assertTrue(calls.isEmpty())
        begin()
        assertThrows(CancellationException::class.java) { send { throw CancellationException() } }
        assertTrue(posts.isEmpty())
    }

    @Test fun transientAndPermissionFailuresAreReportedToTheSharedLimiter() {
        begin()
        replies.add(403 to JSONObject("""{"error":{"errors":[{"reason":"forbidden"}]}}"""))
        assertFalse(assertThrows(DriveFailure::class.java) { send() }.retryable)
        for (status in listOf(403, 429, 503)) {
            begin()
            replies.add(status to JSONObject("""{"error":{"errors":[{"reason":"rateLimitExceeded"}]}}"""))
            val failure = assertThrows(DriveFailure::class.java) { send() }
            assertEquals(status, failure.status)
            assertTrue(failure.retryable)
            assertEquals(3000L, failure.retryAfterMillis)
        }
        assertEquals(4, permits)
        assertTrue(calls.all { it.closed })
    }

    @Test fun reservedIdsAreUniqueBoundedAndComplete() {
        assertThrows(IllegalArgumentException::class.java) { drive.reserveIds(0) }
        assertThrows(IllegalArgumentException::class.java) { drive.reserveIds(101) }
        assertTrue(calls.isEmpty())
        for (values in listOf(listOf("a"), listOf("a", "a"), listOf("a", "../bad"))) {
            replies.add(200 to JSONObject().put("ids", JSONArray(values)))
            problem(R.string.drive_bad_response) { drive.reserveIds(2) }
        }
        val ids = List(100) { "file_$it" }
        replies.add(200 to JSONObject().put("ids", JSONArray(ids)))
        assertEquals(ids, drive.reserveIds(100))
        assertTrue(calls.last().url.query.contains("count=100"))
        assertEquals("/drive/v3/files/generateIds", calls.last().url.path)
    }

    private class Call(url: URL, private val status: Int, private val body: String) : HttpsURLConnection(url) {
        val sent = ByteArrayOutputStream()
        val contentBytes get() = fixedContentLength
        var closed = false
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun connect() = Unit
        override fun getResponseCode() = if (status == 0) throw IOException() else status
        override fun getInputStream() = body.byteInputStream()
        override fun getErrorStream() = body.byteInputStream()
        override fun getOutputStream() = sent
        override fun getHeaderField(name: String?) = if (name == "Retry-After") "3" else null
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }
}
