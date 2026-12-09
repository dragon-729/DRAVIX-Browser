package com.dravix.browser.browser

/** Callbacks from tab WebViews to the app layer (history recording, downloads). */
interface BrowserEvents {
    fun onPageVisited(url: String, title: String)
    fun onDownloadRequested(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, isPrivate: Boolean)
}
