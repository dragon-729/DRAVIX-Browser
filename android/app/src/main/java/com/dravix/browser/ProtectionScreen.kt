package com.dravix.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dravix.browser.data.FilterList
import com.dravix.browser.data.ProtectionMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun count(n: Long) = "%,d".format(n)

private fun listSubtitle(l: FilterList): String {
    if (l.lastUpdated == 0L) return "Not downloaded yet"
    val days = (System.currentTimeMillis() - l.lastUpdated) / 86_400_000L
    return "${count(l.ruleCount.toLong())} rules - updated " + if (days <= 0) "today" else "$days d ago"
}

@Composable
private fun StatRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = cs.onSurfaceVariant)
        Text(value, color = cs.onBackground, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Protection dashboard: statistics, mode, filter lists, personal rules and allowed sites. */
@Composable
fun ProtectionScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val p by appVm.protection.collectAsStateWithLifecycle()
    val lists by appVm.filterLists.collectAsStateWithLifecycle()
    val updating by appVm.updatingLists.collectAsStateWithLifecycle()
    val message by appVm.updateMessage.collectAsStateWithLifecycle()
    var stats by remember { mutableStateOf(appVm.adBlockStats()) }
    LaunchedEffect(Unit) {
        while (true) { stats = appVm.adBlockStats(); delay(1_000) }
    }
    var rulesText by remember(p.userRules) { mutableStateOf(p.userRules) }
    var showAdd by remember { mutableStateOf(false) }

    ScreenScaffold("Protection", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Blocked")
            StatRow("All time", count(stats.lifetime))
            StatRow("Since the app started", count(stats.session))
            StatRow("Ads / trackers / other", "${count(stats.ads)} / ${count(stats.trackers)} / ${count(stats.other)}")
            StatRow("Rules loaded (network / hiding)", "${count(stats.networkRules.toLong())} / ${count(stats.cosmeticRules.toLong())}")
            if (lists.none { it.lastUpdated > 0 }) {
                Text(
                    "Only the small built-in starter rules are active until the filter lists are downloaded.",
                    color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (stats.topDomains.isNotEmpty()) {
                SectionTitle("Most blocked (since the app started)")
                stats.topDomains.forEach { (domain, n) -> StatRow(domain, count(n.toLong())) }
            }

            SectionTitle("Protection level")
            ProtectionMode.entries.forEach { OptionRow(it.label, p.mode == it) { appVm.setProtectionMode(it) } }
            Text(p.mode.description, color = cs.onSurfaceVariant, fontSize = 13.sp)
            if (p.mode == ProtectionMode.CUSTOM) {
                SwitchRow("Hide ad elements on known sites", p.customCosmetic) { appVm.setCustomCosmetic(it) }
                SwitchRow("Hide generic ad elements everywhere", p.customGenericCosmetic, enabled = p.customCosmetic) { appVm.setCustomGeneric(it) }
            }

            SectionTitle("Filter lists")
            lists.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, color = cs.onBackground, fontWeight = FontWeight.Medium)
                        Text(listSubtitle(l), color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                    if (!l.isBuiltIn) {
                        IconButton(onClick = { appVm.deleteList(l) }) { Icon(Icons.Default.Close, "Remove list", tint = cs.onSurfaceVariant) }
                    }
                    Switch(checked = l.enabled, onCheckedChange = { appVm.setListEnabled(l.id, it) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { appVm.updateLists() }, enabled = !updating) { Text(if (updating) "Updating..." else "Update now") }
                TextButton(onClick = { showAdd = true }) { Text("Add list") }
            }
            message?.let { Text(it, color = cs.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            SwitchRow("Update lists automatically when older than 5 days", p.autoUpdateLists) { appVm.setAutoUpdateLists(it) }

            SectionTitle("Your own rules")
            Text("One rule per line, for example ||ads.example.com^ or example.com##.banner", color = cs.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = rulesText, onValueChange = { rulesText = it },
                minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { appVm.saveUserRules(rulesText) }, enabled = rulesText != p.userRules) { Text("Save rules") }

            SectionTitle("Sites with protection off")
            if (p.allowlist.isEmpty()) {
                Text("None", color = cs.onSurfaceVariant)
            } else {
                p.allowlist.sorted().forEach { site ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(site, Modifier.weight(1f), color = cs.onBackground)
                        TextButton(onClick = { appVm.setSiteProtection(site, true) }) { Text("Turn on") }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add filter list") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name (optional)") })
                    Spacer(Modifier.width(0.dp).height(8.dp))
                    OutlinedTextField(
                        url, { url = it; error = false }, singleLine = true, isError = error,
                        label = { Text("List address (https)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    if (error) Text("Enter an https:// address", color = cs.error, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { scope.launch { if (appVm.addList(name, url)) showAdd = false else error = true } }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } },
        )
    }
}
