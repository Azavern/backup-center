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

enum class Pick { UPLOAD, ITEM, SOURCE, TARGET, BACKUP, ARCHIVE, RESTORE }

data class UiState(
    val registry: Registry = Registry(),
    val initialized: Boolean = false,
    val tab: Tab = Tab.HOME,
    val accountScrollRequest: Int = 0,
    val quota: Quota? = null,
    val quotaError: Int? = null,
    val quotaAdvice: RetryAdvice? = null,
    val quotaLoading: Boolean = false,
    val browser: Browser = Browser(),
    val picker: Pick? = null,
    val choosing: Browser = Browser(),
    val selection: UploadSelection? = null,
    val parallel: Boolean = true,
    val uploadRate: Int = DEFAULT_PARALLEL_WORKERS,
    val toolsParallel: Boolean = false,
    val toolsRate: Int = DEFAULT_PARALLEL_WORKERS,
    val theme: Boolean = false,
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
    val cloneChoice: CloneDuplicateChoice? = null,
    val duplicateSettings: Pair<DuplicateFeature, DuplicateRules>? = null,
    val result: Outcome? = null,
    val backup: BackupForm? = null,
    val restore: RestoreForm? = null,
    val history: History = History(),
    val showJobs: Boolean = false,
    val progress: Progress? = null,
    val askCancel: Boolean = false,
    val task: ActiveTask? = null,
    val notice: Notice? = null,
    val transferError: String? = null,
    val error: Int? = null,
    val advice: RetryAdvice? = null,
    val draft: ImportDraft? = null,
    val removing: String? = null
) {
    val busy get() = task != null

    // My Drive has no parent. It can be a destination but cannot itself be renamed.
    val needsSubfolder get() = !choosing.nested &&
        (picker == Pick.ITEM || picker == Pick.RESTORE || picker == Pick.SOURCE && tool?.type == Tool.RENAME)
}

internal data class UploadPageState(
    val progress: Progress?,
    val pending: List<PendingUpload>,
    val selection: UploadSelection?,
    val destination: Remote?,
    val parallel: Boolean,
    val uploadRate: Int,
    val discardRequest: PendingUpload?,
    val askCancel: Boolean,
    val history: History,
)

internal data class PageContent(
    val registry: Registry,
    val disconnected: Set<String>,
    val quota: Quota?,
    val quotaLoading: Boolean,
    val quotaError: Int?,
    val quotaAdvice: RetryAdvice?,
    val refreshing: Boolean,
    val browser: Browser,
    val upload: UploadPageState,
    val accountScrollRequest: Int,
)

internal fun UiState.pageContent() = PageContent(
    registry, disconnected, quota, quotaLoading, quotaError, quotaAdvice, refreshing, browser,
    UploadPageState(progress, pending, selection, destination, parallel, uploadRate, discardRequest, askCancel, history), accountScrollRequest,
)

data class ActiveTask(
    val title: Int, val started: Long,
    val total: Int = 0, val completed: Int = 0, val lastName: String = "", val rate: Int = 1
)

