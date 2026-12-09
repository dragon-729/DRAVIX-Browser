package com.dravix.browser.perf

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager

/** Feeds every rendered frame's total duration into [PerfStats]; a frame longer than the display refresh interval counts as janky. */
class FrameMonitor(private val window: Window) {
    private var budgetNs = 16_666_667L
    private var firstSeen = false

    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        PerfStats.frameNs.record(total)
        PerfStats.frames.incrementAndGet()
        if (total > budgetNs) PerfStats.jankyFrames.incrementAndGet()
        if (!firstSeen) { firstSeen = true; PerfStats.mark("first_frame") }
    }

    @Suppress("DEPRECATION")
    fun start() {
        val wm = window.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val hz = wm.defaultDisplay.refreshRate
        if (hz > 0f) budgetNs = (1_000_000_000L / hz).toLong()
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
    }

    fun stop() = window.removeOnFrameMetricsAvailableListener(listener)
}
