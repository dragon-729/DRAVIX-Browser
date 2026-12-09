package com.dravix.browser.privacy

/**
 * Secure DNS choices. Android applies DNS per device ("Private DNS", DNS over TLS), and WebView cannot use a
 * DNS server of its own, so DRAVIX keeps the chosen host name for copying and opens the system settings.
 */
enum class DnsProvider(val label: String, val host: String) {
    SYSTEM("System default", ""),
    CLOUDFLARE("Cloudflare", "one.one.one.one"),
    GOOGLE("Google", "dns.google"),
    QUAD9("Quad9", "dns.quad9.net"),
    ADGUARD("AdGuard (blocks ads)", "dns.adguard-dns.com"),
    CUSTOM("Custom", ""),
}

object DnsHost {
    private val label = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    /** Lower-cases and trims [input]; returns null unless it is a valid host name with at least two labels (an IP address is not accepted by Private DNS). */
    fun normalize(input: String): String? {
        val h = input.trim().lowercase().trimEnd('.')
        if (h.isEmpty() || h.length > 253) return null
        val parts = h.split('.')
        if (parts.size < 2 || !parts.all { label.matches(it) }) return null
        if (parts.all { p -> p.all { it.isDigit() } }) return null
        return h
    }
}
