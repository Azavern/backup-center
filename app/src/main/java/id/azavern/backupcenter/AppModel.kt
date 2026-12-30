package id.azavern.backupcenter

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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
    val duplicateDocument get() = client != null && client == token
    val ready get() = manual && reconnect == null && name.isNotBlank() &&
        client != null && token != null && !duplicateDocument
}

enum class Pick { UPLOAD, ITEM, SOURCE, TARGET, BACKUP, ARCHIVE }

data class UiState(
    val registry: Registry = Registry(),
    val initialized: Boolean = false,
    val tab: Tab = Tab.HOME,
    val quota: Quota? = null,
    val quotaError: Int? = null,
    val quotaAdvice: RetryAdvice? = null,
    val quotaLoading: Boolean = false,
    val browser: Browser = Browser(),
    val picker: Pick? = null,
    val choosing: Browser = Browser(),
    val selection: UploadSelection? = null,
    val parallel: Boolean = true,
    val pending: List<PendingUpload> = emptyList(),
    val discardRequest: PendingUpload? = null,
    val refreshing: Boolean = false,
    val settings: Boolean = false,
    val cache: CacheSummary = CacheSummary(),
    val editingProfile: String? = null,
    val profilePhoto: String? = null,
    val disconnected: Set<String> = emptySet(),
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
    val advice: RetryAdvice? = null,
    val draft: ImportDraft? = null,
    val removing: String? = null
)

fun Exception.userMessage() = when (this) {
    is Problem -> messageId
    is DriveFailure -> messageId
    is SecurityException -> R.string.storage_denied
    is CancellationException -> throw this
    else -> R.string.unavailable
}

class AppModel(private val ops: Operations) : ViewModel() {
    private val accounts = ops.accounts
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    val current get() = state.value

    private val cache = SessionCache(viewModelScope)
    private val gate = RefreshGate(SystemClock::elapsedRealtime)
    private var visible = true
    private var browseRequest = 0
    private var quotaRequest = 0

