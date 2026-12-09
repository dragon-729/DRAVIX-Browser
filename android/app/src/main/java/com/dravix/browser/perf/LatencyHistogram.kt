package com.dravix.browser.perf

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

/**
 * Lock-free histogram for latencies. Values land in log-scale buckets with 4 sub-buckets per power of two,
 * so percentiles are accurate to roughly 25%. Recording is a few atomic operations, safe from any thread.
 */
class LatencyHistogram {
    private val buckets = AtomicLongArray(BUCKETS)
    private val count = AtomicLong()
    private val total = AtomicLong()
    private val max = AtomicLong()

    fun record(value: Long) {
        val v = if (value < 0) 0 else value
        buckets.incrementAndGet(indexOf(v))
        count.incrementAndGet()
        total.addAndGet(v)
        var m = max.get()
        while (v > m && !max.compareAndSet(m, v)) m = max.get()
    }

    fun count(): Long = count.get()
    fun max(): Long = max.get()
    fun mean(): Long = if (count.get() == 0L) 0 else total.get() / count.get()

    /** Lower bound of the bucket holding the [p]-th percentile sample (0.0 to 1.0); 0 when empty. */
    fun percentile(p: Double): Long {
        val n = count.get()
        if (n == 0L) return 0
        val target = maxOf(1L, Math.ceil(p * n).toLong())
        var seen = 0L
        for (i in 0 until BUCKETS) {
            seen += buckets.get(i)
            if (seen >= target) return minOf(lowerBound(i), max.get())
        }
        return max.get()
    }

    fun reset() {
        for (i in 0 until BUCKETS) buckets.set(i, 0)
        count.set(0); total.set(0); max.set(0)
    }

    private companion object {
        const val BUCKETS = 64 * 4

        fun indexOf(v: Long): Int {
            if (v <= 0) return 0
            val e = 63 - java.lang.Long.numberOfLeadingZeros(v)
            val sub = if (e >= 2) ((v shr (e - 2)) and 3L).toInt() else 0
            return e * 4 + sub
        }

        fun lowerBound(index: Int): Long {
            val e = index / 4
            val s = index % 4
            return if (e < 2) 1L shl e else (1L shl e) + (s.toLong() shl (e - 2))
        }
    }
}
