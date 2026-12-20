@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.fitzy.apexcleaner.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.fitzy.apexcleaner.core.AppLite
import com.fitzy.apexcleaner.core.AppSettings
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.HungryApp
import com.fitzy.apexcleaner.core.InstantMode
import com.fitzy.apexcleaner.core.DrainReport
import com.fitzy.apexcleaner.core.ModeRules
import com.fitzy.apexcleaner.core.PeakTools
import com.fitzy.apexcleaner.core.PerfRules
import com.fitzy.apexcleaner.core.PerfTools
import com.fitzy.apexcleaner.core.StorageLevel
import com.fitzy.apexcleaner.core.formatBytes
import com.fitzy.apexcleaner.ui.UiState
import com.fitzy.apexcleaner.ui.focusFeedback
import com.fitzy.apexcleaner.ui.theme.TvAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PerfBorder = Border(BorderStroke(3.dp, TvAccent), shape = RoundedCornerShape(12.dp))
private const val PerfScale = 1.05f

/** "Speed" tab: the five performance tools, every card pressable with the remote. */
fun LazyListScope.tvPerfItems(state: UiState, onClean: () -> Unit) {
    item { Text("Speed tools (press a card)", style = MaterialTheme.typography.titleLarge) }
    state.health?.let { h ->
        item {
            val level = PerfRules.storageLevel(h.storageFreePct)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
                item {
                    PerfCard("Storage health", "${h.storageFreePct}% free", if (level == StorageLevel.Good) PerfRules.storageMessage(level) else "Press to free up space") {
                        if (level != StorageLevel.Good && !state.busy) onClean()
                    }
                }
            }
        }
    }
    item { TvModes() }
    item { TvSmoothness() }
    item { TvMemoryRelease(state.helper) }
    item { TvProof() }
    item { TvSleepy(state.helper) }
    item { TvHungry() }
    item { TvDrain(state.helper) }
    item { TvForgotten() }
}

@Composable
private fun PerfCard(title: String, value: String, sub: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.width(260.dp).focusFeedback(),
        scale = CardDefaults.scale(focusedScale = PerfScale),
        border = CardDefaults.border(focusedBorder = PerfBorder),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
        }
    }
}

