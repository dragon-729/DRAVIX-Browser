package com.dravix.browser.adblock

object DomainUtils {
    // Approximation of the Public Suffix List: the most common two-part suffixes only.
    private val twoPartSuffixes = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "com.au", "net.au", "org.au", "co.nz", "co.in", "co.jp",
        "co.kr", "co.za", "com.br", "com.cn", "com.mx", "com.tr", "com.sg", "com.hk", "com.tw", "com.ar",
    )

    /** Returns [hostStart, hostEnd) of the host inside [url], or [0, 0] when there is no authority. */
    fun hostRange(url: String): IntArray {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return intArrayOf(0, 0)
        val authStart = schemeEnd + 3
        var authEnd = url.length
        for (i in authStart until url.length) {
            val c = url[i]
            if (c == '/' || c == '?' || c == '#') { authEnd = i; break }
        }
        var hostStart = authStart
        val at = url.lastIndexOf('@', authEnd - 1)
        if (at >= authStart) hostStart = at + 1
        var hostEnd = authEnd
        val colon = url.indexOf(':', hostStart)
        if (colon in hostStart until authEnd) hostEnd = colon
        return intArrayOf(hostStart, maxOf(hostStart, hostEnd))
    }

    fun hostOf(url: String): String {
        val r = hostRange(url)
        return url.substring(r[0], r[1]).lowercase()
    }

    fun registrableDomain(host: String): String {
        if (host.contains(':') || host.all { it.isDigit() || it == '.' }) return host
        val labels = host.split('.')
        if (labels.size <= 2) return host
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (lastTwo in twoPartSuffixes) labels.takeLast(3).joinToString(".") else lastTwo
    }

    /** Unknown page host counts as first-party, so `$third-party` rules never fire without context. */
    fun isThirdParty(host: String, pageHost: String): Boolean =
        pageHost.isNotEmpty() && registrableDomain(host) != registrableDomain(pageHost)

    fun domainMatches(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")

    /** "a.b.com" -> ["a.b.com", "b.com", "com"]. */
    fun hostSuffixes(host: String): List<String> {
        val out = ArrayList<String>()
        var s = host
        while (s.isNotEmpty()) {
            out.add(s)
            val dot = s.indexOf('.')
            if (dot < 0) break
            s = s.substring(dot + 1)
        }
        return out
    }
}
