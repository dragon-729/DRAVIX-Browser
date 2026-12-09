package com.dravix.browser.backup

import com.dravix.browser.DravixApp
import com.dravix.browser.data.Bookmark
import com.dravix.browser.data.FilterList
import com.dravix.browser.data.SitePermission
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Collects the data that goes into a backup and applies a restored one. Restore merges lists and bookmarks and overwrites settings. */
class BackupManager(private val app: DravixApp) {
    data class Summary(val bookmarksAdded: Int, val listsAdded: Int, val permissionsRestored: Int)

    suspend fun build(versionName: String): BackupData {
        val store = app.settingsStore
        val db = app.db
        return BackupData(
            createdAt = System.currentTimeMillis(),
            appVersion = versionName,
            settings = store.settings.first(),
            privacy = store.privacy.first(),
            protection = store.protection.first().copy(totalBlocked = 0),
            bookmarks = db.bookmarks().all().map { BackupBookmark(it.title, it.url, it.createdAt) },
            lists = db.filterLists().all().map { BackupList(it.name, it.url, it.enabled, it.isBuiltIn) },
            permissions = db.sitePermissions().all().map { BackupPermission(it.origin, it.feature, it.allowed) },
        )
    }

    suspend fun restore(d: BackupData): Summary {
        val store = app.settingsStore
        val db = app.db

        store.setSearchEngine(d.settings.searchEngine)
        store.setHomeUrl(d.settings.homeUrl)
        store.setTheme(d.settings.theme)
        store.setCookiePolicy(d.privacy.cookiePolicy)
        store.setHttpsFirst(d.privacy.httpsFirst)
        store.setPopupPolicy(d.privacy.popupPolicy)
        store.setBlockPermissionRequests(d.privacy.blockPermissionRequests)
        store.setProtectionMode(d.protection.mode)
        store.setCustomCosmetic(d.protection.customCosmetic)
        store.setCustomGeneric(d.protection.customGenericCosmetic)
        store.setAutoUpdate(d.protection.autoUpdateLists)
        store.setUserRules(d.protection.userRules)
        store.setAllowlist(store.protection.first().allowlist + d.protection.allowlist)

        val knownUrls = db.bookmarks().all().map { it.url }.toHashSet()
        var bookmarksAdded = 0
        for (b in d.bookmarks) {
            if (!knownUrls.add(b.url)) continue
            db.bookmarks().insert(Bookmark(title = b.title, url = b.url, createdAt = b.createdAt))
            bookmarksAdded++
        }

        val existing = db.filterLists().all()
        var listsAdded = 0
        for (l in d.lists) {
            val match = existing.firstOrNull { it.url == l.url }
            if (match != null) {
                if (match.enabled != l.enabled) db.filterLists().setEnabled(match.id, l.enabled)
            } else if (!l.builtIn) {
                db.filterLists().insert(FilterList(name = l.name, url = l.url, enabled = l.enabled, isBuiltIn = false, kind = "custom", lastUpdated = 0, ruleCount = 0))
                listsAdded++
            }
        }

        for (p in d.permissions) {
            db.sitePermissions().upsert(SitePermission(origin = p.origin, feature = p.feature, allowed = p.allowed, updatedAt = System.currentTimeMillis()))
        }

        app.adBlock.rebuild()
        app.appScope.launch { app.adBlock.updateAll(force = false) } // downloads lists that were just added
        return Summary(bookmarksAdded, listsAdded, d.permissions.size)
    }
}