@Composable
private fun UsageCard() {
    val ctx = LocalContext.current
    PerfCard("Usage access", "Needed", "Press to allow. If nothing opens, this TV has no usage access screen.") { PerfTools.openUsageAccess(ctx) }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun TvSmoothness() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf(AppSettings.smoothLevel(ctx)) }
    var note by remember { mutableStateOf("Needs the helper app running. Normal restores your old speeds.") }
    Section("Smoothness") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            items(listOf("normal" to "Normal", "snappy" to "Snappy", "instant" to "Instant")) { (key, label) ->
                PerfCard(label, if (level == key) "ON" else "OFF", when (key) { "snappy" -> "Animations twice as fast"; "instant" -> "No animations"; else -> "Android default" }) {
                    scope.launch(Dispatchers.Main) {
                        val ok = withContext(Dispatchers.IO) { InstantMode.setLevel(ctx, key) }
                        if (ok) { level = key; note = "Done." } else note = "Could not change it: start the helper app and allow it first."
                    }
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TvSleepy(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage = PerfTools.usageGranted(ctx)
    var apps by remember { mutableStateOf<List<AppLite>?>(null) }
    var sleeping by remember { mutableIntStateOf(PerfTools.sleepingCount(ctx)) }
    var note by remember { mutableStateOf("Apps unused for 30+ days drop to Android's rarely-used level. Nothing is closed.") }
    LaunchedEffect(usage) {
        if (usage) apps = withContext(Dispatchers.IO) { PerfRules.sleepy(PerfTools.installedApps(ctx, false), PerfTools.protectedSet(ctx), System.currentTimeMillis()) }
    }
    Section("Sleepy apps") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            if (!usage) item { UsageCard() }
            else if (helper != HelperState.Ready) item { PerfCard("Sleepy apps", "Helper needed", "Start the helper app first") {} }
            else {
                val list = apps
                item {
                    PerfCard("Put to sleep", if (list == null) "…" else "${list.size} apps", "Press to put them to sleep") {
                        if (!list.isNullOrEmpty()) scope.launch(Dispatchers.Main) {
                            val n = withContext(Dispatchers.IO) { PerfTools.sleep(ctx, list.map { it.pkg }) }
                            sleeping = PerfTools.sleepingCount(ctx)
                            note = if (n < 0) "The helper did not answer. Nothing was changed." else "$n app(s) put to sleep."
                        }
                    }
                }
                if (sleeping > 0) item {
                    PerfCard("Wake up", "$sleeping asleep", "Press to put them back") {
                        scope.launch(Dispatchers.Main) {
                            val n = withContext(Dispatchers.IO) { PerfTools.wake(ctx) }
                            sleeping = PerfTools.sleepingCount(ctx)
                            note = if (n < 0) "The helper did not answer. Nothing was changed." else "$n app(s) woken up."
                        }
                    }
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TvHungry() {
    val ctx = LocalContext.current
    val usage = PerfTools.usageGranted(ctx)
    var list by remember { mutableStateOf<List<HungryApp>?>(null) }
    LaunchedEffect(usage) { if (usage) list = withContext(Dispatchers.IO) { PerfTools.hungry(ctx) } }
    Section("Hungry apps, last 7 days (press to open its settings)") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            val l = list
            if (!usage) item { UsageCard() }
            else if (l == null) item { PerfCard("Checking…", "", "") {} }
            else if (l.isEmpty()) item { PerfCard("All quiet", "Nothing stands out", "Your apps are behaving") {} }
            else items(l, key = { it.pkg }) { a ->
                PerfCard(a.label, formatBytes(a.backgroundBytes), "${PerfRules.hungryLevel(a.backgroundBytes)}, ${a.serviceStarts} background starts") { PerfTools.openAppSettings(ctx, a.pkg) }
            }
        }
    }
}

@Composable
private fun TvForgotten() {
    val ctx = LocalContext.current
    val usage = PerfTools.usageGranted(ctx)
    var list by remember { mutableStateOf<List<AppLite>?>(null) }
    LaunchedEffect(usage) {
        if (usage) list = withContext(Dispatchers.IO) { PerfRules.forgotten(PerfTools.installedApps(ctx, true), PerfTools.protectedSet(ctx), System.currentTimeMillis()) }
    }
    Section("Apps you forgot, 60+ days (press to remove; Android asks you to confirm)") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            val l = list
            if (!usage) item { UsageCard() }
            else if (l == null) item { PerfCard("Checking…", "", "") {} }
            else if (l.isEmpty()) item { PerfCard("None found", "", "No forgotten apps") {} }
            else items(l.take(8), key = { it.pkg }) { a ->
                PerfCard(a.label, formatBytes(a.sizeBytes), "${PerfRules.idleDays(a, System.currentTimeMillis())} days unused") { PerfTools.askRemove(ctx, a.pkg) }
            }
        }
    }
}

@Composable
private fun TvModes() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(PeakTools.activeMode(ctx)) }
    var note by remember { mutableStateOf("One press sets several existing switches. Off puts your earlier settings back.") }
    Section("Modes") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            items(ModeRules.modes + "off") { m ->
                PerfCard(ModeRules.label(m), if (active == m || (m == "off" && active.isEmpty())) "ON" else "OFF", ModeRules.blurb(m).ifEmpty { "Back to your own settings" }) {
                    scope.launch(Dispatchers.Main) { note = withContext(Dispatchers.IO) { PeakTools.applyMode(ctx, m) }; active = PeakTools.activeMode(ctx) }
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TvMemoryRelease(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("Asks the biggest apps to hand back spare memory. Nothing is closed.") }
    Section("Gentle memory release") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            item {
                if (helper != HelperState.Ready) PerfCard("Gentle release", "Helper needed", "Start the helper app first") {}
                else PerfCard("Gentle release", "Press", "Ask apps to tidy up") {
                    scope.launch(Dispatchers.Main) {
                        note = "Asking…"
                        val r = withContext(Dispatchers.IO) { PeakTools.releaseMemory(ctx) }
                        note = if (r == null) "The helper did not answer. Nothing was changed." else "${r.accepted} of ${r.tried} apps accepted." + (if (r.accepted < r.tried && r.why.isNotEmpty()) " Android said: ${r.why}" else "")
                    }
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TvProof() {
    val ctx = LocalContext.current
    val p = PeakTools.lastProof(ctx)
    Section("Before and after") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            if (p == null) item { PerfCard("No result yet", "", "Run Gentle release or Stop apps first") {} }
            else items(p.second) { PerfCard(p.first, "", it) {} }
        }
    }
}

@Composable
private fun TvDrain(helper: HelperState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage = PerfTools.usageGranted(ctx)
    var report by remember { mutableStateOf<DrainReport?>(null) }
    var note by remember { mutableStateOf("Press an app to sleep or restrict it (needs the helper). Undo from Sleepy apps.") }
    LaunchedEffect(usage) { if (usage) report = withContext(Dispatchers.IO) { PeakTools.drain(ctx) } }
    Section("Battery drain detective") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
            val r = report
            if (!usage) item { UsageCard() }
            else if (r == null) item { PerfCard("Checking…", "", "") {} }
            else if (r.apps.isEmpty()) item { PerfCard("All quiet", "Nothing stands out", "Your apps are behaving") {} }
            else items(r.apps, key = { it.pkg }) { a ->
                PerfCard(a.label, a.advice.button, "${if (a.wakeups > 0) "${a.wakeups} wake-ups, " else ""}${formatBytes(a.bgBytes)} in background") {
                    if (helper == HelperState.Ready) scope.launch(Dispatchers.Main) {
                        val ok = withContext(Dispatchers.IO) { PeakTools.actOn(ctx, a) }
                        note = if (ok) "${a.label}: done." else "${a.label}: Android did not accept it."
                    } else note = "Start the helper app first."
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}
