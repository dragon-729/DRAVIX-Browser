package com.dravix.browser

import android.app.Application
import androidx.room.Room
import com.dravix.browser.adblock.AdBlockManager
import com.dravix.browser.data.DravixDatabase
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.data.SettingsStore
import com.dravix.browser.perf.CrashLog
import com.dravix.browser.perf.PerfStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-wide singletons, created lazily so they add nothing to cold start until first used. */
class DravixApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        PerfStats.mark("app_create")
    }

    /** Latest privacy settings, read synchronously by WebView callbacks. Updated by MainActivity. */
    @Volatile var privacy = PrivacySettings()

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db: DravixDatabase by lazy {
        Room.databaseBuilder(this, DravixDatabase::class.java, "dravix.db")
            .addMigrations(DravixDatabase.MIGRATION_1_2, DravixDatabase.MIGRATION_2_3, DravixDatabase.MIGRATION_3_4)
            .build()
    }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val adBlock: AdBlockManager by lazy { AdBlockManager(this, db, settingsStore, appScope) }
}
