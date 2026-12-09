package com.dravix.browser

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.app.ActivityManager
import android.content.Context
import android.media.AudioManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dravix.browser.browser.BrowserEvents
import com.dravix.browser.browser.BrowserViewModel
import com.dravix.browser.browser.SessionCodec
import com.dravix.browser.browser.TabBudget
import com.dravix.browser.browser.TabWebViews
import com.dravix.browser.data.ThemeMode
import com.dravix.browser.perf.FrameMonitor
import com.dravix.browser.perf.PerfStats
import com.dravix.browser.privacy.PrivateProfile
import com.dravix.browser.privacy.SitePermissionManager
import com.dravix.browser.ui.theme.DravixTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity(), BrowserEvents {
    private val vm: BrowserViewModel by viewModels()
    private val appVm: AppViewModel by viewModels()
    private lateinit var views: TabWebViews
    private lateinit var permissions: SitePermissionManager
    private lateinit var frameMonitor: FrameMonitor
    /** How many tab WebViews to keep alive, from this device's memory class. */
    private var tabBudget = 3

    override fun onCreate(savedInstanceState: Bundle?) {
        PerfStats.mark("activity_create")
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as DravixApp
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        tabBudget = TabBudget.maxAlive(am.isLowRamDevice, am.memoryClass)
        frameMonitor = FrameMonitor(window).also { it.start() }
        // Remove leftovers of a private session that did not shut down cleanly.
        if (!vm.hasPrivateTabs()) PrivateProfile.purge(this)
        app.adBlock.start()
        permissions = SitePermissionManager(this, app.db.sitePermissions())
        views = TabWebViews(this, vm, this, app.adBlock, permissions) { app.privacy }
        setContent {
            val settings by appVm.settings.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Keep status/navigation bar icon colours readable when the theme overrides the system setting.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            DravixTheme(dark) { BrowserApp(vm, appVm, views, permissions, tabBudget, onExit = { moveTaskToBack(true) }) }
        }

        // Privacy settings are read synchronously by WebView callbacks, so mirror them into the app object.
        lifecycleScope.launch {
            app.settingsStore.privacy.collect {
                app.privacy = it
                views.applyCookiePolicy(it.cookiePolicy)
            }
        }
        // While a private tab is on screen, block screenshots and hide the app preview in the recent-apps list.
        lifecycleScope.launch {
            vm.state.map { it.activeTab.isPrivate }.distinctUntilChanged().collect { private ->
                if (private) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }

        // Keep the active tab plus the most recently used ones; suspend the rest to save memory.
        lifecycleScope.launch {
            vm.state.map { it.activeTabId }.distinctUntilChanged().collect { id ->
                views.markActive(id)
                views.enforceBudget(id, tabBudget)
            }
        }
        // Idle background tabs are suspended too, unless something may be playing audio.
        lifecycleScope.launch {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            while (true) {
                delay(60_000)
                if (!audio.isMusicActive) views.enforceBudget(vm.state.value.activeTabId, tabBudget, idleMs = IDLE_SUSPEND_MS)
            }
        }

        val firstLaunch = savedInstanceState == null
        lifecycleScope.launch {
            restoreSession(firstLaunch)
            persistSession()
        }
    }

    /** Restores the last session (or opens the custom home page), then handles a link that launched the app. */
    private suspend fun restoreSession(handleLaunchIntent: Boolean) {
        val app = application as DravixApp
        val store = app.settingsStore
        // Give the filter engine a moment to load so restored tabs do not load their first requests unfiltered.
        withTimeoutOrNull(1_500) { app.adBlock.ready.first { it } }
        val settings = store.settings.first()
        val saved = SessionCodec.decode(store.loadSession())
        if (vm.isPristine()) {
            if (saved != null) vm.restore(saved.first, saved.second)
            else if (settings.homeUrl.isNotBlank()) vm.navigate(vm.state.value.activeTabId, settings.homeUrl, settings.searchEngine.searchUrl)
        }
        if (handleLaunchIntent) openFromIntent(intent)
        PerfStats.mark("session_restored")
        reportFullyDrawn()
    }

    /** Saves the open tabs shortly after they change. Private tabs are never part of the snapshot. */
    @OptIn(FlowPreview::class)
    private suspend fun persistSession() {
        val store = (application as DravixApp).settingsStore
        vm.state.map { vm.sessionSnapshot() }
            .distinctUntilChanged()
            .debounce(500)
            .collect { (urls, active) -> store.saveSession(if (urls.isEmpty()) "" else SessionCodec.encode(urls, active)) }
    }

    private fun openFromIntent(intent: Intent?) {
        val url = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val active = vm.state.value.activeTab
        if (!active.isHome || active.isPrivate) vm.newTab()
        vm.navigate(vm.state.value.activeTabId, url)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    override fun onPageVisited(url: String, title: String) = appVm.recordVisit(url, title)

    override fun onDownloadRequested(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, isPrivate: Boolean) =
        appVm.startDownload(url, userAgent, contentDisposition, mimeType, isPrivate)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        views.onTrim(level, vm.state.value.activeTabId, tabBudget)
    }

    override fun onPause() { views.setPaused(true); super.onPause() }
    override fun onResume() { super.onResume(); views.setPaused(false) }
    override fun onDestroy() { frameMonitor.stop(); views.destroyAll(); super.onDestroy() }

    private companion object { const val IDLE_SUSPEND_MS = 10L * 60 * 1000 }
}
