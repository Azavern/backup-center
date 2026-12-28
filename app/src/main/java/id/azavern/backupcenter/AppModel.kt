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
    val busy: Boolean = false,
    val error: Int? = null,
    val draft: ImportDraft? = null,
    val removing: String? = null
)

fun Exception.userMessage() = when (this) {
    is Problem -> messageId
    is SecurityException -> R.string.storage_denied
    is CancellationException -> throw this
    else -> R.string.unavailable
}

class AppModel(private val accounts: Accounts) : ViewModel() {
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    val current get() = state.value

    init { load() }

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
            change { it.copy(initialized = true, registry = registry, draft = null) }
        }
    }

    fun back() {
        if (!current.busy) change { it.copy(draft = null, removing = null, error = null) }
    }
}
