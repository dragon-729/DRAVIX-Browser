package com.dravix.browser

import com.dravix.browser.browser.UrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {
    @Test fun keepsFullUrls() = assertEquals("http://a.com/x", UrlUtils.resolve(" http://a.com/x "))
    @Test fun upgradesBareHostToHttps() = assertEquals("https://example.com", UrlUtils.resolve("example.com"))
    @Test fun searchesPlainWords() = assertTrue(UrlUtils.resolve("dravix browser").startsWith(UrlUtils.SEARCH_URL + "dravix"))
    @Test fun searchesSentenceWithDot() = assertTrue(UrlUtils.resolve("what is 3.5").startsWith(UrlUtils.SEARCH_URL))
    @Test fun blankIsEmpty() = assertEquals("", UrlUtils.resolve("   "))
    @Test fun displayHostStripsWww() = assertEquals("example.com", UrlUtils.displayHost("https://www.example.com/a"))
    @Test fun secureDetection() { assertTrue(UrlUtils.isSecure("https://a.com")); assertTrue(!UrlUtils.isSecure("http://a.com")) }
    @Test fun usesCustomSearchUrl() = assertEquals("https://x.test/?q=a+b", UrlUtils.resolve("a b", "https://x.test/?q="))
    @Test fun looksLikeUrlChecks() {
        assertTrue(UrlUtils.looksLikeUrl("example.com"))
        assertTrue(UrlUtils.looksLikeUrl("https://a"))
        assertTrue(!UrlUtils.looksLikeUrl("two words.com"))
        assertTrue(!UrlUtils.looksLikeUrl("plain"))
    }
}
