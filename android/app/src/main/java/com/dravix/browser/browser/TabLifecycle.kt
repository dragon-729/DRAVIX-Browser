package com.dravix.browser.browser

data class TabInfo(
    val id: Int,
    val lastActiveMs: Long,
    val isActive: Boolean,
    /** Loading or showing a warning page: never suspended. */
    val isBusy: Boolean,
    /** Has a live WebView. */
    val isAlive: Boolean,
)

object SuspendPolicy {
    /**
     * Ids of live background tabs whose WebView should be released. The active tab and the most recently used
     * others are kept up to [maxAlive] in total; busy tabs are never chosen; with [idleLimitMs], kept background
     * tabs unused for longer than that are chosen too.
     */
    fun select(tabs: List<TabInfo>, maxAlive: Int, idleLimitMs: Long?, nowMs: Long): List<Int> {
        val alive = tabs.filter { it.isAlive }
        val keep = HashSet<Int>()
        alive.filter { it.isActive }.forEach { keep.add(it.id) }
        val slots = (maxAlive - keep.size).coerceAtLeast(0)
        alive.filter { !it.isActive }.sortedByDescending { it.lastActiveMs }.take(slots).forEach { keep.add(it.id) }
        return alive.filter { t ->
            !t.isActive && !t.isBusy &&
                (t.id !in keep || (idleLimitMs != null && nowMs - t.lastActiveMs > idleLimitMs))
        }.map { it.id }
    }
}

object TabBudget {
    /** How many WebViews to keep alive, from the device's per-app memory class (MB) and low-RAM flag. */
    fun maxAlive(isLowRamDevice: Boolean, memoryClassMb: Int): Int = when {
        isLowRamDevice -> 2
        memoryClassMb >= 512 -> 8
        memoryClassMb >= 256 -> 5
        memoryClassMb >= 192 -> 4
        else -> 3
    }

    /** Budget under a system memory-trim [level] (ComponentCallbacks2). UI_HIDDEN (20) is ignored: it fires whenever the user leaves the app. */
    fun underTrim(level: Int, base: Int): Int = when {
        level >= 40 -> 1
        level in 15..19 -> 1
        level in 10..14 -> maxOf(1, base / 2)
        else -> base
    }
}
