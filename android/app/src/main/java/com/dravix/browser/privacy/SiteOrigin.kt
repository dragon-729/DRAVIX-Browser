package com.dravix.browser.privacy

import com.dravix.browser.adblock.DomainUtils

object SiteOrigin {
    /** "scheme://host[:port]" in lower case (default ports dropped), or "" for anything that is not http(s). */
    fun originOf(url: String): String {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return ""
        val scheme = url.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return ""
        val range = DomainUtils.hostRange(url)
        val host = url.substring(range[0], range[1]).lowercase()
        if (host.isEmpty()) return ""
        var port = ""
        if (range[1] < url.length && url[range[1]] == ':') {
            val digits = url.substring(range[1] + 1).takeWhile { it.isDigit() }
            if (digits.isNotEmpty() && !((scheme == "https" && digits == "443") || (scheme == "http" && digits == "80"))) port = ":$digits"
        }
        return "$scheme://$host$port"
    }
}
