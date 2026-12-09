package com.dravix.browser.adblock

/**
 * WebView does not tell us the resource type of a request, so it is inferred from the main-frame flag,
 * the X-Requested-With header, the file extension and the Accept header. Requests made with fetch() carry
 * no marker and are classified OTHER, so `$xmlhttprequest` rules do not match them.
 */
object RequestTypeGuesser {
    private val scripts = setOf("js", "mjs")
    private val images = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "avif", "bmp")
    private val fonts = setOf("woff", "woff2", "ttf", "otf", "eot")
    private val media = setOf("mp4", "webm", "mp3", "ogg", "m4a", "m3u8", "mpd", "wav")

    fun guess(url: String, isMainFrame: Boolean, headers: Map<String, String>?): RequestType {
        if (isMainFrame) return RequestType.DOCUMENT
        var accept: String? = null
        if (headers != null) {
            for ((k, v) in headers) {
                if (k.equals("X-Requested-With", true) && v.equals("XMLHttpRequest", true)) return RequestType.XHR
                if (k.equals("Accept", true)) accept = v
            }
        }
        val path = url.substringBefore('#').substringBefore('?')
        val lastSlash = path.lastIndexOf('/')
        val dot = path.lastIndexOf('.')
        if (dot > lastSlash) {
            when (path.substring(dot + 1).lowercase()) {
                in scripts -> return RequestType.SCRIPT
                "css" -> return RequestType.STYLESHEET
                in images -> return RequestType.IMAGE
                in fonts -> return RequestType.FONT
                in media -> return RequestType.MEDIA
            }
        }
        if (accept != null) {
            if (accept.contains("text/css")) return RequestType.STYLESHEET
            if (accept.contains("text/html")) return RequestType.SUBDOCUMENT
            if (accept.startsWith("image/")) return RequestType.IMAGE
        }
        return RequestType.OTHER
    }
}
