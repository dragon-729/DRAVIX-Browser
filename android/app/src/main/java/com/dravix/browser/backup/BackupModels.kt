package com.dravix.browser.backup

import com.dravix.browser.data.AppSettings
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.data.ProtectionSettings

class BackupException(message: String) : Exception(message)

data class BackupBookmark(val title: String, val url: String, val createdAt: Long)
data class BackupList(val name: String, val url: String, val enabled: Boolean, val builtIn: Boolean)
data class BackupPermission(val origin: String, val feature: String, val allowed: Boolean)

/**
 * Everything a backup contains. Deliberately NOT included: history, downloads, open tabs, cookies and site data,
 * private-browsing data, and the lifetime blocked counter.
 */
data class BackupData(
    val createdAt: Long,
    val appVersion: String,
    val settings: AppSettings,
    val privacy: PrivacySettings,
    val protection: ProtectionSettings,
    val bookmarks: List<BackupBookmark>,
    val lists: List<BackupList>,
    val permissions: List<BackupPermission>,
)
