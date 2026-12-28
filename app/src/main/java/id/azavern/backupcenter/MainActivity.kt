package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    BackHandler(detail || screen.busy) { model.back() }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Space.pageWidth).fillMaxSize().padding(horizontal = Space.md),
                verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Row(Modifier.fillMaxWidth().padding(top = Space.sm).heightIn(min = Space.minTarget),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (detail) IconButton(model::back) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                    Text(stringResource(if (detail) R.string.add_account else R.string.tab_accounts),
                        style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                }
                when {
                    screen.busy -> LoadingState()
                    !screen.initialized -> EmptyState(stringResource(R.string.action_error),
                        stringResource(screen.error ?: R.string.unavailable), R.drawable.ic_warning,
                        stringResource(R.string.retry), model::load)
                    screen.draft != null -> ImportForm(screen.draft,
                        { draft -> model.change { it.copy(draft = draft) } }, model::saveAccount)
                    else -> Profiles(screen.registry,
                        { model.change { it.copy(draft = ImportDraft()) } }, model::select, model::primary,
                        { name -> model.change { it.copy(removing = name) } })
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
