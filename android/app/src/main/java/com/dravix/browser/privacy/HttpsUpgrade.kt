package com.dravix.browser.privacy

import com.dravix.browser.adblock.DomainUtils

/** HTTPS-first: turns http:// navigations into https:// unless the target cannot sensibly have a public certificate. */
object HttpsUpgrade {
    private val localSuffixes = listOf(".local", ".localhost", ".internal", ".lan", ".home.arpa")

    /** The https URL to load instead of [url], or null when [url] should be loaded as it is. */
    fun upgrade(url: String, allowedHosts: Set<String>): String? {
        if (!url.startsWith("http://", ignoreCase = true)) return null
        val range = DomainUtils.hostRange(url)
        val host = url.substring(range[0], range[1]).lowercase()
        if (host.isEmpty() || host in allowedHosts || isLocalOrIp(host)) return null
        if (range[1] < url.length && url[range[1]] == ':') return null // explicit port: https on that port is unlikely
        return "https://" + url.substring(7)
    }

    private fun isLocalOrIp(host: String): Boolean =
        host == "localhost" || host.startsWith("[") || !host.contains('.') ||
            localSuffixes.any { host.endsWith(it) } || host.all { it.isDigit() || it == '.' }
}
