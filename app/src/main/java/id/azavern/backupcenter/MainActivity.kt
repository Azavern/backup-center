package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import android.app.Application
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
    val accounts by lazy { Accounts(this) }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> {
        val graph = application as BackupApp
        viewModelFactory { initializer { AppModel(graph.accounts) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BackupTheme { Shell(model) } }
    }
}

@Composable
private fun Shell(model: AppModel) {
    val s by model.state.collectAsStateWithLifecycle()
    val screen = s
    val detail = screen.draft != null
    val tabs = rememberSaveableStateHolder()
    BackHandler(detail || screen.busy || screen.tab != Tab.HOME) { model.back() }
    Scaffold(bottomBar = {
        if (!detail && screen.initialized) BottomTabs(screen.tab, model::go)
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Space.pageWidth).fillMaxSize().padding(horizontal = Space.md),
                verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Row(Modifier.fillMaxWidth().padding(top = Space.sm).heightIn(min = Space.minTarget),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (detail) IconButton(model::back) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                    val title = when {
                        detail -> R.string.add_account
                        screen.tab == Tab.HOME -> R.string.app_name
                        else -> screen.tab.title
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
                        if (!detail) screen.registry.active?.let {
                            Text(stringResource(R.string.active_name, it), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!detail && screen.tab != Tab.ACCOUNTS && screen.registry.active != null) {
                        IconButton({ model.go(Tab.ACCOUNTS) }) {
                            Icon(painterResource(R.drawable.ic_accounts), stringResource(R.string.tab_accounts))
                        }
                    }
                }
                when {
                    screen.busy -> LoadingState()
                    !screen.initialized -> EmptyState(stringResource(R.string.action_error),
                        stringResource(screen.error ?: R.string.unavailable), R.drawable.ic_warning,
                        stringResource(R.string.retry), model::load)
                    screen.draft != null -> ImportForm(screen.draft,
                        { draft -> model.change { it.copy(draft = draft) } }, model::saveAccount)
                    else -> tabs.SaveableStateProvider(screen.tab.name + ":" + screen.registry.active) {
                        when {
                            screen.tab == Tab.ACCOUNTS -> Profiles(screen.registry,
                                model::openImport, model::select, model::primary,
                                { name -> model.change { it.copy(removing = name) } })
                            screen.tab == Tab.HOME -> Home(screen.registry, screen.quota, screen.quotaLoading,
                                screen.quotaError, model::refresh, model::go, model::openImport) {}
                            screen.registry.active == null -> EmptyState(stringResource(R.string.connect),
                                stringResource(R.string.connect_desc), action = stringResource(R.string.add_account),
                                onClick = model::openImport)
                            screen.tab == Tab.DRIVE -> BrowserScreen(screen.browser, model::browse, model::search)
                        }
                    }
                }
            }
        }
    }
    if (screen.initialized && screen.error != null) {
        val dismiss = { model.change { it.copy(error = null) } }
        AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.action_error)) },
            text = { Text(stringResource(screen.error)) },
            confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.close)) } })
    }
    screen.removing?.let { name ->
        Confirm(stringResource(R.string.remove_confirm, name), stringResource(R.string.remove_detail),
            R.string.remove, model::back) { model.remove(name) }
    }
}
