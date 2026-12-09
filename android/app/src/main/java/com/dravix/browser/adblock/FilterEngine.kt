package com.dravix.browser.adblock

/** Rules bucketed by a rare token so a request only tests the few rules that could possibly match it. */
internal class RuleIndex(private val buckets: Map<String, Array<NetworkRule>>, private val fallback: Array<NetworkRule>) {
    fun find(url: String, hostStart: Int, hostEnd: Int, type: RequestType, thirdParty: Boolean, pageHost: String): NetworkRule? {
        for (r in fallback) {
            if (r.appliesTo(type, thirdParty, pageHost) && r.matches(url, hostStart, hostEnd)) return r
        }
        val n = url.length
        var i = 0
        while (i < n) {
            if (NetworkRule.isTokenChar(url[i])) {
                var j = i + 1
                while (j < n && NetworkRule.isTokenChar(url[j])) j++
                if (j - i >= 2) {
                    val bucket = buckets[url.substring(i, j)]
                    if (bucket != null) {
                        for (r in bucket) {
                            if (r.appliesTo(type, thirdParty, pageHost) && r.matches(url, hostStart, hostEnd)) return r
                        }
                    }
                }
                i = j
            } else {
                i++
            }
        }
        return null
    }

    class Builder {
        private val map = HashMap<String, ArrayList<NetworkRule>>()
        private val fallback = ArrayList<NetworkRule>()
        fun add(rule: NetworkRule) {
            val token = rule.bestToken()
            if (token == null) fallback.add(rule) else map.getOrPut(token) { ArrayList() }.add(rule)
        }
        fun build() = RuleIndex(map.mapValues { it.value.toTypedArray() }, fallback.toTypedArray())
    }
}

/** Immutable, thread-safe matching engine. Build with [Builder]; swap in a new instance to change rules. */
class FilterEngine private constructor(
    private val important: RuleIndex,
    private val blocks: RuleIndex,
    private val exceptions: RuleIndex,
    private val generic: Array<CosmeticFilter>,
    private val domainCosmetic: Map<String, Array<CosmeticFilter>>,
    private val cosmeticExceptions: Map<String, Set<String>>,
    val networkRuleCount: Int,
    val cosmeticRuleCount: Int,
) {
    class Decision(val blocked: Boolean, val category: Int)

    /** Decides whether a sub-resource request should be blocked. Order: important blocks, exceptions, blocks. */
    fun check(url: String, pageHost: String, type: RequestType): Decision {
        // Very long URLs are checked only up to a bound, so matching time stays predictable.
        val u = (if (url.length > MAX_URL_CHARS) url.substring(0, MAX_URL_CHARS) else url).lowercase()
        val range = DomainUtils.hostRange(u)
        val hostStart = range[0]
        val hostEnd = range[1]
        val thirdParty = DomainUtils.isThirdParty(u.substring(hostStart, hostEnd), pageHost)

        important.find(u, hostStart, hostEnd, type, thirdParty, pageHost)?.let { return Decision(true, it.category) }
        val block = blocks.find(u, hostStart, hostEnd, type, thirdParty, pageHost) ?: return ALLOW
        if (exceptions.find(u, hostStart, hostEnd, type, thirdParty, pageHost) != null) return ALLOW
        return Decision(true, block.category)
    }

    /** CSS selectors to hide on [host]: site-specific rules, plus generic ones when [includeGeneric]. */
    fun cosmeticSelectors(host: String, includeGeneric: Boolean): List<String> {
        val out = LinkedHashSet<String>()
        val suffixes = DomainUtils.hostSuffixes(host)
        val removed = HashSet<String>()
        cosmeticExceptions[""]?.let { removed.addAll(it) }
        for (s in suffixes) {
            domainCosmetic[s]?.forEach { f -> if (f.exclude.none { DomainUtils.domainMatches(host, it) }) out.add(f.selector) }
            cosmeticExceptions[s]?.let { removed.addAll(it) }
        }
        if (includeGeneric) {
            for (f in generic) if (f.exclude.none { DomainUtils.domainMatches(host, it) }) out.add(f.selector)
        }
        out.removeAll(removed)
        return out.toList()
    }

    class Builder {
        private val important = RuleIndex.Builder()
        private val blocks = RuleIndex.Builder()
        private val exceptions = RuleIndex.Builder()
        private val generic = ArrayList<CosmeticFilter>()
        private val domainCosmetic = HashMap<String, ArrayList<CosmeticFilter>>()
        private val cosmeticExceptions = HashMap<String, HashSet<String>>()
        private var networkCount = 0
        private var cosmeticCount = 0

        /** Parses every line of a list and returns how many rules were accepted. */
        fun addList(category: Int, lines: Sequence<String>): Int {
            var accepted = 0
            for (line in lines) {
                val f = FilterParser.parse(line, category) ?: continue
                add(f)
                accepted++
            }
            return accepted
        }

        /** Adds rules that were already parsed (for example loaded from the binary cache). */
        fun addParsed(filters: List<ParsedFilter>): Int {
            for (f in filters) add(f)
            return filters.size
        }

        private fun add(f: ParsedFilter) {
            when (f) {
                is NetworkFilter -> {
                    val r = f.rule
                    when {
                        r.isException -> exceptions.add(r)
                        r.important -> important.add(r)
                        else -> blocks.add(r)
                    }
                    networkCount++
                }
                is CosmeticFilter -> {
                    addCosmetic(f)
                    cosmeticCount++
                }
            }
        }

        private fun addCosmetic(f: CosmeticFilter) {
            if (f.isException) {
                if (f.include.isEmpty()) cosmeticExceptions.getOrPut("") { HashSet() }.add(f.selector)
                else for (d in f.include) cosmeticExceptions.getOrPut(d) { HashSet() }.add(f.selector)
            } else if (f.include.isEmpty()) {
                if (generic.size < MAX_GENERIC) generic.add(f)
            } else {
                for (d in f.include) domainCosmetic.getOrPut(d) { ArrayList() }.add(f)
            }
        }

        fun build() = FilterEngine(
            important.build(), blocks.build(), exceptions.build(),
            generic.toTypedArray(), domainCosmetic.mapValues { it.value.toTypedArray() }, cosmeticExceptions,
            networkCount, cosmeticCount,
        )
    }

    companion object {
        /** Cap on generic hiding selectors kept (first-seen), to bound per-page work in Strict mode. */
        const val MAX_GENERIC = 6000
        const val MAX_URL_CHARS = 4096
        private val ALLOW = Decision(false, -1)
        val EMPTY: FilterEngine = Builder().build()
    }
}
