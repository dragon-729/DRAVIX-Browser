package com.dravix.browser.adblock

sealed interface ParsedFilter
class NetworkFilter(val rule: NetworkRule) : ParsedFilter
class CosmeticFilter(
    val selector: String,
    val include: List<String>,
    val exclude: List<String>,
    val isException: Boolean,
) : ParsedFilter

/**
 * Parser for the common subset of Adblock Plus / EasyList syntax: `||domain^`, `|` anchors, `*`, `^`,
 * `@@` exceptions, `$` options (types, third-party, domain, important) and `##` / `#@#` element hiding.
 * Anything else (regex rules, scriptlets, redirects, extended CSS, ...) is skipped, never half-applied.
 */
object FilterParser {
    private val unsupportedSelectorParts = listOf(
        ":-abp-", ":has-text(", ":xpath(", ":matches-css", ":matches-media", ":matches-path", ":contains(",
        ":upward(", ":remove(", ":style(", ":nth-ancestor(", ":min-text-length", ":watch-attr", ":if(", ":if-not(", ":others(",
    )
    private const val MAX_PATTERN = 1024
    private const val MAX_SEGMENTS = 16
    private val extendedMarkers = listOf("#?#", "#\$#", "#@\$#", "#@?#", "#%#", "#@%#")

    fun parse(rawLine: String, category: Int): ParsedFilter? {
        val line = rawLine.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return null
        val hash = line.indexOf('#')
        if (hash >= 0 && isDomainList(line, hash)) {
            val rest = line.substring(hash)
            val hide = rest.startsWith("##")
            val exception = rest.startsWith("#@#")
            if (hide || exception) {
                val selector = rest.substring(if (hide) 2 else 3).trim()
                if (selector.isEmpty() || selector.startsWith("+js(") || unsupportedSelectorParts.any { selector.contains(it) }) return null
                val include = ArrayList<String>()
                val exclude = ArrayList<String>()
                for (d in line.substring(0, hash).split(',')) {
                    val dom = d.trim().lowercase()
                    if (dom.isEmpty()) continue
                    if (dom.startsWith("~")) exclude.add(dom.substring(1)) else include.add(dom)
                }
                return CosmeticFilter(selector, include, exclude, exception)
            }
            if (extendedMarkers.any { rest.startsWith(it) }) return null
        }
        return parseNetwork(line, category)?.let { NetworkFilter(it) }
    }

    private fun isDomainList(line: String, hash: Int): Boolean =
        (0 until hash).all { val c = line[it]; c.isLetterOrDigit() || c == '.' || c == '-' || c == ',' || c == '~' || c == '_' }

    private fun typeBit(name: String): Int? = when (name) {
        "script" -> RequestType.SCRIPT.bit
        "image" -> RequestType.IMAGE.bit
        "stylesheet", "css" -> RequestType.STYLESHEET.bit
        "xmlhttprequest", "xhr" -> RequestType.XHR.bit
        "subdocument", "frame" -> RequestType.SUBDOCUMENT.bit
        "document", "doc" -> RequestType.DOCUMENT.bit
        "font" -> RequestType.FONT.bit
        "media" -> RequestType.MEDIA.bit
        "ping" -> RequestType.PING.bit
        "websocket" -> RequestType.WEBSOCKET.bit
        "other", "object", "object-subrequest" -> RequestType.OTHER.bit
        else -> null
    }

    fun parseNetwork(line: String, category: Int): NetworkRule? {
        var s = line
        val isException = s.startsWith("@@")
        if (isException) s = s.substring(2)

        var options = ""
        val dollar = s.lastIndexOf('$')
        if (dollar >= 0) {
            options = s.substring(dollar + 1)
            s = s.substring(0, dollar)
        }
        if (s.length >= 2 && s.startsWith("/") && s.endsWith("/")) return null // regex rule: unsupported

        var typeMask = 0
        var notMask = 0
        var party = 0
        var important = false
        var include: MutableList<String>? = null
        var exclude: MutableList<String>? = null
        for (raw in options.split(',')) {
            val opt = raw.trim().lowercase()
            if (opt.isEmpty()) continue
            when {
                opt == "third-party" || opt == "3p" -> party = PARTY_THIRD
                opt == "~third-party" || opt == "~3p" || opt == "first-party" || opt == "1p" -> party = PARTY_FIRST
                opt == "important" -> important = true
                opt == "match-case" || opt == "all" -> {}
                opt.startsWith("domain=") -> for (d in opt.substring(7).split('|')) {
                    if (d.isEmpty() || d.startsWith("/") || d.startsWith("~/")) return null
                    if (d.startsWith("~")) (exclude ?: ArrayList<String>().also { exclude = it }).add(d.substring(1))
                    else (include ?: ArrayList<String>().also { include = it }).add(d)
                }
                else -> {
                    val negated = opt.startsWith("~")
                    val bit = typeBit(if (negated) opt.substring(1) else opt) ?: return null
                    if (negated) notMask = notMask or bit else typeMask = typeMask or bit
                }
            }
        }

        var pattern = s.lowercase()
        var anchorDomain = false
        var anchorStart = false
        var anchorEnd = false
        if (pattern.startsWith("||")) { anchorDomain = true; pattern = pattern.substring(2) }
        else if (pattern.startsWith("|")) { anchorStart = true; pattern = pattern.substring(1) }
        if (pattern.endsWith("|")) { anchorEnd = true; pattern = pattern.substring(0, pattern.length - 1) }
        if (pattern.isEmpty() || pattern.length > MAX_PATTERN) return null // oversized rules from a hostile list

        val parts = pattern.split('*')
        if (parts.first().isEmpty()) { anchorStart = false; anchorDomain = false }
        if (parts.last().isEmpty()) anchorEnd = false
        val segments = parts.filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.size > MAX_SEGMENTS) return null

        return NetworkRule(
            segments.toTypedArray(), anchorStart, anchorDomain, anchorEnd,
            typeMask, notMask, party, include?.toTypedArray(), exclude?.toTypedArray(),
            isException, important, category,
        )
    }
}
