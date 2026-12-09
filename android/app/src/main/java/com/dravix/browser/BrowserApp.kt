package com.dravix.browser

import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dravix.browser.adblock.DomainUtils
import com.dravix.browser.browser.BrowserViewModel
import com.dravix.browser.browser.TabState
import com.dravix.browser.browser.TabWebViews
import com.dravix.browser.browser.UrlUtils
import com.dravix.browser.downloads.DownloadHelper
import com.dravix.browser.privacy.PrivateProfile
import com.dravix.browser.privacy.SitePermissionManager

private enum class Screen { Browser, Bookmarks, History, Downloads, Settings, Protection, Privacy, Diagnostics, Backup }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserApp(vm: BrowserViewModel, appVm: AppViewModel, views: TabWebViews, permissions: SitePermissionManager, tabBudget: Int, onExit: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val closedTabs by vm.closedTabs.collectAsStateWithLifecycle()
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val bookmarks by appVm.bookmarks.collectAsStateWithLifecycle()
    val history by appVm.history.collectAsStateWithLifecycle()
    val downloads by appVm.downloads.collectAsStateWithLifecycle()
    val protection by appVm.protection.collectAsStateWithLifecycle()
    val pendingDownload by appVm.pendingDownload.collectAsStateWithLifecycle()
    val prompt by permissions.prompt.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val tab = state.activeTab
    val searchUrl = settings.searchEngine.searchUrl
    val siteHost = UrlUtils.displayHost(tab.url)
    val siteProtected = protection.allowlist.none { DomainUtils.domainMatches(siteHost, it) }
    var screen by remember { mutableStateOf(Screen.Browser) }
    var showTabs by remember { mutableStateOf(false) }
    var showShield by remember { mutableStateOf(false) }

    fun openUrl(url: String) { vm.navigate(tab.id, url, searchUrl); screen = Screen.Browser }
    fun openNewTab() {
        vm.newTab()
        if (settings.homeUrl.isNotBlank()) vm.navigate(vm.state.value.activeTabId, settings.homeUrl, searchUrl)
    }
    fun openNewPrivateTab() {
        if (PrivateProfile.supported()) vm.newTab(isPrivate = true)
        else Toast.makeText(context, "Private tabs need a newer Android System WebView. Update it in Google Play.", Toast.LENGTH_LONG).show()
    }
    fun closeTab(id: Int) { vm.closeTab(id); views.destroy(id) }
    fun goHome() {
        if (settings.homeUrl.isNotBlank()) {
            vm.navigate(tab.id, settings.homeUrl, searchUrl)
        } else {
            vm.goHome(tab.id); views.destroy(tab.id)
        }
    }

    BackHandler {
        val webView = views.peek(tab.id)
        when {
            !tab.isHome && webView?.canGoBack() == true -> webView.goBack()
            !tab.isHome -> { vm.goHome(tab.id); views.destroy(tab.id) }
            state.tabs.size > 1 -> closeTab(tab.id)
            else -> onExit()
        }
    }
    // Declared after the handler above, so it takes priority while a full-screen page is open.
    BackHandler(enabled = screen != Screen.Browser) { screen = Screen.Browser }

    when (screen) {
        Screen.Bookmarks -> BookmarksScreen(bookmarks, { openUrl(it) }, appVm::deleteBookmark) { screen = Screen.Browser }
        Screen.History -> HistoryScreen(history, { openUrl(it) }, appVm::deleteHistory, appVm::clearHistory) { screen = Screen.Browser }
        Screen.Downloads -> DownloadsScreen(
            downloads,
            onRemove = { item, cancel ->
                if (cancel) DownloadHelper.cancel(context, item.downloadManagerId)
                appVm.removeDownload(item.id)
            },
            onBack = { screen = Screen.Browser },
        )
        Screen.Settings -> SettingsScreen(settings, appVm::setSearchEngine, appVm::setTheme, appVm::setHomeUrl) { screen = Screen.Browser }
        Screen.Protection -> ProtectionScreen(appVm) { screen = Screen.Browser }
        Screen.Privacy -> PrivacyScreen(appVm) { screen = Screen.Browser }
        Screen.Backup -> BackupScreen(appVm) { screen = Screen.Browser }
        Screen.Diagnostics -> DiagnosticsScreen(appVm, views, state.tabs.size, tabBudget) { screen = Screen.Browser }
        Screen.Browser -> {
            val shortcuts = bookmarks.take(8).map { it.title.ifBlank { UrlUtils.displayHost(it.url) } to it.url }
            val menu = MenuActions(
                tabIsHome = tab.isHome,
                canReopen = closedTabs.isNotEmpty(),
                bookmarked = bookmarks.any { it.url == tab.url },
                onNewTab = { openNewTab() },
                onReopen = { vm.reopenClosedTab() },
                onDuplicate = { vm.duplicateTab(tab.id) },
                onReload = { views.peek(tab.id)?.reload() },
                onToggleBookmark = { appVm.toggleBookmark(tab.url, tab.title) },
                onBookmarks = { screen = Screen.Bookmarks },
                onHistory = { screen = Screen.History },
                onDownloads = { screen = Screen.Downloads },
                onSettings = { screen = Screen.Settings },
                onProtection = { screen = Screen.Protection },
                onNewPrivateTab = { openNewPrivateTab() },
                onPrivacy = { screen = Screen.Privacy },
                onDiagnostics = { screen = Screen.Diagnostics },
                onBackup = { screen = Screen.Backup },
            )
            Column(Modifier.fillMaxSize().background(cs.background).systemBarsPadding().imePadding()) {
                AddressBar(tab, if (tab.isHome) null else ShieldState(siteProtected, tab.blockedCount), { showShield = true }) { vm.navigate(tab.id, it, searchUrl) }
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (tab.loading && !tab.isHome) {
                        LinearProgressIndicator(
                            progress = { tab.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = cs.primary,
                            trackColor = Color.Transparent,
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (tab.crashed) {
                        CrashedTab(tab.crashLowMemory) { vm.navigate(tab.id, tab.savedUrl, searchUrl) }
                    } else if (tab.isHome) {
                        HomeScreen(shortcuts, tab.isPrivate) { vm.navigate(tab.id, it, searchUrl) }
                    } else {
                        key(tab.id) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { views.obtain(tab.id).also { (it.parent as? ViewGroup)?.removeView(it) } },
                                update = { webView ->
                                    // WebView.tag stores the last load token handled, so recomposition never reloads.
                                    if (webView.tag != tab.loadToken) {
                                        webView.tag = tab.loadToken
                                        views.load(tab.id, webView, tab.requestedUrl)
                                    }
                                },
                            )
                        }
                    }
                }
                BottomBar(
                    tab = tab,
                    tabCount = state.tabs.size,
                    menu = menu,
                    onBack = { views.peek(tab.id)?.goBack() },
                    onForward = { views.peek(tab.id)?.goForward() },
                    onHome = { goHome() },
                    onTabs = { showTabs = true },
                )
            }
        }
    }

    prompt?.let { pr ->
        var rememberChoice by remember(pr) { mutableStateOf(true) }
        val what = pr.features.joinToString(" and ") { it.label }
        AlertDialog(
            onDismissRequest = { pr.respond(false, false) },
            title = { Text("Allow $what?") },
            text = {
                Column {
                    Text("${UrlUtils.displayHost(pr.origin)} wants to use your $what.", color = cs.onSurface)
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Remember for this site", Modifier.weight(1f), color = cs.onSurfaceVariant)
                        Switch(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pr.respond(true, rememberChoice) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { pr.respond(false, rememberChoice) }) { Text("Block") } },
        )
    }

    pendingDownload?.let { pd ->
        AlertDialog(
            onDismissRequest = { appVm.cancelDownload() },
            title = { Text("Download this file?") },
            text = { Text(buildString { append(pd.fileName); pd.risks.forEach { append("\n\n").append(it.warning) } }) },
            confirmButton = { TextButton(onClick = { appVm.confirmDownload() }) { Text("Download anyway") } },
            dismissButton = { TextButton(onClick = { appVm.cancelDownload() }) { Text("Cancel") } },
        )
    }

    if (showShield) {
        ModalBottomSheet(onDismissRequest = { showShield = false }, containerColor = cs.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(siteHost, color = cs.onSurface, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("${tab.blockedCount} blocked on this page", color = cs.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Protection for this site", Modifier.weight(1f), color = cs.onSurface)
                    Switch(checked = siteProtected, onCheckedChange = { on ->
                        appVm.setSiteProtection(siteHost, on)
                        views.peek(tab.id)?.reload()
                        showShield = false
                    })
                }
                Text("Level: ${protection.mode.label}", color = cs.onSurfaceVariant, fontSize = 13.sp)
                TextButton(onClick = { showShield = false; screen = Screen.Protection }) { Text("Open protection dashboard") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showTabs) {
        ModalBottomSheet(onDismissRequest = { showTabs = false }, containerColor = cs.surface) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Tabs (${state.tabs.size})",
                    modifier = Modifier.weight(1f),
                    color = cs.onSurface, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { openNewPrivateTab(); showTabs = false }) { Text("Private") }
                TextButton(onClick = { vm.closeAllTabs(); views.destroyAll(); showTabs = false }) { Text("Close all") }
                IconButton(onClick = { openNewTab(); showTabs = false }) {
                    Icon(Icons.Default.Add, "New tab", tint = cs.primary)
                }
            }
            LazyColumn(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.tabs, key = { it.id }) { t ->
                    TabRow(
                        tab = t, active = t.id == state.activeTabId,
                        onSelect = { vm.selectTab(t.id); showTabs = false },
                        onClose = { closeTab(t.id) },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private class MenuActions(
    val tabIsHome: Boolean,
    val canReopen: Boolean,
    val bookmarked: Boolean,
    val onNewTab: () -> Unit,
    val onReopen: () -> Unit,
    val onDuplicate: () -> Unit,
    val onReload: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onBookmarks: () -> Unit,
    val onHistory: () -> Unit,
    val onDownloads: () -> Unit,
    val onSettings: () -> Unit,
    val onProtection: () -> Unit,
    val onNewPrivateTab: () -> Unit,
    val onPrivacy: () -> Unit,
    val onDiagnostics: () -> Unit,
    val onBackup: () -> Unit,
)

@Composable
private fun AddressBar(tab: TabState, shield: ShieldState?, onShield: () -> Unit, onSubmit: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    // Compact host when idle; full URL, fully selected, while editing.
    var text by remember(tab.id, tab.url, focused) {
        mutableStateOf(
            if (focused) TextFieldValue(tab.url, TextRange(0, tab.url.length))
            else TextFieldValue(UrlUtils.displayHost(tab.url))
        )
    }
    val secure = UrlUtils.isSecure(tab.url) && !tab.isError
    val notSecure = tab.url.startsWith("http://", ignoreCase = true) || tab.isError

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .height(48.dp).clip(RoundedCornerShape(24.dp)).background(cs.surfaceVariant)
            .border(1.dp, if (tab.isPrivate) cs.secondary else cs.outline.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tab.isPrivate) PrivateChip()
        Icon(
            when { notSecure -> Icons.Default.Warning; secure -> Icons.Default.Lock; else -> Icons.Default.Search }, null,
            tint = when { notSecure -> cs.error; secure -> cs.primary; else -> cs.onSurfaceVariant }, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        if (notSecure && !focused && !tab.isError) {
            Text("Not secure", color = cs.error, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.text.isEmpty()) {
                Text("Search or enter address", color = cs.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 16.sp)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = cs.onSurface, fontSize = 16.sp),
                cursorBrush = SolidColor(cs.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
                keyboardActions = KeyboardActions(onGo = {
                    onSubmit(text.text)
                    focusManager.clearFocus()
                    keyboard?.hide()
                }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        if (shield != null) ShieldChip(shield.active, shield.count, onShield)
    }
}

@Composable
private fun BottomBar(
    tab: TabState, tabCount: Int, menu: MenuActions,
    onBack: () -> Unit, onForward: () -> Unit, onHome: () -> Unit, onTabs: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.background(cs.surface)) {
        HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            NavButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", tab.canGoBack && !tab.isHome, onBack)
            NavButton(Icons.AutoMirrored.Filled.ArrowForward, "Forward", tab.canGoForward && !tab.isHome, onForward)
            NavButton(Icons.Default.Home, "Home", true, onHome)
            Box(Modifier.size(48.dp).clickable(onClick = onTabs), contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp).border(2.dp, cs.primary, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                    Text(tabCount.toString(), color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            MenuButton(menu)
        }
    }
}

@Composable
private fun MenuButton(a: MenuActions) {
    var open by remember { mutableStateOf(false) }
    fun run(block: () -> Unit) { open = false; block() }
    Box {
        NavButton(Icons.Default.MoreVert, "Menu", true) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("New tab") }, onClick = { run(a.onNewTab) })
            DropdownMenuItem(text = { Text("New private tab") }, onClick = { run(a.onNewPrivateTab) })
            DropdownMenuItem(text = { Text("Reopen closed tab") }, enabled = a.canReopen, onClick = { run(a.onReopen) })
            DropdownMenuItem(text = { Text("Duplicate tab") }, enabled = !a.tabIsHome, onClick = { run(a.onDuplicate) })
            DropdownMenuItem(text = { Text("Reload") }, enabled = !a.tabIsHome, onClick = { run(a.onReload) })
            DropdownMenuItem(
                text = { Text(if (a.bookmarked) "Remove bookmark" else "Add bookmark") },
                enabled = !a.tabIsHome, onClick = { run(a.onToggleBookmark) },
            )
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Bookmarks") }, onClick = { run(a.onBookmarks) })
            DropdownMenuItem(text = { Text("History") }, onClick = { run(a.onHistory) })
            DropdownMenuItem(text = { Text("Downloads") }, onClick = { run(a.onDownloads) })
            DropdownMenuItem(text = { Text("Protection") }, onClick = { run(a.onProtection) })
            DropdownMenuItem(text = { Text("Privacy and security") }, onClick = { run(a.onPrivacy) })
            DropdownMenuItem(text = { Text("Settings") }, onClick = { run(a.onSettings) })
            DropdownMenuItem(text = { Text("Backup and import") }, onClick = { run(a.onBackup) })
            DropdownMenuItem(text = { Text("Diagnostics") }, onClick = { run(a.onDiagnostics) })
        }
    }
}

@Composable
private fun NavButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, description, tint = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.3f))
    }
}

@Composable
private fun TabRow(tab: TabState, active: Boolean, onSelect: () -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(16.dp),
        color = if (active) cs.surfaceVariant else cs.surface,
        border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) cs.primary else cs.outline.copy(alpha = 0.35f)),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (tab.isHome) "New Tab" else tab.title, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text((if (tab.isPrivate) "Private - " else "") + (if (tab.isHome) "DRAVIX home" else UrlUtils.displayHost(tab.url)), color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close tab", tint = cs.onSurfaceVariant) }
        }
    }
}

