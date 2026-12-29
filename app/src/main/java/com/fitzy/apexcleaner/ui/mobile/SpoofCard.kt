package com.fitzy.apexcleaner.ui.mobile

import androidx.compose.material3.MaterialTheme
import com.fitzy.apexcleaner.ui.theme.ApexCard
import com.fitzy.apexcleaner.ui.theme.QuietButton
import com.fitzy.apexcleaner.ui.theme.Blurb
import com.fitzy.apexcleaner.ui.theme.Bolt
import com.fitzy.apexcleaner.ui.theme.Edge
import com.fitzy.apexcleaner.ui.theme.Ink
import com.fitzy.apexcleaner.ui.theme.Muted
import com.fitzy.apexcleaner.ui.theme.Obsidian
import com.fitzy.apexcleaner.ui.theme.Panel
import com.fitzy.apexcleaner.ui.theme.SwitchOn
import com.fitzy.apexcleaner.ui.theme.Warn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import com.fitzy.apexcleaner.core.AppSettings
import com.fitzy.apexcleaner.core.ProtectedApps
import com.fitzy.apexcleaner.core.WhitelistStore
import com.fitzy.apexcleaner.net.SafeLists
import com.fitzy.apexcleaner.net.ApexVpnService
import com.fitzy.apexcleaner.net.ShieldStats
import com.fitzy.apexcleaner.net.spoof.CountryOption
import com.fitzy.apexcleaner.net.spoof.SpeedTest
import com.fitzy.apexcleaner.net.spoof.SpoofState
import com.fitzy.apexcleaner.net.spoof.VpnGateFeed
import com.fitzy.apexcleaner.ui.theme.ApexSwitch
import com.fitzy.apexcleaner.ui.theme.NumberFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Line = Edge
private val Green = SwitchOn
private val Orange = Color(0xFFF97316)

private fun pingColor(ms: Int) = when { ms < 0 -> Muted; ms <= 80 -> Green; ms <= 160 -> Warn; else -> Orange }
private fun pingText(ms: Int) = if (ms < 0) "no ping" else "$ms ms"

/** Re-opens the shield's tunnel so the new Location Spoof choice takes effect (the phone's VPN permission is already granted). */
private fun restartShield(ctx: android.content.Context) {
    ApexVpnService.stop(ctx, keepSpoof = true)
    val h = android.os.Handler(android.os.Looper.getMainLooper())
    h.postDelayed({ ApexVpnService.start(ctx) }, 900)
    h.postDelayed({ if (!ShieldStats.running.value && ShieldStats.failure.value == null) ApexVpnService.start(ctx) }, 3500)
}

