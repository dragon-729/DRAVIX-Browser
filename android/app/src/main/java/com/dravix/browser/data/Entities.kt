package com.dravix.browser.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks", indices = [Index(value = ["url"], unique = true)])
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long,
)

@Entity(tableName = "history", indices = [Index(value = ["visitedAt"])])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long,
)

@Entity(tableName = "downloads")
data class DownloadItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadManagerId: Long,
    val fileName: String,
    val url: String,
    val startedAt: Long,
)

/** A filter list subscription. [kind] is "ads", "privacy" or "custom". The list text is stored in filesDir/filters/<id>.txt. */
@Entity(tableName = "filter_lists")
data class FilterList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val enabled: Boolean,
    val isBuiltIn: Boolean,
    val kind: String,
    val lastUpdated: Long,
    val ruleCount: Int,
)

/** A remembered allow/block choice for one site and one feature (camera, microphone or location). */
@Entity(tableName = "site_permissions", indices = [Index(value = ["origin", "feature"], unique = true)])
data class SitePermission(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val origin: String,
    val feature: String,
    val allowed: Boolean,
    val updatedAt: Long,
)
