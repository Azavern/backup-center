package id.azavern.backupcenter

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SessionCacheTest {
    @Test fun changingTabsDoesNotInvalidatePageContents() {
        val home = UiState(initialized = true, quota = Quota(1, 4))
        val pages = home.pageContent()
        Tab.entries.forEach { assertEquals(pages, home.copy(tab = it).pageContent()) }
        assertTrue(pages != home.copy(quota = Quota(2, 4)).pageContent())
        assertTrue(pages != home.copy(browser = Browser(loading = true)).pageContent())
        assertTrue(pages != home.copy(parallel = false).pageContent())
        assertTrue(pages != home.copy(askCancel = true).pageContent())
    }

    private class CountingDrive : Drive {
        val root = Remote("top", "Root", FOLDER)
        val sub = Remote("nested", "Nested", FOLDER, listOf(root.id))
        var text = "old.txt"
        val requests = mutableListOf<String>()

        override fun get(id: String): Remote {
            requests += "get:$id"
            return when (id) {
                "root", root.id -> root
                sub.id -> sub
                else -> error(id)
            }
        }

        override fun children(parent: String): List<Remote> {
            requests += "list:$parent"
            return if (parent == root.id) listOf(sub) else listOf(Remote("file", text, "text/plain"))
        }
    }

    @Test fun oneLevelSharedByBrowserAndPickerRefreshesOnlyItsOwnPage() = runBlocking {
        val drive = CountingDrive()
        val cache = SessionCache(this)
        val root = cache.open("A", Browser(), false) { drive }
        assertEquals(listOf("get:root", "list:top"), drive.requests)
        assertEquals(root, cache.open("A", Browser(path = root.path), false) { error("duplicate") })
        val nested = Browser(path = root.path + drive.sub, query = "old")
        val result = cache.open("A", nested, false) { drive }
        assertEquals("old.txt", result.visible.single().name)
        drive.text = "new.txt"
        assertEquals("old.txt", cache.open("A", nested, false) { drive }.items.single().name)
        assertTrue(cache.open("A", nested, true) { drive }.visible.isEmpty())
        val picker = cache.open("A", nested.copy(query = ""), false) { error("duplicate") }
        assertEquals("new.txt", picker.visible.single().name)
        assertEquals(root, cache.open("A", Browser(), false) { error("root evicted") })
        assertEquals(6, drive.requests.size)
        assertEquals(CacheSummary(2, 2, 0), cache.summary())
    }

    @Test fun returningToSameSessionKeepsQuotaFolderAndFilterWithoutLoading() = runBlocking {
        val cache = SessionCache(this)
        val drive = CountingDrive()
        val quota = cache.quota("A", false) { Quota(2, 10) }
        val root = cache.open("A", Browser(), false) { drive }
        val target = Browser(path = root.path + drive.sub, query = "old", loading = true)
        val page = cache.open("A", target, false) { drive }
        drive.text = "new.txt"
        repeat(5) {
            assertEquals(quota, cache.quota("A", false) { error("duplicate") })
            assertEquals(root, cache.cachedFolder("A", Browser()))
            assertEquals(root, cache.cachedFolder("A", Browser(path = root.path)))
            val cached = checkNotNull(cache.cachedFolder("A", target))
            assertEquals(page, cached)
            assertFalse(cached.loading)
            assertEquals("old.txt", cached.visible.single().name)
        }
        assertEquals(4, drive.requests.size)
        assertNull(cache.cachedFolder("B", target))
        assertNull(SessionCache(this).cachedFolder("A", target))
        assertEquals("new.txt", cache.open("A", target, true) { drive }.items.single().name)
        assertTrue(checkNotNull(cache.cachedFolder("A", target)).visible.isEmpty())
        cache.clear("A")
        assertNull(cache.cachedFolder("A", target))
        assertTrue(cache.summary().empty)
    }

    @Test fun emptyFolderIsReadyExceptDuringAnExplicitRefresh() = runBlocking {
        val cache = SessionCache(this)
        val drive = CountingDrive()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        var refreshing = false
        val source = object : Drive by drive {
            override fun children(parent: String): List<Remote> {
                if (!refreshing) return emptyList()
                started.complete(Unit)
                check(release.await(5, TimeUnit.SECONDS))
                return listOf(drive.sub)
            }
        }
        val root = cache.open("A", Browser(), false) { source }
        assertEquals(root, cache.cachedFolder("A", Browser(loading = true)))
        refreshing = true
        val update = async { cache.open("A", Browser(), true) { source } }
        started.await()
        assertNull(cache.cachedFolder("A", Browser()))
        val picker = async(start = CoroutineStart.UNDISPATCHED) {
            cache.open("A", Browser(path = root.path), false) { error("duplicate") }
        }
        release.countDown()
        assertEquals(update.await(), picker.await())
        assertEquals(listOf(drive.sub), checkNotNull(cache.cachedFolder("A", Browser())).items)
    }

    @Test fun accountsAndQuotaStayIsolatedEvenForMatchingFolderIds() = runBlocking {
        val drive = CountingDrive()
        val cache = SessionCache(this)
        cache.open("A", Browser(), false) { drive }
        cache.open("B", Browser(), false) { drive }
        assertEquals(4, drive.requests.size)
        cache.rememberQuota("A", Quota(1, 2))
        cache.quota("B", false) { Quota(2, 3) }
        assertEquals(1L, cache.quota("A", false) { error("duplicate") }.used)
        assertEquals(5L, cache.quota("A", true) { Quota(5, 8) }.used)
        cache.clear("A")
        assertEquals(CacheSummary(1, 1, 1), cache.summary())
        assertEquals(2L, cache.quota("B", false) { error("lost B") }.used)
        cache.open("B", Browser(), false) { error("lost B") }
        cache.open("A", Browser(), false) { drive }
        assertEquals(6, drive.requests.size)
        cache.clear()
        assertTrue(cache.summary().empty)
    }

    @Test fun failuresCanBeRetriedAndStaleResponsesCannotRestoreClearedData() = runBlocking {
        val cache = SessionCache(this)
        val failure = runCatching { cache.quota("A", false) { throw IOException("offline") } }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertTrue(cache.summary().empty)
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val stale = async {
            cache.quota("A", false) {
                started.complete(Unit)
                release.await(5, TimeUnit.SECONDS)
                Quota(10, 20)
            }
        }
        started.await()
        cache.clear()
        release.countDown()
        stale.join()
        assertTrue(stale.isCancelled)
        assertTrue(cache.summary().empty)
        assertEquals(20L, cache.quota("A", false) { Quota(20, 30) }.used)
    }

    @Test fun overlappingReadersShareOneRequest() = runBlocking {
        val cache = SessionCache(this)
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val first = async {
            cache.quota("A", false) {
                started.complete(Unit)
                check(release.await(5, TimeUnit.SECONDS))
                Quota(10, 20)
            }
        }
        started.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            cache.quota("A", false) { error("duplicate") }
        }
        release.countDown()
        assertEquals(first.await(), second.await())
    }

    @Test fun sharedRefreshGateAcceptsOneTapPerFiveSeconds() {
        var elapsed = 101L
        val gate = RefreshGate { elapsed }
        assertTrue(gate.start())
        repeat(50) { assertFalse(gate.start()) }
        elapsed += 4999
        assertFalse(gate.start())
        assertEquals(1L, gate.remaining)
        elapsed++
        assertTrue(gate.start())
        assertEquals(5000L, gate.remaining)
    }
}
