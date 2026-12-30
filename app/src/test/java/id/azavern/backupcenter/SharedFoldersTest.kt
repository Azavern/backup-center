package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLDecoder
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

class SharedFoldersTest {
    private val source = "https://drive.google.com/drive/u/1/folders/from?usp=sharing&resourcekey=src-key"
    private val target = "https://drive.google.com/open?id=to&resourcekey=dst-key"
    private var canList = true
    private var canAdd = true
    private var canCopy = true
    private var shortcut = false
    private var missingCapabilities = false
    private var copyAlreadyExists = false
    private val calls = mutableListOf<Request>()

    private fun drive() = GoogleDrive("acting", DriveTransport(token = { "fixture" },
        connect = { Request(it).also { request -> calls.add(request) } }, pause = {}))

    private fun prepare(): DrivePlan {
        val form = ToolForm(Tool.CLONE, source = drive().resolveSharedFolder(source, false),
            target = drive().resolveSharedFolder(target, true))
        return form.plan(drive(), "acting")
    }

    private fun reject(id: Int, action: () -> Unit) {
        assertEquals(id, assertThrows(Problem::class.java) { action() }.messageId)
        assertTrue(calls.none { it.requestMethod != "GET" })
    }

    @Test fun recognizesDriveLinksAndRawIdsWithoutFollowingSuppliedUrls() {
        assertEquals("from", parseSharedFolder(source).id)
        assertEquals("src-key", parseSharedFolder(source).key)
        assertEquals("to", parseSharedFolder(target).id)
        assertEquals("abc_def-134", parseSharedFolder(" abc_def-134 ").id)
        assertEquals("from", parseSharedFolder("https://drive.google.com/drive/folders/from/").id)
        assertEquals("from", parseSharedFolder("https://drive.google.com/folderview?id=from").id)
        for (link in listOf("", "root", "/folders/extra", "http://drive.google.com/open?id=src",
                "https://drive.google.com.example.com/open?id=src", "https://user@drive.google.com/open?id=src",
                "https://drive.google.com/file/d/file/view", "$source&resourcekey=second",
                "$source&id=wrong", "https://drive.google.com/open?id=src&resourcekey=x%0ay",
                "$target&ID=duplicate", "https://drive.google.com/drive/folders/../other")) {
            reject(R.string.clone_link_invalid) { drive().resolveSharedFolder(link, false) }
        }
        assertTrue(calls.isEmpty())
    }

    @Test fun publicLinksAreResolvedByOneActiveAccountAndKeysAreScopedToReferencedItems() {
        val plan = prepare()
        assertEquals("acting", plan.account)
        assertEquals(1, plan.lines.count { !it.skipped })
        assertTrue(calls.all { it.requestMethod == "GET" })
        assertFalse(plan.toString().contains("src-key"))
        val active = drive()
        assertEquals(1, plan.apply(Changes(active)))
        val copy = calls.single { it.requestMethod == "POST" }
        assertEquals("/drive/v3/files/photo/copy", copy.url.path)
        assertEquals(setOf("photo/file-key", "to/dst-key"), copy.keyHeader?.split(',')?.toSet())
        val payload = JSONObject(copy.sent.toString("UTF-8"))
        assertEquals("to", payload.getJSONArray("parents").getString(0))
        assertEquals("photo", payload.getJSONObject("appProperties").getString("cloneSource"))
        assertTrue(calls.all { it.url.host == "www.googleapis.com" && !it.url.query.contains("-key") })
        assertTrue(calls.filter { it.url.path.endsWith("/from") }.all { it.keyHeader == "from/src-key" })
        assertTrue(calls.filter { it.url.path.endsWith("/to") }.all { it.keyHeader == "to/dst-key" })
        assertTrue(calls.filter { it.url.path.endsWith("/files") }.all { it.keyHeader != null })
        assertTrue(calls.all { it.getRequestProperty("Authorization") == "Bearer fixture" })
        assertEquals(Remote("from", "Source", FOLDER), active.get("from"))
        assertNull(calls.last().keyHeader)
        assertFalse(calls.last().url.query.contains("capabilities"))
    }

    @Test fun permissionRevokedAfterPreviewStopsBeforeTheFirstWrite() {
        val plan = prepare()
        canAdd = false
        val backend = drive()
        reject(R.string.clone_add_denied) { plan.apply(Changes(backend)) }
        backend.get("from")
        assertNull(calls.last().keyHeader)
        canAdd = true
        canCopy = false
        reject(R.string.clone_copy_denied) { plan.apply(Changes(backend)) }
    }

    @Test fun deniedOrUnknownCapabilitiesAndShortcutRootsNeverReachMutation() {
        canList = false
        reject(R.string.clone_list_denied) { drive().resolveSharedFolder(source, false) }
        canList = true
        missingCapabilities = true
        reject(R.string.clone_list_denied) { drive().resolveSharedFolder(target, true) }
        missingCapabilities = false
        shortcut = true
        reject(R.string.clone_folders) { drive().resolveSharedFolder(source, false) }
        shortcut = false
        canCopy = false
        reject(R.string.clone_copy_denied) { prepare() }
        copyAlreadyExists = true
        assertFalse(prepare().actionable)
        assertTrue(calls.none { it.requestMethod != "GET" })
    }

    @Test fun resourceKeyHeaderCannotBeSentToAnUnrelatedHost() {
        val access = CloneAccess()
        val request = Request(URL("https://example.org/"))
        access.withLinks(listOf(parseSharedFolder(source))) {
            reject(R.string.drive_bad_path) { requireNotNull(access.header("from"))(request) }
        }
        assertNull(request.keyHeader)
        assertNull(access.header("from"))
    }

    private fun folder(id: String, name: String) = JSONObject().put("id", id).put("name", name)
        .put("mimeType", if (shortcut) SHORTCUT else FOLDER).apply {
            if (!missingCapabilities) put("capabilities", JSONObject()
                .put("canListChildren", canList).put("canAddChildren", id == "to" && canAdd))
        }

    private fun photo(copy: Boolean) = JSONObject().put("id", if (copy) "duplicate" else "photo")
        .put("name", "image.png").put("mimeType", "image/png")
        .put("parents", JSONArray().put(if (copy) "to" else "from"))
        .put("capabilities", JSONObject().put("canCopy", canCopy))
        .apply {
            if (copy) put("appProperties", JSONObject().put("cloneSource", "photo"))
            else put("resourceKey", "file-key")
        }

    private inner class Request(url: URL) : HttpsURLConnection(url) {
        val keyHeader get() = getRequestProperty("X-Goog-Drive-Resource-Keys")
        val sent = ByteArrayOutputStream()
        override fun disconnect() = Unit
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getOutputStream() = sent
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
        override fun getInputStream() = when (url.path.substringAfter("files")) {
            "/from" -> folder("from", "Source")
            "/to" -> folder("to", "Target")
            "/photo" -> photo(false)
            "/photo/copy" -> photo(true)
            "" -> {
                val query = URLDecoder.decode(url.query, "UTF-8")
                val files = JSONArray()
                if ("'from' in parents" in query) files.put(photo(false))
                if ("'to' in parents" in query && copyAlreadyExists) files.put(photo(true))
                JSONObject().put("files", files)
            }
            else -> error("Unexpected request")
        }.toString().byteInputStream()
    }
}
