package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.net.URLDecoder
import java.security.cert.Certificate
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection

class DriveDownloadTest {
    private val item = Remote("A_1", "foto.bin", "application/octet-stream", size = 4L, canDownload = true)
    private val bytes = byteArrayOf(0, -1, 2, 3)
    private val requests = mutableListOf<Connection>()
    private val responses = ArrayDeque<Reply>()
    private val refreshes = mutableListOf<Boolean>()
    private val drive = GoogleDrive("Fixture", DriveTransport(
        token = { force -> refreshes.add(force); if (force) "renewed" else "initial" },
        connect = { url -> Connection(url, responses.removeFirst()).also { requests.add(it) } },
        pause = { error("Unexpected retry") }
    ))
    private val restore = drive.forRestore()
    private val meter = Meter(Reporter { _, _, _, _, _, _ -> }, 4)
    private val output = ByteArrayOutputStream()

    @Test fun onlyRestoreRequestsDownloadCapabilityAndAcceptsABooleanGrant() {
        val plain = """{"id":"A_1","name":"foto.bin","mimeType":"application/octet-stream","size":"4"}"""
        val granted = plain.dropLast(1) + ""","capabilities":{"canDownload":true}}"""
        responses.add(Reply(200, plain.toByteArray()))
        responses.add(Reply(200, granted.toByteArray()))
        responses.add(Reply(200, """{"files":[]}""".toByteArray()))
        responses.add(Reply(200, granted.replace("true", "\"true\"").toByteArray()))
        assertNull(drive.get(item.id).canDownload)
        assertEquals(item, restore.get(item.id))
        assertTrue(restore.children("folder").isEmpty())
        assertNull(restore.get(item.id).canDownload)
        assertEquals(listOf(false, true, true, true), requests.map {
            URLDecoder.decode(it.url.query, "UTF-8").contains("capabilities(canDownload)")
        })
    }