/** Shield tab card: one switch, the chosen country, and a country sheet fed by the live VPN Gate list. */
@Composable
fun SpoofCard() {
    val ctx = LocalContext.current
    val picked by SpoofState.selected.collectAsStateWithLifecycle()
    val connected by SpoofState.connected.collectAsStateWithLifecycle()
    val wanted by SpoofState.wanted.collectAsStateWithLifecycle()
    val connecting by SpoofState.connecting.collectAsStateWithLifecycle()
    val message by SpoofState.message.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf(false) }
    var appSheet by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf(AppSettings.spoofApps(ctx)) }
    var list by remember { mutableStateOf<List<CountryOption>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) }
    val speeds by SpeedTest.results.collectAsStateWithLifecycle()
    val testing by SpeedTest.progress.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { SpeedTest.load(ctx) }
    LaunchedEffect(tick) {
        loading = true
        list = withContext(Dispatchers.IO) { VpnGateFeed.load(ctx, force = tick > 0) }
        loading = false
        if (SpoofState.selected.value == null) AppSettings.spoofCountry(ctx)?.let { c -> list.firstOrNull { it.code == c }?.let { SpoofState.selected.value = it } }
    }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Location Spoof", style = MaterialTheme.typography.titleMedium)
                    Text(if (!wanted) "Off. Pick a country, then switch on." else if (connected) "On" else if (connecting) "Connecting…" else "Not connected", style = MaterialTheme.typography.bodySmall)
                }
                ApexSwitch(checked = wanted, onCheckedChange = { on ->
                    if (on && picked == null) sheet = true
                    else if (on && !ShieldStats.running.value) SpoofState.message.value = "Turn on the Ad & tracker shield first, then switch this on."
                    else { SpoofState.wanted.value = on; SpoofState.message.value = null; restartShield(ctx) }
                })
            }
            picked?.let { c ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(999.dp)).background(Obsidian).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(50)).background(if (wanted && connected) Green else Muted))
                    Text("${VpnGateFeed.flag(c.code)} ${if (wanted && connected) "Connected: " else "Chosen: "}${c.name}", color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(pingText(c.pingMs), color = pingColor(c.pingMs), fontFamily = NumberFont, fontSize = 12.sp)
                }
            }
            message?.let { Text(it, color = Warn, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(onClick = { sheet = true }, modifier = Modifier.heightIn(min = 44.dp)) { Text(if (picked == null) "Choose country" else "Change country", color = Bolt) }
                if (wanted) QuietButton(onClick = { SpoofState.wanted.value = false; SpoofState.message.value = null; restartShield(ctx) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Disconnect", color = Ink) }
            }
            if (wanted && connected) QuietButton(onClick = {
                SpoofState.relay.value?.let { SpoofState.skipped.value = SpoofState.skipped.value + it }
                restartShield(ctx)
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Slow? Try another relay", color = Bolt) }
            // Android 10 and newer can tell which app a connection belongs to.
            if (android.os.Build.VERSION.SDK_INT >= 29) QuietButton(onClick = { appSheet = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Text(if (apps.isEmpty()) "Apps using it: all" else "Apps using it: ${apps.size} chosen", color = Bolt)
            }
            Blurb(
                "Websites will see the country you pick instead of yours. Ads and trackers are still blocked first. Banking, payment, alarm, clock and protected apps stay on your real connection. IPv6 is blocked while on. This does not change GPS.",
            )
            Text("Free relays are run by volunteers, who can see traffic that is not already encrypted.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (sheet) CountrySheet(SpeedTest.order(list, speeds), loading, speeds, testing, wanted, onTest = { if (testing == null) SpeedTest.start(ctx, list) else SpeedTest.cancel() }, onRefresh = { tick++ }, onPick = { SpoofState.selected.value = it; AppSettings.setSpoofCountry(ctx, it.code); SpoofState.message.value = null; sheet = false; if (wanted) restartShield(ctx) }, onClose = { sheet = false })
    if (appSheet) AppSheet(apps) { chosen ->
        appSheet = false
        if (chosen != apps) { apps = chosen; AppSettings.setSpoofApps(ctx, chosen); if (wanted) restartShield(ctx) }
    }
}

/** Pick the apps that go through the relay. Banking, protected and excluded apps never do, so they are not listed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSheet(initial: Set<String>, onDone: (Set<String>) -> Unit) {
    val ctx = LocalContext.current
    var chosen by remember { mutableStateOf(initial) }
    var list by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        list = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val never = SafeLists.bankingBypassPackages + SafeLists.assistantBypassPackages + ProtectedApps.ALWAYS_PROTECTED + WhitelistStore(ctx).all() + ctx.packageName
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.filter { it.first !in never }.sortedBy { it.second.lowercase() }
        }
    }
    ModalBottomSheet(onDismissRequest = { onDone(chosen) }, containerColor = Panel) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Apps using Location Spoof", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { onDone(chosen) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Done", color = Bolt) }
            }
            Text(if (chosen.isEmpty()) "All apps. Switch some on to send only those; the rest go direct." else "Only the apps switched on. Everything else goes direct.", color = Muted, fontSize = 14.sp)
            if (chosen.isNotEmpty()) TextButton(onClick = { chosen = emptySet() }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Use all apps", color = Bolt) }
            OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Search apps") }, modifier = Modifier.fillMaxWidth())
            val shown = list
            if (shown == null) Text("Loading your apps…", color = Muted, fontSize = 14.sp)
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(shown.filter { q.isBlank() || it.second.contains(q, ignoreCase = true) }, key = { it.first }) { (pkg, label) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        ApexSwitch(checked = pkg in chosen, onCheckedChange = { on -> chosen = if (on) chosen + pkg else chosen - pkg })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountrySheet(all: List<CountryOption>, loading: Boolean, speeds: Map<String, SpeedTest.Result>, testing: String?, spoofOn: Boolean, onTest: () -> Unit, onRefresh: () -> Unit, onPick: (CountryOption) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = all.filter { q.isBlank() || it.name.contains(q, ignoreCase = true) || it.code.equals(q.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Panel) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Select Location", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onRefresh, enabled = !loading, modifier = Modifier.heightIn(min = 44.dp)) { Text(if (loading) "Loading" else "Refresh", color = Bolt) }
            }
            QuietButton(onClick = onTest, enabled = testing != null || (!spoofOn && all.isNotEmpty()), modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Text(if (testing != null) "Stop test" else "Test real speeds", color = Bolt)
            }
            Text(testing ?: if (spoofOn) "Switch Location Spoof off to test speeds." else "Downloads through each country from this phone and lists the fastest first. Uses up to 10 MB per country.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Search countries") }, modifier = Modifier.fillMaxWidth())
            if (shown.isEmpty()) Text(if (loading) "Getting the live relay list…" else "No relays found. Check your connection and tap Refresh.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(shown, key = { it.code }) { c ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onPick(c) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(VpnGateFeed.flag(c.code), fontSize = 26.sp)
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = Ink, fontSize = 15.sp)
                            Text("${c.code} · ${c.relays} relays", color = Bolt, fontFamily = NumberFont, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val r = speeds[c.code]
                            if (r == null) Text("not tested", color = Muted, fontFamily = NumberFont, fontSize = 12.sp)
                            else if (r.mbps <= 0) Text("did not work", color = Warn, fontSize = 12.sp)
                            else {
                                Text("%.1f Mbps".format(r.mbps), color = if (r.mbps >= 5) Green else Warn, fontFamily = NumberFont, fontSize = 13.sp)
                                Text("${SpeedTest.streaming(r.mbps)} · ${r.waitMs} ms", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                }
            }
        }
    }
}
