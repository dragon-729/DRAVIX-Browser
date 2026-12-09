package com.dravix.browser.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Startup timing on a real device. Run: ./gradlew -Pdravix.benchmark=true :benchmark:connectedBenchmarkAndroidTest
 * Results (time to initial display and to fully drawn) are written to the benchmark output folder.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStartupNoCompilation() = startup(StartupMode.COLD, CompilationMode.None())
    @Test fun coldStartupWithProfile() = startup(StartupMode.COLD, CompilationMode.Partial())
    @Test fun warmStartup() = startup(StartupMode.WARM, CompilationMode.Partial())

    private fun startup(mode: StartupMode, compilation: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        startupMode = mode,
        compilationMode = compilation,
    ) {
        pressHome()
        startActivityAndWait()
    }

    private companion object { const val PACKAGE = "com.dravix.browser" }
}
