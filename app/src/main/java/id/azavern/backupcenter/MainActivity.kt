package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class BackupApp : Application() {
    internal val google by lazy { GoogleAuthorization(this) }
    val accounts by lazy { Accounts(this, google) }
    val vault by lazy { AccountVault(this) }
    val transfers by lazy { Transfers(this, vault) }
    val operations by lazy {
        Operations(accounts, vault, LocalFiles(this), transfers,
            checkNotNull(getSystemService(android.net.ConnectivityManager::class.java)), { cacheDir.usableSpace }) {
            java.io.File.createTempFile("quarterly-", ".zip", cacheDir)
        }
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> {
        val graph = application as BackupApp
        viewModelFactory { initializer { AppModel(graph.operations) } }
    }

    private val appearance by viewModels<AppearanceModel> {
        viewModelFactory { initializer { AppearanceModel(AppearanceRepository(application), ThemePlayer(application)) } }
    }

    private val calendarChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = appearance.refreshDate()
    }

    override fun onStart() {
        super.onStart()
        model.onVisible()
        val changes = IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(calendarChanges, changes, RECEIVER_NOT_EXPORTED)
        else registerReceiver(calendarChanges, changes)
    }

    override fun onStop() {
        unregisterReceiver(calendarChanges)
        if (!isChangingConfigurations) model.onHidden()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        appearance.setActive(true)
        model.pickerReturned()
        model.histories()
    }

    override fun onPause() {
        appearance.setActive(false)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BackupTheme(appearance) { Shell(model, appearance) } }
    }
}

