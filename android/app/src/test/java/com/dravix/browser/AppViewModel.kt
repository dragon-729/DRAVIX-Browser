package com.dravix.browser

import android.app.Application
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dravix.browser.browser.UrlUtils
import com.dravix.browser.data.AppSettings
import com.dravix.browser.data.Bookmark
import com.dravix.browser.adblock.AdBlockManager
import com.dravix.browser.backup.BackupCrypto
import com.dravix.browser.backup.BackupFormat
import com.dravix.browser.backup.BackupManager
import com.dravix.browser.backup.BookmarkHtml
import com.dravix.browser.backup.ImportedBookmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.dravix.browser.data.CookiePolicy
import com.dravix.browser.data.DownloadItem
import com.dravix.browser.data.PopupPolicy
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.data.SitePermission
import com.dravix.browser.privacy.ClearOptions
import com.dravix.browser.privacy.DownloadRisk
import com.dravix.browser.privacy.DownloadSafety
import kotlinx.coroutines.flow.MutableStateFlow
import com.dravix.browser.data.FilterList
import com.dravix.browser.data.ProtectionMode
import com.dravix.browser.data.ProtectionSettings
import com.dravix.browser.data.HistoryEntry
import com.dravix.browser.data.SearchEngine
import com.dravix.browser.data.ThemeMode
import com.dravix.browser.downloads.DownloadHelper
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Persistent data (bookmarks, history, downloads, settings). All database and DataStore work is asynchronous. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val dravix = app as DravixApp
    private val db get() = dravix.db
    private val store get() = dravix.settingsStore

    val settings: StateFlow<AppSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val bookmarks: StateFlow<List<Bookmark>> =
        db.bookmarks().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history: StateFlow<List<HistoryEntry>> =
        db.history().observeRecent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val downloads: StateFlow<List<DownloadItem>> =
        db.downloads().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val protection: StateFlow<ProtectionSettings> =
        store.protection.stateIn(viewModelScope, SharingStarted.Eagerly, ProtectionSettings())
    val filterLists: StateFlow<List<FilterList>> =
        db.filterLists().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val adBlock: AdBlockManager get() = dravix.adBlock
    val updatingLists: StateFlow<Boolean> get() = adBlock.updating
    val updateMessage: StateFlow<String?> get() = adBlock.message

    private var lastVisitUrl: String? = null
    private var visitsSinceTrim = 0

    fun recordVisit(url: String, title: String) {
        if (url == lastVisitUrl) return // reloads and redirects to the same page are not new visits
        lastVisitUrl = url
        viewModelScope.launch {
            db.history().insert(HistoryEntry(title = title.ifBlank { url }, url = url, visitedAt = System.currentTimeMillis()))
            if (++visitsSinceTrim >= 50) { visitsSinceTrim = 0; db.history().trim() }
        }
    }

    fun toggleBookmark(url: String, title: String) {
        viewModelScope.launch {
            if (bookmarks.value.any { it.url == url }) {
                db.bookmarks().deleteByUrl(url)
            } else {
                db.bookmarks().insert(
                    Bookmark(title = title.ifBlank { UrlUtils.displayHost(url) }, url = url, createdAt = System.currentTimeMillis())
                )
            }
        }
    }

    fun deleteBookmark(id: Long) { viewModelScope.launch { db.bookmarks().deleteById(id) } }
    fun deleteHistory(id: Long) { viewModelScope.launch { db.history().deleteById(id) } }
    fun clearHistory() { viewModelScope.launch { db.history().clearAll() } }

    class PendingDownload(
        val url: String, val userAgent: String?, val contentDisposition: String?, val mimeType: String?,
        val fileName: String, val risks: List<DownloadRisk>, val isPrivate: Boolean,
    )

    private val _pendingDownload = MutableStateFlow<PendingDownload?>(null)
    /** A download waiting for the user to confirm because it looks risky. */
    val pendingDownload: StateFlow<PendingDownload?> = _pendingDownload

    fun startDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, isPrivate: Boolean) {
        val fileName = DownloadSafety.sanitizeFileName(URLUtil.guessFileName(url, contentDisposition, mimeType))
        val pending = PendingDownload(url, userAgent, contentDisposition, mimeType, fileName, DownloadSafety.risks(url, fileName), isPrivate)
        if (pending.risks.isEmpty()) beginDownload(pending) else _pendingDownload.value = pending
    }

    fun confirmDownload() {
        _pendingDownload.value?.let { beginDownload(it) }
        _pendingDownload.value = null
    }

    fun cancelDownload() { _pendingDownload.value = null }

    private fun beginDownload(d: PendingDownload) {
        val context = getApplication<Application>()
        val queued = DownloadHelper.enqueue(context, d.url, d.userAgent, d.contentDisposition, d.mimeType, includeCookies = !d.isPrivate)
        if (queued == null) {
            Toast.makeText(context, "Download could not be started", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(context, "Downloading ${queued.fileName}", Toast.LENGTH_SHORT).show()
        // Downloads from private tabs are not listed in the app (the system notification still appears).
        if (!d.isPrivate) {
            viewModelScope.launch {
                db.downloads().insert(
                    DownloadItem(downloadManagerId = queued.managerId, fileName = queued.fileName, url = d.url, startedAt = System.currentTimeMillis())
                )
            }
        }
    }

    fun removeDownload(id: Long) { viewModelScope.launch { db.downloads().deleteById(id) } }

    fun setSearchEngine(engine: SearchEngine) { viewModelScope.launch { store.setSearchEngine(engine) } }
    fun setTheme(mode: ThemeMode) { viewModelScope.launch { store.setTheme(mode) } }

    /** Saves a home page address; anything that is not a web address clears it. */
    fun setHomeUrl(input: String) {
        val value = if (UrlUtils.looksLikeUrl(input)) UrlUtils.resolve(input) else ""
        viewModelScope.launch { store.setHomeUrl(value) }
    }

    // ---- privacy and security ----

    val privacy: StateFlow<PrivacySettings> =
        store.privacy.stateIn(viewModelScope, SharingStarted.Eagerly, PrivacySettings())
    val sitePermissions: StateFlow<List<SitePermission>> =
        db.sitePermissions().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setCookiePolicy(policy: CookiePolicy) { viewModelScope.launch { store.setCookiePolicy(policy) } }
    fun setHttpsFirst(on: Boolean) { viewModelScope.launch { store.setHttpsFirst(on) } }
    fun setDnsProvider(provider: com.dravix.browser.privacy.DnsProvider) { viewModelScope.launch { store.setDnsProvider(provider) } }

    /** Saves a custom DNS host name and selects Custom. Returns false (nothing saved) when [input] is not a valid host name. */
    fun setCustomDns(input: String): Boolean {
        val host = com.dravix.browser.privacy.DnsHost.normalize(input) ?: return false
        viewModelScope.launch { store.setDnsCustomHost(host); store.setDnsProvider(com.dravix.browser.privacy.DnsProvider.CUSTOM) }
        return true
    }
    fun setPopupPolicy(policy: PopupPolicy) { viewModelScope.launch { store.setPopupPolicy(policy) } }
    fun setBlockPermissionRequests(on: Boolean) { viewModelScope.launch { store.setBlockPermissionRequests(on) } }
    fun deleteSitePermission(id: Long) { viewModelScope.launch { db.sitePermissions().deleteById(id) } }
    fun clearSitePermissions() { viewModelScope.launch { db.sitePermissions().clearAll() } }

    /** Clears the chosen data. Cookies, site data and cache of the normal profile are cleared completely. Runs on the main thread (WebView APIs). */
    fun clearBrowsingData(o: ClearOptions, onDone: () -> Unit) {
        viewModelScope.launch {
            if (o.history) {
                val span = o.historyRange.millis
                if (span == null) db.history().clearAll() else db.history().deleteSince(System.currentTimeMillis() - span)
                lastVisitUrl = null
            }
            if (o.downloadList) db.downloads().clearAll()
            if (o.sitePermissions) db.sitePermissions().clearAll()
            if (o.cookiesAndSiteData) {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
            if (o.cache) {
                val webView = WebView(getApplication<Application>())
                webView.clearCache(true)
                webView.destroy()
            }
            onDone()
        }
    }

    // ---- backup and import ----

    private val backupManager = BackupManager(dravix)

    private fun versionName(): String =
        try { getApplication<Application>().let { it.packageManager.getPackageInfo(it.packageName, 0).versionName } ?: "" } catch (e: Exception) { "" }

    /** An encrypted backup file's bytes. [password] is cleared by the caller. */
    suspend fun createEncryptedBackup(password: CharArray): ByteArray {
        val data = backupManager.build(versionName())
        return withContext(Dispatchers.Default) {
            BackupCrypto.encrypt(BackupFormat.toJson(data).toByteArray(Charsets.UTF_8), password)
        }
    }

    /** Throws [com.dravix.browser.backup.BackupException] with a user-readable message when the file or password is wrong. */
    suspend fun restoreEncryptedBackup(bytes: ByteArray, password: CharArray): BackupManager.Summary {
        val data = withContext(Dispatchers.Default) {
            BackupFormat.fromJson(String(BackupCrypto.decrypt(bytes, password), Charsets.UTF_8))
        }
        return backupManager.restore(data)
    }

    suspend fun exportBookmarksHtml(): String = BookmarkHtml.export(
        dravix.db.bookmarks().all().sortedBy { it.createdAt }.map { ImportedBookmark(it.title, it.url, it.createdAt / 1000) }
    )

    /** Adds the bookmarks in [html] that are not saved yet. Returns how many were added. */
    suspend fun importBookmarksHtml(html: String): Int {
        val known = dravix.db.bookmarks().all().map { it.url }.toHashSet()
        val now = System.currentTimeMillis()
        var added = 0
        for ((i, b) in BookmarkHtml.parse(html).withIndex()) {
            if (!known.add(b.url)) continue
            dravix.db.bookmarks().insert(Bookmark(title = b.title, url = b.url, createdAt = now - i))
            added++
        }
        return added
    }

    // ---- protection (ad blocking) ----

    fun adBlockStats(): AdBlockManager.Stats = adBlock.stats()

    fun setProtectionMode(mode: ProtectionMode) { viewModelScope.launch { store.setProtectionMode(mode) } }
    fun setCustomCosmetic(on: Boolean) { viewModelScope.launch { store.setCustomCosmetic(on) } }
    fun setCustomGeneric(on: Boolean) { viewModelScope.launch { store.setCustomGeneric(on) } }
    fun setAutoUpdateLists(on: Boolean) { viewModelScope.launch { store.setAutoUpdate(on) } }

    /** Turns protection on or off for one site. The change is live immediately, so the caller can reload the page. */
    fun setSiteProtection(host: String, enabled: Boolean) {
        val key = host.removePrefix("www.")
        if (key.isEmpty()) return
        val sites = if (enabled) protection.value.allowlist - key else protection.value.allowlist + key
        adBlock.setAllowlistNow(sites)
        viewModelScope.launch { store.setAllowlist(sites) }
    }

    fun pageBreakdown(tabId: Int): AdBlockManager.PageBreakdown = adBlock.pageBreakdown(tabId)

    /** Blocks or allows all scripts for one site (Brave's "Block scripts"). Live immediately; the caller reloads the page. */
    fun setSiteScriptBlock(host: String, blocked: Boolean) {
        val key = host.removePrefix("www.")
        if (key.isEmpty()) return
        val sites = if (blocked) protection.value.scriptBlockSites + key else protection.value.scriptBlockSites - key
        adBlock.setScriptBlockNow(sites)
        viewModelScope.launch { store.setScriptBlockSites(sites) }
    }

    fun saveUserRules(text: String) {
        viewModelScope.launch {
            store.setUserRules(text)
            adBlock.rebuild()
        }
    }

    fun setListEnabled(id: Long, enabled: Boolean) { viewModelScope.launch { adBlock.setListEnabled(id, enabled) } }
    fun deleteList(list: FilterList) { viewModelScope.launch { adBlock.deleteList(list) } }
    fun updateLists() { viewModelScope.launch { adBlock.updateAll(force = true) } }
    fun clearUpdateMessage() = adBlock.clearMessage()

    /** Returns false (without adding anything) when [url] is not a valid https address. */
    suspend fun addList(name: String, url: String): Boolean = adBlock.addList(name, url)
}
