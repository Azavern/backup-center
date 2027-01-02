package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.URLDecoder
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

class DriveTest {
    private fun item(id: String, name: String, parent: String? = "top", mime: String = FOLDER) =
        JSONObject().put("id", id).put("name", name).put("mimeType", mime).put("trashed", false).apply {
            if (parent != null) put("parents", JSONArray().put(parent))
        }

    private fun page(vararg items: JSONObject, next: String? = null): JSONObject =
        JSONObject().put("files", JSONArray(items.toList())).put("nextPageToken", next)

    private val replies = ArrayDeque<Pair<Int, JSONObject>>()
    private val connections = mutableListOf<FakeConnection>()
    private val refreshes = mutableListOf<Boolean>()
    private val pauses = mutableListOf<Long>()
    private val drive = GoogleDrive("Fixture", DriveTransport(
        token = { force ->
            refreshes.add(force)
            if (force) "renewed" else "first"
        },
        connect = { url ->
            val (status, body) = replies.removeFirst()
            if (status == 0) throw IOException()
            FakeConnection(url, status, body.toString()).also { connections.add(it) }
        },
        pause = { pauses.add(it) }
    ))

    @Test fun rootAliasPaginationAndMetadataAreVerified() {
        replies.add(200 to item("top", "Drive", null))
        replies.add(200 to page(item("sub", "Zoo"), next = "a + /&b"))
        val file = item("abc", "Arsip", mime = "text/plain")
            .put("size", "12345678901")
            .put("sha256Checksum", "AB".repeat(32))
            .put("md5Checksum", "cd".repeat(16))
            .put("appProperties", JSONObject().put("cloneSource", "source"))
        replies.add(200 to page(file, item("short", "Link", mime = SHORTCUT)))

        val results = drive.children("root")
        assertEquals(listOf("abc", "short", "sub"), results.map { it.id })
        assertEquals(12345678901L, results.first().size)
        assertEquals("ab".repeat(32), results.first().sha256)
        assertEquals("cd".repeat(16), results.first().md5)
        assertEquals("source", results.first().cloneSource)
        assertTrue(results[1].shortcut)
        assertTrue(results[2].folder)
        val params = connections.last().url.query.split("&").associate {
            it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
        }
        assertEquals("'top' in parents and trashed = false", params["q"])
        assertEquals("a + /&b", params["pageToken"])
        assertTrue(connections.all { it.closed && it.requestMethod == "GET" && !it.instanceFollowRedirects })
    }

    @Test fun rejectsIncompleteRepeatedOrMisparentedPages() {
        replies.add(200 to page(next = "same"))
        replies.add(200 to page(next = "same"))
        problem(R.string.drive_incomplete_list) { drive.children("top") }
        replies.add(200 to page().put("incompleteSearch", true))
        problem(R.string.drive_incomplete_list) { drive.children("top") }
        replies.add(200 to page(item("abc", "file", "other")))
        problem(R.string.drive_incomplete_list) { drive.children("top") }
        val file = item("abc", "file")
        replies.add(200 to page(file, file))
        problem(R.string.drive_incomplete_list) { drive.children("top") }
    }

    @Test fun folderShortcutsResolveToTheOriginalIdAndKeepTheirReturnPath() {
        val root = item("top", "Drive", null).toRemote()
        val parent = item("parent", "Pintasan").toRemote()
        val shortcut = item("link", "Alias", parent.id, SHORTCUT).put("shortcutDetails",
            JSONObject().put("targetId", "destination").put("targetMimeType", FOLDER)
                .put("targetResourceKey", "fixture-key"))
        val entry = shortcut.toRemote()
        assertTrue(entry.folderShortcut)
        assertEquals(entry, shortcut.toRemote())
        assertFalse(entry.toString().contains("fixture-key"))
        replies.add(200 to shortcut)
        replies.add(200 to item("destination", "Folder asli", "deepFolder"))
        replies.add(200 to page(item("file", "A.txt", "destination", "text/plain")))
        val opened = Browser(path = listOf(root, parent, entry)).open(drive)
        assertEquals(listOf(root, parent), opened.path.dropLast(1))
        assertEquals("destination", opened.folder!!.id)
        assertEquals("Folder asli", opened.folder!!.name)
        assertEquals(listOf("file"), opened.items.map { it.id })
        assertTrue(opened.requiresResourceKey)
        assertEquals(listOf("/drive/v3/files/link", "/drive/v3/files/destination", "/drive/v3/files"),
            connections.map { it.url.path })
        assertNull(connections.first().getRequestProperty("X-Goog-Drive-Resource-Keys"))
        assertTrue(connections.drop(1).all {
            it.getRequestProperty("X-Goog-Drive-Resource-Keys") == "destination/fixture-key" &&
                !it.url.toString().contains("fixture-key")
        })
    }