@Composable
private fun Shell(model: AppModel, appearance: AppearanceModel) {
    var explain by rememberSaveable { mutableStateOf(false) }
    val observed by model.state.collectAsStateWithLifecycle()
    val screen = observed
    val detail = screen.draft != null || screen.picker != null || screen.showJobs || screen.preview != null ||
        screen.tool != null || screen.result != null || screen.backup != null || screen.editingProfile != null
    val tabs = rememberSaveableStateHolder()
    val editor = rememberSaveableStateHolder()
    LaunchedEffect(screen.editingProfile) {
        if (screen.editingProfile == null) editor.removeState("editor")
    }
    BackHandler(detail || screen.settings || screen.busy || screen.tab != Tab.HOME) { model.back() }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        if (!detail && screen.initialized) BottomTabs(screen.tab, screen.settings, screen.theme, model::go, model::switchSettings)
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Space.pageWidth).fillMaxSize().padding(horizontal = Space.md),
                verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Row(Modifier.fillMaxWidth().padding(top = Space.sm).heightIn(min = Space.minTarget),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (detail || screen.settings) IconButton(model::back, enabled = !screen.busy) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                    val title = when {
                        screen.settings && screen.theme -> R.string.theme
                        screen.settings -> R.string.settings
                        screen.editingProfile != null -> R.string.profile_edit
                        screen.draft?.reconnect != null -> R.string.google_again
                        screen.draft != null -> R.string.add_account
                        screen.showJobs -> R.string.job_history
                        screen.picker == Pick.ITEM -> R.string.tool_choose
                        screen.picker != null -> R.string.choose_target
                        screen.preview != null -> R.string.preview
                        screen.result != null -> R.string.report
                        screen.tool != null -> screen.tool.type.title
                        screen.backup != null -> screen.backup.type.title
                        screen.tab == Tab.HOME -> R.string.app_name
                        else -> screen.tab.title
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
                        if (screen.draft == null && screen.editingProfile == null && !screen.settings) screen.registry.active?.let {
                            Text(stringResource(R.string.active_name, screen.registry.display(it)), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (screen.draft?.manual == false) {
                        DriveInfoButton(model::googleError)
                    } else if (!detail && !screen.settings && screen.tab == Tab.HOME && screen.registry.active != null) {
                        RefreshButton(screen.busy || screen.quotaLoading, screen.refreshing, model::refresh)
                    }
                }
                when {
                    !screen.initialized && screen.busy -> LoadingState()
                    !screen.initialized -> Column(Modifier.pageScroll()) {
                        EmptyState(stringResource(R.string.action_error),
                            stringResource(screen.error ?: R.string.unavailable), R.drawable.ic_warning,
                            stringResource(R.string.retry), model::load)
                    }
                    screen.settings -> SwipePages(
                        selected = if (screen.theme) 1 else 0,
                        count = 2,
                        enabled = !screen.busy,
                        select = { model.switchSettings(it == 1) },
                    ) { page ->
                        if (page == 0) CacheScreen(screen.cache, model::clearCache) { model.go(Tab.UPLOAD) }
                        else ThemeScreen(appearance, model::launchPicker, model::pickerReturned)
                    }
                    screen.editingProfile != null -> editor.SaveableStateProvider("editor") {
                        val profile = screen.registry.profiles.firstOrNull { it.name == screen.editingProfile }
                        if (profile != null) ProfileEditor(profile, model::saveProfile, model::refreshProfile,
                            model::back, screen.profilePhoto, model::pickPhoto)
                    }
                    screen.showJobs -> Jobs(screen, model::setRetention, model::clearHistory) {
                        model.change { it.copy(showJobs = false) }
                        model.go(Tab.UPLOAD)
                    }
                    screen.picker != null -> ChooseRemote(screen, model)
                    screen.preview != null -> Review(screen.preview, model::approve, model::selectRename, model::allowLargeArchive) {
                        val plan = screen.preview
                        if (plan is ParallelToolPlan && screen.tool?.let {
                            it.type != Tool.RENAME || it.renameMode != RenameMode.ONE
                        } == true) {
                            ParallelChoice(false, plan.parallelFiles, screen.toolsParallel, screen.toolsRate,
                                { explain = true }, { value -> model.change { it.copy(toolsParallel = value) } },
                                model::setToolsRate)
                        }
                    }
                    screen.result != null -> ResultScreen(screen.result, model::back)
                    screen.backup != null -> BackupScreen(screen.backup, model)
                    screen.tool != null -> ToolScreen(screen.tool, model)
                    screen.draft != null -> ImportForm(screen.draft,
                        screen.registry.profiles.find { it.name == screen.draft.reconnect }?.email,
                        model::googleAuthorized, model::googleError,
                        { draft -> model.change { it.copy(draft = draft) } }, model::saveAccount)
                    else -> SwipePages(
                        selected = screen.tab.ordinal,
                        count = Tab.entries.size,
                        enabled = !screen.busy,
                        select = { model.go(Tab.entries[it]) },
                    ) { page ->
                        val tab = Tab.entries[page]
                        tabs.SaveableStateProvider(tab.name + ":" + screen.registry.active) {
                            when {
                                tab == Tab.ACCOUNTS -> Profiles(screen.registry,
                                    model::openImport, model::select, model::primary, model::reconnect,
                                    { name -> model.change { it.copy(removing = name) } }, screen.disconnected, model::editProfile)
                                tab == Tab.HOME -> Home(screen.registry, screen.quota, screen.quotaLoading,
                                    screen.quotaError, screen.quotaAdvice, model::refresh, screen.refreshing, model::go, model::openImport) { LatestJob(screen, model::jobs) }
                                tab == Tab.TOOLS -> ToolList(model::openTool, model::openBackup, model::openSettings,
                                    screen.registry.active != null, model::openImport)
                                screen.registry.active == null -> Column(Modifier.pageScroll()) {
                                    EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc),
                                        action = stringResource(R.string.add_account), onClick = model::openImport)
                                }
                                tab == Tab.UPLOAD -> UploadScreen(screen, model)
                                tab == Tab.DRIVE -> BrowserScreen(screen.browser, model::browse, model::search,
                                    refresh = model::refreshDrive, refreshing = screen.refreshing)
                            }
                        }
                    }
                }
            }
            val loading = screen.refreshing && when {
                screen.picker != null -> screen.choosing.loading
                detail || screen.settings -> false
                screen.tab == Tab.HOME -> screen.quotaLoading
                screen.tab == Tab.DRIVE -> screen.browser.loading
                else -> false
            }
            ActionFeedback(screen.notice, loading, model::consumeNotice)
        }
    }
    if (explain) ParallelDetails(false) { explain = false }
    if (screen.initialized && screen.task != null) {
        ProgressFeedback(screen.task)
    } else if (screen.transferError != null) {
        val dismiss = { model.change { it.copy(transferError = null) } }
        AlertDialog(onDismissRequest = {}, title = { Text(stringResource(R.string.action_failed)) },
            text = { Text(screen.transferError) },
            confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.close)) } })
    } else if (screen.initialized && screen.error != null) {
        val dismiss = { model.change { it.copy(error = null, advice = null) } }
        AlertDialog(onDismissRequest = {}, title = {
            val invalid = screen.error == R.string.review_empty ||
                screen.error == R.string.rename_invalid || screen.error == R.string.rename_identical ||
                screen.error == R.string.rename_collision || screen.error == R.string.rename_target ||
                screen.error == R.string.upload_none || screen.error == R.string.upload_selection_changed
            Text(stringResource(if (invalid) R.string.action_invalid else R.string.action_error))
        },
            text = { Text(serviceMessage(screen.error, screen.advice)) },
            confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.close)) } })
    }
    screen.removing?.let { name ->
        Confirm(stringResource(R.string.remove_confirm, screen.registry.display(name)), stringResource(R.string.remove_detail),
            R.string.remove_account, model::back) { model.remove(name) }
    }
}

@Composable
private fun SwipePages(
    selected: Int,
    count: Int,
    enabled: Boolean,
    select: (Int) -> Unit,
    content: @Composable (Int) -> Unit,
) {
    val pager = rememberPagerState(initialPage = selected, pageCount = { count })
    val onSelect by rememberUpdatedState(select)
    LaunchedEffect(pager, selected) {
        // Only settled swipes should load Drive. A tab tap already went through the model.
        if (pager.settledPage != selected) pager.scrollToPage(selected)
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != selected) onSelect(page)
        }
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        pageSpacing = Space.md,
        verticalAlignment = Alignment.Top,
        userScrollEnabled = enabled,
    ) { page -> content(page) }
}
