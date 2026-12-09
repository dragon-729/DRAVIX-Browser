package com.dravix.browser.privacy

enum class DownloadRisk(val warning: String) {
    DANGEROUS_TYPE("This type of file can install software or run code and may harm your device."),
    INSECURE("This download is not sent over a secure connection and could be tampered with."),
}

object DownloadSafety {
    /** Makes a server-suggested file name safe to use: no path separators or reserved characters, no leading dots, bounded length. */
    fun sanitizeFileName(raw: String): String {
        val cleaned = buildString {
            for (c in raw) append(if (c < ' ' || c in "/\\:*?\"<>|") '_' else c)
        }.trim().trimStart('.')
        if (cleaned.isEmpty()) return "download"
        if (cleaned.length <= 120) return cleaned
        val ext = cleaned.substringAfterLast('.', "").take(10)
        val base = cleaned.substringBeforeLast('.', cleaned)
        return if (ext.isEmpty()) cleaned.take(120) else base.take(120 - ext.length - 1) + "." + ext
    }

    private val dangerousExtensions = setOf(
        "apk", "apks", "xapk", "exe", "msi", "bat", "cmd", "com", "scr", "pif", "jar", "vbs", "ps1",
        "sh", "dmg", "pkg", "deb", "rpm", "appimage", "lnk", "hta", "reg", "dll",
    )

    fun risks(url: String, fileName: String): List<DownloadRisk> {
        val out = ArrayList<DownloadRisk>()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in dangerousExtensions) out.add(DownloadRisk.DANGEROUS_TYPE)
        if (url.startsWith("http://", ignoreCase = true)) out.add(DownloadRisk.INSECURE)
        return out
    }
}
