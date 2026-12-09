package com.dravix.browser.browser

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class TabState(
    val id: Int,
    val title: String = "New Tab",
    val url: String = "",
    /** URL the tab was asked to load; empty means the tab shows the home page. */
    val requestedUrl: String = "",
    /** Incremented on every navigation request so the UI can tell a new request from a recomposition. */
    val loadToken: Int = 0,
    val progress: Int = 0,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    /** Ads and trackers blocked on the current page. */
    val blockedCount: Int = 0,
    /** Private tabs use a separate WebView profile and are never saved, remembered or added to history. */
    val isPrivate: Boolean = false,
    /** True while the tab shows one of our warning or error pages instead of the site. */
    val isError: Boolean = false,
    /** The WebView's renderer process died (crash or killed for memory); the tab shows a recovery page until reloaded. */
    val crashed: Boolean = false,
    val crashLowMemory: Boolean = false,
) {
    val isHome: Boolean get() = requestedUrl.isEmpty()

    /** The page currently shown if known, otherwise the requested URL. Used for saving and duplicating. */
    val savedUrl: String
        get() = if (url.startsWith("http://") || url.startsWith("https://")) url else requestedUrl
}

data class ClosedTab(val title: String, val url: String)

data class BrowserUiState(val tabs: List<TabState>, val activeTabId: Int) {
    val activeTab: TabState get() = tabs.first { it.id == activeTabId }
}

/** Holds tab state only. WebViews live in [TabWebViews] so this class never references a Context. */
class BrowserViewModel : ViewModel() {
    private var nextId = 1
    private val firstTab = TabState(id = nextId++)
    private val _state = MutableStateFlow(BrowserUiState(listOf(firstTab), firstTab.id))
    val state: StateFlow<BrowserUiState> = _state

    private val _closedTabs = MutableStateFlow<List<ClosedTab>>(emptyList())
    val closedTabs: StateFlow<List<ClosedTab>> = _closedTabs

    private fun loadedTab(url: String, title: String, isPrivate: Boolean = false) =
        TabState(id = nextId++, title = title, url = url, requestedUrl = url, loadToken = 1, loading = true, isPrivate = isPrivate)

    fun newTab(isPrivate: Boolean = false) {
        val tab = TabState(id = nextId++, isPrivate = isPrivate)
        _state.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id) }
    }

    /**
     * Creates the tab for a window opened by a page (window.open) and selects it. Its WebView is handed over by the
     * browser engine, so the tab starts as "already loading" (token 1) and the UI must not load anything into it.
     */
    fun openPopupTab(isPrivate: Boolean): Int {
        val tab = TabState(id = nextId++, url = "about:blank", requestedUrl = "about:blank", loadToken = 1, loading = true, isPrivate = isPrivate)
        _state.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id) }
        return tab.id
    }

    fun hasPrivateTabs(): Boolean = _state.value.tabs.any { it.isPrivate }

    /** Opens a copy of the tab right after it and selects the copy. A home tab just gets a new tab. */
    fun duplicateTab(id: Int) {
        val src = _state.value.tabs.firstOrNull { it.id == id } ?: return
        if (src.isHome) { newTab(src.isPrivate); return }
        val copy = loadedTab(src.savedUrl, src.title, src.isPrivate)
        _state.update { cur ->
            val at = cur.tabs.indexOfFirst { it.id == id }.let { if (it < 0) cur.tabs.lastIndex else it }
            cur.copy(tabs = cur.tabs.toMutableList().apply { add(at + 1, copy) }, activeTabId = copy.id)
        }
    }

    fun selectTab(id: Int) {
        _state.update { if (it.tabs.any { t -> t.id == id }) it.copy(activeTabId = id) else it }
    }

    /** Closes a tab. The last remaining tab is replaced by a fresh home tab, so there is always one. */
    fun closeTab(id: Int) {
        _state.value.tabs.firstOrNull { it.id == id }?.let { rememberClosed(it) }
        _state.update { s ->
            val index = s.tabs.indexOfFirst { it.id == id }
            if (index < 0) return@update s
            if (s.tabs.size == 1) {
                val fresh = TabState(id = nextId++)
                return@update BrowserUiState(listOf(fresh), fresh.id)
            }
            val remaining = s.tabs.filterNot { it.id == id }
            val active = if (s.activeTabId == id) remaining[minOf(index, remaining.lastIndex)].id else s.activeTabId
            BrowserUiState(remaining, active)
        }
    }

    fun closeAllTabs() {
        _state.value.tabs.forEach { rememberClosed(it) }
        val fresh = TabState(id = nextId++)
        _state.value = BrowserUiState(listOf(fresh), fresh.id)
    }

    /** Reopens the most recently closed tab. Returns false when there is none. */
    fun reopenClosedTab(): Boolean {
        val closed = _closedTabs.value.lastOrNull() ?: return false
        _closedTabs.update { it.dropLast(1) }
        val tab = loadedTab(closed.url, closed.title)
        _state.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id) }
        return true
    }

    /** Private tabs and pages that are not http(s) are never remembered. */
    private fun rememberClosed(tab: TabState) {
        if (tab.isHome || tab.isPrivate || !tab.savedUrl.startsWith("http")) return
        _closedTabs.update { (it + ClosedTab(tab.title, tab.savedUrl)).takeLast(MAX_CLOSED_TABS) }
    }

    fun navigate(id: Int, input: String, searchUrl: String = UrlUtils.SEARCH_URL) {
        val url = UrlUtils.resolve(input, searchUrl)
        if (url.isEmpty()) return
        update(id) { it.copy(requestedUrl = url, url = url, loadToken = it.loadToken + 1, loading = true, progress = 0, isError = false, crashed = false) }
    }

    fun goHome(id: Int) {
        update(id) { TabState(id = it.id, loadToken = it.loadToken + 1, isPrivate = it.isPrivate) }
    }

    fun update(id: Int, transform: (TabState) -> TabState) {
        _state.update { s -> s.copy(tabs = s.tabs.map { if (it.id == id) transform(it) else it }) }
    }

    /** True while the browser still has only its initial empty tab (nothing to lose by restoring a session). */
    fun isPristine(): Boolean = _state.value.let { it.tabs.size == 1 && it.tabs[0].isHome && !it.tabs[0].isPrivate }

    /** URLs of the open, non-private web tabs plus the index of the active one among them, for session saving. */
    fun sessionSnapshot(): Pair<List<String>, Int> {
        val s = _state.value
        val open = s.tabs.filter { !it.isHome && !it.isPrivate && it.savedUrl.startsWith("http") }
        return open.map { it.savedUrl } to open.indexOfFirst { it.id == s.activeTabId }.coerceAtLeast(0)
    }

    /** Replaces the tabs with [urls]; only the active tab's WebView is created, the rest load when selected. */
    fun restore(urls: List<String>, activeIndex: Int) {
        if (urls.isEmpty()) return
        val tabs = urls.map { loadedTab(it, UrlUtils.displayHost(it)).copy(loading = false) }
        _state.value = BrowserUiState(tabs, tabs[activeIndex.coerceIn(0, tabs.lastIndex)].id)
    }

    private companion object { const val MAX_CLOSED_TABS = 10 }
}
