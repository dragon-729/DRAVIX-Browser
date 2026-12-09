package com.dravix.browser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainUtilsTest {
    @Test fun hostParsing() = assertEquals("sub.example.com", DomainUtils.hostOf("https://user:pw@Sub.Example.com:8080/a?b#c"))
    @Test fun registrableDomains() {
        assertEquals("example.co.uk", DomainUtils.registrableDomain("a.b.example.co.uk"))
        assertEquals("example.com", DomainUtils.registrableDomain("www.example.com"))
        assertEquals("127.0.0.1", DomainUtils.registrableDomain("127.0.0.1"))
    }
    @Test fun thirdParty() {
        assertFalse(DomainUtils.isThirdParty("cdn.example.com", "www.example.com"))
        assertTrue(DomainUtils.isThirdParty("tracker.net", "www.example.com"))
        assertFalse(DomainUtils.isThirdParty("tracker.net", ""))
    }
    @Test fun suffixes() = assertEquals(listOf("a.b.com", "b.com", "com"), DomainUtils.hostSuffixes("a.b.com"))
}

class RequestTypeGuesserTest {
    @Test fun byExtension() = assertEquals(RequestType.SCRIPT, RequestTypeGuesser.guess("https://a.com/x.js?v=1", false, null))
    @Test fun byAcceptHeader() =
        assertEquals(RequestType.SUBDOCUMENT, RequestTypeGuesser.guess("https://a.com/x", false, mapOf("Accept" to "text/html,application/xhtml+xml")))
    @Test fun mainFrame() = assertEquals(RequestType.DOCUMENT, RequestTypeGuesser.guess("https://a.com/", true, null))
    @Test fun xhrHeader() =
        assertEquals(RequestType.XHR, RequestTypeGuesser.guess("https://a.com/api", false, mapOf("X-Requested-With" to "XMLHttpRequest")))
    @Test fun dotInHostIsNotAnExtension() = assertEquals(RequestType.OTHER, RequestTypeGuesser.guess("https://a.com/p?x=1.png", false, null))
}

class CosmeticScriptTest {
    @Test fun quoteEscapesDangerousCharacters() =
        assertEquals("\"a\\\"b\\\\c\\u003c\"", CosmeticScript.quote("a\"b\\c<"))

    @Test fun buildEmbedsSelectorsAsLiterals() {
        val js = CosmeticScript.build(listOf(".a", "div[x=\"y\"]"))
        assertTrue(js.contains("[\".a\",\"div[x=\\\"y\\\"]\"]"))
        assertFalse(js.contains("</style"))
    }
}

class FilterListUpdaterTest {
    @Test fun recognisesFilterLists() {
        assertTrue(FilterListUpdater.looksLikeFilterList("[Adblock Plus 2.0]\n! Title: x"))
        assertTrue(FilterListUpdater.looksLikeFilterList("\n! Title: x\n||a.com^"))
        assertFalse(FilterListUpdater.looksLikeFilterList("<html><body>Not found</body></html>"))
    }
}
