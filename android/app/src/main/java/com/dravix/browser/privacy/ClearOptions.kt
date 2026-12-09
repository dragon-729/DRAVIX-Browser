package com.dravix.browser.privacy

enum class HistoryRange(val label: String, val millis: Long?) {
    HOUR("Last hour", 60L * 60 * 1000),
    DAY("Last 24 hours", 24L * 60 * 60 * 1000),
    ALL("All time", null),
}

/** What "Clear browsing data" removes. Cookies, site data and cache are always cleared completely: WebView cannot clear them by time. */
data class ClearOptions(
    val history: Boolean = true,
    val historyRange: HistoryRange = HistoryRange.ALL,
    val cookiesAndSiteData: Boolean = true,
    val cache: Boolean = true,
    val downloadList: Boolean = false,
    val sitePermissions: Boolean = false,
)
