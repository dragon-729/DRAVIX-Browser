package com.dravix.browser.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records which classes and methods the start-up path uses so they can be precompiled.
 * Copy the generated baseline-prof.txt into app/src/main/ after running this on a device.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun startup() = rule.collect(packageName = "com.dravix.browser") {
        pressHome()
        startActivityAndWait()
    }
}
