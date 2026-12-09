package com.dravix.browser.adblock

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class UpdateResult { UPDATED, NOT_MODIFIED, FAILED }

/** Downloads filter lists over HTTPS only, with size and format checks. Call from a background thread. */
object FilterListUpdater {
    private const val MAX_BYTES = 25L * 1024 * 1024

    fun looksLikeFilterList(head: String): Boolean {
        if (head.contains("[Adblock", ignoreCase = true) || head.contains("[uBlock", ignoreCase = true)) return true
        return head.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.startsWith("!") == true
    }

    /** Uses the server's ETag so an unchanged list costs a few bytes instead of the whole download. */
    fun download(urlString: String, dest: File): UpdateResult {
        var conn: HttpURLConnection? = null
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        val etagFile = File(dest.parentFile, dest.name + ".etag")
        try {
            val url = URL(urlString)
            if (url.protocol != "https") return UpdateResult.FAILED
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "DRAVIX-Browser")
                if (dest.exists() && etagFile.exists()) setRequestProperty("If-None-Match", etagFile.readText().trim())
            }
            val code = conn.responseCode
            if (code == 304 && dest.exists()) return UpdateResult.NOT_MODIFIED
            if (code != 200) return UpdateResult.FAILED
            dest.parentFile?.mkdirs()
            var total = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw java.io.IOException("list too large")
                        out.write(buf, 0, n)
                    }
                }
            }
            val head = tmp.inputStream().use { input ->
                val buf = ByteArray(4096)
                val n = input.read(buf)
                if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
            }
            if (!looksLikeFilterList(head)) { tmp.delete(); return UpdateResult.FAILED }
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
            val etag = conn.getHeaderField("ETag")
            if (etag.isNullOrBlank()) etagFile.delete() else etagFile.writeText(etag)
            return UpdateResult.UPDATED
        } catch (e: Exception) {
            tmp.delete()
            return UpdateResult.FAILED
        } finally {
            conn?.disconnect()
        }
    }
}
