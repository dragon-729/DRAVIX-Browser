package com.dravix.browser.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpsUpgradeTest {
    private val none = emptySet<String>()

    @Test fun upgradesPlainHttp() = assertEquals("https://example.com/a?b=1", HttpsUpgrade.upgrade("http://example.com/a?b=1", none))
    @Test fun leavesHttpsAlone() = assertNull(HttpsUpgrade.upgrade("https://example.com/", none))
    @Test fun skipsLocalAndIpAddresses() {
        assertNull(HttpsUpgrade.upgrade("http://localhost/", none))
        assertNull(HttpsUpgrade.upgrade("http://192.168.1.1/admin", none))
        assertNull(HttpsUpgrade.upgrade("http://printer.local/", none))
        assertNull(HttpsUpgrade.upgrade("http://intranet/", none))
    }
    @Test fun skipsExplicitPorts() = assertNull(HttpsUpgrade.upgrade("http://example.com:8080/", none))
    @Test fun respectsUserChoice() = assertNull(HttpsUpgrade.upgrade("http://example.com/", setOf("example.com")))
}

class SiteOriginTest {
    @Test fun normalisesOrigin() = assertEquals("https://example.com", SiteOrigin.originOf("https://User@Example.com:443/a?b"))
    @Test fun keepsNonDefaultPort() = assertEquals("http://a.com:8080", SiteOrigin.originOf("http://a.com:8080/x"))
    @Test fun rejectsOtherSchemes() {
        assertEquals("", SiteOrigin.originOf("file:///etc/passwd"))
        assertEquals("", SiteOrigin.originOf("javascript:alert(1)"))
    }
}

class DownloadSafetyTest {
    @Test fun flagsInstallableFiles() = assertTrue(DownloadSafety.risks("https://a.com/x.APK", "x.APK").contains(DownloadRisk.DANGEROUS_TYPE))
    @Test fun flagsDoubleExtensionByLastPart() = assertTrue(DownloadSafety.risks("https://a.com/x", "invoice.pdf.exe").isNotEmpty())
    @Test fun flagsInsecureTransport() = assertEquals(listOf(DownloadRisk.INSECURE), DownloadSafety.risks("http://a.com/x.pdf", "x.pdf"))
    @Test fun safeFilesPass() = assertTrue(DownloadSafety.risks("https://a.com/x.pdf", "x.pdf").isEmpty())
}

class InterstitialTest {
    @Test fun escapesHtml() = assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;", Interstitial.escapeHtml("<a href=\"x\">&'"))

    @Test fun noHttpsPageOffersProceedForTheHttpAddress() {
        val html = Interstitial.build(InterstitialKind.NO_HTTPS, "https://a.com/", "timeout", proceedUrl = "http://a.com/")
        assertTrue(html.contains("dravix-proceed:http://a.com/"))
    }

    @Test fun certificatePageNeverOffersProceedOrRetry() {
        val html = Interstitial.build(InterstitialKind.CERTIFICATE, "https://a.com/", "expired", proceedUrl = "http://a.com/")
        assertFalse(html.contains("dravix-proceed"))
        assertFalse(html.contains("Try again"))
    }

    @Test fun hostileAddressesCannotInjectMarkup() {
        val html = Interstitial.build(InterstitialKind.NETWORK, "https://a.com/\"><script>alert(1)</script>", "<img src=x>")
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("<img src=x>"))
    }
}

class SanitizeFileNameTest {
    @Test fun removesPathSeparators() = assertEquals("a_b.txt", DownloadSafety.sanitizeFileName("a/b.txt"))
    @Test fun traversalIsNeutralised() = assertFalse(DownloadSafety.sanitizeFileName("../../etc/passwd").contains("/"))
    @Test fun leadingDotsAndEmptyNames() {
        assertEquals("hidden", DownloadSafety.sanitizeFileName(".hidden"))
        assertEquals("download", DownloadSafety.sanitizeFileName("   "))
        assertEquals("download", DownloadSafety.sanitizeFileName("..."))
    }
    @Test fun longNamesKeepTheirExtension() {
        val n = DownloadSafety.sanitizeFileName("a".repeat(500) + ".pdf")
        assertTrue(n.length <= 120)
        assertTrue(n.endsWith(".pdf"))
    }
}