    @Test fun invalidShortcutRoutesAndFileTargetsDoNotOpenAsFolders() {
        val root = item("top", "Drive", null).toRemote()
        val deep = item("deep", "Subfolder").toRemote()
        fun shortcut(target: String, mime: String) = item("link", "Alias", deep.id, SHORTCUT).put("shortcutDetails",
            JSONObject().put("targetId", target).put("targetMimeType", mime))
        val back = shortcut(root.id, FOLDER)
        replies.add(200 to back)
        problem(R.string.shortcut_loop) { Browser(path = listOf(root, deep, back.toRemote())).open(drive) }
        val file = shortcut("document", "text/plain")
        replies.add(200 to file)
        problem(R.string.shortcut_unavailable) { Browser(path = listOf(root, deep, file.toRemote())).open(drive) }
        val changed = shortcut("renamed", FOLDER)
        replies.add(200 to changed)
        problem(R.string.preview_changed) { Browser(path = listOf(root, deep, back.toRemote())).open(drive) }
        assertEquals(listOf("/drive/v3/files/link"), connections.map { it.url.path }.distinct())
    }

    @Test fun modifiedTimeIsOnlyRequestedByTheScopedComparisonDrive() {
        val dated = item("abc", "Folder").put("modifiedTime", "2026-12-30T00:00:00.123Z")
        replies.add(200 to dated)
        val result = drive.withDuplicateDates().get("abc")
        assertEquals(java.time.Instant.parse("2026-12-30T00:00:00.123Z").toEpochMilli(), result.modified)
        assertTrue(connections.last().url.query.contains("modifiedTime"))
        replies.add(200 to item("abc", "Folder"))
        assertNull(drive.get("abc").modified)
        assertFalse(connections.last().url.query.contains("modifiedTime"))
    }

    @Test fun malformedMetadataAndUnsafeQueriesFailBeforeUse() {
        problem(R.string.drive_bad_response) { drive.children("x' or trashed = true") }
        problem(R.string.drive_bad_response) { drive.get("../about") }
        assertTrue(connections.isEmpty())
        replies.add(200 to item("different", "filename"))
        problem(R.string.drive_bad_response) { drive.get("requested") }
        problem(R.string.drive_trashed) { item("abc", "x").put("trashed", true).toRemote() }
        problem(R.string.drive_bad_response) { item("abc", "x").put("size", "-1").toRemote() }
        problem(R.string.drive_bad_response) { item("abc", "x").put("md5Checksum", "bad").toRemote() }
    }

    @Test fun unauthorizedRefreshesOnlyOnceAndRedirectsNeverRetry() {
        replies.add(401 to JSONObject())
        replies.add(401 to JSONObject())
        assertEquals(401, assertThrows(DriveFailure::class.java) { drive.get("item") }.status)
        assertEquals(listOf(false, true), refreshes)
        assertEquals("Bearer renewed", connections.last().getRequestProperty("Authorization"))
        replies.add(302 to JSONObject())
        assertFalse(assertThrows(DriveFailure::class.java) { drive.get("item") }.retryable)
        assertTrue(pauses.isEmpty())
    }