    @Test fun missingPermissionUnknownSizeUnsafeIdAndGoogleFormatsNeverRequestAToken() {
        for (grant in listOf(null, false)) {
            problem(R.string.restore_network_denied) { restore.download(item.copy(canDownload = grant), output, meter) }
        }
        for (size in listOf(null, -1L)) {
            problem(R.string.restore_network_size) { restore.download(item.copy(size = size), output, meter) }
        }
        for (mime in listOf(FOLDER, SHORTCUT, "application/vnd.google-apps.document")) {
            problem(R.string.restore_network_format) { restore.download(item.copy(mime = mime), output, meter) }
        }
        problem(R.string.drive_bad_response) { restore.download(item.copy(id = "bad?alt=json"), output, meter) }
        assertTrue(refreshes.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test fun retriesOneUnauthorizedRequestAndStreamsBinaryMediaWithoutCachingOrRedirects() {
        responses.add(Reply(401))
        responses.add(Reply(200, bytes, mapOf("Content-Length" to "4")))
        restore.download(item, output, meter)
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(listOf(false, true), refreshes)
        assertEquals(listOf("Bearer initial", "Bearer renewed"), requests.map { it.getRequestProperty("Authorization") })
        for (call in requests) {
            assertEquals("https", call.url.protocol)
            assertEquals("www.googleapis.com", call.url.authority)
            assertEquals("/drive/v3/files/A_1", call.url.path)
            assertEquals(setOf("alt=media", "supportsAllDrives=true"), call.url.query.split("&").toSet())
            assertEquals("GET", call.requestMethod)
            assertFalse(call.instanceFollowRedirects)
            assertFalse(call.useCaches)
            assertEquals("identity", call.getRequestProperty("Accept-Encoding"))
            assertNull(call.getRequestProperty("Range"))
            assertTrue(call.disconnected)
        }
    }

    @Test fun repeatedDenialAndRedirectStopBeforeWritingAnyData() {
        responses.add(Reply(401))
        responses.add(Reply(401))
        assertEquals(R.string.drive_sign_in, failure().messageId)
        assertEquals(listOf(false, true), refreshes)
        responses.add(Reply(403))
        assertEquals(R.string.drive_no_access, failure().messageId)
        responses.add(Reply(302, headers = mapOf("Location" to "https://example.invalid/")))
        assertEquals(302, failure().status)
        assertEquals(4, requests.size)
        assertTrue(requests.all { it.disconnected && !it.mediaOpened && !it.instanceFollowRedirects })
        assertEquals(0, output.size())
    }

    @Test fun rateLimitPropagatesServerDelayWithoutRetryOrTokenRefresh() {
        responses.add(Reply(429, headers = mapOf("Retry-After" to "15")))
        val limit = failure()
        assertEquals(R.string.drive_limited, limit.messageId)
        assertEquals(15_000L, limit.retryAfterMillis)
        assertTrue(limit.advice!!.fromServer)
        assertEquals(listOf(false), refreshes)
        assertTrue(requests.single().disconnected)
        assertEquals(0, output.size())
    }

    @Test fun rejectsInconsistentStatusHeadersAndBodySizeEvenWithoutContentLength() {
        for (reply in listOf(
            Reply(206, bytes, mapOf("Content-Range" to "bytes 0-3/4")),
            Reply(200, bytes, mapOf("Content-Range" to "bytes 0-3/4")),
            Reply(200, bytes, mapOf("Content-Encoding" to "gzip"))
        )) {
            responses.add(reply)
            problem(R.string.drive_bad_response) { restore.download(item, output, meter) }
            assertFalse(requests.last().mediaOpened)
        }
        for (reply in listOf(
            Reply(200, bytes, mapOf("Content-Length" to "5")),
            Reply(200, bytes.copyOf(5)),
            Reply(200, bytes.copyOf(3))
        )) {
            responses.add(reply)
            problem(R.string.restore_network_size) { restore.download(item, output, meter) }
        }
        assertTrue(requests.all { it.disconnected })
    }

    @Test fun emptyFileIsAcceptedOnlyWithAnEmptyBody() {
        val empty = item.copy(size = 0)
        responses.add(Reply(200))
        restore.download(empty, output, meter)
        responses.add(Reply(200, bytes))
        problem(R.string.restore_network_size) { restore.download(empty, output, meter) }
        assertEquals(0, output.size())
    }

    @Test fun interruptedNetworkIsReportedWithoutAppendingARetryToThePartialOutput() {
        val stream = object : InputStream() {
            var first = true
            override fun read(): Int = error("Expected buffered read")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (!first) throw IOException()
                first = false
                buffer[offset] = bytes.first()
                return 1
            }
        }
        responses.add(Reply(200, input = stream))
        problem(R.string.drive_network_error) { restore.download(item, output, meter) }
        assertArrayEquals(bytes.copyOf(1), output.toByteArray())
        assertTrue(requests.single().disconnected)
    }

    @Test fun failedDiskWriteIsNotReportedAsANetworkFailure() {
        val diskFull = IOException()
        val sink = object : OutputStream() { override fun write(value: Int) = throw diskFull }
        responses.add(Reply(200, bytes))
        assertSame(diskFull, assertThrows(IOException::class.java) { restore.download(item, sink, meter) })
        assertTrue(requests.single().disconnected)
    }

    @Test fun pausingClosesTheSocketBeforeWaitingAndResumesFromTheWrittenByteCount() {
        val suffix = Reply(206, bytes, mapOf("Content-Range" to "bytes 262144-262147/262148", "Content-Length" to "4"))
        resumeAfterPrefix(suffix)
        assertEquals("bytes=262144-", requests.last().getRequestProperty("Range"))
        assertArrayEquals(prefix + bytes, output.toByteArray())
        assertTrue(requests.all { it.disconnected })
    }

    @Test fun neverAppendsFullResponseOrWrongRangeAfterPause() {
        for (reply in listOf(
            Reply(200, prefix + bytes),
            Reply(206, bytes),
            Reply(206, bytes, mapOf("Content-Range" to "bytes 262143-262146/262148")),
            Reply(206, bytes, mapOf("Content-Range" to "bytes 262144-262147/262149"))
        )) {
            output.reset()
            problem(R.string.drive_bad_response) { resumeAfterPrefix(reply) }
            assertArrayEquals(prefix, output.toByteArray())
            assertFalse(requests.last().mediaOpened)
            assertTrue(requests.last().disconnected)
        }
    }

    @Test fun cancellationAfterReadPreventsWritingTheBlockAndReleasesTheConnection() {
        var cancel = false
        val stream = object : InputStream() {
            override fun read(): Int = error("Expected buffered read")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                cancel = true
                return 1
            }
        }
        responses.add(Reply(200, input = stream))
        val reporter = object : Reporter {
            override fun update(file: String, sent: Long, size: Long, totalSent: Long, total: Long, waiting: Boolean) = Unit
            override fun checkpoint(wait: Boolean): Boolean {
                if (cancel) throw CancellationException()
                return false
            }
        }
        assertThrows(CancellationException::class.java) { restore.download(item, output, Meter(reporter, 4)) }
        assertEquals(0, output.size())
        assertTrue(requests.single().disconnected)
    }

    private val prefix by lazy { ByteArray(256 * 1024) { it.toByte() } }

    private fun resumeAfterPrefix(suffix: Reply) {
        val size = (prefix.size + bytes.size).toLong()
        responses.add(Reply(200, prefix + bytes))
        responses.add(suffix)
        val reporter = object : Reporter {
            var paused = false
            override fun update(file: String, sent: Long, size: Long, totalSent: Long, total: Long, waiting: Boolean) {
                paused = sent == prefix.size.toLong()
            }
            override fun checkpoint(wait: Boolean): Boolean {
                if (!paused) return false
                if (wait) {
                    assertTrue(requests.last().disconnected)
                    paused = false
                }
                return true
            }
        }
        restore.download(item.copy(size = size), output, Meter(reporter, size))
    }

    private fun problem(id: Int, block: () -> Unit) {
        assertEquals(id, assertThrows(Problem::class.java) { block() }.messageId)
    }

    private fun failure() = assertThrows(DriveFailure::class.java) { restore.download(item, output, meter) }

    private class Reply(
        val status: Int,
        body: ByteArray = byteArrayOf(),
        val headers: Map<String, String> = emptyMap(),
        val input: InputStream = body.inputStream()
    )

    private class Connection(url: URL, private val reply: Reply) : HttpsURLConnection(url) {
        var disconnected = false
        var mediaOpened = false
        override fun getHeaderField(name: String?) = reply.headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        override fun getResponseCode() = reply.status
        override fun getInputStream() = reply.input.also { mediaOpened = true }
        override fun getErrorStream() = reply.input
        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }
}
