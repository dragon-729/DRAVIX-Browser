package com.dravix.browser.privacy

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File

/**
 * Private tabs use a separate WebView profile (own cookies, storage, cache and permissions) that is deleted
 * when the last private tab closes. This needs a WebView with multi-profile support; without it private tabs are not offered,
 * because sharing the normal cookie jar would not be real isolation.
 */
object PrivateProfile {
    const val NAME = "dravix_private"

    fun supported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    /** Must be called right after the WebView is created, before it loads anything. */
    fun apply(webView: WebView) {
        marker(webView.context).createNewFile() // remember that a profile exists, so startup knows to clean it
        ProfileStore.getInstance().getOrCreateProfile(NAME)
        WebViewCompat.setProfile(webView, NAME)
    }

    fun cookieManager(): CookieManager? =
        try { ProfileStore.getInstance().getProfile(NAME)?.cookieManager } catch (e: Exception) { null }

    private fun marker(context: Context) = File(context.filesDir, "private_profile_used")

    /**
     * Deletes all data of the private profile. Does nothing (and does not even load the WebView provider)
     * if no private tab was ever opened. Fails quietly while a WebView still uses the profile; the marker stays
     * so it is retried at the next start.
     */
    fun purge(context: Context) {
        val marker = marker(context)
        if (!marker.exists() || !supported()) return
        try {
            ProfileStore.getInstance().deleteProfile(NAME)
            marker.delete()
        } catch (e: Exception) {
            // still in use
        }
    }
}
