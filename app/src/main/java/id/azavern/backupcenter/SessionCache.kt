package id.azavern.backupcenter

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible

data class CacheSummary(val folders: Int = 0, val entries: Int = 0, val quotas: Int = 0) {
    val empty get() = folders == 0 && quotas == 0
}

// Owned by one ViewModel session, including while its activity is in the background.
// Accessed only on the ViewModel dispatcher. Workers return immutable snapshots.
internal class SessionCache(private val scope: CoroutineScope) {
    private data class FolderKey(val account: String, val folder: String?)
    private val quotas = Requests<String, Quota>(scope)
    private val folders = Requests<FolderKey, Browser>(scope)

    fun summary() = CacheSummary(folders.saved.size, folders.saved.values.sumOf { it.items.size }, quotas.saved.size)

    fun rememberQuota(account: String, quota: Quota) {
        quotas.drop { it == account }
        quotas.saved[account] = quota
    }

    suspend fun quota(account: String, refresh: Boolean, fetch: () -> Quota) =
        quotas.read(account, refresh, fetch)

    // Both an empty route and the resolved My Drive root denote the same page.
    private fun Browser.key(account: String) = FolderKey(account, if (nested) folder?.id else null)

    private fun Browser.show(page: Browser) = Browser(
        path = path.dropLast(1) + checkNotNull(page.folder), query = query, items = page.items
    )

    // Check this before emitting a loading state, even for a folder with no children.
    fun cachedFolder(account: String, target: Browser): Browser? =
        folders.ready(target.key(account))?.let { target.show(it) }

    suspend fun open(account: String, target: Browser, refresh: Boolean, drive: () -> Drive): Browser {
        val page = folders.read(target.key(account), refresh) { target.copy(query = "").open(drive()) }
        return target.show(page)
    }

    fun clear(account: String? = null) {
        folders.drop { account == null || it.account == account }
        quotas.drop { account == null || it == account }
    }

    private class Requests<K, V : Any>(private val scope: CoroutineScope) {
        val saved = mutableMapOf<K, V>()
        private val pending = mutableMapOf<K, Deferred<Result<V>>>()

        fun ready(key: K): V? = if (key in pending) null else saved[key]

        suspend fun read(key: K, refresh: Boolean, fetch: () -> V): V {
            pending[key]?.let { return it.await().getOrThrow() }
            if (!refresh) saved[key]?.let { return it }
            val request = scope.async(start = CoroutineStart.LAZY) {
                runCatching { runInterruptible(Dispatchers.IO, block = fetch) }
            }
            pending[key] = request
            try {
                val value = request.await().getOrThrow()
                if (pending[key] === request) saved[key] = value
                return value
            } finally {
                if (pending[key] === request) pending.remove(key)
            }
        }

        fun drop(matches: (K) -> Boolean) {
            saved.keys.removeAll(matches)
            pending.keys.filter(matches).forEach { pending.remove(it)?.cancel() }
        }
    }
}

// The clock measures elapsed time since boot. Changing Android's date cannot shorten the delay.
internal class RefreshGate(private val elapsed: () -> Long) {
    private var until = 0L
    val remaining get() = (until - elapsed()).coerceAtLeast(0L)

    fun start(): Boolean {
        val now = elapsed()
        if (now < until) return false
        until = now + 5_000L
        return true
    }
}
