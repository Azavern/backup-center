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
    val manual: Boolean = false,
    val reconnect: String? = null,
    val client: String? = null,
    val token: String? = null,
    val primary: Boolean = false
) {
    val ready get() = name.isNotBlank() && client != null && token != null
}

enum class Pick { UPLOAD, ITEM, SOURCE, TARGET, BACKUP, ARCHIVE }

data class UiState(
    val registry: Registry = Registry(),
    val initialized: Boolean = false,
    val tab: Tab = Tab.HOME,
    val quota: Quota? = null,
    val quotaError: Int? = null,
    val quotaLoading: Boolean = false,
    val browser: Browser = Browser(),
    val picker: Pick? = null,
    val choosing: Browser = Browser(),
    val source: Local? = null,
    val destination: Remote? = null,
    val preview: Plan? = null,
    val tool: ToolForm? = null,
    val result: Outcome? = null,
    val backup: BackupForm? = null,
    val history: History = History(),
    val showJobs: Boolean = false,
    val progress: Progress? = null,
    val askCancel: Boolean = false,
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

class AppModel(private val ops: Operations) : ViewModel() {
    private val accounts = ops.accounts
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    val current get() = state.value

    private var browseRequest = 0
    private var quotaRequest = 0

    init {
        load()
        viewModelScope.launch {
            ops.transfers.state.collect { latest ->
                val before = current.progress
                change { it.copy(progress = latest?.takeIf { p -> p.account == it.registry.active }) }
                if (before?.job?.status == "running" && latest?.job?.status != "running") {
                    histories()
                    change { it.copy(browser = Browser(), askCancel = false) }
                    if (current.tab == Tab.HOME) refresh()
                    if (current.tab == Tab.DRIVE) browse(emptyList())
                }
            }
        }
    }

    private var historyRequest = 0

    fun histories() {
        val account = current.registry.active ?: return
        val request = ++historyRequest
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { ops.transfers.history(account) }
                if (request == historyRequest && current.registry.active == account) change { it.copy(history = rows) }
            } catch (e: Exception) {
                if (request == historyRequest && current.registry.active == account) change { it.copy(error = e.userMessage()) }
            }
        }
    }

    fun setRetention(policy: Retention) = editHistory(policy, clear = false)

    fun clearHistory() = editHistory(null, clear = true)

    private fun editHistory(policy: Retention?, clear: Boolean) {
        val account = current.registry.active ?: return
        if (!current.showJobs || current.busy) return
        historyRequest++
        work({ ops.transfers.history(account, policy, clear) }) { history ->
            historyRequest++
            change { it.copy(history = history, progress = ops.transfers.state.value?.takeIf { p -> p.account == account }) }
        }
    }

    fun jobs() {
        change { it.copy(showJobs = true) }
        histories()
    }

    fun local(uri: String, tree: Boolean) {
        work({ ops.files.pick(uri, tree) }) { local -> change { it.copy(source = local) } }
    }

    fun picker(type: Pick) {
        change { it.copy(picker = type, choosing = Browser()) }
        choosePath(emptyList())
    }

    private var chooseRequest = 0
    fun choosePath(path: List<Remote>) {
        val account = current.registry.active ?: return
        val request = ++chooseRequest
        val target = Browser(path = path, loading = true)
        change { it.copy(choosing = target) }
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { target.open(ops.drive(account)) }
            } catch (e: Exception) {
                target.copy(loading = false, error = e.userMessage())
            }
            if (request == chooseRequest) change { it.copy(choosing = result) }
        }
    }

    fun choose(item: Remote) {
        val type = current.picker ?: return
        chooseRequest++
        change {
            val done = it.copy(picker = null, choosing = Browser())
            when (type) {
                Pick.UPLOAD -> done.copy(destination = item)
                Pick.SOURCE, Pick.ITEM -> done.copy(tool = it.tool?.copy(source = item, name = item.name))
                Pick.TARGET -> done.copy(tool = it.tool?.copy(target = item))
                Pick.BACKUP, Pick.ARCHIVE -> done.copy(backup = it.backup?.copy(target = item))
            }
        }
        if (type == Pick.ARCHIVE) reviewConfig(Edit.QUARTERLY)
    }

    fun reviewUpload() {
        val account = current.registry.active ?: return
        val source = current.source ?: return
        val target = current.destination ?: return
        work({ ops.upload(account, source, target) }) { plan -> change { it.copy(preview = plan) } }
    }

    fun openBackup(type: Backup) {
        val account = current.registry.active ?: return
        work({ ops.config.read(account) }) { settings ->
            change { it.copy(backup = BackupForm(type, settings, target = settings.quarterly)) }
        }
    }

    fun editBackup(form: BackupForm) = change { it.copy(backup = form) }

    fun backupRoot(uri: String, tree: Boolean) {
        work({ ops.files.pick(uri, tree) }) { root ->
            change { it.copy(backup = it.backup?.copy(local = root)) }
        }
    }

    fun reviewConfig(mode: Edit, item: Mapping? = null) {
        val account = current.registry.active ?: return
        val form = current.backup ?: return
        val row = if (mode == Edit.MOVE && item != null)
            item.copy(scope = if (item.scope == "main") "other" else "main") else item
        work({
            ops.config.preview(account, form.settings, mode, row, form.target).also(ops::validateConfig)
        }) { plan -> change { it.copy(preview = plan) } }
    }

    fun reviewBackup() {
        val account = current.registry.active ?: return
        val form = current.backup ?: return
        if (form.ready) work({ ops.reviewBackup(account, form) }) { plan -> change { it.copy(preview = plan) } }
    }

    fun selectRename(id: String?) {
        val plan = current.preview as? SyncPlan ?: return
        change { it.copy(preview = plan.select(id)) }
    }

    fun openTool(type: Tool) = change { it.copy(tool = ToolForm(type)) }

    fun reviewTool() {
        val form = current.tool ?: return
        val account = current.registry.active ?: return
        if (form.ready) work({ form.plan(ops.drive(account), account) }) { plan ->
            change { it.copy(preview = plan) }
        }
    }

    fun approve() {
        val plan = current.preview ?: return
        if (plan.account != current.registry.active || !plan.actionable || current.busy) return
        try {
            if (current.progress?.job?.status == "running") throw Problem(R.string.job_busy)
            if (plan is ConfigPlan) {
                work({
                    ops.validateConfig(plan)
                    ops.config.commit(plan)
                    ops.config.read(plan.account)
                }) { settings ->
                    change { it.copy(preview = null, result = Outcome(plan, 1),
                        backup = BackupForm(Backup.CONFIG, settings, target = settings.quarterly)) }
                }
            } else if (plan is DrivePlan) {
                work({ ops.perform(plan) }) { result ->
                    browseRequest++
                    change { it.copy(result = result, preview = null, browser = Browser()) }
                }
            } else if (plan is TransferPlan) {
                ops.start(plan)
                change { it.copy(preview = null, backup = null, tab = Tab.UPLOAD, progress = ops.transfers.state.value) }
            }
        } catch (e: Exception) {
            change { it.copy(error = e.userMessage()) }
        }
    }

    fun dismissProgress() = ops.transfers.dismiss()

    fun cancel() {
        change { it.copy(askCancel = false) }
        ops.transfers.cancel()
    }

    fun openImport() = change { it.copy(draft = ImportDraft()) }

    fun reconnect(name: String) = change { it.copy(draft = ImportDraft(reconnect = name)) }

    fun googleAuthorized(token: String) {
        val draft = current.draft ?: return
        if (!draft.manual) updateAccount { accounts.connectGoogle(token, draft.primary, draft.reconnect) }
    }

    fun googleError(message: Int) = change { it.copy(error = message) }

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
        updateAccount { ops.remove(name) }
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
            change { it.copy(progress = ops.transfers.state.value?.takeIf { p -> p.account == registry.active }) }
            histories()
            if (current.tab == Tab.HOME) refresh()
        }
    }

    fun back() {
        if (current.busy) return
        when {
            current.removing != null -> change { it.copy(removing = null) }
            current.askCancel -> change { it.copy(askCancel = false) }
            current.showJobs -> change { it.copy(showJobs = false) }
            current.picker != null -> when {
                current.choosing.query.isNotEmpty() -> change { it.copy(choosing = it.choosing.copy(query = "")) }
                current.choosing.nested -> choosePath(current.choosing.path.dropLast(1))
                else -> {
                    chooseRequest++
                    change { it.copy(picker = null, choosing = Browser()) }
                }
            }
            current.preview != null -> change {
                val form = it.backup
                if (form?.type == Backup.CONFIG && !form.editing)
                    it.copy(preview = null, backup = form.copy(target = form.settings.quarterly))
                else it.copy(preview = null)
            }
            current.result != null -> change { it.copy(result = null, tool = null) }
            current.tool != null -> change { it.copy(tool = null) }
            current.backup != null -> change {
                val form = it.backup
                it.copy(backup = if (form?.editing == true)
                    BackupForm(Backup.CONFIG, form.settings, target = form.settings.quarterly) else null)
            }
            current.draft != null -> change { it.copy(draft = null) }
            current.tab == Tab.DRIVE && current.browser.query.isNotEmpty() -> search("")
            current.tab == Tab.DRIVE && current.browser.nested -> browse(current.browser.path.dropLast(1))
            else -> go(Tab.HOME)
        }
    }
}
