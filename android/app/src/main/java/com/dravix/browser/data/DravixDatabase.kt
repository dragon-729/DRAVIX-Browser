package com.dravix.browser.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Bookmark::class, HistoryEntry::class, DownloadItem::class, FilterList::class, SitePermission::class],
    version = 4,
    exportSchema = false,
)
abstract class DravixDatabase : RoomDatabase() {
    abstract fun bookmarks(): BookmarkDao
    abstract fun history(): HistoryDao
    abstract fun downloads(): DownloadDao
    abstract fun filterLists(): FilterListDao
    abstract fun sitePermissions(): SitePermissionDao

    companion object {
        /** Phase 5: index so the newest-history query does not scan the whole table. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_history_visitedAt ON history (visitedAt)")
            }
        }

        /** Phase 4: adds remembered site permissions. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS site_permissions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, origin TEXT NOT NULL, feature TEXT NOT NULL, " +
                        "allowed INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_site_permissions_origin_feature ON site_permissions (origin, feature)")
            }
        }

        /** Phase 3: adds filter list subscriptions. Existing bookmarks, history and downloads are kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS filter_lists (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, url TEXT NOT NULL, " +
                        "enabled INTEGER NOT NULL, isBuiltIn INTEGER NOT NULL, kind TEXT NOT NULL, " +
                        "lastUpdated INTEGER NOT NULL, ruleCount INTEGER NOT NULL)"
                )
            }
        }
    }
}
