package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

data class Browser(
    val path: List<Remote> = emptyList(),
    val query: String = "",
    val items: List<Remote> = emptyList(),
    val loading: Boolean = false,
    val error: Int? = null,
    val advice: RetryAdvice? = null
) {
    val folder get() = path.lastOrNull()
    val nested get() = path.size > 1
    val requiresResourceKey get() = path.any { it.sharedLink?.key != null }
    val visible = if (query.isBlank()) items else items.filter { it.name.contains(query.trim(), true) }

    fun open(drive: Drive): Browser {
        val ancestors = path.dropLast(1)
        val selected = folder
        val inheritedLinks = ancestors.mapNotNull { it.sharedLink }
        val shortcut = if (selected?.shortcut == true) drive.browsing(inheritedLinks) {
            val live = drive.get(selected.id)
            if (!live.folderShortcut || live.parents != selected.parents || live.name != selected.name) {
                throw Problem(R.string.shortcut_unavailable)
            }
            if (live.shortcutDetails != selected.shortcutDetails) changed()
            checkNotNull(live.shortcutDetails)
        } else null
        val link = shortcut?.link ?: selected?.sharedLink
        val targetId = shortcut?.id ?: selected?.id ?: "root"
        if (ancestors.any { it.id == targetId }) throw Problem(R.string.shortcut_loop)
        return drive.browsing(inheritedLinks + listOfNotNull(link)) {
            val target = drive.get(targetId)
            if (!target.folder || shortcut != null && target.id != targetId) throw Problem(R.string.shortcut_unavailable)
            val ordered = drive.children(target.id).sortedWith(compareByDescending<Remote> { it.folder || it.folderShortcut }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id })
            copy(path = ancestors + target.copy(sharedLink = link), items = ordered,
                loading = false, error = null, advice = null)
        }
    }
}

private fun <T> Drive.browsing(links: List<SharedFolderLink>, open: () -> T): T =
    if (links.isEmpty()) open() else cloneAccess?.withLinks(links, open) ?: open()

@Composable
fun BrowserScreen(
    browser: Browser,
    navigate: (List<Remote>) -> Unit,
    search: (String) -> Unit,
    fileAction: ((Remote) -> Unit)? = null,
    refresh: () -> Unit,
    refreshing: Boolean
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
            RefreshButton(browser.loading, refreshing, refresh)
        }
        when {
            browser.loading -> LoadingState()
            browser.error != null -> Column(Modifier.pageScroll()) {
                EmptyState(stringResource(R.string.action_error), serviceMessage(browser.error, browser.advice),
                    R.drawable.ic_warning, if (refreshing) null else stringResource(R.string.retry), refresh)
            }
            else -> {
                OutlinedTextField(browser.query, search, Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.search_folder)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) }, singleLine = true,
                    shape = MaterialTheme.shapes.large)
                lists.SaveableStateProvider(browser.folder?.id ?: "root") {
                    val scroll = rememberLazyListState()
                    LaunchedEffect(browser.query) { if (browser.query.isNotEmpty()) scroll.scrollToItem(0) }
                    PageList(state = scroll, verticalArrangement = Arrangement.spacedBy(Space.xs),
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
                                entry.folderShortcut -> stringResource(R.string.shortcut_folder)
                                entry.shortcut -> stringResource(R.string.shortcut_file)
                                else -> entry.size?.let(::formatBytes) ?: stringResource(R.string.file_kind)
                            }
                            val folder = entry.folder || entry.folderShortcut
                            val click: (() -> Unit)? = when {
                                folder -> { { navigate(browser.path + entry) } }
                                !entry.shortcut && fileAction != null -> { { fileAction(entry) } }
                                else -> null
                            }
                            InfoRow(entry.name, label, if (folder) R.drawable.ic_folder else R.drawable.ic_file, click)
                        }
                    }
                }
            }
        }
    }
}
