package com.dravix.browser

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dravix.browser.browser.UrlUtils
import com.dravix.browser.data.AppSettings
import com.dravix.browser.data.Bookmark
import com.dravix.browser.data.DownloadItem
import com.dravix.browser.data.HistoryEntry
import com.dravix.browser.data.SearchEngine
import com.dravix.browser.data.ThemeMode
import com.dravix.browser.downloads.DownloadHelper
import com.dravix.browser.downloads.DownloadProgress
import com.dravix.browser.downloads.DownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = cs.onBackground) }
            Text(title, Modifier.weight(1f), color = cs.onBackground, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            actions()
        }
        HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
        content()
    }
}

@Composable
internal fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun ItemRow(title: String, subtitle: String, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun BookmarksScreen(bookmarks: List<Bookmark>, onOpen: (String) -> Unit, onDelete: (Long) -> Unit, onBack: () -> Unit) {
    ScreenScaffold("Bookmarks", onBack) {
        if (bookmarks.isEmpty()) {
            EmptyState("No bookmarks yet.\nOpen a page and choose Add bookmark from the menu.")
        } else {
            LazyColumn {
                items(bookmarks, key = { it.id }) { b ->
                    ItemRow(b.title, UrlUtils.displayHost(b.url), { onOpen(b.url) }) {
                        IconButton(onClick = { onDelete(b.id) }) {
                            Icon(Icons.Default.Close, "Delete bookmark", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(history: List<HistoryEntry>, onOpen: (String) -> Unit, onDelete: (Long) -> Unit, onClear: () -> Unit, onBack: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    ScreenScaffold("History", onBack, actions = {
        if (history.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Clear") }
    }) {
        if (history.isEmpty()) {
            EmptyState("No browsing history.")
        } else {
            LazyColumn {
                items(history, key = { it.id }) { h ->
                    ItemRow(h.title, UrlUtils.displayHost(h.url), { onOpen(h.url) }) {
                        IconButton(onClick = { onDelete(h.id) }) {
                            Icon(Icons.Default.Close, "Remove from history", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("This removes all browsing history from this device.") },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun DownloadsScreen(downloads: List<DownloadItem>, onRemove: (DownloadItem, Boolean) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableStateOf<Map<Long, DownloadProgress>>(emptyMap()) }
    // Poll the system DownloadManager once a second while this screen is open.
    LaunchedEffect(downloads) {
        while (true) {
            progress = withContext(Dispatchers.IO) { DownloadHelper.query(context, downloads.map { it.downloadManagerId }) }
            delay(1_000)
        }
    }
    ScreenScaffold("Downloads", onBack) {
        if (downloads.isEmpty()) {
            EmptyState("No downloads yet.")
        } else {
            LazyColumn {
                items(downloads, key = { it.id }) { d ->
                    val p = progress[d.downloadManagerId]
                    val state = p?.state ?: DownloadState.Unknown
                    val active = state == DownloadState.Pending || state == DownloadState.Running || state == DownloadState.Paused
                    val subtitle = when (state) {
                        DownloadState.Done -> "Completed - tap to open"
                        DownloadState.Failed -> "Failed"
                        DownloadState.Paused -> "Paused"
                        DownloadState.Pending -> "Waiting to start"
                        DownloadState.Running ->
                            if (p != null && p.total > 0) "${(p.downloaded * 100 / p.total)}% of ${Formatter.formatShortFileSize(context, p.total)}"
                            else "Downloading"
                        DownloadState.Unknown -> "File no longer available"
                    }
                    ItemRow(d.fileName, subtitle, {
                        if (state == DownloadState.Done && !DownloadHelper.open(context, d.downloadManagerId)) {
                            Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        TextButton(onClick = { onRemove(d, active) }) { Text(if (active) "Cancel" else "Remove") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
}

@Composable
internal fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onEngine: (SearchEngine) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onHome: (String) -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var homeText by remember(settings.homeUrl) { mutableStateOf(settings.homeUrl) }
    val valid = homeText.isBlank() || UrlUtils.looksLikeUrl(homeText)
    val version = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }
    ScreenScaffold("Settings", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Search engine")
            SearchEngine.entries.forEach { OptionRow(it.label, settings.searchEngine == it) { onEngine(it) } }

            SectionTitle("Theme")
            ThemeMode.entries.forEach { OptionRow(it.label, settings.theme == it) { onTheme(it) } }

            SectionTitle("Home page")
            Text("Leave empty to show the DRAVIX home screen.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = homeText, onValueChange = { homeText = it },
                singleLine = true, isError = !valid,
                label = { Text("https://example.com") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            if (!valid) Text("Enter a web address", color = cs.error, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onHome(homeText) }, enabled = valid && homeText.trim() != settings.homeUrl) { Text("Save") }

            SectionTitle("About")
            Text("DRAVIX Browser $version", color = cs.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}
