package com.dravix.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material3.OutlinedTextField
import com.dravix.browser.privacy.DnsProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dravix.browser.browser.UrlUtils
import com.dravix.browser.data.CookiePolicy
import com.dravix.browser.data.PopupPolicy
import com.dravix.browser.privacy.ClearOptions
import com.dravix.browser.privacy.HistoryRange
import com.dravix.browser.privacy.SiteFeature

@Composable
fun PrivacyScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val p by appVm.privacy.collectAsStateWithLifecycle()
    val perms by appVm.sitePermissions.collectAsStateWithLifecycle()
    var showClear by remember { mutableStateOf(false) }

    ScreenScaffold("Privacy and security", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Cookies")
            CookiePolicy.entries.forEach { OptionRow(it.label, p.cookiePolicy == it) { appVm.setCookiePolicy(it) } }
            Text(p.cookiePolicy.description, color = cs.onSurfaceVariant, fontSize = 13.sp)

            SectionTitle("Secure connections")
            SwitchRow("Upgrade to HTTPS", p.httpsFirst) { appVm.setHttpsFirst(it) }
            Text(
                "Opens http:// addresses as https:// and warns before using a site that has no secure version. " +
                    "Certificate problems always stop the page and cannot be bypassed. Safe Browsing warnings for dangerous sites are always on.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
            )

            SectionTitle("Secure DNS")
            DnsProvider.entries.forEach { OptionRow(it.label, p.dnsProvider == it) { appVm.setDnsProvider(it) } }
            var customInput by remember(p.dnsCustomHost) { mutableStateOf(p.dnsCustomHost) }
            if (p.dnsProvider == DnsProvider.CUSTOM) {
                OutlinedTextField(
                    value = customInput, onValueChange = { customInput = it }, singleLine = true,
                    label = { Text("DNS host name, e.g. dns.example.com") }, modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    if (!appVm.setCustomDns(customInput)) Toast.makeText(context, "Enter a host name, not an IP address", Toast.LENGTH_SHORT).show()
                }) { Text("Save") }
            }
            val dnsHost = if (p.dnsProvider == DnsProvider.CUSTOM) p.dnsCustomHost else p.dnsProvider.host
            if (dnsHost.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dnsHost, Modifier.weight(1f), color = cs.onBackground)
                    TextButton(onClick = {
                        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("DNS host name", dnsHost))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                }
                TextButton(onClick = {
                    try { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (e: Exception) { Toast.makeText(context, "Open Settings > Network > Private DNS", Toast.LENGTH_LONG).show() }
                }) { Text("Open network settings") }
            }
            Text(
                "Android applies DNS for the whole phone, and a browser cannot set its own. Copy the host name, then in Settings > " +
                    "Network & internet > Private DNS choose \"Private DNS provider hostname\" and paste it. " +
                    "DRAVIX cannot check whether you did, so this choice does not change how pages load by itself.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
            )

            SectionTitle("Pop-ups")
            PopupPolicy.entries.forEach { OptionRow(it.label, p.popupPolicy == it) { appVm.setPopupPolicy(it) } }

            SectionTitle("Camera, microphone and location")
            SwitchRow("Block requests without asking", p.blockPermissionRequests) { appVm.setBlockPermissionRequests(it) }
            Text("Otherwise sites ask first. Only secure (https) sites can ask.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            if (perms.isEmpty()) {
                Text("No saved site choices.", color = cs.onSurfaceVariant)
            } else {
                perms.forEach { perm ->
                    val feature = SiteFeature.entries.firstOrNull { it.name == perm.feature }?.label?.replaceFirstChar { it.uppercase() } ?: perm.feature
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(UrlUtils.displayHost(perm.origin), color = cs.onBackground)
                            Text("$feature - ${if (perm.allowed) "Allowed" else "Blocked"}", color = cs.onSurfaceVariant, fontSize = 12.sp)
                        }
                        TextButton(onClick = { appVm.deleteSitePermission(perm.id) }) { Text("Reset") }
                    }
                }
                TextButton(onClick = { appVm.clearSitePermissions() }) { Text("Reset all site permissions") }
            }

            SectionTitle("Private tabs")
            Text(
                "Private tabs use their own cookies and storage, which are deleted when the last private tab closes. " +
                    "Pages are not added to history, tabs are not saved, and screenshots are blocked while one is open. " +
                    "Downloads still go to your Downloads folder.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
            )

            SectionTitle("Browsing data")
            Button(onClick = { showClear = true }) { Text("Clear browsing data") }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showClear) {
        var history by remember { mutableStateOf(true) }
        var range by remember { mutableStateOf(HistoryRange.ALL) }
        var cookies by remember { mutableStateOf(true) }
        var cache by remember { mutableStateOf(true) }
        var downloads by remember { mutableStateOf(false) }
        var permissions by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showClear = false },
            title = { Text("Clear browsing data") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SwitchRow("Browsing history", history) { history = it }
                    if (history) HistoryRange.entries.forEach { OptionRow(it.label, range == it) { range = it } }
                    SwitchRow("Cookies and site data", cookies) { cookies = it }
                    SwitchRow("Cached images and files", cache) { cache = it }
                    SwitchRow("Downloads list", downloads) { downloads = it }
                    SwitchRow("Site permissions", permissions) { permissions = it }
                    Text(
                        "Cookies, site data and cache are always cleared completely. Downloaded files are not deleted.",
                        color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    appVm.clearBrowsingData(ClearOptions(history, range, cookies, cache, downloads, permissions)) {
                        Toast.makeText(context, "Browsing data cleared", Toast.LENGTH_SHORT).show()
                    }
                    showClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showClear = false }) { Text("Cancel") } },
        )
    }
}
