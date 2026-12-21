package com.fitzy.apexcleaner.ui.mobile

import com.fitzy.apexcleaner.ui.theme.ApexCard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fitzy.apexcleaner.core.DrainApp
import com.fitzy.apexcleaner.core.DrainReport
import com.fitzy.apexcleaner.core.Footprint
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.ModeRules
import com.fitzy.apexcleaner.core.PeakTools
import com.fitzy.apexcleaner.core.PerfTools
import com.fitzy.apexcleaner.core.ShizukuBridge
import com.fitzy.apexcleaner.core.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Game / Work / Night presets: one tap sets several existing switches; Off puts the earlier settings back. */
@Composable
fun ModesCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(PeakTools.activeMode(ctx)) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Modes", style = MaterialTheme.typography.titleMedium)
            Text("One tap picks the right mix of your existing settings. Nothing is closed. Off puts your earlier settings back.", style = MaterialTheme.typography.bodySmall)
            (ModeRules.modes + "off").forEach { m ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(ModeRules.label(m), style = MaterialTheme.typography.titleSmall)
                        if (m != "off") Text(ModeRules.blurb(m), style = MaterialTheme.typography.bodySmall)
                    }
                    val pick = {
                        busy = true
                        scope.launch(Dispatchers.Main) {
                            note = withContext(Dispatchers.IO) { PeakTools.applyMode(ctx, m) }
                            active = PeakTools.activeMode(ctx); busy = false
                        }
                        Unit
                    }
                    val sel = (active == m) || (m == "off" && active.isEmpty())
                    val mod = Modifier.heightIn(min = 44.dp)
                    if (sel) Button(onClick = pick, enabled = !busy, modifier = mod) { Text(if (m == "off") "Off" else "On") }
                    else OutlinedButton(onClick = pick, enabled = !busy, modifier = mod) { Text(if (m == "off") "Off" else "Pick") }
                }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Asks the biggest apps to give back spare memory. Android decides; nothing is closed. Needs the helper. */
@Composable
fun GentleMemoryCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Gentle memory release", style = MaterialTheme.typography.titleMedium)
            Text("Asks the apps holding the most memory to hand back what they do not need, using Android's own request. Nothing is closed. Android may refuse on some phones: the result says how many accepted and what free memory did.", style = MaterialTheme.typography.bodySmall)
            if (helper != HelperState.Ready) Text("Needs the helper app running (see Storage tab).", style = MaterialTheme.typography.bodySmall)
            else Button(onClick = {
                busy = true; note = ""
                scope.launch(Dispatchers.Main) {
                    val r = withContext(Dispatchers.IO) { PeakTools.releaseMemory(ctx) }
                    note = if (r == null) "Could not ask. ${ShizukuBridge.lastFailure}"
                    else "${r.accepted} of ${r.tried} apps accepted." + (if (r.accepted < r.tried && r.why.isNotEmpty()) " Android said: ${r.why}" else "")
                    busy = false
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (busy) "Asking…" else "Ask apps to tidy up") }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Names the apps that wake the phone or work in the background most, with a plain next step. */
@Composable
fun DrainCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage = PerfTools.usageGranted(ctx)
    var report by remember { mutableStateOf<DrainReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val check = {
        busy = true
        scope.launch(Dispatchers.Main) { report = withContext(Dispatchers.IO) { PeakTools.drain(ctx) }; busy = false }
        Unit
    }
    LaunchedEffect(usage) { if (usage) check() }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Battery drain detective", style = MaterialTheme.typography.titleMedium)
            Text("Apps that keep waking the phone or working while you are away. Sleep it lowers Android's activity level; Restrict it stops background running. Both are undone from this tab, and protected apps never appear.", style = MaterialTheme.typography.bodySmall)
            if (!usage) { Text("Needs Usage Access (see Hungry apps below).", style = MaterialTheme.typography.bodySmall) }
            else {
                val r = report
                if (r == null || busy) Text("Checking…")
                else {
                    if (!r.wakeCountsKnown) Text("Wake-up counts need the helper app running; this list uses background data and starts only.", style = MaterialTheme.typography.bodySmall)
                    if (r.apps.isEmpty()) Text("Nothing stands out. Your apps are behaving.")
                    r.apps.forEach { a -> DrainRow(a, helper) { n -> note = n; check() } }
                }
                OutlinedButton(onClick = check, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Check again") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DrainRow(a: DrainApp, helper: HelperState, done: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(a.label, style = MaterialTheme.typography.titleSmall)
            Text("${a.advice.label}: ${if (a.wakeups > 0) "${a.wakeups} wake-ups, " else ""}${formatBytes(a.bgBytes)} in the background, ${a.starts} starts", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { PerfTools.openAppSettings(ctx, a.pkg) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Settings") }
        if (helper == HelperState.Ready) Button(onClick = {
            scope.launch(Dispatchers.Main) {
                val ok = withContext(Dispatchers.IO) { PeakTools.actOn(ctx, a) }
                done(if (ok) "${a.label}: done." else "${a.label}: Android did not accept it. ${ShizukuBridge.lastFailure}")
            }
        }, modifier = Modifier.heightIn(min = 44.dp)) { Text(a.advice.button) }
    }
}

/** What the last measured action changed: free memory and battery temperature, in real numbers. */
@Composable
fun ProofCard() {
    val ctx = LocalContext.current
    val p = PeakTools.lastProof(ctx)
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Before and after", style = MaterialTheme.typography.titleMedium)
            if (p == null) Text("Run Gentle memory release or Stop apps and the real change shows here.", style = MaterialTheme.typography.bodySmall)
            else {
                Text(p.first, style = MaterialTheme.typography.titleSmall)
                p.second.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text("Measured right after the action; Android refills memory on its own, so numbers drift.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Apex's own cost, measured on this phone. */
@Composable
fun FootprintCard() {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf<Footprint?>(null) }
    LaunchedEffect(Unit) { f = withContext(Dispatchers.IO) { PeakTools.footprint(ctx) } }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Apex's own footprint", style = MaterialTheme.typography.titleMedium)
            val x = f
            if (x == null) Text("Measuring…")
            else {
                Text("Memory now: ${formatBytes(x.memKb * 1024)}", style = MaterialTheme.typography.bodySmall)
                Text("Data used by Apex, last 7 days: ${formatBytes(x.dataBytes7d)} (ad lists and updates, plus shield traffic)", style = MaterialTheme.typography.bodySmall)
                Text("Apex's share of battery: see Android Settings > Battery > Apex Cleaner.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
