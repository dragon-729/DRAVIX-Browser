package com.dravix.browser.perf

import android.content.Context
import android.util.Log
import java.io.File
import java.util.Date

/** Keeps the last uncaught exception in a local file so stability tests can see what happened. Never uploaded. */
object CrashLog {
    private const val MAX_CHARS = 20_000

    fun install(context: Context) {
        val dir = File(context.filesDir, "crash")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                dir.mkdirs()
                File(dir, "last.txt").writeText("Time: ${Date()}\nThread: ${thread.name}\n${Log.getStackTraceString(error)}".take(MAX_CHARS))
            } catch (_: Throwable) {
                // Never let logging hide the original crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = File(context.filesDir, "crash/last.txt").takeIf { it.exists() }?.readText()
    fun clear(context: Context) { File(context.filesDir, "crash/last.txt").delete() }
}
