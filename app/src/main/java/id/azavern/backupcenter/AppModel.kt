package id.azavern.backupcenter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Tab.enabled get() = this == Tab.HOME || this == Tab.DRIVE || this == Tab.ACCOUNTS

data class ImportDraft(
    val name: String = "",
    val client: String? = null,
    val token: String? = null,
    val primary: Boolean = false
) {
    val ready get() = name.isNotBlank() && client != null && token != null
}

data class UiState(
    val registry: Registry = Registry(),
    val initialized: Boolean = false,
    val tab: Tab = Tab.HOME,
    val quota: Quota? = null,
    val quotaError: Int? = null,
    val quotaLoading: Boolean = false,
    val browser: Browser = Browser(),
    val busy: Boolean = false,
    val error: Int? = null,
    val draft: ImportDraft? = null,
    val removing: String? = null
)

fun Exception.userMessage() = when (this) {
    is Problem -> messageId
    is DriveFailure -> when (status) {
        401 -> R.string.account_refresh_error
        403 -> R.string.drive_no_access
        404 -> R.string.drive_missing
        429 -> R.string.drive_limited
        else -> R.string.drive_failed
    }
    is SecurityException -> R.string.storage_denied
    is CancellationException -> throw this
    else -> R.string.unavailable
}

class AppModel(private val accounts: Accounts) : ViewModel() {
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    val current get() = state.value

    private var browseRequest = 0
    private var quotaRequest = 0

    init { load() }

    fun openImport() = change { it.copy(draft = ImportDraft()) }

    fun go(tab: Tab) {
        if (current.busy) return
        change { it.copy(tab = tab, error = null) }
        if (tab == Tab.DRIVE && current.browser.folder == null) browse(emptyList())
        if (tab == Tab.HOME) refresh()
    }

    fun refresh() {
        val name = current.registry.active ?: return
        val request = ++quotaRequest
        change { it.copy(quotaLoading = true, quotaError = null) }
        viewModelScope.launch {
            try {
                val (quota, registry) = withContext(Dispatchers.IO) { accounts.quota(name) to accounts.registry() }
                if (request == quotaRequest && current.registry.active == name) {
                    change { it.copy(quota = quota, quotaLoading = false, registry = registry) }
                }
            } catch (e: Exception) {
                if (request == quotaRequest) change { it.copy(quotaLoading = false, quotaError = e.userMessage()) }
            }
        }
    }

    fun browse(path: List<Remote>) {
        val name = current.registry.active ?: return
        val request = ++browseRequest
        val target = Browser(path = path, loading = true)
        change { it.copy(browser = target) }
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { target.open(GoogleDrive(accounts, name)) }
            } catch (e: Exception) {
                target.copy(loading = false, error = e.userMessage())
            }
            if (request == browseRequest) change { it.copy(browser = result) }
        }
    }

    fun search(text: String) = change { it.copy(browser = it.browser.copy(query = text)) }

    fun change(update: (UiState) -> UiState) = mutable.update(update)

    fun <T> work(task: () -> T, done: (T) -> Unit) {
        if (current.busy) return
        change { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { task() }
                change { it.copy(busy = false) }
                done(result)
            } catch (e: Exception) {
                change { it.copy(busy = false, error = e.userMessage()) }
            }
        }
    }

    fun load() = updateAccount {}
    fun select(name: String) = updateAccount { accounts.select(name) }
    fun primary(name: String) = updateAccount { accounts.setPrimary(name) }
    fun remove(name: String) {
        change { it.copy(removing = null) }
        updateAccount { accounts.remove(name) }
    }

    fun saveAccount() {
        val d = current.draft ?: return
        if (d.ready) updateAccount { accounts.add(d.name.trim(), d.client!!, d.token!!, d.primary) }
    }

    private fun updateAccount(action: () -> Unit) {
        work({ action(); accounts.registry() }) { registry ->
            quotaRequest++
            if (current.registry.active != registry.active) {
                browseRequest++
                change { UiState(initialized = true, registry = registry, tab = it.tab) }
                if (current.tab == Tab.DRIVE) browse(emptyList())
            } else change { it.copy(initialized = true, registry = registry, draft = null, quotaLoading = false) }
            if (current.tab == Tab.HOME) refresh()
        }
    }

    fun back() {
        if (current.busy) return
        when {
            current.removing != null -> change { it.copy(removing = null) }
            current.draft != null -> change { it.copy(draft = null) }
            current.tab == Tab.DRIVE && current.browser.query.isNotEmpty() -> search("")
            current.tab == Tab.DRIVE && current.browser.nested -> browse(current.browser.path.dropLast(1))
            else -> go(Tab.HOME)
        }
    }
}
