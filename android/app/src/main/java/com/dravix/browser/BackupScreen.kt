package com.dravix.browser

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dravix.browser.backup.BackupCrypto
import com.dravix.browser.backup.BackupException
import com.dravix.browser.backup.BookmarkHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MIN_PASSWORD = 8

/** Reads at most [max] bytes from [uri]; null if the file is bigger. Prevents a huge file from exhausting memory. */
private fun readCapped(context: Context, uri: Uri, max: Int): ByteArray? =
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        out.toByteArray()
    }

@Composable
fun BackupScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val passwordOk = password.length >= MIN_PASSWORD

    val exportHtml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) scope.launch {
            status = try {
                val html = appVm.exportBookmarksHtml()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) } }
                "Bookmarks exported."
            } catch (e: Exception) { "Export failed." }
        }
    }
    val importHtml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            status = try {
                val bytes = withContext(Dispatchers.IO) { readCapped(context, uri, BackupCrypto.MAX_FILE_BYTES) }
                if (bytes == null) "That file is too large."
                else "Imported ${appVm.importBookmarksHtml(String(bytes, Charsets.UTF_8))} new bookmark(s)."
            } catch (e: Exception) { "Import failed." }
        }
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            val chars = password.toCharArray()
            scope.launch {
                status = try {
                    val bytes = appVm.createEncryptedBackup(chars)
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                    "Backup saved. Keep the password: without it the file cannot be opened."
                } catch (e: Exception) { "Backup failed." } finally { chars.fill('\u0000') }
            }
        }
    }
    val restoreBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val chars = password.toCharArray()
            scope.launch {
                status = try {
                    val bytes = withContext(Dispatchers.IO) { readCapped(context, uri, BackupCrypto.MAX_FILE_BYTES) }
                    if (bytes == null) {
                        "That file is too large."
                    } else {
                        val r = appVm.restoreEncryptedBackup(bytes, chars)
                        "Restored. Added ${r.bookmarksAdded} bookmark(s) and ${r.listsAdded} filter list(s); settings were replaced."
                    }
                } catch (e: BackupException) {
                    e.message ?: "Restore failed."
                } catch (e: Exception) {
                    "Restore failed."
                } finally { chars.fill('\u0000') }
            }
        }
    }

    ScreenScaffold("Backup and import", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Bookmarks")
            Text("Works with the bookmark files of Chrome, Firefox, Brave and Edge.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { exportHtml.launch("dravix-bookmarks.html") }) { Text("Export bookmarks") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { importHtml.launch(arrayOf("text/html", "application/xhtml+xml", "*/*")) }) { Text("Import bookmarks") }

            SectionTitle("Encrypted backup")
            Text(
                "Saves your settings, bookmarks, filter lists, your own rules, allowed sites and site permissions in one file, " +
                    "encrypted with your password. It does not contain history, downloads, open tabs, cookies or private-tab data. " +
                    "Restoring replaces your settings and adds missing bookmarks and lists.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("Backup password (at least $MIN_PASSWORD characters)") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { createBackup.launch("dravix-backup.dvbk") }, enabled = passwordOk) { Text("Create backup") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { restoreBackup.launch(arrayOf("*/*")) }, enabled = password.isNotEmpty()) { Text("Restore backup") }

            if (status.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(status, color = cs.onBackground)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
