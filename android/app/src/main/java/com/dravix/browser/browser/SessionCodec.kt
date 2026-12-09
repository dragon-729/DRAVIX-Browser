package com.dravix.browser.browser

/** Plain-text session format: first line is the active tab index, then one http(s) URL per line. */
object SessionCodec {
    fun encode(urls: List<String>, activeIndex: Int): String =
        (listOf(activeIndex.toString()) + urls).joinToString("\n")

    fun decode(raw: String): Pair<List<String>, Int>? {
        val lines = raw.split("\n")
        if (lines.size < 2) return null
        val index = lines[0].trim().toIntOrNull() ?: return null
        val urls = lines.drop(1).map { it.trim() }.filter { it.startsWith("http://") || it.startsWith("https://") }
        if (urls.isEmpty()) return null
        return urls to index.coerceIn(0, urls.lastIndex)
    }
}
