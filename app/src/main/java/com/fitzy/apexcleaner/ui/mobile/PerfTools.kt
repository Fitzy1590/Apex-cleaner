package com.fitzy.apexcleaner.ui.mobile

import com.fitzy.apexcleaner.ui.theme.ApexCard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import com.fitzy.apexcleaner.ui.theme.ApexSwitch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fitzy.apexcleaner.core.AppLite
import com.fitzy.apexcleaner.core.AppSettings
import com.fitzy.apexcleaner.core.DebloatRules
import com.fitzy.apexcleaner.core.DebloatTools
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.HungryApp
import com.fitzy.apexcleaner.core.InstantMode
import com.fitzy.apexcleaner.core.PerfRules
import com.fitzy.apexcleaner.core.PerfTools
import com.fitzy.apexcleaner.core.ShizukuBridge
import com.fitzy.apexcleaner.core.StorageLevel
import com.fitzy.apexcleaner.core.formatBytes
import com.fitzy.apexcleaner.ui.theme.Accent
import com.fitzy.apexcleaner.ui.theme.Bad
import com.fitzy.apexcleaner.ui.theme.Warn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A) Storage Health Guard: a simple meter. The low-space alert itself already exists (Notifications). */
@Composable
fun StorageGuardCard(freePct: Int, freeBytes: Long, busy: Boolean, onClean: () -> Unit) {
    val level = PerfRules.storageLevel(freePct)
    val tint = when (level) { StorageLevel.Good -> Accent; StorageLevel.Low -> Warn; StorageLevel.Critical -> Bad }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Storage health", style = MaterialTheme.typography.titleMedium)
            Text("$freePct% free (${formatBytes(freeBytes)})", style = MaterialTheme.typography.headlineSmall, color = tint)
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x33808080), RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth((freePct.coerceIn(0, 100)) / 100f).height(8.dp).background(tint, RoundedCornerShape(4.dp)))
            }
            Text(PerfRules.storageMessage(level), style = MaterialTheme.typography.bodySmall)
            if (level != StorageLevel.Good) {
                Button(onClick = onClean, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Free up space") }
            }
        }
    }
}