    init {
        load()
        viewModelScope.launch {
            accounts.disconnected.collect { names ->
                for (name in names - current.disconnected) {
                    invalidate(name)
                    if (current.registry.active == name) change {
                        it.copy(quotaError = R.string.google_reconnect, quotaAdvice = null,
                            browser = it.browser.copy(error = R.string.google_reconnect, advice = null),
                            choosing = it.choosing.copy(error = R.string.google_reconnect, advice = null))
                    }
                }
                change {
                    if (it.editingProfile in names) it.copy(disconnected = names, editingProfile = null, profilePhoto = null)
                    else it.copy(disconnected = names)
                }
            }
        }
        viewModelScope.launch {
            var running: String? = null
            ops.transfers.state.collect { latest ->
                val before = running
                running = latest?.takeIf { it.job.status == "running" }?.account
                change { it.copy(progress = latest?.takeIf { p -> p.account == it.registry.active }) }
                if (before != null && before != running) {
                    invalidate(before)
                    if (before == current.registry.active) {
                        histories()
                        refreshPending()
                        change { it.copy(askCancel = false) }
                        if (latest?.job?.status == "success") restorePage()
                    }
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
                if (request == historyRequest && current.registry.active == account) change { it.copy(error = e.userMessage(), advice = e.adviceOrNull) }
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

    fun local(uris: List<String>, tree: Boolean) {
        if (uris.isEmpty()) return
        work({ ops.files.select(uris, tree) }) { selection ->
            change { it.copy(selection = selection) }
        }
    }

    fun selectUpload(update: (UploadSelection) -> UploadSelection) = change {
        it.copy(selection = it.selection?.let(update))
    }

    fun invertUpload() = change { it.copy(selection = it.selection?.inverted(), destination = null) }

    fun picker(type: Pick) {
        change { it.copy(picker = type, choosing = Browser()) }
        choosePath(emptyList())
    }

    private var chooseRequest = 0
    fun choosePath(path: List<Remote>) = openFolder(path, picking = true)

    fun refreshPicker() = requestRefresh {
        openFolder(current.choosing.path, picking = true, force = true)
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
        val source = current.selection ?: return
        val target = current.destination ?: return
        val parallel = current.parallel
        work({ ops.upload(account, source, target, parallel) }) { plan -> change { it.copy(preview = plan) } }
    }

    private var pendingRequest = 0
    private fun refreshPending() {
        val account = current.registry.active ?: return
        val request = ++pendingRequest
        viewModelScope.launch {
            try {
                val pending = withContext(Dispatchers.IO) { ops.journal.list(account) }
                if (request == pendingRequest && current.registry.active == account) {
                    change { it.copy(pending = pending) }
                }
            } catch (e: Exception) {
                if (request == pendingRequest && current.registry.active == account) {
                    change { it.copy(error = e.userMessage(), advice = e.adviceOrNull) }
                }
            }
        }
    }

    fun recover(pending: PendingUpload) {
        val name = current.registry.active ?: return
        if (pending !in current.pending || current.progress?.job?.status == "running") return
        work({ ops.recover(name, pending) }) { plan -> change { it.copy(preview = plan) } }
    }

    fun discardPending() {
        val pending = current.discardRequest ?: return
        change { it.copy(discardRequest = null) }
        val name = current.registry.active ?: return
        if (pending !in current.pending || current.progress?.job?.status == "running") return
        pendingRequest++
        work({ ops.discard(name, pending.id) }) {
            change { it.copy(pending = it.pending.filterNot { row -> row.id == pending.id }) }
        }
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

    fun allowLargeArchive(allow: Boolean) = change { state ->
        val plan = state.preview as? ArchivePlan
        if (plan == null) state else state.copy(preview = plan.withLargeArchive(allow))
    }

    fun sharedFolder(link: String, target: Boolean) {
        val name = current.registry.active ?: return
        val form = current.tool?.takeIf { it.type == Tool.CLONE } ?: return
        work({ ops.drive(name).resolveSharedFolder(link, target) }) { folder ->
            change { state ->
                if (state.registry.active != name || state.tool != form) state
                else state.copy(tool = if (target) form.copy(target = folder) else form.copy(source = folder))
            }
        }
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
                    invalidate(plan.account)
                    change { it.copy(result = result, preview = null) }
                }
            } else if (plan is TransferPlan) {
                ops.start(plan, current.registry.display(plan.account))
                change { it.copy(preview = null, backup = null, tab = Tab.UPLOAD, progress = ops.transfers.state.value) }
            }
        } catch (e: Exception) {
            change { it.copy(error = e.userMessage(), advice = e.adviceOrNull) }
        }
    }

    fun setPaused(paused: Boolean) {
        if (current.progress?.job?.status == "running") ops.transfers.setPaused(paused)
    }

    fun dismissProgress() = ops.transfers.dismiss()

    fun cancel() {
        change { it.copy(askCancel = false) }
        if (current.progress?.job?.status == "running") ops.transfers.cancel()
    }

    fun editProfile(name: String) {
        if (name !in current.disconnected) change { it.copy(editingProfile = name, profilePhoto = null) }
    }

    fun pickPhoto(uri: String?) {
        val name = current.editingProfile ?: return
        if (uri == null) change { it.copy(profilePhoto = null) }
        else work({ accounts.readPhoto(uri) }) { jpeg ->
            if (current.editingProfile == name) change { it.copy(profilePhoto = jpeg) }
        }
    }

    fun saveProfile(changes: ProfileChanges) {
        val name = current.editingProfile ?: return
        updateAccount { accounts.saveProfile(name, changes) }
    }

    fun refreshProfile() {
        val name = current.editingProfile ?: return
        work({
            val issue = try {
                accounts.refreshProfile(name)
                null
            } catch (e: Exception) {
                e.userMessage() to e.adviceOrNull
            }
            accounts.registry() to issue
        }) { (registry, issue) ->
            change { s ->
                if (issue != null) s.copy(registry = registry, error = issue.first, advice = issue.second)
                else s.copy(registry = registry, editingProfile = null, profilePhoto = null)
            }
        }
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
        val root = tab == Tab.DRIVE && current.tab == Tab.DRIVE
        change { it.copy(tab = tab, settings = false, error = null, advice = null) }
        when {
            root -> if (current.browser.nested || current.browser.query.isNotEmpty()) browse(emptyList())
            tab == Tab.DRIVE -> openFolder(current.browser.path, picking = false, keepQuery = true)
            tab == Tab.HOME -> loadQuota()
        }
    }

    fun openSettings() = change { it.copy(settings = true, cache = cache.summary()) }

    fun clearCache() = invalidate(null)

    private fun invalidate(account: String?) {
        cache.clear(account)
        if (account == null || current.registry.active == account) {
            browseRequest++
            quotaRequest++
            chooseRequest++
            change {
                it.copy(
                    quota = null, quotaLoading = false, quotaError = null,
                    browser = if (account == null && it.settings) Browser()
                        else Browser(path = it.browser.path, query = it.browser.query),
                    choosing = if (it.picker == null) Browser()
                        else Browser(path = it.choosing.path, query = it.choosing.query),
                    cache = cache.summary()
                )
            }
        } else change { it.copy(cache = cache.summary()) }
    }

    private var choosingDocuments = false

    fun launchPicker(launch: () -> Unit) {
        try {
            choosingDocuments = true
            launch()
        } catch (_: android.content.ActivityNotFoundException) {
            choosingDocuments = false
            change { it.copy(error = R.string.storage_denied) }
        }
    }

    fun pickerReturned() { choosingDocuments = false }

    fun onHidden() {
        visible = false
        if (!choosingDocuments) clearCache()
    }

    fun onVisible() {
        if (visible) return
        visible = true
        restorePage()
    }

    private fun restorePage() {
        val s = current
        if (!visible || s.registry.active == null || s.settings || s.showJobs || s.draft != null ||
            s.editingProfile != null || s.preview != null || s.result != null) return
        when {
            s.picker != null -> openFolder(s.choosing.path, picking = true, keepQuery = true)
            s.tab == Tab.HOME -> loadQuota()
            s.tab == Tab.DRIVE -> openFolder(s.browser.path, picking = false, keepQuery = true)
        }
    }

    private fun requestRefresh(action: () -> Unit) {
        if (current.busy || current.registry.active == null || !gate.start()) return
        change { it.copy(refreshing = true) }
        viewModelScope.launch {
            do { delay(gate.remaining) } while (gate.remaining > 0)
            change { it.copy(refreshing = false) }
        }
        action()
    }

    fun refresh() = requestRefresh { loadQuota(force = true) }

    private fun loadQuota(force: Boolean = false) {
        val name = current.registry.active ?: return
        if (!visible || current.quotaLoading || (!force && current.refreshing && current.quotaError != null)) return
        val request = ++quotaRequest
        viewModelScope.launch {
            try {
                if (force || current.quota == null) change { it.copy(quotaLoading = true, quotaError = null) }
                var updated: Registry? = null
                val quota = cache.quota(name, force) {
                    accounts.quota(name).also { updated = accounts.registry() }
                }
                if (request == quotaRequest && current.registry.active == name) {
                    change { it.copy(quota = quota, quotaLoading = false, quotaError = null, cache = cache.summary(),
                        registry = updated?.takeIf { result -> result.active == name } ?: it.registry) }
                }
            } catch (e: Exception) {
                if (request == quotaRequest) change { it.copy(quotaLoading = false, quotaError = e.userMessage(), quotaAdvice = e.adviceOrNull) }
            }
        }
    }

    fun browse(path: List<Remote>) = openFolder(path, picking = false)

    fun refreshDrive() = requestRefresh {
        openFolder(current.browser.path, picking = false, force = true)
    }

    private fun openFolder(path: List<Remote>, picking: Boolean, force: Boolean = false, keepQuery: Boolean = false) {
        val name = current.registry.active ?: return
        if (!visible) return
        val request = if (picking) ++chooseRequest else ++browseRequest
        val old = if (picking) current.choosing else current.browser
        val target = Browser(path = path, loading = true, query = if (keepQuery || force) old.query else "")
        fun display(page: Browser) = change {
            if (picking) it.copy(choosing = page, cache = cache.summary())
            else it.copy(browser = page, cache = cache.summary())
        }
        viewModelScope.launch {
            display(target)
            val result = try {
                cache.open(name, target, force) { ops.drive(name) }
            } catch (e: Exception) {
                target.copy(loading = false, error = e.userMessage(), advice = e.adviceOrNull)
            }
            if (current.registry.active == name && request == (if (picking) chooseRequest else browseRequest)) {
                display(result)
            }
        }
    }

    fun search(text: String) = change { it.copy(browser = it.browser.copy(query = text)) }

    fun change(update: (UiState) -> UiState) = mutable.update(update)

    fun <T> work(task: () -> T, done: (T) -> Unit) {
        if (current.busy) return
        change { it.copy(busy = true, error = null, advice = null) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { task() }
                change { it.copy(busy = false) }
                done(result)
            } catch (e: Exception) {
                change { it.copy(busy = false, error = e.userMessage(), advice = e.adviceOrNull) }
            }
        }
    }

    fun load() = updateAccount {}
    fun select(name: String) {
        var quota: Quota? = null
        updateAccount(after = { if (visible) quota?.let { cache.rememberQuota(name, it) } }) {
            quota = accounts.select(name)
        }
    }
    fun primary(name: String) = updateAccount { accounts.setPrimary(name) }
    fun remove(name: String) {
        change { it.copy(removing = null) }
        updateAccount(after = { invalidate(name) }) { ops.remove(name) }
    }

    fun saveAccount() {
        val d = current.draft ?: return
        if (d.ready) updateAccount { accounts.add(d.name.trim(), d.client!!, d.token!!, d.primary) }
    }

    private fun updateAccount(after: () -> Unit = {}, action: () -> Unit) {
        work({ action(); accounts.registry() }) { registry ->
            after()
            quotaRequest++
            if (current.registry.active != registry.active) {
                browseRequest++
                chooseRequest++
                change {
                    UiState(initialized = true, registry = registry, tab = it.tab, disconnected = accounts.disconnected.value,
                        refreshing = it.refreshing, cache = cache.summary())
                }
                if (current.tab == Tab.DRIVE) browse(emptyList())
            } else change {
                it.copy(initialized = true, registry = registry, draft = null, quotaLoading = false,
                    editingProfile = null, profilePhoto = null, cache = cache.summary())
            }
            change { it.copy(progress = ops.transfers.state.value?.takeIf { p -> p.account == registry.active }) }
            histories()
            refreshPending()
            if (current.tab == Tab.HOME) loadQuota()
        }
    }

    fun back() {
        if (current.busy) return
        when {
            current.removing != null -> change { it.copy(removing = null) }
            current.discardRequest != null -> change { it.copy(discardRequest = null) }
            current.askCancel -> change { it.copy(askCancel = false) }
            current.settings -> change { it.copy(settings = false) }
            current.editingProfile != null -> change { it.copy(editingProfile = null, profilePhoto = null) }
            current.showJobs -> {
                change { it.copy(showJobs = false) }
                restorePage()
            }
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
            current.draft?.manual == true -> change { it.copy(draft = it.draft?.copy(manual = false)) }
            current.draft != null -> {
                change { it.copy(draft = null) }
                restorePage()
            }
            current.tab == Tab.DRIVE && current.browser.query.isNotEmpty() -> search("")
            current.tab == Tab.DRIVE && current.browser.nested -> browse(current.browser.path.dropLast(1))
            else -> go(Tab.HOME)
        }
    }
}
