package com.dravix.browser.browser

import java.net.URI
import java.net.URLEncoder

/** Pure-JVM helpers for turning address-bar input into a navigable URL. */
object UrlUtils {
    const val SEARCH_URL = "https://duckduckgo.com/?q="

    fun looksLikeUrl(input: String): Boolean {
        val t = input.trim().lowercase()
        if (t.startsWith("https://") || t.startsWith("http://")) return true
        return t.isNotEmpty() && !t.contains(' ') && (t.contains('.') || t.startsWith("localhost"))
    }

    /** An http(s) URL for [raw]: a URL as typed, a host upgraded to https, or a search on [searchUrl]. Empty for blank input. */
    fun resolve(raw: String, searchUrl: String = SEARCH_URL): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
        if (lower.startsWith("https://") || lower.startsWith("http://")) return text
        return if (looksLikeUrl(text)) "https://$text" else searchUrl + URLEncoder.encode(text, "UTF-8")
    }

    fun isSecure(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    /** Host without "www." for compact display; falls back to the raw string. */
    fun displayHost(url: String): String {
        if (url.isEmpty()) return ""
        return try {
            URI(url).host?.removePrefix("www.") ?: url
        } catch (e: Exception) {
            url
        }
    }
}
