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
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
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
        Operations(accounts, vault, LocalFiles(this), transfers, AndroidRestoreStorage(this),
            checkNotNull(getSystemService(android.net.ConnectivityManager::class.java)), { cacheDir.usableSpace }) {
            java.io.File.createTempFile("quarterly-", ".zip", cacheDir)
        }
    }
}

private const val STARTUP_MS = 1_500L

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
        model.histories()
    }

    override fun onPause() {
        appearance.setActive(false)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val deadline = SystemClock.uptimeMillis() + STARTUP_MS
        super.onCreate(savedInstanceState)
        // Start the existing home data load before the first composition.
        val home = model
        enableEdgeToEdge()
        val coldStart = savedInstanceState == null
        setContent {
            LaunchScreen(if (coldStart) deadline else null) {
                BackupTheme(appearance) { Shell(home, appearance) }
            }
        }
    }
}

// Some Android 12 launchers only supply a solid starting window. Draw the same
// artwork on our first frame, then compose the pages behind it within one deadline.
@Composable
private fun LaunchScreen(deadline: Long?, content: @Composable () -> Unit) {
    var showing by remember { mutableStateOf(deadline != null) }
    var prepare by remember { mutableStateOf(!showing) }
    if (showing) LaunchedEffect(deadline) {
        withFrameNanos { }
        prepare = true
        delay(checkNotNull(deadline) - SystemClock.uptimeMillis())
        showing = false
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (prepare) Box(if (showing) Modifier.clearAndSetSemantics { } else Modifier) { content() }
        if (showing) {
            Box(
                Modifier.matchParentSize().background(colorResource(R.color.launcher_background))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.launcher_art), stringResource(R.string.app_name),
                    Modifier.size(dimensionResource(R.dimen.launch_art)))
            }
        }
    }
}

