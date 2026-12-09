package com.dravix.browser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {
    private fun engine(vararg rules: String) =
        FilterEngine.Builder().also { it.addList(Category.ADS, rules.asSequence()) }.build()

    private fun FilterEngine.blocked(url: String, page: String = "example.com", type: RequestType = RequestType.SCRIPT) =
        check(url, page, type).blocked

    @Test fun domainAnchorMatchesHostAndSubdomainsOnly() {
        val e = engine("||ads.example.com^")
        assertTrue(e.blocked("https://ads.example.com/x.js"))
        assertTrue(e.blocked("https://sub.ads.example.com/a"))
        assertFalse(e.blocked("https://example.com/"))
        assertFalse(e.blocked("https://ads.example.com.evil.net/x"))
        assertFalse(e.blocked("https://notads.example.com/"))
    }

    @Test fun thirdPartyOption() {
        val e = engine("||tracker.net^\$third-party")
        assertTrue(e.blocked("https://tracker.net/p.js", page = "news.org"))
        assertFalse(e.blocked("https://tracker.net/p.js", page = "tracker.net"))
        assertFalse(e.blocked("https://tracker.net/p.js", page = "www.tracker.net"))
    }

    @Test fun exceptionRuleAllowsMatch() {
        val e = engine("||cdn.example.com/lib^", "@@||cdn.example.com/lib/ok.js")
        assertTrue(e.blocked("https://cdn.example.com/lib/bad.js"))
        assertFalse(e.blocked("https://cdn.example.com/lib/ok.js"))
    }

    @Test fun wildcardAndSeparator() {
        val e = engine("/banner/*/ads.gif")
        assertTrue(e.blocked("https://x.com/banner/1/ads.gif", type = RequestType.IMAGE))
        assertFalse(e.blocked("https://x.com/banner/ads.gif", type = RequestType.IMAGE))
    }

    @Test fun typeOption() {
        val e = engine("||x.com^\$script")
        assertTrue(e.blocked("https://x.com/a", type = RequestType.SCRIPT))
        assertFalse(e.blocked("https://x.com/a", type = RequestType.IMAGE))
    }

    @Test fun domainOption() {
        val e = engine("||ads.net^\$domain=a.com|~b.a.com")
        assertTrue(e.blocked("https://ads.net/x", page = "a.com"))
        assertTrue(e.blocked("https://ads.net/x", page = "c.a.com"))
        assertFalse(e.blocked("https://ads.net/x", page = "b.a.com"))
        assertFalse(e.blocked("https://ads.net/x", page = "z.com"))
    }

    @Test fun importantBeatsException() {
        assertTrue(engine("||a.com^\$important", "@@||a.com^").blocked("https://a.com/x"))
        assertFalse(engine("||a.com^", "@@||a.com^").blocked("https://a.com/x"))
    }

    @Test fun endAnchor() {
        val e = engine("/ad.js|")
        assertTrue(e.blocked("https://q.com/ad.js"))
        assertFalse(e.blocked("https://q.com/ad.js?x=1"))
    }

    @Test fun unsupportedAndCommentLinesAreSkipped() {
        assertNull(FilterParser.parse("/ads\\d+/", 0))
        assertNull(FilterParser.parse("||x.com^\$redirect=noop.js", 0))
        assertNull(FilterParser.parse("||x.com^\$popup", 0))
        assertNull(FilterParser.parse("! comment", 0))
        assertNull(FilterParser.parse("[Adblock Plus 2.0]", 0))
        assertNull(FilterParser.parse("##+js(aopr, x)", 0))
        assertNull(FilterParser.parse("example.com#?#div:has-text(x)", 0))
        assertNotNull(FilterParser.parse("||x.com^", 0))
    }

    @Test fun ruleCounts() {
        val e = engine("||a.com^", "##.x", "! comment")
        assertEquals(1, e.networkRuleCount)
        assertEquals(1, e.cosmeticRuleCount)
    }

    @Test fun cosmeticSelectors() {
        val e = engine("##.ad-banner", "news.com##.promo", "~news.com##.sticky")
        assertEquals(listOf(".promo"), e.cosmeticSelectors("news.com", false))
        assertEquals(listOf(".promo", ".ad-banner"), e.cosmeticSelectors("news.com", true))
        assertEquals(listOf(".ad-banner", ".sticky"), e.cosmeticSelectors("other.org", true))
        assertEquals(listOf(".promo"), e.cosmeticSelectors("sub.news.com", false))
    }

    @Test fun cosmeticExceptionRemovesSelector() {
        val e = engine("example.com##.sponsor", "example.com#@#.sponsor")
        assertTrue(e.cosmeticSelectors("example.com", true).isEmpty())
    }

    @Test fun manyRulesStillMatchCorrectly() {
        val rules = (0 until 20_000).map { "||host$it.example$it.com^" }
        val e = engine(*rules.toTypedArray())
        assertTrue(e.blocked("https://host12345.example12345.com/a.js"))
        assertFalse(e.blocked("https://host12345.example54321.com/a.js"))
        assertFalse(e.blocked("https://news.org/"))
    }

    @Test fun starterListBlocksKnownAdDomainOnThirdPartyPagesOnly() {
        val e = FilterEngine.Builder().also { it.addList(Category.STARTER, StarterFilters.lines) }.build()
        assertTrue(e.blocked("https://securepubads.g.doubleclick.net/x.js", page = "news.org"))
        assertFalse(e.blocked("https://securepubads.g.doubleclick.net/x.js", page = "doubleclick.net"))
        assertFalse(e.blocked("https://news.org/index.js", page = "news.org"))
    }

    @Test fun oversizedAndOverComplexRulesAreRejected() {
        assertNull(FilterParser.parse("a*b*c*d*e*f*g*h*i*j*k*l*m*n*o*p*q*r*s*t", 0))
        assertNull(FilterParser.parse("||" + "a".repeat(2000) + ".com^", 0))
        assertNotNull(FilterParser.parse("||ads.example.com/*/banner*.gif", 0))
    }

    @Test fun hugeUrlsAreHandledAndStillMatchEarlyRules() {
        val e = engine("||ads.example.com^")
        val long = "https://ads.example.com/" + "x".repeat(200_000)
        assertTrue(e.blocked(long))
        assertFalse(e.blocked("https://example.org/" + "y".repeat(200_000)))
    }
}