@Composable
private fun UsageAccessButton() {
    val ctx = LocalContext.current
    Button(onClick = { PerfTools.openUsageAccess(ctx) }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Allow usage access") }
}

/** B) Sleepy Apps: apps unused for 30+ days drop to Android's "rarely used" level. Nothing is closed. */
@Composable
fun SleepyAppsCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage = PerfTools.usageGranted(ctx)
    var apps by remember { mutableStateOf<List<AppLite>?>(null) }
    var sleeping by remember { mutableIntStateOf(PerfTools.sleepingCount(ctx)) }
    var note by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(AppSettings.sleepLevel(ctx)) }
    var auto by remember { mutableStateOf(AppSettings.autoSleep(ctx)) }
    LaunchedEffect(usage) {
        if (usage) apps = withContext(Dispatchers.IO) {
            PerfRules.sleepy(PerfTools.installedApps(ctx, false), PerfTools.protectedSet(ctx), System.currentTimeMillis())
        }
    }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sleepy apps", style = MaterialTheme.typography.titleMedium)
            Text("Apps you have not opened in 30+ days are set to Android's \"rarely used\" level, so they stop waking the phone. Nothing is closed. Alarm, clock and timer apps, widgets, media, banking and your protected apps are always skipped. Some alerts from those apps may arrive later.", style = MaterialTheme.typography.bodySmall)
            if (!usage) {
                UsageAccessButton()
            } else if (helper != HelperState.Ready) {
                Text("Needs the helper app running (see Storage tab).", style = MaterialTheme.typography.bodySmall)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = level == "rare", onClick = { level = "rare"; AppSettings.setSleepLevel(ctx, "rare") }, label = { Text("Gentle") }, modifier = Modifier.heightIn(min = 44.dp))
                    FilterChip(selected = level == "restricted", onClick = { level = "restricted"; AppSettings.setSleepLevel(ctx, "restricted") }, label = { Text("Deep") }, modifier = Modifier.heightIn(min = 44.dp))
                }
                Text(if (level == "restricted") "Deep: Android stops these apps running jobs or alarms in the background until you open them. Frees the most memory over time. Their alerts may stop until opened. Wake puts them back." else "Gentle: Android lets these apps run less often. Alerts may arrive a little later.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sleep automatically every week", style = MaterialTheme.typography.titleSmall)
                        Text("Only while charging and idle. Same safety rules.", style = MaterialTheme.typography.bodySmall)
                    }
                    ApexSwitch(checked = auto, onCheckedChange = { auto = it; AppSettings.setAutoSleep(ctx, it); com.fitzy.apexcleaner.core.PowerPolicy.setAutoSleep(ctx, it) })
                }
                val list = apps
                if (list == null) Text("Checking…")
                else {
                    list.take(6).forEach { a -> Text("${a.label}: ${PerfRules.idleDays(a, System.currentTimeMillis())} days unused", style = MaterialTheme.typography.bodyMedium) }
                    if (list.size > 6) Text("and ${list.size - 6} more", style = MaterialTheme.typography.bodySmall)
                    if (list.isEmpty()) Text("No apps qualify right now.")
                    else Button(onClick = {
                        working = true; note = "Working. This can take a minute or two for many apps."
                        scope.launch(Dispatchers.Main) {
                            val n = withContext(Dispatchers.IO) { PerfTools.sleep(ctx, list.map { it.pkg }, level) }
                            sleeping = PerfTools.sleepingCount(ctx); working = false
                            note = if (n < 0) "Could not put apps to sleep. ${ShizukuBridge.lastFailure} Nothing was changed." else "$n of ${list.size} app(s) put to sleep. ${PerfTools.lastSleepReport}"
                        }
                    }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Working…" else if (level == "restricted") "Put ${list.size} apps into deep sleep" else "Put ${list.size} apps to sleep") }
                }
                if (sleeping > 0) OutlinedButton(onClick = {
                    working = true
                    scope.launch(Dispatchers.Main) {
                        val n = withContext(Dispatchers.IO) { PerfTools.wake(ctx) }
                        sleeping = PerfTools.sleepingCount(ctx); working = false
                        note = if (n < 0) "Could not wake apps. ${ShizukuBridge.lastFailure} Nothing was changed." else "$n app(s) woken up."
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Wake $sleeping sleeping apps") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Debloater: scans preinstalled system apps and turns off only the explicit safe list (Android's own "turn off", undoable). */
@Composable
fun DebloatCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<DebloatTools.Item>?>(null) }
    var working by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var offCount by remember { mutableIntStateOf(DebloatTools.turnedOff(ctx).size) }
    fun rescan() = scope.launch(Dispatchers.Main) { items = withContext(Dispatchers.IO) { DebloatTools.scan(ctx) } }

    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Debloater", style = MaterialTheme.typography.titleMedium)
            Text("Scans the apps that came with your phone. Only a short list of known extras (for example Facebook and Netflix preinstalls) can be turned off. Turning off hides the app; nothing is uninstalled and \"Turn back on\" undoes it. Calls, messages, keyboard, launcher, clock, alarms, push and anything protected are never offered.", style = MaterialTheme.typography.bodySmall)
            val list = items
            if (list == null) {
                Button(onClick = { rescan() }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Scan phone apps") }
            } else {
                val safe = list.filter { it.verdict == DebloatRules.Verdict.SAFE && !it.off }
                Text("${safe.size} safe to turn off · ${list.count { it.verdict == DebloatRules.Verdict.CHECK }} to check first (not offered) · ${list.count { it.verdict == DebloatRules.Verdict.KEEP }} keep on", style = MaterialTheme.typography.bodyMedium)
                list.filter { it.verdict == DebloatRules.Verdict.SAFE }.take(8).forEach { i ->
                    Text("${i.label}${if (i.off) " (already off)" else ""}: ${i.reason}", style = MaterialTheme.typography.bodySmall)
                }
                if (safe.isNotEmpty()) {
                    if (helper != HelperState.Ready) Text("Turning off needs the helper app running (see Storage tab).", style = MaterialTheme.typography.bodySmall)
                    else Button(onClick = { confirm = true }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Working…" else "Turn off ${safe.size} safe app(s)") }
                }
                if (offCount > 0) OutlinedButton(onClick = {
                    working = true
                    scope.launch(Dispatchers.Main) {
                        val n = withContext(Dispatchers.IO) { DebloatTools.turnBackOn(ctx) }
                        offCount = DebloatTools.turnedOff(ctx).size; working = false
                        note = if (n < 0) "Could not turn apps back on. ${ShizukuBridge.lastFailure}" else "$n app(s) turned back on."
                        rescan()
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Turn back on $offCount app(s)") }
                TextButton(onClick = { rescan() }, enabled = !working) { Text("Scan again") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) {
        val safe = items.orEmpty().filter { it.verdict == DebloatRules.Verdict.SAFE && !it.off }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Turn off ${safe.size} app(s)?") },
            text = { Text("These apps will be switched off until you turn them back on here. Nothing is uninstalled. Continue?") },
            confirmButton = { TextButton(onClick = {
                confirm = false; working = true
                scope.launch(Dispatchers.Main) {
                    val n = withContext(Dispatchers.IO) { DebloatTools.turnOff(ctx, safe.map { it.pkg }) }
                    offCount = DebloatTools.turnedOff(ctx).size; working = false
                    note = if (n < 0) "Could not turn apps off. ${ShizukuBridge.lastFailure} Nothing was changed." else "$n of ${safe.size} app(s) turned off. Each one was checked."
                    rescan()
                }
            }) { Text("Turn off") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** Stop apps: Android's "Force stop" on every app you have not protected, plus a switch-off for background auto-start. Needs the helper. */
@Composable
fun StopAppsCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppLite>?>(null) }
    var blocked by remember { mutableIntStateOf(PerfTools.autoStartBlockedCount(ctx)) }
    var note by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }
    LaunchedEffect(helper) { apps = withContext(Dispatchers.IO) { PerfTools.stoppable(ctx) } }
    val list = apps.orEmpty()
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Stop apps", style = MaterialTheme.typography.titleMedium)
            Text("Stops every app you installed that is running in the background, using Android's own Force stop. Apps in your Protected apps list below are never touched, and neither are alarm, clock and timer apps, keyboards, launchers, widgets, media, banking and the helper. Stopped apps start again when you open them.", style = MaterialTheme.typography.bodySmall)
            if (helper != HelperState.Ready) {
                Text("Needs the helper app running (see Storage tab).", style = MaterialTheme.typography.bodySmall)
            } else {
                Text(if (apps == null) "Checking…" else "${list.size} apps would be stopped. Switch on an app in Protected apps to keep it running.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { ask = "stop" }, enabled = !working && list.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Working…" else "Stop all ${list.size} apps now") }
                Text("Stop apps starting by themselves: tells Android not to let these apps run or launch in the background (it is Android's \"Restricted\" battery setting). Chat and email alerts from them may arrive late, so protect those apps first.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { ask = "block" }, enabled = !working && list.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Stop ${list.size} apps from auto-starting") }
                if (blocked > 0) OutlinedButton(onClick = {
                    working = true
                    scope.launch(Dispatchers.Main) {
                        val n = withContext(Dispatchers.IO) { PerfTools.allowAutoStart(ctx) }
                        blocked = PerfTools.autoStartBlockedCount(ctx); working = false
                        note = if (n < 0) "Could not undo. ${ShizukuBridge.lastFailure} Nothing was changed." else "$n app(s) can start in the background again."
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Let $blocked apps auto-start again") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (ask.isNotEmpty()) {
        val stop = ask == "stop"
        AlertDialog(
            onDismissRequest = { ask = "" },
            title = { Text(if (stop) "Stop ${list.size} apps?" else "Block auto-start for ${list.size} apps?") },
            text = { Text(if (stop) "They close now and start again when you open them. Unsaved work in them is lost. Protected apps stay running." else "They will not run or start in the background until you tap \"Let apps auto-start again\". Protected apps are skipped.") },
            confirmButton = {
                TextButton(onClick = {
                    ask = ""; working = true; note = "Working. This can take a minute or two for many apps."
                    scope.launch(Dispatchers.Main) {
                        val n = withContext(Dispatchers.IO) { if (stop) PerfTools.stopAll(ctx, list.map { it.pkg }) else PerfTools.blockAutoStart(ctx, list.map { it.pkg }) }
                        blocked = PerfTools.autoStartBlockedCount(ctx); working = false
                        note = if (n < 0) "Could not finish. ${ShizukuBridge.lastFailure} Nothing was changed." else if (stop) "$n app(s) stopped" + (PerfTools.lastStopTried - n).let { if (it > 0) ", $it started again at once or were refused by Android" + (if (PerfTools.lastStopWhy.isNotEmpty()) " (${PerfTools.lastStopWhy})" else "") + ". Use \"Stop apps from auto-starting\" to keep those down." else "." } else "$n app(s) can no longer start themselves. The rest were already blocked or Android refused them."
                    }
                }, modifier = Modifier.heightIn(min = 44.dp)) { Text(if (stop) "Stop them" else "Block auto-start") }
            },
            dismissButton = { TextButton(onClick = { ask = "" }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Cancel") } },
        )
    }
}

/** C) Smoothness levels: Normal, Snappy (half-length animations) or Instant (none). Needs the helper. */
@Composable
fun SmoothnessCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf(AppSettings.smoothLevel(ctx)) }
    var note by remember { mutableStateOf("") }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Smoothness", style = MaterialTheme.typography.titleMedium)
            Text("Changes how long slides and fades take, so apps feel quicker. Needs the helper app running. Your old speeds are saved and restored with Normal. Clocks and alarms are not touched.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("normal" to "Normal", "snappy" to "Snappy", "instant" to "Instant").forEach { (key, label) ->
                    val pick = {
                        scope.launch(Dispatchers.Main) {
                            val ok = withContext(Dispatchers.IO) { InstantMode.setLevel(ctx, key) }
                            if (ok) { level = key; note = "" } else note = "Could not change it: start the helper app and allow it first."
                        }
                        Unit
                    }
                    val m = Modifier.weight(1f).heightIn(min = 44.dp)
                    if (level == key) Button(onClick = pick, modifier = m) { Text(label) } else OutlinedButton(onClick = pick, modifier = m) { Text(label) }
                }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** D) Hungry apps report: read only. Each row opens Android's own settings for that app. */
@Composable
fun HungryAppsCard() {
    val ctx = LocalContext.current
    val usage = PerfTools.usageGranted(ctx)
    var list by remember { mutableStateOf<List<HungryApp>?>(null) }
    LaunchedEffect(usage) { if (usage) list = withContext(Dispatchers.IO) { PerfTools.hungry(ctx) } }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hungry apps, last 7 days", style = MaterialTheme.typography.titleMedium)
            Text("Apps that used data or started background services while you were not using them. Apex never limits anything here: tap Settings to decide in Android.", style = MaterialTheme.typography.bodySmall)
            if (!usage) UsageAccessButton()
            else {
                val l = list
                if (l == null) Text("Checking…")
                else if (l.isEmpty()) Text("Nothing stands out. Your apps are behaving.")
                else l.forEach { a ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleSmall)
                            Text("${formatBytes(a.backgroundBytes)} in the background, ${a.serviceStarts} background starts: ${PerfRules.hungryLevel(a.backgroundBytes)}", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { PerfTools.openAppSettings(ctx, a.pkg) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Settings") }
                    }
                }
            }
        }
    }
}

/** E) Forgotten apps finder: unused 60+ days, biggest first. You confirm every removal in Android's own screen. */
@Composable
fun ForgottenAppsCard() {
    val ctx = LocalContext.current
    val usage = PerfTools.usageGranted(ctx)
    var list by remember { mutableStateOf<List<AppLite>?>(null) }
    LaunchedEffect(usage) {
        if (usage) list = withContext(Dispatchers.IO) {
            PerfRules.forgotten(PerfTools.installedApps(ctx, true), PerfTools.protectedSet(ctx), System.currentTimeMillis())
        }
    }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Apps you forgot", style = MaterialTheme.typography.titleMedium)
            Text("Not opened in 60+ days, biggest first. Nothing is removed until you confirm it in Android.", style = MaterialTheme.typography.bodySmall)
            if (!usage) UsageAccessButton()
            else {
                val l = list
                if (l == null) Text("Checking…")
                else if (l.isEmpty()) Text("No forgotten apps found.")
                else l.take(8).forEach { a ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleSmall)
                            Text("${PerfRules.idleDays(a, System.currentTimeMillis())} days unused, ${formatBytes(a.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { PerfTools.askRemove(ctx, a.pkg) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Remove") }
                    }
                }
            }
        }
    }
}

/** Biggest files on internal storage (not the SD card). You tick files, confirm, and only then are they deleted. */
@Composable
fun LargestFilesCard(filesAccess: Boolean, onGrantFiles: () -> Unit) {
    val scope = rememberCoroutineScope()
    val root = remember { android.os.Environment.getExternalStorageDirectory() }
    var files by remember { mutableStateOf<List<com.fitzy.apexcleaner.core.BigFile>?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PerfRules.FileFilter.All) }
    val shown = remember(files, filter) { files?.let { PerfRules.filterBig(it, filter, root.path, System.currentTimeMillis()).take(com.fitzy.apexcleaner.core.LargestFiles.DEFAULT_LIMIT) } }
    val chosen = shown.orEmpty().filter { it.path in picked }
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete ${chosen.size} file(s)?") },
        text = { Text("This frees ${formatBytes(chosen.sumOf { it.sizeBytes })} and cannot be undone. Files are removed for good, not moved to a bin.\n\n" + chosen.take(5).joinToString("\n") { it.name } + if (chosen.size > 5) "\nand ${chosen.size - 5} more" else "") },
        confirmButton = {
            Button(onClick = {
                confirm = false; scanning = true
                scope.launch(Dispatchers.Main) {
                    val (n, bytes) = withContext(Dispatchers.IO) { com.fitzy.apexcleaner.core.LargestFiles.delete(root, chosen) }
                    note = "Deleted $n file(s), freed ${formatBytes(bytes)}." + if (n < chosen.size) " ${chosen.size - n} could not be removed." else ""
                    files = withContext(Dispatchers.IO) { com.fitzy.apexcleaner.core.LargestFiles.scan(root, limit = 300) }
                    picked = emptySet(); scanning = false
                }
            }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Bad), modifier = Modifier.heightIn(min = 44.dp)) { Text("Delete") }
        },
        dismissButton = { OutlinedButton(onClick = { confirm = false }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Keep them") } },
    )
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Largest files", style = MaterialTheme.typography.titleMedium)
            Text("Finds the biggest files in your phone's own storage (not the SD card), over 20 MB. You choose what goes. Nothing is deleted until you confirm. App settings, logins, chat backups and other apps' private folders are never listed.", style = MaterialTheme.typography.bodySmall)
            if (!filesAccess) {
                Button(onClick = onGrantFiles, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Allow file access to scan") }
            } else {
                Button(onClick = {
                    scanning = true; note = ""
                    scope.launch(Dispatchers.Main) { files = withContext(Dispatchers.IO) { com.fitzy.apexcleaner.core.LargestFiles.scan(root, limit = 300) }; picked = emptySet(); scanning = false }
                }, enabled = !scanning, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (scanning) "Working…" else if (files == null) "Scan for big files" else "Scan again") }
                if (files != null) Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PerfRules.FileFilter.All to "All", PerfRules.FileFilter.Videos to "Videos", PerfRules.FileFilter.Downloads to "Downloads", PerfRules.FileFilter.Old to "Old (1 year+)").forEach { (f, label) ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(label) }, modifier = Modifier.heightIn(min = 44.dp))
                    }
                }
                val l = shown
                if (l != null && l.isEmpty()) Text("No matching files over 20 MB.")
                l?.forEach { f ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { picked = if (f.path in picked) picked - f.path else picked + f.path }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = f.path in picked, onCheckedChange = { picked = if (it) picked + f.path else picked - f.path })
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(f.folder.removePrefix(root.path).ifEmpty { "/" } + " · " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(f.modifiedMs)), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text(formatBytes(f.sizeBytes), fontFamily = com.fitzy.apexcleaner.ui.theme.NumberFont, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (chosen.isNotEmpty()) Button(onClick = { confirm = true }, enabled = !scanning, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Delete ${chosen.size} selected (${formatBytes(chosen.sumOf { it.sizeBytes })})") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}


/** Read-only: which apps hold the most memory right now. Apex never closes anything; you decide on Android's own app page. */
@Composable
fun MemoryHogsCard(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var hogs by remember { mutableStateOf<List<com.fitzy.apexcleaner.core.HogApp>?>(null) }
    var working by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Memory hogs right now", style = MaterialTheme.typography.titleMedium)
            Text("The apps holding the most memory at this moment. Apex never closes anything: tap Open to decide in Android's own app page.", style = MaterialTheme.typography.bodySmall)
            if (helper != HelperState.Ready) Text("Needs the helper app running (see Storage tab).", style = MaterialTheme.typography.bodySmall)
            else {
                Button(onClick = {
                    working = true; note = ""
                    scope.launch(Dispatchers.Main) {
                        hogs = withContext(Dispatchers.IO) { PerfTools.memoryHogs(ctx) }
                        working = false
                        if (hogs == null) note = "Could not read memory use. ${ShizukuBridge.lastFailure}"
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Checking…" else if (hogs == null) "Check memory use" else "Check again") }
                hogs?.forEach { h ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.label, style = MaterialTheme.typography.titleSmall)
                            Text(formatBytes(h.kb * 1024), style = MaterialTheme.typography.bodySmall, fontFamily = com.fitzy.apexcleaner.ui.theme.NumberFont)
                        }
                        OutlinedButton(onClick = { PerfTools.openAppSettings(ctx, h.pkg) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Open") }
                    }
                }
                if (hogs?.isEmpty() == true) Text("No big user apps are running.")
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}