class Notice(val label: Int)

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
            var pause = PauseState.ACTIVE
            ops.transfers.state.collect { latest ->
                val before = running
                running = latest?.takeIf { it.job.status == "running" }?.account
                change { it.copy(progress = latest?.takeIf { p -> p.account == it.registry.active }) }
                if (latest != null && latest.account == current.registry.active && running != null && before == running) {
                    if (latest.pause != pause && latest.pause == PauseState.PAUSED) notifySuccess(R.string.action_paused)
                    if (latest.pause != pause && latest.pause == PauseState.ACTIVE) notifySuccess(R.string.action_resumed)
                }
                pause = latest?.pause ?: PauseState.ACTIVE
                if (before != null && before != running) {
                    if (latest?.job?.kind != "restore") invalidate(before)
                    if (before == current.registry.active) {
                        histories()
                        refreshPending()
                        change { it.copy(askCancel = false) }
                        when (latest?.job?.status) {
                            "success" -> {
                                notifySuccess(R.string.action_transferred)
                                restorePage()
                            }
                            "cancelled" -> notifySuccess(R.string.action_cancelled)
                            "failed" -> change { it.copy(transferError = latest.job.error) }
                        }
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
        work({ ops.transfers.history(account, policy, clear) }, success = R.string.action_saved_history) { history ->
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
        work({ ops.files.select(uris, tree) }, R.string.action_scanning, R.string.action_selected) { selection ->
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
        if (current.choosing.requiresResourceKey || current.needsSubfolder && item.folder) return
        chooseRequest++
        change {
            val done = it.copy(picker = null, choosing = Browser())
            when (type) {
                Pick.RESTORE -> done.copy(restore = it.restore?.select(item))
                Pick.UPLOAD -> done.copy(destination = item)
                Pick.SOURCE, Pick.ITEM -> done.copy(tool = it.tool?.copy(source = item, name = item.name, cloneDuplicates = null))
                Pick.TARGET -> done.copy(tool = it.tool?.copy(target = item))
                Pick.BACKUP, Pick.ARCHIVE -> done.copy(backup = it.backup?.copy(target = item))
            }
        }
        if (type == Pick.ARCHIVE) reviewConfig(Edit.QUARTERLY)
        else notifySuccess(R.string.action_selected)
    }

    fun setUploadRate(rate: Int) {
        if (rate in parallelRates) change { it.copy(uploadRate = rate) }
    }

    fun setToolsRate(rate: Int) {
        if (rate in parallelRates) change { it.copy(toolsRate = rate) }
    }

    fun reviewUpload() {
        val account = current.registry.active ?: return
        val source = current.selection ?: return
        val target = current.destination ?: return
        val rate = if (current.parallel) current.uploadRate else 1
        preview({ ops.upload(account, source, target, rate) }) { plan -> change { it.copy(preview = plan) } }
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
        preview({ ops.recover(name, pending) }) { plan -> change { it.copy(preview = plan) } }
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

    fun openRestore() {
        val account = current.registry.active ?: return
        work({ RestoreForm(ops.config.read(account).entries, ops.restores.read(account)) }, success = null) { form ->
            change { it.copy(restore = form) }
        }
    }

    fun editRestore(form: RestoreForm) = change { it.copy(restore = form) }

    fun restoreTarget(uri: String) {
        val form = current.restore ?: return
        work({
            if (form.mode == RestoreMode.PAIR && form.pair == null) throw Problem(R.string.restore_pair_changed)
            ops.restoreStorage.pick(uri, form.pair?.local)
        }, success = R.string.action_selected) { picked ->
            editRestore(form.copy(target = picked, resumeId = form.resumeId.takeIf { picked.uri == form.target?.uri }))
        }
    }

    fun resumeRestore(job: RestoreRequest) {
        val form = current.restore ?: return
        try {
            if (ops.transfers.state.value?.job?.status == "running") throw Problem(R.string.job_busy)
            editRestore(form.resume(job))
        } catch (error: Problem) {
            change { it.copy(error = error.messageId) }
        }
    }

    fun discardRestore(id: String) {
        val account = current.registry.active ?: return
        val form = current.restore ?: return
        work({
            if (ops.transfers.state.value?.job?.status == "running") throw Problem(R.string.job_busy)
            ops.restores.discard(account, id)
            ops.restores.read(account)
        }) { records -> editRestore(RestoreForm(form.pairs, records)) }
    }

    fun previewRestore() {
        val account = current.registry.active ?: return
        val form = current.restore ?: return
        if (form.ready) preview({
            reviewRestore(account, ops.drive(account).forRestore(), ops.restoreStorage, form.request(),
                ops.config.read(account).entries, rules = ops.duplicates.get(account, DuplicateFeature.RESTORE))
        }) { plan ->
            change { it.copy(preview = plan) }
        }
    }

    fun openBackup(type: Backup) {
        val account = current.registry.active ?: return
        work({ ops.config.read(account) }, success = null) { settings ->
            change { it.copy(backup = BackupForm(type, settings, target = settings.quarterly)) }
        }
    }

    fun editBackup(form: BackupForm) = change { it.copy(backup = form) }

    fun backupRoot(uri: String, tree: Boolean) {
        work({ ops.files.pick(uri, tree) }, R.string.action_scanning, R.string.action_selected) { root ->
            change { it.copy(backup = it.backup?.copy(local = root)) }
        }
    }

    fun reviewConfig(mode: Edit, item: Mapping? = null) {
        val account = current.registry.active ?: return
        val form = current.backup ?: return
        val row = if (mode == Edit.MOVE && item != null)
            item.copy(scope = if (item.scope == "main") "other" else "main") else item
        preview({
            ops.config.preview(account, form.settings, mode, row, form.target).also(ops::validateConfig)
        }) { plan -> change { it.copy(preview = plan) } }
    }

    fun reviewBackup() {
        val account = current.registry.active ?: return
        val form = current.backup ?: return
        if (form.ready) preview({ ops.reviewBackup(account, form) }) { plan -> change { it.copy(preview = plan) } }
    }

    fun allowLargeArchive(allow: Boolean) = change { state ->
        val plan = state.preview as? ArchivePlan
        if (plan == null) state else state.copy(preview = plan.withLargeArchive(allow))
    }

    fun sharedFolder(link: String, target: Boolean) {
        val name = current.registry.active ?: return
        val form = current.tool?.takeIf { it.type == Tool.CLONE } ?: return
        work({ ops.drive(name).resolveSharedFolder(link, target) }, success = R.string.action_selected) { folder ->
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

    fun openDuplicateSettings(feature: DuplicateFeature) {
        val account = current.registry.active ?: return
        work({ ops.duplicates.get(account, feature) }, success = null) { rules ->
            change { it.copy(duplicateSettings = feature to rules) }
        }
    }

    fun saveDuplicateSettings(feature: DuplicateFeature, rules: DuplicateRules) {
        val account = current.registry.active ?: return
        work({ ops.duplicates.save(account, feature, rules) }, success = R.string.action_saved) {
            change { it.copy(duplicateSettings = null, preview = null) }
        }
    }

    fun decideClone(mode: CloneDuplicateMode) {
        change { it.copy(cloneChoice = null, tool = it.tool?.copy(cloneDuplicates = mode)) }
        reviewTool(mode)
    }

    fun reviewTool() = reviewTool(null)

    private fun reviewTool(mode: CloneDuplicateMode?) {
        val form = current.tool?.copy(cloneDuplicates = mode) ?: return
        val account = current.registry.active ?: return
        if (form.ready) preview({
            val rules = ops.duplicates.get(account, form.type.duplicateFeature)
            form.plan(ops.drive(account), account, rules)
        }) { plan ->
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
                val rate = effectiveRate(plan.parallelFiles, if (current.toolsParallel) current.toolsRate else 1)
                val label = when (current.tool?.type) {
                    Tool.RENAME -> R.string.action_rename
                    Tool.CLONE -> R.string.action_copy
                    else -> R.string.action_move
                }
                work({
                    ops.perform(plan, rate) { count, item ->
                        change { state -> state.copy(task = state.task?.copy(completed = count, lastName = item)) }
                    }
                }, label, R.string.action_done, plan.lines.count { !it.skipped }, rate) { result ->
                    invalidate(plan.account)
                    change { it.copy(result = result, preview = null, error = result.error, advice = result.advice) }
                }
            } else if (plan is TransferPlan) {
                ops.start(plan, current.registry.display(plan.account))
                change { it.copy(preview = null, backup = null, restore = null, tab = Tab.UPLOAD, progress = ops.transfers.state.value,
                    notice = Notice(R.string.action_started)) }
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
        updateAccount(success = R.string.action_saved) { accounts.saveProfile(name, changes) }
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
        if (!draft.manual) updateAccount(after = { draft.reconnect?.let(::invalidate) }) {
            accounts.connectGoogle(token, draft.primary, draft.reconnect)
        }
    }

    fun googleError(message: Int) = change { it.copy(error = message) }

    fun selectTab(tab: Tab) {
        if (!current.busy && !current.settings && tab == Tab.ACCOUNTS && current.tab == tab) {
            change { it.copy(accountScrollRequest = it.accountScrollRequest + 1) }
        } else go(tab)
    }

    fun go(tab: Tab) {
        if (current.busy) return
        val root = tab == Tab.DRIVE && current.tab == Tab.DRIVE
        change { it.copy(tab = tab, settings = false, theme = false, error = null, advice = null) }
        when {
            root -> if (current.browser.nested || current.browser.query.isNotEmpty()) browse(emptyList())
            tab == Tab.DRIVE -> openFolder(current.browser.path, picking = false, keepQuery = true)
            tab == Tab.HOME -> loadQuota()
        }
    }

    fun openSettings() = change { it.copy(settings = true, theme = false, cache = cache.summary()) }

    fun switchSettings(theme: Boolean) = change { it.copy(theme = theme) }

    fun clearCache() {
        invalidate(null)
        notifySuccess(R.string.cache_cleared)
    }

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

    fun launchPicker(launch: () -> Unit) {
        try {
            launch()
        } catch (_: android.content.ActivityNotFoundException) {
            change { it.copy(error = R.string.storage_denied) }
        }
    }

    fun onHidden() {
        visible = false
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
            s.picker != null -> if (!s.choosing.loading && s.choosing.folder == null && s.choosing.error == null)
                openFolder(s.choosing.path, picking = true, keepQuery = true)
            s.tab == Tab.HOME && s.quota == null && s.quotaError == null -> loadQuota()
            s.tab == Tab.DRIVE && !s.browser.loading && s.browser.error == null &&
                cache.cachedFolder(s.registry.active, s.browser) == null ->
                openFolder(s.browser.path, picking = false, keepQuery = true)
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
                    if (force) notifySuccess(R.string.action_updated)
                }
            } catch (e: Exception) {
                if (request == quotaRequest) change {
                    it.copy(quotaLoading = false, quotaError = e.userMessage(), quotaAdvice = e.adviceOrNull,
                        error = e.userMessage(), advice = e.adviceOrNull)
                }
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
        if (!force) cache.cachedFolder(name, target)?.let { page ->
            display(page)
            return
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
                if (result.error != null) change { it.copy(error = result.error, advice = result.advice) }
                else if (force) notifySuccess(R.string.action_updated)
            }
        }
    }

    fun search(text: String) = change { it.copy(browser = it.browser.copy(query = text)) }

    fun change(update: (UiState) -> UiState) = mutable.update(update)

    private fun notifySuccess(label: Int) = change { it.copy(notice = Notice(label)) }

    fun consumeNotice(notice: Notice) = change {
        if (it.notice === notice) it.copy(notice = null) else it
    }

    private fun <T : Plan> preview(task: () -> T, done: (T) -> Unit) =
        work(task, R.string.action_preview, R.string.action_preview_ready) { plan ->
            done(plan)
            if (!plan.actionable && plan !is ArchivePlan) change { it.copy(error = R.string.review_empty) }
        }

    private fun <T> work(
        task: () -> T, title: Int = R.string.action_working, success: Int? = R.string.action_success,
        total: Int = 0, rate: Int = 1, done: (T) -> Unit
    ) {
        if (current.busy) return
        val info = ActiveTask(title, SystemClock.elapsedRealtime(), total, rate = rate)
        change { it.copy(task = info, notice = null, error = null, advice = null) }
        viewModelScope.launch {
            try {
                val result = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { task() }
                change { it.copy(task = null) }
                done(result)
                if (success != null && current.error == null) notifySuccess(success)
            } catch (e: CloneDuplicateChoice) {
                change { it.copy(task = null, cloneChoice = e) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                change { it.copy(task = null, error = e.userMessage(), advice = e.adviceOrNull) }
            }
        }
    }

    fun load() = updateAccount(success = null) {}
    fun select(name: String) {
        var quota: Quota? = null
        updateAccount(after = { quota?.let { cache.rememberQuota(name, it) } }) {
            quota = accounts.select(name)
        }
    }
    fun primary(name: String) = updateAccount { accounts.setPrimary(name) }
    fun remove(name: String) {
        change { it.copy(removing = null) }
        updateAccount(after = { invalidate(name) }, success = R.string.action_removed) { ops.remove(name) }
    }

    fun saveAccount() {
        val d = current.draft ?: return
        if (d.ready) updateAccount { accounts.add(d.name.trim(), d.client!!, d.token!!, d.primary) }
    }

    private fun updateAccount(after: () -> Unit = {}, success: Int? = R.string.action_account_ready, action: () -> Unit) {
        work({ action(); accounts.registry() }, R.string.action_account, success) { registry ->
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
            current.settings -> go(Tab.HOME)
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
            current.restore != null -> change { it.copy(restore = null) }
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
