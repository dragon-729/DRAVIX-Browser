package com.dravix.browser.backup

data class ImportedBookmark(val title: String, val url: String, val addedSeconds: Long = 0)

/** Reads and writes the Netscape bookmark file format that Chrome, Firefox, Brave and Edge all import and export. */
object BookmarkHtml {
    const val MAX_ITEMS = 50_000

    fun export(items: List<ImportedBookmark>): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        sb.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        sb.append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        for (b in items) {
            sb.append("    <DT><A HREF=\"").append(escape(b.url)).append("\"")
            if (b.addedSeconds > 0) sb.append(" ADD_DATE=\"").append(b.addedSeconds).append("\"")
            sb.append('>').append(escape(b.title)).append("</A>\n")
        }
        sb.append("</DL><p>\n")
        return sb.toString()
    }

    private val linkRegex = Regex(
        "<a\\s+[^>]*?href\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')[^>]*>(.*?)</a>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val tagRegex = Regex("<[^>]*>")

    /** Bookmarks found in [html], folders flattened. Only http(s) addresses are kept (never javascript:, data:, file:). Duplicates are dropped. */
    fun parse(html: String): List<ImportedBookmark> {
        val seen = HashSet<String>()
        val out = ArrayList<ImportedBookmark>()
        for (m in linkRegex.findAll(html)) {
            if (out.size >= MAX_ITEMS) break
            val url = unescape((m.groups[1]?.value ?: m.groups[2]?.value ?: "").trim())
            if (!(url.startsWith("https://", true) || url.startsWith("http://", true)) || url.length > 4096) continue
            if (!seen.add(url)) continue
            val title = unescape(tagRegex.replace(m.groupValues[3], "")).trim().take(300)
            out.add(ImportedBookmark(title.ifEmpty { url }, url))
        }
        return out
    }

    fun escape(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private val entityRegex = Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos);")

    fun unescape(s: String): String = entityRegex.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e == "amp" -> "&"
            e == "lt" -> "<"
            e == "gt" -> ">"
            e == "quot" -> "\""
            e == "apos" -> "'"
            e.startsWith("#x") -> codePoint(e.substring(2).toIntOrNull(16)) ?: m.value
            else -> codePoint(e.substring(1).toIntOrNull()) ?: m.value
        }
    }

    private fun codePoint(cp: Int?): String? =
        if (cp != null && cp in 1..0x10FFFF && cp !in 0xD800..0xDFFF) String(Character.toChars(cp)) else null
}
