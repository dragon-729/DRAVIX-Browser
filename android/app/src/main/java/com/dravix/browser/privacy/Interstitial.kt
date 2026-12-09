package com.dravix.browser.privacy

enum class InterstitialKind { NO_HTTPS, CERTIFICATE, NETWORK }

/** Error and warning pages shown instead of the site. All dynamic text is HTML-escaped. */
object Interstitial {
    const val PROCEED_SCHEME = "dravix-proceed:"

    fun escapeHtml(s: String): String {
        val sb = StringBuilder(s.length + 16)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** [url] is the address that failed; [proceedUrl] (NO_HTTPS only) is the http address the user may choose to open. */
    fun build(kind: InterstitialKind, url: String, detail: String = "", proceedUrl: String? = null): String {
        val title: String
        val body: String
        when (kind) {
            InterstitialKind.NO_HTTPS -> {
                title = "This site does not support a secure connection"
                body = "DRAVIX tried to open the secure (https) version of this site and could not connect. " +
                    "If you continue, information you send or receive can be read or changed by others on the network."
            }
            InterstitialKind.CERTIFICATE -> {
                title = "Your connection is not private"
                body = "The site's security certificate could not be verified, so DRAVIX stopped loading it to protect your information. " +
                    "This can mean someone is trying to impersonate the site."
            }
            InterstitialKind.NETWORK -> {
                title = "Can't reach this page"
                body = "Check your connection and try again."
            }
        }
        val retry = "<a class=\"btn\" href=\"${escapeHtml(url)}\">Try again</a>"
        val proceed = if (kind == InterstitialKind.NO_HTTPS && proceedUrl != null) {
            "<a class=\"btn alt\" href=\"${escapeHtml(PROCEED_SCHEME + proceedUrl)}\">Continue to site (not secure)</a>"
        } else ""
        val extra = if (kind == InterstitialKind.CERTIFICATE) "" else retry
        val detailHtml = if (detail.isBlank()) "" else "<p class=\"detail\">${escapeHtml(detail)}</p>"
        return """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>${escapeHtml(title)}</title>
<style>:root{color-scheme:light dark}body{font-family:sans-serif;margin:0;padding:40px 24px;background:#F6F4FB;color:#17141F}
@media (prefers-color-scheme:dark){body{background:#0B0A10;color:#EFEAF7}}
h1{font-size:22px}p{line-height:1.5;opacity:.85}.url{word-break:break-all;font-family:monospace;font-size:13px}.detail{font-size:13px}
a.btn{display:inline-block;margin:14px 12px 0 0;padding:12px 20px;border-radius:999px;background:#6D28D9;color:#fff;text-decoration:none}
a.alt{background:transparent;color:inherit;border:1px solid currentColor}</style></head>
<body><h1>${escapeHtml(title)}</h1><p>$body</p><p class="url">${escapeHtml(url)}</p>$detailHtml$extra$proceed</body></html>"""
    }
}
