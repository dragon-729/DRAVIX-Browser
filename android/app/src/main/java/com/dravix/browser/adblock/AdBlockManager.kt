package com.dravix.browser.adblock

import android.content.Context
import android.os.SystemClock
import com.dravix.browser.perf.PerfStats
import com.dravix.browser.perf.traced
import com.dravix.browser.data.DravixDatabase
import com.dravix.browser.data.FilterList
import com.dravix.browser.data.ProtectionMode
import com.dravix.browser.data.ProtectionSettings
import com.dravix.browser.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

/**
 * Owns the filter engine, the downloaded lists and the blocking statistics.
 * [shouldBlock] runs on WebView's network threads and only reads immutable or volatile state.
 */
class AdBlockManager(
    private val context: Context,
    private val db: DravixDatabase,
    private val store: SettingsStore,
    private val scope: CoroutineScope,
) {
    @Volatile var engine: FilterEngine = FilterEngine.EMPTY
        private set
    @Volatile private var allowlist: Set<String> = emptySet()
    @Volatile private var domainCosmetic = true
    @Volatile private var genericCosmetic = false
    @Volatile private var cosmeticCache = HashMap<String, String?>()

    private val started = AtomicBoolean(false)
    private val rebuildLock = Mutex()
    private val tabs = ConcurrentHashMap<Int, TabContext>()

    private val session = AtomicLong()
    @Volatile private var base = 0L
    @Volatile private var baseLoaded = false
    private val byCategory = AtomicLongArray(Category.COUNT)
    private val domainCounts = ConcurrentHashMap<String, AtomicInteger>()

    private val _ready = MutableStateFlow(false)
    /** True once the first engine build has finished. */
    val ready: StateFlow<Boolean> = _ready
    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private class TabContext {
        @Volatile var pageHost = ""
        val blocked = AtomicInteger()
    }

    data class Stats(
        val lifetime: Long, val session: Long, val ads: Long, val trackers: Long, val other: Long,
        val topDomains: List<Pair<String, Int>>, val networkRules: Int, val cosmeticRules: Int,
    )

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            ensureDefaults()
            val p = store.protection.first()
            base = p.totalBlocked
            baseLoaded = true
            applySettings(p)
            rebuild()
            if (p.autoUpdateLists) updateAll(force = false)
        }
        scope.launch { store.protection.collect { applySettings(it) } }
        scope.launch {
            var lastSaved = -1L
            while (true) {
                delay(15_000)
                if (!baseLoaded) continue
                val total = base + session.get()
                if (total != lastSaved) { store.setTotalBlocked(total); lastSaved = total }
            }
        }
    }

    private fun applySettings(p: ProtectionSettings) {
        allowlist = p.allowlist
        when (p.mode) {
            ProtectionMode.STANDARD -> { domainCosmetic = true; genericCosmetic = false }
            ProtectionMode.STRICT -> { domainCosmetic = true; genericCosmetic = true }
            ProtectionMode.CUSTOM -> { domainCosmetic = p.customCosmetic; genericCosmetic = p.customCosmetic && p.customGenericCosmetic }
        }
        cosmeticCache = HashMap()
    }

    /** Applies an allowlist change immediately (before it is persisted), so a reload right after sees it. */
    fun setAllowlistNow(sites: Set<String>) {
        allowlist = sites
        cosmeticCache = HashMap()
    }

    private fun isAllowlisted(host: String): Boolean {
        val list = allowlist
        return list.isNotEmpty() && list.any { DomainUtils.domainMatches(host, it) }
    }

    /** Called for every WebView request. Main-frame requests are never blocked; they set the page context. */
    fun shouldBlock(tabId: Int, url: String, isMainFrame: Boolean, headers: Map<String, String>?): Boolean {
        val ctx = tabs.getOrPut(tabId) { TabContext() }
        if (isMainFrame) {
            ctx.pageHost = DomainUtils.hostOf(url)
            ctx.blocked.set(0)
            return false
        }
        val page = ctx.pageHost
        if (isAllowlisted(page)) return false
        val t0 = System.nanoTime()
        val type = RequestTypeGuesser.guess(url, false, headers)
        val decision = engine.check(url, page, type)
        PerfStats.adblockCheckNs.record(System.nanoTime() - t0)
        if (!decision.blocked) return false
        ctx.blocked.incrementAndGet()
        session.incrementAndGet()
        byCategory.incrementAndGet(decision.category.coerceIn(0, Category.COUNT - 1))
        val domain = DomainUtils.registrableDomain(DomainUtils.hostOf(url))
        if (domainCounts.size < 500 || domainCounts.containsKey(domain)) {
            domainCounts.getOrPut(domain) { AtomicInteger() }.incrementAndGet()
        }
        return true
    }

    fun blockedCount(tabId: Int): Int = tabs[tabId]?.blocked?.get() ?: 0
    fun forgetTab(tabId: Int) { tabs.remove(tabId) }

    /** JavaScript that hides ad elements on the page at [pageUrl], or null when nothing applies. Call on the UI thread. */
    fun cosmeticScript(pageUrl: String): String? {
        if (!domainCosmetic) return null
        val host = DomainUtils.hostOf(pageUrl)
        if (host.isEmpty() || isAllowlisted(host)) return null
        val cache = cosmeticCache
        if (cache.containsKey(host)) return cache[host]
        val selectors = engine.cosmeticSelectors(host, genericCosmetic)
        val script = if (selectors.isEmpty()) null else CosmeticScript.build(selectors)
        if (cache.size > 50) cache.clear()
        cache[host] = script
        return script
    }

    fun stats(): Stats {
        val top = domainCounts.entries.map { it.key to it.value.get() }.sortedByDescending { it.second }.take(8)
        val e = engine
        return Stats(
            lifetime = base + session.get(), session = session.get(),
            ads = byCategory.get(Category.ADS) + byCategory.get(Category.STARTER),
            trackers = byCategory.get(Category.PRIVACY),
            other = byCategory.get(Category.CUSTOM) + byCategory.get(Category.USER),
            topDomains = top, networkRules = e.networkRuleCount, cosmeticRules = e.cosmeticRuleCount,
        )
    }

    // ---- lists ----

    private fun fileFor(list: FilterList) = File(context.filesDir, "filters/${list.id}.txt")

    private fun categoryOf(list: FilterList) = when (list.kind) {
        "ads" -> Category.ADS
        "privacy" -> Category.PRIVACY
        else -> Category.CUSTOM
    }

    private suspend fun ensureDefaults() {
        if (db.filterLists().count() > 0) return
        db.filterLists().insert(FilterList(name = "EasyList", url = "https://easylist.to/easylist/easylist.txt", enabled = true, isBuiltIn = true, kind = "ads", lastUpdated = 0, ruleCount = 0))
        db.filterLists().insert(FilterList(name = "EasyPrivacy", url = "https://easylist.to/easylist/easyprivacy.txt", enabled = true, isBuiltIn = true, kind = "privacy", lastUpdated = 0, ruleCount = 0))
    }

    /**
     * Loads all enabled lists plus the user's own rules and swaps in the new engine. Runs off the main thread.
     * A list is read from its binary cache when the cache matches the downloaded file; otherwise it is parsed and cached.
     */
    suspend fun rebuild() {
        rebuildLock.withLock {
            withContext(Dispatchers.Default) {
                val started = SystemClock.elapsedRealtime()
                val lists = db.filterLists().enabled()
                val userRules = store.protection.first().userRules
                val builder = FilterEngine.Builder()
                builder.addList(Category.STARTER, StarterFilters.lines)
                var fromCache = 0
                var parsed = 0
                for (l in lists) {
                    val f = fileFor(l)
                    if (!f.exists()) continue
                    val category = categoryOf(l)
                    val cacheFile = File(f.parentFile, "${l.id}.bin")
                    var filters = traced("AdBlock.readCache") { FilterCache.read(cacheFile, f.length(), f.lastModified(), category) }
                    if (filters != null) {
                        fromCache++
                    } else {
                        parsed++
                        filters = traced("AdBlock.parse") {
                            f.useLines { lines -> lines.mapNotNull { FilterParser.parse(it, category) }.toList() }
                        }
                        FilterCache.write(cacheFile, f.length(), f.lastModified(), category, filters)
                    }
                    val count = builder.addParsed(filters)
                    if (count != l.ruleCount) db.filterLists().setRuleCount(l.id, count)
                }
                if (userRules.isNotBlank()) builder.addList(Category.USER, userRules.lineSequence())
                engine = traced("AdBlock.build") { builder.build() }
                cosmeticCache = HashMap()
                PerfStats.engineBuildMs = SystemClock.elapsedRealtime() - started
                PerfStats.engineBuildDetail = "$fromCache list(s) from cache, $parsed parsed"
                PerfStats.mark("engine_ready")
                _ready.value = true
            }
        }
    }

    private fun isStale(l: FilterList) =
        !fileFor(l).exists() || System.currentTimeMillis() - l.lastUpdated > STALE_AFTER_MS

    /** Downloads enabled lists (only stale ones unless [force]) and rebuilds once if anything changed. Returns how many changed. */
    suspend fun updateAll(force: Boolean): Int {
        if (!_updating.compareAndSet(false, true)) return 0
        var changed = 0
        var unchanged = 0
        var failed = 0
        try {
            for (l in db.filterLists().enabled()) {
                if (!force && !isStale(l)) continue
                when (withContext(Dispatchers.IO) { FilterListUpdater.download(l.url, fileFor(l)) }) {
                    UpdateResult.UPDATED -> { db.filterLists().setUpdated(l.id, System.currentTimeMillis()); changed++ }
                    UpdateResult.NOT_MODIFIED -> { db.filterLists().setUpdated(l.id, System.currentTimeMillis()); unchanged++ }
                    UpdateResult.FAILED -> failed++
                }
            }
            if (changed > 0) rebuild()
        } finally {
            _updating.value = false
        }
        _message.value = when {
            failed > 0 && changed + unchanged == 0 -> "Update failed. Check your connection."
            failed > 0 -> "Updated ${changed + unchanged} list(s), $failed failed."
            changed > 0 -> "Updated $changed list(s)."
            else -> "Lists are up to date."
        }
        return changed
    }

    suspend fun setListEnabled(id: Long, enabled: Boolean) {
        db.filterLists().setEnabled(id, enabled)
        rebuild()
    }

    /** Adds a custom subscription. Only https addresses are accepted. Returns false for an invalid address. */
    suspend fun addList(name: String, url: String): Boolean {
        val u = url.trim()
        val host = DomainUtils.hostOf(u)
        if (!u.startsWith("https://", ignoreCase = true) || host.isEmpty()) return false
        db.filterLists().insert(
            FilterList(name = name.trim().ifEmpty { host }, url = u, enabled = true, isBuiltIn = false, kind = "custom", lastUpdated = 0, ruleCount = 0)
        )
        updateAll(force = false)
        return true
    }

    suspend fun deleteList(list: FilterList) {
        if (list.isBuiltIn) return
        db.filterLists().deleteCustom(list.id)
        fileFor(list).delete()
        File(context.filesDir, "filters/${list.id}.bin").delete()
        File(context.filesDir, "filters/${list.id}.txt.etag").delete()
        rebuild()
    }

    fun clearMessage() { _message.value = null }

    private companion object { const val STALE_AFTER_MS = 5L * 24 * 60 * 60 * 1000 }
}