private val defaultShortcuts = listOf(
    "Wikipedia" to "https://www.wikipedia.org",
    "GitHub" to "https://github.com",
    "YouTube" to "https://www.youtube.com",
    "DuckDuckGo" to "https://duckduckgo.com",
)

/** Home screen: logo plus shortcuts to the newest bookmarks (or a default set when there are none). */
@Composable
private fun HomeScreen(shortcuts: List<Pair<String, String>>, isPrivate: Boolean, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val links = shortcuts.ifEmpty { defaultShortcuts }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.dravix_emblem),
            contentDescription = "DRAVIX logo",
            modifier = Modifier.size(160.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(12.dp))
        Text("DRAVIX", color = cs.onBackground, fontFamily = FontFamily.SansSerif, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp)
        Text("BROWSER", color = cs.primary, fontFamily = FontFamily.SansSerif, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 8.sp)
        if (isPrivate) {
            Spacer(Modifier.height(16.dp))
            Text("Private tab", color = cs.secondary, fontWeight = FontWeight.SemiBold)
            Text(
                "Pages you visit here are not saved to history. Cookies and site data are deleted when the last private tab closes.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(32.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            links.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (name, url) ->
                        Surface(
                            onClick = { onOpen(url) },
                            shape = RoundedCornerShape(16.dp), color = cs.surfaceVariant,
                            border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.width(150.dp),
                        ) {
                            Text(
                                name, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private class ShieldState(val active: Boolean, val count: Int)

/** Shield icon in the address bar: filled when protection is on for this site, with the blocked count. */
@Composable
private fun ShieldChip(active: Boolean, count: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val color = if (active) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.6f)
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val shield = Path().apply {
                moveTo(w * 0.5f, 0f)
                lineTo(w * 0.92f, h * 0.16f)
                lineTo(w * 0.92f, h * 0.5f)
                cubicTo(w * 0.92f, h * 0.78f, w * 0.7f, h * 0.92f, w * 0.5f, h)
                cubicTo(w * 0.3f, h * 0.92f, w * 0.08f, h * 0.78f, w * 0.08f, h * 0.5f)
                lineTo(w * 0.08f, h * 0.16f)
                close()
            }
            if (active) drawPath(shield, color.copy(alpha = 0.25f))
            drawPath(shield, color, style = Stroke(width = 2.dp.toPx()))
        }
        if (active && count > 0) {
            Spacer(Modifier.width(4.dp))
            Text(count.toString(), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PrivateChip() {
    val cs = MaterialTheme.colorScheme
    Text(
        "Private", color = cs.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(8.dp))
            .border(1.dp, cs.secondary, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Shown when the WebView's renderer process died. Reloading creates a fresh WebView for the same address. */
@Composable
private fun CrashedTab(lowMemory: Boolean, onReload: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(if (lowMemory) "This page ran out of memory" else "This page crashed", color = cs.onBackground, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "The rest of DRAVIX is fine. Reload to try again" + if (lowMemory) ", or close other tabs first." else ".",
            color = cs.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onReload) { Text("Reload page") }
    }
}
