package com.dravix.browser.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.dravix.browser.privacy.DownloadSafety

enum class DownloadState { Pending, Running, Paused, Done, Failed, Unknown }

data class DownloadProgress(val state: DownloadState, val downloaded: Long, val total: Long)

/** Thin wrapper over the system DownloadManager (notifications and file storage are handled by Android). */
object DownloadHelper {
    data class Enqueued(val managerId: Long, val fileName: String)

    fun enqueue(
        context: Context, url: String, userAgent: String?, contentDisposition: String?, mimeType: String?,
        includeCookies: Boolean = true,
    ): Enqueued? {
        val uri = Uri.parse(url)
        if (uri.scheme != "http" && uri.scheme != "https") return null
        val fileName = DownloadSafety.sanitizeFileName(URLUtil.guessFileName(url, contentDisposition, mimeType))
        return try {
            val request = DownloadManager.Request(uri).apply {
                if (!mimeType.isNullOrBlank()) setMimeType(mimeType)
                if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                // Private tabs use a separate cookie jar, so their cookies are not attached to downloads.
                if (includeCookies) CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            Enqueued(manager(context).enqueue(request), fileName)
        } catch (e: Exception) {
            null
        }
    }

    fun query(context: Context, ids: List<Long>): Map<Long, DownloadProgress> {
        if (ids.isEmpty()) return emptyMap()
        val result = HashMap<Long, DownloadProgress>()
        val query = DownloadManager.Query().setFilterById(*ids.toLongArray())
        manager(context).query(query)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val statusCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val totalCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val soFarCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            while (c.moveToNext()) {
                val state = when (c.getInt(statusCol)) {
                    DownloadManager.STATUS_PENDING -> DownloadState.Pending
                    DownloadManager.STATUS_RUNNING -> DownloadState.Running
                    DownloadManager.STATUS_PAUSED -> DownloadState.Paused
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done
                    DownloadManager.STATUS_FAILED -> DownloadState.Failed
                    else -> DownloadState.Unknown
                }
                result[c.getLong(idCol)] = DownloadProgress(state, c.getLong(soFarCol), c.getLong(totalCol))
            }
        }
        return result
    }

    /** Cancels a running download and deletes its partial file. */
    fun cancel(context: Context, managerId: Long) {
        manager(context).remove(managerId)
    }

    fun open(context: Context, managerId: Long): Boolean {
        val dm = manager(context)
        val uri = dm.getUriForDownloadedFile(managerId) ?: return false
        val mime = dm.getMimeTypeForDownloadedFile(managerId) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun manager(context: Context): DownloadManager = context.getSystemService(DownloadManager::class.java)
}
