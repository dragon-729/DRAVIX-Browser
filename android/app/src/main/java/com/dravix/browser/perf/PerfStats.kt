package com.dravix.browser.perf

import android.os.Process
import android.os.SystemClock
import android.os.Trace
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/** In-app counters behind the Diagnostics screen. Everything is in memory and nothing leaves the device. */
object PerfStats {
    /** Time spent deciding one sub-resource request (type guess + rule matching), nanoseconds. */
    val adblockCheckNs = LatencyHistogram()
    val frameNs = LatencyHistogram()
    val pageLoadMs = LatencyHistogram()
    val webViewCreateMs = LatencyHistogram()
    val frames = AtomicLong()
    val jankyFrames = AtomicLong()
    val renderCrashes = AtomicLong()

    @Volatile var engineBuildMs = -1L
    @Volatile var engineBuildDetail = ""

    private val marks = ConcurrentLinkedQueue<Pair<String, Long>>()

    /** Records milliseconds since this process started under [name], once per name. */
    fun mark(name: String) {
        if (marks.any { it.first == name }) return
        marks.add(name to (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()))
    }

    fun timeline(): List<Pair<String, Long>> = marks.toList()
}

/** Runs [block] inside a named trace section, visible in Perfetto / Android Studio profiler. Use for CPU-bound sections on one thread. */
inline fun <T> traced(name: String, block: () -> T): T {
    Trace.beginSection(name)
    try {
        return block()
    } finally {
        Trace.endSection()
    }
}
