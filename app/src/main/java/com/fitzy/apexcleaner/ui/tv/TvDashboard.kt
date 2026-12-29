@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.fitzy.apexcleaner.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.NeededPermission
import com.fitzy.apexcleaner.ui.mobile.helperButton
import com.fitzy.apexcleaner.ui.mobile.helperExplain
import com.fitzy.apexcleaner.core.formatBytes
import com.fitzy.apexcleaner.ui.UiState
import com.fitzy.apexcleaner.ui.theme.Accent
import com.fitzy.apexcleaner.ui.theme.Bolt
import com.fitzy.apexcleaner.ui.theme.Crest
import com.fitzy.apexcleaner.ui.theme.levelColor

@Composable
fun TvDashboard(
    state: UiState,
    onClean: () -> Unit,
    onBoost: () -> Unit,
    onCool: () -> Unit,
    onToggleApp: (String) -> Unit,
    onDismiss: () -> Unit,
    onGrant: (NeededPermission) -> Unit,
    onHelper: () -> Unit,
    onShield: (Boolean) -> Unit,
    onRule: (String, com.fitzy.apexcleaner.net.Rule?) -> Unit,
    onNightClean: (Boolean) -> Unit,
    onEncryptedDns: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onLimiter: (Boolean) -> Unit,
    onClearLog: () -> Unit = {},
) {
    TvTheme {
        Surface(Modifier.fillMaxSize()) {
            val firstFocus = remember { FocusRequester() }
            var tab by rememberSaveable { mutableIntStateOf(0) }
            var blockedOnly by rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
            LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
            // 32 + the 16dp row inset lines everything up on the 48dp TV-safe edge.
            Column(Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Text("Apex Cleaner", Modifier.padding(start = TvInset), style = MaterialTheme.typography.displaySmall)
                    // Tabs switch instantly: plain conditional content, no animation (0 ms).
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.focusRestorer()) {
                        listOf("Home", "Shield", "Storage", "Speed", "Logs", "Settings").forEachIndexed { i, name -> TvTab(name, i == tab) { tab = i } }
                    }
                }
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
            ) {
                if (tab == 0) {
                    state.update?.let { u ->
                        item {
                            val appCtx = androidx.compose.ui.platform.LocalContext.current
                            TvPanel(onClick = { com.fitzy.apexcleaner.core.UpdateInstaller.start(appCtx, u) }, modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset)) {
                                Text(state.updateStatus ?: "New version ready (${u.tag}): press to install", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    state.message?.let { m ->
                        item {
                            TvPanel(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset)) {
                                Text(m, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = TvInset), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(48.dp)) {
                                state.health?.let { h ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                                        Reading("Storage free", h.storageFreePct, formatBytes(h.storageFreeBytes))
                                        Reading("Memory free", h.ramFreePct, if (h.lowRam) "Low" else "Healthy")
                                        Reading("Battery", h.batteryPct, "${"%.0f".format(h.batteryTempC)}°C", Bolt)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusRestorer()) {
                                    TvButton("Safe Clean", onClean, Modifier.focusRequester(firstFocus), main = true, figure = formatBytes((state.scan?.totalBytes ?: 0L) + state.otherCacheBytes))
                                    TvButton("1-Tap Boost", onBoost)
                                    TvButton("Cool Down", onCool)
                                }
                            }
                            state.health?.let { h -> Crest(h.storageFreePct, h.ramFreePct, h.batteryPct, Modifier.width(280.dp)) }
                        }
                    }
                    items(state.missing) { p ->
                        TvPanel(onClick = { onGrant(p) }, modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset)) {
                            Text("Allow ${p.title} (press to set up)", style = MaterialTheme.typography.titleMedium)
                            Text(p.why, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (state.helper != HelperState.Ready) {
                        item {
                            TvPanel(onClick = onHelper, modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset)) {
                                Text("Deeper clean: ${helperButton(state.helper)} (press)", style = MaterialTheme.typography.titleMedium)
                                Text(helperExplain(state.helper), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (tab == 1) {
                    item {
                        TvPanel(onClick = { onShield(!state.shieldOn) }, modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                                val full = if (state.shieldOn) 100 else 0
                                Crest(full, full, full, Modifier.width(120.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Ad & tracker shield: ${if (state.shieldOn) "ON" else "OFF"}", style = MaterialTheme.typography.titleLarge, color = if (state.shieldOn) Accent else Color.Unspecified)
                                    if (state.shieldOn) Text("%,d".format(state.blockedCount), style = MaterialTheme.typography.displayMedium)
                                    Text(if (state.shieldOn) "ads, trackers and TV spying lookups blocked. Banking and push alerts are never touched.${if (state.recentBlocked.isNotEmpty()) " Latest: " + state.recentBlocked.take(3).joinToString(", ") else ""}" else "Blocks ad, tracker and smart-TV spying lookups on this device.", style = MaterialTheme.typography.bodyMedium)
                                    Text("Press to switch", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    if (state.history.isNotEmpty()) {
                        item { TvHeading("Lookup history") }
                        item { TvNote("Press a name to switch: normal, always allow, always block.") }
                        item {
                            TvRow {
                                items(state.history.take(12), key = { it.domain }) { d ->
                                    val rule = state.rules[d.domain]
                                    TvPanel(
                                        onClick = {
                                            onRule(d.domain, when (rule) { null -> com.fitzy.apexcleaner.net.Rule.ALLOW; com.fitzy.apexcleaner.net.Rule.ALLOW -> com.fitzy.apexcleaner.net.Rule.DENY; com.fitzy.apexcleaner.net.Rule.DENY -> null })
                                        },
                                        modifier = Modifier.width(280.dp),
                                    ) {
                                        Text(d.domain, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                        Text(when (rule) { com.fitzy.apexcleaner.net.Rule.ALLOW -> "Always allowed"; com.fitzy.apexcleaner.net.Rule.DENY -> "Always blocked"; null -> if (d.blocked > 0) "Blocked ${d.blocked}x" else "Allowed ${d.allowed}x" }, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
                if (tab == 2) {
                    if (state.breakdown.isNotEmpty()) {
                        item { TvHeading("Biggest cache users") }
                        item {
                            TvRow {
                                items(state.breakdown, key = { it.pkg }) { a ->
                                    TvPanel(onClick = {}, modifier = Modifier.width(260.dp)) {
                                        Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                        Text(formatBytes(a.total), style = MaterialTheme.typography.headlineSmall)
                                        a.bytesByKind.entries.sortedByDescending { it.value }.take(3).forEach { (k, b) ->
                                            Text("${k.label}: ${formatBytes(b)}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.breakdown.isEmpty()) {
                        item { TvNote("Nothing to show yet. Turn on the deeper clean helper on Home to see which apps use the most cache.") }
                    }
                }
                if (tab == 3) {
                    tvPerfItems(state, onClean)
                }
                if (tab == 4) {
                    item {
                        TvRow {
                            item { StatCard("Show", if (blockedOnly) "Blocked only" else "Everything", "Press to switch", onClick = { blockedOnly = !blockedOnly }) }
                            item { StatCard("Clear log", "${state.history.size}", "Names remembered. Press to clear", onClick = onClearLog) }
                        }
                    }
                    item { TvNote("Press a name: normal, always allow, always block. Banking and push alerts stay protected.") }
                    val rows = com.fitzy.apexcleaner.net.LogView.filter(state.history, "", blockedOnly, state.rules).take(40)
                    if (rows.isEmpty()) item { TvNote(if (state.history.isEmpty()) "Nothing yet. Turn the shield on and use the TV." else "No blocked names yet.") }
                    items(rows, key = { it.domain }) { d ->
                        val rule = state.rules[d.domain]
                        TvPanel(
                            onClick = { onRule(d.domain, when (rule) { null -> com.fitzy.apexcleaner.net.Rule.ALLOW; com.fitzy.apexcleaner.net.Rule.ALLOW -> com.fitzy.apexcleaner.net.Rule.DENY; com.fitzy.apexcleaner.net.Rule.DENY -> null }) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = TvInset),
                        ) {
                            Text(d.domain, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(when (rule) { com.fitzy.apexcleaner.net.Rule.ALLOW -> "Always allowed by you"; com.fitzy.apexcleaner.net.Rule.DENY -> "Always blocked by you"; null -> if (d.blocked > 0) "Blocked (${com.fitzy.apexcleaner.net.LogView.category(d.domain)}) ${d.blocked}x" else "Allowed ${d.allowed}x" }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (tab == 5) {
                    item { TvHeading("Settings") }
                    item {
                        TvRow {
                            item { StatCard("Night clean 3 AM", if (state.nightClean) "ON" else "OFF", "Charging, idle only", onClick = { onNightClean(!state.nightClean) }) }
                            item { StatCard("Streaming priority", if (state.limiter) (if (state.limiting) "ACTIVE" else "ON") else "OFF", "Other apps slow down while you stream", onClick = { onLimiter(!state.limiter) }) }
                            item {
                                val c = androidx.compose.ui.platform.LocalContext.current
                                var fb by remember { androidx.compose.runtime.mutableStateOf(com.fitzy.apexcleaner.core.AppSettings.foregroundBoost(c)) }
                                StatCard("Foreground boost", if (fb) "ON" else "OFF", "App on screen gets first call", onClick = { fb = !fb; com.fitzy.apexcleaner.core.AppSettings.setForegroundBoost(c, fb) })
                            }
                            item {
                                val c = androidx.compose.ui.platform.LocalContext.current
                                var np by remember { androidx.compose.runtime.mutableStateOf(com.fitzy.apexcleaner.core.AppSettings.nightPause(c)) }
                                StatCard("Night data pause", if (np) "ON" else "OFF", "Background apps wait while screen is off", onClick = { np = !np; com.fitzy.apexcleaner.core.AppSettings.setNightPause(c, np) })
                            }
                        item { StatCard("Encrypted DNS", if (state.encryptedDns) "ON" else "OFF", "Private lookups", onClick = { onEncryptedDns(!state.encryptedDns) }) }
                            item {
                                val c = androidx.compose.ui.platform.LocalContext.current
                                var rd by remember { androidx.compose.runtime.mutableStateOf(com.fitzy.apexcleaner.core.AppSettings.routerDns(c)) }
                                StatCard("Fastest lookups", if (rd) "ON" else "OFF", "Uses your network's server first", onClick = { rd = !rd; com.fitzy.apexcleaner.core.AppSettings.setRouterDns(c, rd) })
                            }
                            item {
                                val vc = androidx.compose.ui.platform.LocalContext.current
                                val u = state.update
                                StatCard("Version", state.version, if (u != null) (state.updateStatus ?: "Press to install ${u.tag}") else "Press to check for updates",
                                    onClick = { if (u != null) com.fitzy.apexcleaner.core.UpdateInstaller.start(vc, u) else onCheckUpdate() })
                            }
                        }
                    }
                    item { TvHeading("Voice typing") }
                    item {
                        val c = androidx.compose.ui.platform.LocalContext.current
                        val v = com.fitzy.apexcleaner.ui.mobile.rememberVoiceSetup()
                        var picking by remember { androidx.compose.runtime.mutableStateOf(false) }
                        TvRow {
                            item { StatCard("Voice typing", if (v.on) "ON" else "OFF", v.missing ?: "Press the talk button, speak, press again", onClick = { if (v.missing != null) v.fix() else v.toggle() }) }
                            item {
                                StatCard("Talk button", if (picking) "Press it now" else if (com.fitzy.apexcleaner.core.AppSettings.voiceButton(c) == 0) "Microphone" else "Custom",
                                    "Press here, then the button to use. If the mic opens the Assistant, pick another.",
                                    onClick = {
                                        picking = !picking
                                        com.fitzy.apexcleaner.core.AppSettings.setVoiceLearnUntil(c, if (picking) System.currentTimeMillis() + 15_000 else 0)
                                        if (!picking) com.fitzy.apexcleaner.core.AppSettings.setVoiceButton(c, 0)
                                    })
                            }
                        }
                        LaunchedEffect(picking) { if (picking) { kotlinx.coroutines.delay(15_000); picking = false } }
                    }
                    item { TvHeading("Protected apps (press to toggle)") }
                    item {
                        TvRow {
                            items(state.apps, key = { it.pkg }) { app ->
                                TvPanel(
                                    onClick = { if (!app.automatic) onToggleApp(app.pkg) },
                                    modifier = Modifier.width(220.dp),
                                ) {
                                    Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        when {
                                            app.banking -> "Banking app: skips shield"
                                            app.automatic -> "Auto-protected"
                                            app.protectedByUser -> "Protected"
                                            else -> "Not protected"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun Reading(label: String, pct: Int, sub: String, good: Color = Accent) {
    Column {
        Text("$pct%", style = MaterialTheme.typography.displayMedium, color = levelColor(pct, good))
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(sub, style = MaterialTheme.typography.bodyMedium)
    }
}
