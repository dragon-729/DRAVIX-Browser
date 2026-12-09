package com.dravix.browser.browser

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.net.http.SslError
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dravix.browser.adblock.AdBlockManager
import com.dravix.browser.adblock.DomainUtils
import com.dravix.browser.adblock.YouTubeAds
import com.dravix.browser.data.CookiePolicy
import com.dravix.browser.data.PopupPolicy
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.perf.PerfStats
import com.dravix.browser.privacy.HttpsUpgrade
import com.dravix.browser.privacy.Interstitial
import com.dravix.browser.privacy.InterstitialKind
import com.dravix.browser.privacy.PrivateProfile
import com.dravix.browser.privacy.SiteFeature
import com.dravix.browser.privacy.SiteOrigin
import com.dravix.browser.privacy.SitePermissionManager
import java.io.ByteArrayInputStream

/**
 * Owns one WebView per tab. WebViews are created lazily (a home-page tab has none)
 * and must be released with [destroy] / [destroyAll] to avoid leaks. All methods run on the UI thread
 * except [WebViewClient.shouldInterceptRequest].
 */
class TabWebViews(
    private val activity: ComponentActivity,
    private val vm: BrowserViewModel,
    private val events: BrowserEvents,
    private val blocker: AdBlockManager,
    private val permissions: SitePermissionManager,
    private val privacy: () -> PrivacySettings,
) {
    private val views = HashMap<Int, WebView>()
    private val privateIds = HashSet<Int>()

    // Per-tab navigation bookkeeping for HTTPS-first and warning pages.
    private val httpAllowedHosts = HashSet<String>()          // hosts the user chose to open over http
    private val upgraded = HashMap<Int, Pair<String, String>>() // tab -> (original http URL, https URL we loaded instead)
    private val mainUrl = HashMap<Int, String>()
    private val errorPending = HashMap<Int, String>()
    private val errorPageIds = HashSet<Int>()
    private val interstitialProceed = HashMap<Int, String>()
    private val sslHandled = HashMap<Int, String>()
    private var lastPopupToast = 0L

    // Memory management: when each tab was last used, saved state of suspended tabs, and load timing.
    private val lastActive = HashMap<Int, Long>()
    private val savedStates = HashMap<Int, Bundle>()
    private val lastProgress = HashMap<Int, Int>()
    private val loadStart = HashMap<Int, Long>()

    fun peek(id: Int): WebView? = views[id]

    fun obtain(id: Int): WebView {
        lastActive[id] = SystemClock.elapsedRealtime()
        views[id]?.let { return it }
        val t0 = System.nanoTime()
        val view = create(id)
        views[id] = view
        restoreIfSuspended(id, view)
        PerfStats.webViewCreateMs.record((System.nanoTime() - t0) / 1_000_000)
        return view
    }

    fun markActive(id: Int) { lastActive[id] = SystemClock.elapsedRealtime() }

    fun liveCount(): Int = views.size

    /** Brings back a suspended tab's history, scroll position and form state. If that fails the UI layer reloads the URL. */
    private fun restoreIfSuspended(id: Int, view: WebView) {
        val state = savedStates.remove(id) ?: return
        val tab = vm.state.value.tabs.firstOrNull { it.id == id } ?: return
        if (view.restoreState(state) != null) view.tag = tab.loadToken // tells the UI layer not to load the URL again
    }

    /** Releases a tab's WebView but keeps the tab (and its private-profile membership), so its state can be restored. */
    private fun discardView(id: Int) {
        val view = views.remove(id) ?: return
        view.stopLoading()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    /** Saves a background tab's state and frees its WebView. It is recreated when the tab is selected again. */
    fun suspend(id: Int) {
        val view = views[id] ?: return
        val state = Bundle()
        if (view.saveState(state) == null) return // nothing to restore from; keep the live view
        savedStates[id] = state
        discardView(id)
    }

    /** Suspends background tabs beyond [budget] live WebViews (and, with [idleMs], idle ones). The active tab is never suspended. */
    fun enforceBudget(activeId: Int, budget: Int, idleMs: Long? = null) {
        val now = SystemClock.elapsedRealtime()
        val infos = vm.state.value.tabs.map { t ->
            TabInfo(t.id, lastActive[t.id] ?: 0L, t.id == activeId, t.loading || t.isError || t.crashed, views.containsKey(t.id))
        }
        for (id in SuspendPolicy.select(infos, budget, idleMs, now)) suspend(id)
    }

    /** Reacts to a system memory warning ([ComponentCallbacks2] level) by shrinking the live-tab budget. */
    fun onTrim(level: Int, activeId: Int, baseBudget: Int) {
        val budget = TabBudget.underTrim(level, baseBudget)
        if (budget < baseBudget) enforceBudget(activeId, budget)
    }

    fun destroy(id: Int) {
        blocker.forgetTab(id)
        upgraded.remove(id); mainUrl.remove(id); errorPending.remove(id)
        errorPageIds.remove(id); interstitialProceed.remove(id); sslHandled.remove(id)
        val wasPrivate = privateIds.remove(id)
        savedStates.remove(id); lastActive.remove(id); lastProgress.remove(id); loadStart.remove(id)
        discardView(id)
        // Last private tab gone: delete the private profile (cookies, storage, cache) with it.
        if (wasPrivate && privateIds.isEmpty()) PrivateProfile.purge(activity)
    }

    fun destroyAll() = views.keys.toList().forEach { destroy(it) }

    fun setPaused(paused: Boolean) = views.values.forEach { if (paused) it.onPause() else it.onResume() }

    /** Re-applies the cookie policy to every open tab (called when the setting changes). */
    fun applyCookiePolicy(policy: CookiePolicy) {
        for ((id, view) in views) applyCookies(view, id in privateIds, policy)
    }

    /** Loads [url] in [view], upgrading http to https when HTTPS-first is on. */
    fun load(id: Int, view: WebView, url: String) {
        val upgrade = if (privacy().httpsFirst) HttpsUpgrade.upgrade(url, httpAllowedHosts) else null
        if (upgrade != null) {
            upgraded[id] = url to upgrade
            view.loadUrl(upgrade)
        } else {
            upgraded.remove(id)
            view.loadUrl(url)
        }
    }

    private fun applyCookies(view: WebView, isPrivate: Boolean, policy: CookiePolicy) {
        val cm = (if (isPrivate) PrivateProfile.cookieManager() else CookieManager.getInstance()) ?: return
        cm.setAcceptCookie(policy != CookiePolicy.BLOCK_ALL)
        cm.setAcceptThirdPartyCookies(view, policy == CookiePolicy.ALLOW_ALL)
    }

    private fun isPrivateTab(id: Int) = vm.state.value.tabs.firstOrNull { it.id == id }?.isPrivate == true

    private fun blockedResponse() = WebResourceResponse(
        "text/plain", "UTF-8", 403, "Blocked by DRAVIX", emptyMap(), ByteArrayInputStream(ByteArray(0)),
    )

    /** Shows one of our warning pages in place of the site, keeping the failing address in the address bar. */
    private fun showInterstitial(id: Int, view: WebView, failingUrl: String, html: String) {
        errorPending[id] = failingUrl
        view.loadDataWithBaseURL(failingUrl, html, "text/html", "UTF-8", failingUrl)
    }

    private fun certificateProblem(error: SslError) = when (error.primaryError) {
        SslError.SSL_UNTRUSTED -> "The certificate is not from a trusted authority."
        SslError.SSL_EXPIRED -> "The certificate has expired."
        SslError.SSL_IDMISMATCH -> "The certificate belongs to a different site."
        SslError.SSL_NOTYETVALID -> "The certificate is not valid yet."
        else -> "The certificate is invalid."
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(id: Int): WebView {
        enableDebuggingOnce()
        val isPrivate = isPrivateTab(id)
        return WebView(activity).apply {
            if (isPrivate) {
                privateIds.add(id)
                PrivateProfile.apply(this) // before anything else touches the WebView
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Safe defaults: no local file/content access, no mixed content, no automatic popups.
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(true) // lets us decide on window.open() in onCreateWindow
                safeBrowsingEnabled = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }
            applyCookies(this, isPrivate, privacy().cookiePolicy)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(this, YouTubeAds.script, YouTubeAds.origins)
            }
            // Keep private browsing out of the system autofill service.
            if (isPrivate) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                events.onDownloadRequested(url, userAgent, contentDisposition, mimeType, isPrivate)
            }

            webViewClient = object : WebViewClient() {
                /** Runs on a WebView network thread, not the UI thread. */
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val scheme = request.url.scheme
                    if (scheme != "http" && scheme != "https") return null
                    return if (blocker.shouldBlock(id, request.url.toString(), request.isForMainFrame, request.requestHeaders)) {
                        blockedResponse()
                    } else null
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    val u = url ?: ""
                    lastProgress[id] = 0
                    loadStart.getOrPut(id) { SystemClock.elapsedRealtime() }
                    val isErr = u.isNotEmpty() && errorPending[id] == u
                    if (isErr) {
                        errorPending.remove(id); errorPageIds.add(id)
                    } else {
                        errorPageIds.remove(id)
                        if (u.isNotEmpty()) mainUrl[id] = u
                    }
                    vm.update(id) {
                        it.copy(url = if (u.isNotEmpty()) u else it.url, loading = true, progress = 0, blockedCount = blocker.blockedCount(id), isError = isErr)
                    }
                }

                override fun onPageCommitVisible(view: WebView, url: String) {
                    if (id !in errorPageIds) blocker.cosmeticScript(url)?.let { view.evaluateJavascript(it, null) }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    val isErr = id in errorPageIds
                    loadStart.remove(id)?.let { if (!isErr) PerfStats.pageLoadMs.record(SystemClock.elapsedRealtime() - it) }
                    val title = view.title?.takeIf { it.isNotBlank() }
                    vm.update(id) {
                        it.copy(
                            url = url ?: it.url,
                            title = title ?: it.title,
                            loading = false, progress = 100,
                            canGoBack = view.canGoBack(), canGoForward = view.canGoForward(),
                            blockedCount = blocker.blockedCount(id), isError = isErr,
                        )
                    }
                    if (isErr) return
                    if (url != null) blocker.cosmeticScript(url)?.let { view.evaluateJavascript(it, null) }
                    // Private tabs never write to history.
                    if (!isPrivate && url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                        events.onPageVisited(url, title ?: url)
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    vm.update(id) {
                        it.copy(url = url ?: it.url, canGoBack = view.canGoBack(), canGoForward = view.canGoForward())
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    when (uri.scheme?.lowercase()) {
                        "https" -> return false
                        "http" -> {
                            if (request.isForMainFrame && privacy().httpsFirst) {
                                val up = HttpsUpgrade.upgrade(uri.toString(), httpAllowedHosts)
                                if (up != null) {
                                    upgraded[id] = uri.toString() to up
                                    view.loadUrl(up)
                                    return true
                                }
                            }
                            return false
                        }
                        "dravix-proceed" -> {
                            // Only our own warning page may ask to continue over http, and only for the address it showed.
                            val target = uri.toString().removePrefix(Interstitial.PROCEED_SCHEME)
                            if (request.hasGesture() && interstitialProceed[id] == target && target.startsWith("http://")) {
                                httpAllowedHosts.add(DomainUtils.hostOf(target))
                                upgraded.remove(id)
                                view.loadUrl(target)
                            }
                            return true
                        }
                    }
                    // Only a short list of harmless schemes may open another app, and only after a user gesture.
                    // (file:, content:, intent: and the rest are ignored: handing them to other apps can crash or be abused.)
                    if (request.hasGesture() && uri.scheme?.lowercase() in externalSchemes) {
                        try {
                            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: ActivityNotFoundException) {
                            // No handler installed; ignore.
                        }
                    }
                    return true
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (!request.isForMainFrame) return
                    val failing = request.url.toString()
                    if (sslHandled[id] == failing) { sslHandled.remove(id); return }
                    val code = error.errorCode
                    if (code !in handledErrors) return
                    val detail = error.description?.toString() ?: ""
                    val pair = upgraded[id]
                    val html = if (pair != null && pair.second == failing && code in noHttpsErrors) {
                        interstitialProceed[id] = pair.first
                        Interstitial.build(InterstitialKind.NO_HTTPS, failing, detail, proceedUrl = pair.first)
                    } else {
                        Interstitial.build(InterstitialKind.NETWORK, failing, detail)
                    }
                    showInterstitial(id, view, failing, html)
                }

                /**
                 * The renderer process died. Returning true keeps the app alive; the tab shows a recovery page.
                 * All WebViews of the app share one renderer, so every tab gets this callback.
                 */
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    PerfStats.renderCrashes.incrementAndGet()
                    vm.update(id) { it.copy(crashed = true, crashLowMemory = !detail.didCrash(), loading = false, progress = 0) }
                    view.post { discardView(id) }
                    return true
                }

                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                    handler.cancel() // never bypass certificate validation
                    val failing = error.url ?: return
                    if (failing != mainUrl[id]) return // a sub-resource failed; the page itself keeps loading
                    sslHandled[id] = failing
                    showInterstitial(id, view, failing, Interstitial.build(InterstitialKind.CERTIFICATE, failing, certificateProblem(error)))
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    // Throttled: every tab-state change recomposes the UI, so only report steps of 10% or more.
                    val last = lastProgress[id] ?: -100
                    if (newProgress == 100 || newProgress < last || newProgress - last >= 10) {
                        lastProgress[id] = newProgress
                        vm.update(id) { it.copy(progress = newProgress, loading = newProgress < 100, blockedCount = blocker.blockedCount(id)) }
                    }
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (!title.isNullOrBlank()) vm.update(id) { it.copy(title = title) }
                }

                override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                    val allowed = when (privacy().popupPolicy) {
                        PopupPolicy.ALLOW_ALL -> true
                        PopupPolicy.BLOCK_UNSOLICITED -> isUserGesture
                        PopupPolicy.BLOCK_ALL -> false
                    }
                    if (!allowed) {
                        val now = System.currentTimeMillis()
                        if (now - lastPopupToast > 2_000) {
                            lastPopupToast = now
                            Toast.makeText(activity, "Pop-up blocked", Toast.LENGTH_SHORT).show()
                        }
                        return false
                    }
                    val childId = vm.openPopupTab(isPrivate)
                    val child = obtain(childId)
                    child.tag = 1 // equals the tab's load token, so the UI layer does not load anything into it
                    val transport = resultMsg.obj as WebView.WebViewTransport
                    transport.webView = child
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onCloseWindow(window: WebView) {
                    vm.closeTab(id)
                    window.post { destroy(id) } // never destroy a WebView from inside its own callback
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    val origin = SiteOrigin.originOf(request.origin.toString())
                    if (!origin.startsWith("https://")) { request.deny(); return }
                    val features = ArrayList<SiteFeature>()
                    var protectedMedia = false
                    for (r in request.resources) {
                        when (r) {
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> features.add(SiteFeature.CAMERA)
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> features.add(SiteFeature.MICROPHONE)
                            PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> protectedMedia = true
                        }
                    }
                    if (features.isEmpty()) {
                        // Only DRM playback is allowed without asking; anything else unknown is denied.
                        if (protectedMedia) request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) else request.deny()
                        return
                    }
                    permissions.request(origin, features, privacy().blockPermissionRequests, persist = !isPrivate) { granted ->
                        val resources = ArrayList<String>()
                        if (SiteFeature.CAMERA in granted) resources.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                        if (SiteFeature.MICROPHONE in granted) resources.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                        if (protectedMedia) resources.add(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                        try {
                            if (resources.isEmpty()) request.deny() else request.grant(resources.toTypedArray())
                        } catch (_: IllegalStateException) {
                            // The request was cancelled in the meantime.
                        }
                    }
                }

                override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                    val o = SiteOrigin.originOf(origin)
                    if (!o.startsWith("https://")) { callback.invoke(origin, false, false); return }
                    permissions.request(o, listOf(SiteFeature.LOCATION), privacy().blockPermissionRequests, persist = !isPrivate) { granted ->
                        callback.invoke(origin, SiteFeature.LOCATION in granted, false)
                    }
                }
            }
        }
    }

    private fun enableDebuggingOnce() {
        if (debuggingConfigured) return
        debuggingConfigured = true
        // Lets desktop Chrome DevTools inspect pages (chrome://inspect), for debug builds only.
        if ((activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true)
    }

    private companion object {
        @Volatile var debuggingConfigured = false
        val externalSchemes = setOf("mailto", "tel", "sms", "smsto", "geo")
        val handledErrors = setOf(
            WebViewClient.ERROR_HOST_LOOKUP, WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_IO,
            WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_FAILED_SSL_HANDSHAKE,
        )
        /** Errors that, after an https upgrade, suggest the site simply has no https. */
        val noHttpsErrors = setOf(WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_FAILED_SSL_HANDSHAKE)
    }
}
