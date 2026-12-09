package com.dravix.browser.perf

import com.dravix.browser.adblock.Category
import com.dravix.browser.adblock.FilterCache
import com.dravix.browser.adblock.FilterEngine
import com.dravix.browser.adblock.FilterParser
import com.dravix.browser.adblock.RequestType
import com.dravix.browser.browser.SuspendPolicy
import com.dravix.browser.browser.TabBudget
import com.dravix.browser.browser.TabInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LatencyHistogramTest {
    @Test fun emptyIsZero() {
        val h = LatencyHistogram()
        assertEquals(0, h.count())
        assertEquals(0, h.percentile(0.5))
    }

    @Test fun percentilesAreWithinBucketAccuracy() {
        val h = LatencyHistogram()
        for (v in 1L..1000L) h.record(v)
        assertEquals(1000, h.count())
        assertEquals(1000, h.max())
        assertEquals(500, h.mean())
        assertTrue(h.percentile(0.5) in 400L..520L)
        assertTrue(h.percentile(0.95) in 850L..960L)
    }

    @Test fun percentileNeverExceedsMax() {
        val h = LatencyHistogram()
        h.record(1_000_000)
        assertTrue(h.percentile(0.99) <= 1_000_000)
    }

    @Test fun resetClears() {
        val h = LatencyHistogram()
        h.record(5)
        h.reset()
        assertEquals(0, h.count())
        assertEquals(0, h.max())
    }
}

class SuspendPolicyTest {
    private fun tab(id: Int, last: Long, active: Boolean = false, busy: Boolean = false, alive: Boolean = true) =
        TabInfo(id, last, active, busy, alive)

    private val tabs = listOf(tab(1, 100, active = true), tab(2, 90), tab(3, 50), tab(4, 10))

    @Test fun keepsActiveAndMostRecentUpToBudget() =
        assertEquals(setOf(3, 4), SuspendPolicy.select(tabs, 2, null, 1_000).toSet())

    @Test fun budgetOfOneKeepsOnlyActive() =
        assertEquals(setOf(2, 3, 4), SuspendPolicy.select(tabs, 1, null, 1_000).toSet())

    @Test fun neverSuspendsBusyOrAlreadySuspendedTabs() {
        val list = listOf(tab(1, 100, active = true), tab(2, 90, busy = true), tab(3, 50, alive = false), tab(4, 10))
        assertEquals(listOf(4), SuspendPolicy.select(list, 1, null, 1_000))
    }

    @Test fun idleTabsAreSuspendedEvenWithinBudget() =
        assertEquals(listOf(3), SuspendPolicy.select(listOf(tab(1, 100_000, active = true), tab(2, 90_000), tab(3, 10_000)), 5, 60_000, 100_000))
}

class TabBudgetTest {
    @Test fun scalesWithMemory() {
        assertEquals(2, TabBudget.maxAlive(true, 512))
        assertEquals(8, TabBudget.maxAlive(false, 512))
        assertEquals(5, TabBudget.maxAlive(false, 256))
        assertEquals(3, TabBudget.maxAlive(false, 128))
    }

    @Test fun trimLevels() {
        assertEquals(5, TabBudget.underTrim(5, 5))
        assertEquals(2, TabBudget.underTrim(10, 5))
        assertEquals(1, TabBudget.underTrim(15, 5))
        assertEquals(5, TabBudget.underTrim(20, 5)) // UI hidden: user just left the app
        assertEquals(1, TabBudget.underTrim(60, 5))
    }
}

class FilterCacheTest {
    @get:Rule val folder = TemporaryFolder()

    private val lines = listOf(
        "||ads.example.com^\$third-party", "@@||cdn.example.com/ok.js", "||x.net^\$script,domain=a.com|~b.a.com",
        "##.ad-banner", "news.com##.promo", "! comment",
    )
    private val filters = lines.mapNotNull { FilterParser.parse(it, Category.ADS) }

    @Test fun roundTripGivesTheSameDecisions() {
        val file = folder.newFile("list.bin")
        FilterCache.write(file, 123L, 456L, Category.ADS, filters)
        val loaded = FilterCache.read(file, 123L, 456L, Category.ADS)
        assertNotNull(loaded)
        assertEquals(filters.size, loaded!!.size)
        val fresh = FilterEngine.Builder().also { it.addParsed(filters) }.build()
        val cached = FilterEngine.Builder().also { it.addParsed(loaded) }.build()
        for ((url, page, type) in listOf(
            Triple("https://ads.example.com/a.js", "news.org", RequestType.SCRIPT),
            Triple("https://ads.example.com/a.js", "example.com", RequestType.SCRIPT),
            Triple("https://cdn.example.com/ok.js", "news.org", RequestType.SCRIPT),
            Triple("https://x.net/s.js", "a.com", RequestType.SCRIPT),
            Triple("https://x.net/s.js", "b.a.com", RequestType.SCRIPT),
        )) {
            assertEquals(url + page, fresh.check(url, page, type).blocked, cached.check(url, page, type).blocked)
        }
        assertEquals(fresh.cosmeticSelectors("news.com", true), cached.cosmeticSelectors("news.com", true))
        assertEquals(fresh.networkRuleCount, cached.networkRuleCount)
    }

    @Test fun staleOrCorruptCacheIsIgnored() {
        val file = folder.newFile("list.bin")
        FilterCache.write(file, 123L, 456L, Category.ADS, filters)
        assertNull(FilterCache.read(file, 124L, 456L, Category.ADS)) // source file changed
        assertNull(FilterCache.read(file, 123L, 457L, Category.ADS))
        assertNull(FilterCache.read(file, 123L, 456L, Category.PRIVACY))
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(FilterCache.read(file, 123L, 456L, Category.ADS))
        assertNull(FilterCache.read(folder.root.resolve("missing.bin"), 1L, 1L, Category.ADS))
    }

    @Test fun cachedRulesStillBlockOnlyWhatTheyShould() {
        val file = folder.newFile("list.bin")
        FilterCache.write(file, 1L, 1L, Category.ADS, filters)
        val engine = FilterEngine.Builder().also { it.addParsed(FilterCache.read(file, 1L, 1L, Category.ADS)!!) }.build()
        assertFalse(engine.check("https://example.com/", "example.com", RequestType.SCRIPT).blocked)
    }
}