    @Test fun serviceErrorsStopReadsButOfflineIoCanRetry() {
        val error = JSONObject("""{"error":{"errors":[{"reason":"userRateLimitExceeded"}]}}""")
        replies.add(403 to error)
        val limit = assertThrows(DriveFailure::class.java) { drive.get("item") }
        assertEquals(R.string.drive_limited, limit.userMessage())
        assertTrue(limit.advice?.fromServer == false)
        replies.add(503 to JSONObject())
        assertEquals(503, assertThrows(DriveFailure::class.java) { drive.get("item") }.status)
        replies.add(200 to item("ok", "ok"))
        assertEquals("ok", drive.get("ok").id)
        assertTrue(pauses.isEmpty())
        replies.add(403 to JSONObject())
        assertFalse(assertThrows(DriveFailure::class.java) { drive.get("item") }.retryable)
        repeat(3) { replies.add(0 to JSONObject()) }
        problem(R.string.drive_network_error) { drive.get("item") }
    }

    @Test fun protectionUsesAnExactChainAndAlsoChecksPlannedFolders() {
        val chain = listOf(
            Remote("leaf", "backup", "text/plain", listOf("daily")),
            Remote("daily", "dailox", FOLDER, listOf("center")),
            Remote("center", "BACKUP-CENTER", FOLDER, listOf("group")),
            Remote("group", "Nihilism", FOLDER)
        )
        val result = FixtureDrive(chain).branch("leaf")
        assertEquals(chain, result)
        problem(R.string.drive_protected) { protect(result) }
        problem(R.string.drive_protected) { protect(listOf(Remote("", "dailox", FOLDER)) + result.drop(2)) }
        protect(result.dropLast(1))
        assertNull(result.named("missing"))
        assertEquals("center", result.named("BACKUP-CENTER")?.id)
        problem(R.string.drive_ambiguous) { (result + result).named("backup") }
    }

    @Test fun cyclesMultipleParentsAndShortcutAncestorsCannotResolve() {
        val leaf = Remote("a", "A", FOLDER, listOf("b"))
        val parent = Remote("b", "B", FOLDER, listOf("a"))
        problem(R.string.drive_bad_path) { FixtureDrive(listOf(leaf, parent)).branch("a") }
        problem(R.string.drive_bad_path) {
            FixtureDrive(listOf(leaf.copy(parents = listOf("b", "c")))).branch("a")
        }
        problem(R.string.drive_bad_path) { FixtureDrive(listOf(leaf, parent.copy(mime = SHORTCUT))).branch("a") }
    }

    @Test fun retryDateUsesGoogleClockEvenWhenPhoneTimeDiffers() {
        val url = URL("https://example.test")
        val reply = FakeConnection(url, 429, "not JSON", mapOf(
            "Date" to "Wed, 30 Dec 2026 02:00:00 GMT",
            "Retry-After" to "Wed, 30 Dec 2026 02:01:23 GMT"
        ))
        val failure = reply.driveFailure(429)
        assertEquals(83_000L, failure.retryAfterMillis)
        assertTrue(failure.advice!!.fromServer)
        val invalid = FakeConnection(url, 503, "{}", mapOf("Retry-After" to "later"))
        assertFalse(invalid.driveFailure(503).advice!!.fromServer)
    }

    private fun problem(message: Int, block: () -> Unit) {
        assertEquals(message, assertThrows(Problem::class.java) { block() }.messageId)
    }

    private class FixtureDrive(val items: List<Remote>) : Drive {
        override fun get(id: String) = items.single { it.id == id }
        override fun children(parent: String) = items.filter { parent in it.parents }
    }

    private class FakeConnection(url: URL, val status: Int, val body: String,
                                 val headers: Map<String, String> = emptyMap()) : HttpsURLConnection(url) {
        override fun getHeaderField(name: String?) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        var closed = false
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun connect() = Unit
        override fun getResponseCode() = status
        override fun getInputStream(): InputStream = body.byteInputStream()
        override fun getErrorStream(): InputStream = body.byteInputStream()
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }
}
