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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

data class Browser(
    val path: List<Remote> = emptyList(),
    val query: String = "",
    val items: List<Remote> = emptyList(),
    val loading: Boolean = false,
    val error: Int? = null
) {
    val folder get() = path.lastOrNull()
    val nested get() = path.size > 1
    val visible = if (query.isBlank()) items else items.filter { it.name.contains(query.trim(), true) }

    fun open(drive: Drive): Browser {
        val target = drive.get(folder?.id ?: "root")
        if (!target.folder) throw Problem(R.string.drive_missing)
        val ordered = drive.children(target.id).sortedWith(
            compareByDescending<Remote> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id }
        )
        return copy(path = path.dropLast(1.coerceAtMost(path.size)) + target, items = ordered, loading = false, error = null)
    }
}

@Composable
fun BrowserScreen(
    browser: Browser,
    navigate: (List<Remote>) -> Unit,
    search: (String) -> Unit,
    fileAction: ((Remote) -> Unit)? = null
) {
    val lists = rememberSaveableStateHolder()
    val root = stringResource(R.string.root_folder)
    val title = if (browser.nested) browser.folder?.name ?: root else root
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (browser.nested) IconButton({ navigate(browser.path.dropLast(1)) }) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton({ navigate(browser.path) }, enabled = !browser.loading) {
                Icon(painterResource(R.drawable.ic_sync), stringResource(R.string.refresh))
            }
        }
        when {
            browser.loading -> LoadingState()
            browser.error != null -> Column(Modifier.verticalScroll(rememberScrollState())) {
                EmptyState(stringResource(R.string.action_error), stringResource(browser.error),
                    R.drawable.ic_warning, stringResource(R.string.retry)) { navigate(browser.path) }
            }
            else -> {
                OutlinedTextField(browser.query, search, Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.search_folder)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) }, singleLine = true,
                    shape = MaterialTheme.shapes.large)
                lists.SaveableStateProvider(browser.folder?.id ?: "root") {
                    val scroll = rememberLazyListState()
                    LaunchedEffect(browser.query) { if (browser.query.isNotEmpty()) scroll.scrollToItem(0) }
                    LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(Space.xs),
                        contentPadding = PaddingValues(vertical = Space.xs)) {
                        if (browser.visible.isEmpty()) item {
                            val empty = browser.query.isBlank()
                            EmptyState(stringResource(if (empty) R.string.empty_folder else R.string.no_matches),
                                stringResource(if (empty) R.string.empty_folder_note else R.string.no_matches_note),
                                R.drawable.ic_folder)
                        }
                        items(browser.visible, key = { it.id }) { entry ->
                            val label = when {
                                entry.folder -> stringResource(R.string.folder_kind)
                                entry.shortcut -> stringResource(R.string.shortcut)
                                else -> entry.size?.let(::formatBytes) ?: stringResource(R.string.file_kind)
                            }
                            val click: (() -> Unit)? = when {
                                entry.folder -> { { navigate(browser.path + entry) } }
                                !entry.shortcut && fileAction != null -> { { fileAction(entry) } }
                                else -> null
                            }
                            InfoRow(entry.name, label, if (entry.folder) R.drawable.ic_folder else R.drawable.ic_file, click)
                        }
                    }
                }
            }
        }
    }
}
