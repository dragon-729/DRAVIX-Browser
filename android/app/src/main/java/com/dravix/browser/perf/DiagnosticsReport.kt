package com.dravix.browser.perf

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import com.dravix.browser.adblock.AdBlockManager

/** Builds the plain-text report shown in Diagnostics (and copied for sharing). Numbers come from this run of the app only. */
object DiagnosticsReport {
    private fun mb(bytes: Long) = "%.1f".format(bytes / 1048576.0)
    private fun us(ns: Long) = "%.1f".format(ns / 1000.0)
    private fun ms(ns: Long) = "%.1f".format(ns / 1_000_000.0)

    fun build(context: Context, tabCount: Int, liveWebViews: Int, tabBudget: Int, ad: AdBlockManager.Stats): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val sys = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        val sb = StringBuilder()
        fun line(s: String = "") { sb.append(s).append('\n') }

        line("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        line("Memory class: ${am.memoryClass} MB, low-RAM device: ${am.isLowRamDevice}")
        line()
        line("STARTUP (ms since process start)")
        val timeline = PerfStats.timeline()
        if (timeline.isEmpty()) line("  no data") else timeline.forEach { line("  ${it.first}: ${it.second}") }
        line()
        line("MEMORY")
        line("  Java heap in use: ${mb(rt.totalMemory() - rt.freeMemory())} MB")
        line("  Native heap in use: ${mb(Debug.getNativeHeapAllocatedSize())} MB")
        line("  App PSS: ${mi.totalPss / 1024} MB (does not include WebView renderer processes)")
        line("  System available: ${mb(sys.availMem)} MB, low memory: ${sys.lowMemory}")
        line()
        line("TABS")
        line("  open: $tabCount, live WebViews: $liveWebViews, suspended: ${(tabCount - liveWebViews).coerceAtLeast(0)} (includes home tabs), budget: $tabBudget")
        line("  renderer process crashes this run: ${PerfStats.renderCrashes.get()}")
        line()
        line("AD BLOCKING")
        line("  rules: ${ad.networkRules} network, ${ad.cosmeticRules} hiding")
        line("  last engine build: ${if (PerfStats.engineBuildMs < 0) "not finished" else "${PerfStats.engineBuildMs} ms (${PerfStats.engineBuildDetail})"}")
        val h = PerfStats.adblockCheckNs
        line("  request checks: ${h.count()}, p50 ${us(h.percentile(0.5))} us, p95 ${us(h.percentile(0.95))} us, max ${us(h.max())} us")
        line("  blocked this run: ${ad.session}")
        line()
        line("PAGE LOADS (start to finished)")
        val p = PerfStats.pageLoadMs
        line("  count: ${p.count()}, p50 ${p.percentile(0.5)} ms, p95 ${p.percentile(0.95)} ms, max ${p.max()} ms")
        val c = PerfStats.webViewCreateMs
        line("  WebView creation: ${c.count()} created, p50 ${c.percentile(0.5)} ms, max ${c.max()} ms")
        line()
        line("FRAMES")
        val frames = PerfStats.frames.get()
        val janky = PerfStats.jankyFrames.get()
        val f = PerfStats.frameNs
        line("  rendered: $frames, janky: $janky (${if (frames == 0L) "0" else "%.1f".format(100.0 * janky / frames)}%)")
        line("  frame time p50 ${ms(f.percentile(0.5))} ms, p95 ${ms(f.percentile(0.95))} ms, max ${ms(f.max())} ms")
        return sb.toString()
    }
}