@Composable
private fun Shell(model: AppModel, appearance: AppearanceModel) {
    var explain by rememberSaveable { mutableStateOf(false) }
    val observed by model.state.collectAsStateWithLifecycle()
    // Read this projection inside the pager. Changing the selected tab should
    // update the header and navigation without rebuilding the tab contents.
    val pages by remember(model) {
        derivedStateOf(structuralEqualityPolicy()) { observed.pageContent() }
    }
    val screen = observed
    val detail = screen.draft != null || screen.picker != null || screen.showJobs || screen.preview != null ||
        screen.tool != null || screen.result != null || screen.backup != null || screen.restore != null || screen.editingProfile != null
    val tabs = rememberSaveableStateHolder()
    val editor = rememberSaveableStateHolder()
    LaunchedEffect(screen.editingProfile) {
        if (screen.editingProfile == null) editor.removeState("editor")
    }
    BackHandler(detail || screen.settings || screen.busy || screen.tab != Tab.HOME) { model.back() }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        if (!detail && screen.initialized) BottomTabs(screen.tab, screen.settings, screen.theme, model::selectTab, model::switchSettings)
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
                        screen.picker == Pick.RESTORE -> R.string.restore_source
                        screen.picker == Pick.ITEM -> R.string.tool_choose
                        screen.picker != null -> R.string.choose_target
                        screen.preview != null -> R.string.preview
                        screen.result != null -> R.string.report
                        screen.tool != null -> screen.tool.type.title
                        screen.restore != null -> R.string.restore_title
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
                    val duplicateFeature = when {
                        screen.settings || screen.preview != null || screen.draft != null || screen.picker != null ||
                            screen.showJobs || screen.result != null || screen.editingProfile != null -> null
                        screen.restore != null -> DuplicateFeature.RESTORE
                        screen.tool != null -> screen.tool.type.duplicateFeature
                        screen.backup?.type == Backup.SYNC -> DuplicateFeature.SYNC
                        !detail && screen.tab == Tab.UPLOAD -> DuplicateFeature.UPLOAD
                        else -> null
                    }
                    if (duplicateFeature != null && screen.registry.active != null) {
                        IconButton({ model.openDuplicateSettings(duplicateFeature) }, enabled = !screen.busy) {
                            Icon(painterResource(R.drawable.ic_copy), stringResource(R.string.duplicates_title))
                        }
                    }
                    if (screen.draft?.manual == false) {
                        DriveInfoButton(model::googleError)
                    } else if (!detail && !screen.settings && screen.tab == Tab.HOME && screen.registry.active != null) {
                        RefreshButton(screen.busy || screen.quotaLoading, screen.refreshing, model::refresh)
                    } else if (screen.initialized && !detail && !screen.settings && screen.tab.hasSettingsShortcut) {
                        val alignTitle = if (screen.registry.active != null) Modifier.offset(y = -Space.xs) else Modifier
                        IconButton(model::openSettings, modifier = alignTitle, enabled = !screen.busy) {
                            Icon(
                                painterResource(R.drawable.ic_header_gear),
                                contentDescription = stringResource(R.string.settings),
                                tint = MaterialTheme.colorScheme.background.readableInk(),
                            )
                        }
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
                        else ThemeScreen(appearance, model::launchPicker)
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
                    screen.restore != null -> RestoreScreen(screen.restore, model)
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
                        val data = pages
                        val tab = Tab.entries[page]
                        tabs.SaveableStateProvider(tab.name + ":" + data.registry.active) {
                            when {
                                tab == Tab.ACCOUNTS -> Profiles(data.registry,
                                    model::openImport, model::select, model::primary, model::reconnect,
                                    { name -> model.change { it.copy(removing = name) } }, data.disconnected, model::editProfile,
                                    scrollRequest = data.accountScrollRequest)
                                tab == Tab.HOME -> Home(data.registry, data.quota, data.quotaLoading,
                                    data.quotaError, data.quotaAdvice, model::refresh, data.refreshing, model::go, model::openImport) {
                                    LatestJob(data.upload.history, data.upload.progress, model::jobs)
                                }
                                tab == Tab.TOOLS -> ToolList(model::openTool, model::openBackup, model::openSettings, model::openRestore,
                                    data.registry.active != null, model::openImport)
                                data.registry.active == null -> Column(Modifier.pageScroll()) {
                                    EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc),
                                        action = stringResource(R.string.add_account), onClick = model::openImport)
                                }
                                tab == Tab.UPLOAD -> UploadScreen(data.upload, model)
                                tab == Tab.DRIVE -> BrowserScreen(data.browser, model::browse, model::search,
                                    refresh = model::refreshDrive, refreshing = data.refreshing)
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
    screen.cloneChoice?.let { choice ->
        CloneDuplicateDialog(choice, { model.change { it.copy(cloneChoice = null) } }, model::decideClone)
    }
    screen.duplicateSettings?.let { (feature, rules) ->
        DuplicateDialog(feature, rules, { model.change { it.copy(duplicateSettings = null) } }) { next ->
            model.saveDuplicateSettings(feature, next)
        }
    }
    if (explain) ParallelDetails(false) { explain = false }
    if (screen.initialized && screen.task != null) {
        ProgressFeedback(screen.task)
    } else if (screen.transferError != null) {
        val dismiss = { model.change { it.copy(transferError = null) } }
        AlertDialog(onDismissRequest = {}, icon = { Icon(painterResource(R.drawable.ic_warning), null) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.action_failed)) },
            text = { Text(screen.transferError) },
            confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.close)) } })
    } else if (screen.initialized && screen.error != null) {
        val dismiss = { model.change { it.copy(error = null, advice = null) } }
        AlertDialog(onDismissRequest = {}, icon = { Icon(painterResource(R.drawable.ic_warning), null) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, title = {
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
    // Only the five tabs (or two settings pages) live here. Warm their visible
    // rows over separate frames, never start a Drive request on precomposition.
    var prepared by remember(pager, count) { mutableIntStateOf(0) }
    LaunchedEffect(pager, count) {
        while (prepared < count - 1) {
            withFrameNanos { }
            if (!pager.isScrollInProgress) prepared++
        }
    }
    HorizontalPager(
        state = pager,
        beyondViewportPageCount = prepared,
        modifier = Modifier.fillMaxSize(),
        pageSpacing = Space.md,
        verticalAlignment = Alignment.Top,
        userScrollEnabled = enabled,
    ) { page -> content(page) }
}
