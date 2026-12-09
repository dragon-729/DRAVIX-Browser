package com.dravix.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dravix.browser.browser.TabWebViews
import com.dravix.browser.perf.CrashLog
import com.dravix.browser.perf.DiagnosticsReport
import kotlinx.coroutines.delay

/** Live performance numbers measured inside the app, refreshed every second. Nothing is uploaded. */
@Composable
fun DiagnosticsScreen(appVm: AppViewModel, views: TabWebViews, tabCount: Int, tabBudget: Int, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var report by remember { mutableStateOf("") }
    var crash by remember { mutableStateOf(CrashLog.read(context)) }
    LaunchedEffect(tabCount) {
        while (true) {
            report = DiagnosticsReport.build(context, tabCount, views.liveCount(), tabBudget, appVm.adBlockStats())
            delay(1_000)
        }
    }
    ScreenScaffold("Diagnostics", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(report, color = cs.onBackground, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(12.dp))
            Row {
                Button(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("DRAVIX diagnostics", report))
                    Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy report") }
            }
            crash?.let { text ->
                SectionTitle("Last crash")
                Text(text, color = cs.onSurfaceVariant, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                TextButton(onClick = { CrashLog.clear(context); crash = null }) { Text("Clear crash log") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
