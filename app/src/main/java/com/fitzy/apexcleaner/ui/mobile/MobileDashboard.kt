package com.fitzy.apexcleaner.ui.mobile

import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBarItemDefaults
import com.fitzy.apexcleaner.core.PerfRules
import com.fitzy.apexcleaner.core.StorageLevel
import com.fitzy.apexcleaner.ui.theme.Bar
import com.fitzy.apexcleaner.ui.theme.Bolt
import com.fitzy.apexcleaner.ui.theme.Crest
import com.fitzy.apexcleaner.ui.theme.Edge
import com.fitzy.apexcleaner.ui.theme.MainButton
import com.fitzy.apexcleaner.ui.theme.Muted
import com.fitzy.apexcleaner.ui.theme.NumberFont
import com.fitzy.apexcleaner.ui.theme.Track
import com.fitzy.apexcleaner.ui.theme.levelColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import com.fitzy.apexcleaner.ui.theme.ApexCard
import com.fitzy.apexcleaner.ui.theme.QuietButton
import com.fitzy.apexcleaner.ui.theme.ToolButton
import com.fitzy.apexcleaner.ui.theme.Blurb
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import com.fitzy.apexcleaner.ui.theme.ApexSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.fitzy.apexcleaner.core.AppSettings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.NeededPermission
import com.fitzy.apexcleaner.core.formatBytes
import com.fitzy.apexcleaner.ui.AppEntry
import com.fitzy.apexcleaner.ui.UiState
import com.fitzy.apexcleaner.ui.theme.Accent
import com.fitzy.apexcleaner.ui.theme.ApexTheme
import com.fitzy.apexcleaner.ui.theme.Warn

@Composable
fun MobileDashboard(
    state: UiState,
    onClean: () -> Unit,
    onBoost: () -> Unit,
    onCool: () -> Unit,
    onToggleApp: (String) -> Unit,
    onDismiss: () -> Unit,
    onGrantFiles: () -> Unit,
    onStorageSettings: () -> Unit,
    onGrant: (NeededPermission) -> Unit,
    onHelper: () -> Unit,
    onChargeLimit: (Int) -> Unit,
    onFastCharge: (Boolean) -> Unit,
    onShield: (Boolean) -> Unit,
    onUpdateLists: () -> Unit,
    onRule: (String, com.fitzy.apexcleaner.net.Rule?) -> Unit,
    onClearHistory: () -> Unit,
    onNightClean: (Boolean) -> Unit,
    onEncryptedDns: (Boolean) -> Unit,
    onHeat: (Float) -> Unit,
    onCheckUpdate: () -> Unit,
    onLimiter: (Boolean) -> Unit,
) {
    ApexTheme {
        var showLogs by rememberSaveable { mutableStateOf(false) }
        if (showLogs) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showLogs = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) { NetworkLogScreen(state, onRule, onClearHistory) { showLogs = false } }
            }
        }
        var dismissed by rememberSaveable { mutableStateOf(false) }
        val first = state.missing.firstOrNull()
        if (first != null && !dismissed) {
            AlertDialog(
                onDismissRequest = { dismissed = true },
                title = { Text("Allow ${first.title}?") },
                text = { Text(first.why + "\n\n" + state.missing.size + " permission(s) still to set up.") },
                confirmButton = { ToolButton(onClick = { onGrant(first) }) { Text("Allow") } },
                dismissButton = { QuietButton(onClick = { dismissed = true }) { Text("Later") } },
            )
        }
        var tab by rememberSaveable { mutableStateOf(0) }
        var appQuery by rememberSaveable { mutableStateOf("") }
        val tabs = listOf("Home", "Shield", "Storage", "Apps", "Settings")
        Scaffold(bottomBar = {
            // No animation on purpose: tabs switch instantly.
            // Five labels share the width, so very large text stops growing here before it breaks words.
            val d = LocalDensity.current
            val navDensity = Density(d.density, d.fontScale.coerceAtMost(1.3f))
            Column {
                HorizontalDivider(color = Edge)
                NavigationBar(containerColor = Bar, tonalElevation = 0.dp) {
                    tabs.forEachIndexed { i, label ->
                        NavigationBarItem(
                            selected = tab == i, onClick = { tab = i },
                            icon = { androidx.compose.material3.Icon(NavIcons[i], contentDescription = null, modifier = Modifier.size(24.dp)) },
                            label = { CompositionLocalProvider(LocalDensity provides navDensity) { Text(label, maxLines = 1) } },
                            modifier = Modifier.heightIn(min = 56.dp),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color.Transparent,
                                unselectedIconColor = Muted, unselectedTextColor = Muted,
                            ),
                        )
                    }
                }
            }
        }) { pad ->
            // Unfolded phones and tablets: keep lines readable by centring a 640dp column.
            BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = maxOf(16.dp, (maxWidth - 640.dp) / 2)),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item { Text(if (tab == 0) "Apex Cleaner" else tabs[tab], style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 24.dp)) }
                state.update?.let { u ->
                    item {
                        val appCtx = LocalContext.current
                        val working = state.updateStatus?.let { it.startsWith("Downloading") || it.startsWith("Opening") } == true
                        ApexCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(state.updateStatus ?: "A new version of Apex Cleaner is ready (${u.tag}).", Modifier.weight(1f))
                                ToolButton(onClick = { com.fitzy.apexcleaner.core.UpdateInstaller.start(appCtx, u) }, enabled = !working, modifier = Modifier.heightIn(min = 44.dp)) { Text("Update") }
                            }
                        }
                    }
                }
                state.message?.let { m ->
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m, Modifier.weight(1f))
                                QuietButton(onClick = onDismiss) { Text("OK") }
                            }
                        }
                    }
                }
                if (tab == 0) {
                state.health?.let { h ->
                    val battery = if (state.charge.pluggedIn) state.charge.level else h.batteryPct
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Crest(h.storageFreePct, h.ramFreePct, battery, Modifier.width(152.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Reading("Storage free", h.storageFreePct)
                                Reading("Memory free", h.ramFreePct)
                                Reading("Battery", battery, Bolt)
                            }
                        }
                    }
                    item {
                        val level = PerfRules.storageLevel(h.storageFreePct)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${formatBytes(h.storageFreeBytes)} free of ${formatBytes(h.storageTotalBytes)}", style = MaterialTheme.typography.bodyMedium)
                            if (level == StorageLevel.Good) Text(PerfRules.storageMessage(level), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MainButton(onClick = onClean, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.busy) "Working…" else "Safe Clean", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(formatBytes((state.scan?.totalBytes ?: 0L) + state.otherCacheBytes), fontFamily = NumberFont)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuietButton(onClick = onBoost, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("1-Tap Boost") }
                            QuietButton(onClick = onCool, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("Cool Down") }
                        }
                    }
                }
                state.health?.let { h ->
                    if (PerfRules.storageLevel(h.storageFreePct) != StorageLevel.Good) item { StorageGuardCard(h.storageFreePct, h.storageFreeBytes, state.busy, onClean) }
                }
                item { ChargingCard(state.charge, onChargeLimit, onFastCharge) }
                }
                if (tab == 1) {
                item {
                    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(state.shieldPausedUntil) {
                        while (true) { nowMs = System.currentTimeMillis(); kotlinx.coroutines.delay(5_000) }
                    }
                    val shieldPaused = state.shieldOn && nowMs < state.shieldPausedUntil
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            val on = when { shieldPaused -> Warn; state.shieldOn -> Accent; else -> Edge }
                            val full = if (state.shieldOn) 100 else 0
                            Crest(full, full, full, Modifier.width(88.dp), leftColor = on, rightColor = on, boltColor = if (shieldPaused) Warn else Bolt)
                            Column {
                                Text(if (state.shieldOn) "%,d".format(state.blockedCount) else "Off", style = MaterialTheme.typography.displayMedium)
                                Text(when { shieldPaused -> "blocked. Paused right now"; state.shieldOn -> "ads and trackers blocked"; else -> "Ads and trackers are not blocked" }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        ApexCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ad & tracker shield", style = MaterialTheme.typography.titleMedium)
                                    if (shieldPaused) Text("Paused until ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(state.shieldPausedUntil))}. Ads are not being blocked right now. Tap Resume in the notification to turn blocking back on.", style = MaterialTheme.typography.bodySmall)
                                    else if (state.shieldOn) Blurb("Banking, alarms and push alerts are never touched. ${state.bankingDomains} banking sites pass straight through." + if (state.bankingAppsFound > 0) " ${state.bankingAppsFound} banking or payment apps found here skip the shield completely, so their security checks stay valid." else "")
                                    else Text("Blocks ad, tracker and smart-TV spying lookups on this device, using a private on-device filter.", style = MaterialTheme.typography.bodySmall)
                                }
                                ApexSwitch(checked = state.shieldOn && !shieldPaused, onCheckedChange = onShield)
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Edge)
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("Network Logs", style = MaterialTheme.typography.titleMedium)
                                    Text(if (state.history.isEmpty()) "Websites your apps look up will appear here so you can allow or block them." else "${state.history.size} websites seen. Allow or block any of them.", style = MaterialTheme.typography.bodySmall)
                                }
                                ToolButton(onClick = { showLogs = true }) { Text("Open") }
                            }
                        }
                    }
                }
                item { SpoofCard() }
                item { QuietButton(onClick = onUpdateLists, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Update ad lists") } }
                }
                if (tab == 2) {
                state.health?.let { h ->
                    item {
                        val used = 100 - h.storageFreePct
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(formatBytes(h.storageFreeBytes), style = MaterialTheme.typography.displayMedium)
                            Text("free of ${formatBytes(h.storageTotalBytes)}", style = MaterialTheme.typography.bodySmall)
                            LevelBar(used, levelColor(h.storageFreePct))
                            Text("$used% used", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { LargestFilesCard(state.filesAccess, onGrantFiles) }
                item { DuplicatesCard(state.filesAccess, onGrantFiles) }
                item { SweepCard("Chat app media", "Photos, videos and voice notes you received in WhatsApp and Telegram, older than 60 days. Things you sent, chat history and backups are never listed.", com.fitzy.apexcleaner.core.MediaSweep.chatKinds, state.filesAccess, onGrantFiles) }
                item { SweepCard("Screenshots and screen recordings", "Older than 30 days.", com.fitzy.apexcleaner.core.MediaSweep.captureKinds, state.filesAccess, onGrantFiles) }
                item { ForgottenAppsCard() }
                if (!state.filesAccess) {
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Why does it say 0 B?", style = MaterialTheme.typography.titleMedium)
                                Text("Without file access, Apex Cleaner can only check its own tiny cache. Turn on deep clean to find leftover installers, thumbnails, logs and empty folders. Your photos, documents, logins and settings are never touched.")
                                ToolButton(onClick = onGrantFiles, modifier = Modifier.fillMaxWidth()) { Text("Turn on deep clean") }
                            }
                        }
                    }
                }
                item {
                    ApexCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Deeper clean (optional)", style = MaterialTheme.typography.titleMedium)
                            Text(helperExplain(state.helper))
                            helperButton(state.helper)?.let { ToolButton(onClick = onHelper, modifier = Modifier.fillMaxWidth()) { Text(it) } }
                        }
                    }
                }
                if (state.breakdown.isNotEmpty()) {
                    item { SectionLabel("Biggest cache users") }
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            state.breakdown.forEachIndexed { i, a ->
                                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Edge)
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FigureRow(a.label, formatBytes(a.total), MaterialTheme.typography.titleSmall)
                                    a.bytesByKind.entries.sortedByDescending { it.value }.forEach { (k, b) -> FigureRow(k.label, formatBytes(b), MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                    }
                }
                item { QuietButton(onClick = onStorageSettings, modifier = Modifier.fillMaxWidth()) { Text("Free more space: see what uses storage") } }
                state.scan?.let { s ->
                    item { SectionLabel("What can be cleaned") }
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                FigureRow("Other apps' caches", "~" + formatBytes(state.otherCacheBytes))
                                s.bytesByCategory.entries.forEach { (cat, b) -> FigureRow(cat.label, formatBytes(b)) }
                            }
                        }
                    }
                }
                }
                if (tab == 3) {
                item { SectionLabel("Quick modes") }
                item { ModesCard() }
                item { ProofCard() }
                item { SectionLabel("Running apps and memory") }
                item { StopAppsCard(state.helper) }
                item { MemoryHogsCard(state.helper) }
                item { GentleMemoryCard(state.helper) }
                item { SectionLabel("Unused and extra apps") }
                item { SleepyAppsCard(state.helper) }
                item { DebloatCard(state.helper) }
                item { SectionLabel("Battery and data") }
                item { HungryAppsCard() }
                item { DrainCard(state.helper) }
                item { SectionLabel("Protected apps (never interrupted)") }
                item { androidx.compose.material3.OutlinedTextField(appQuery, { appQuery = it }, Modifier.fillMaxWidth(), label = { Text("Search apps") }, singleLine = true) }
                val shown = state.apps.filter { appQuery.isBlank() || it.label.contains(appQuery.trim(), ignoreCase = true) }
                if (shown.isEmpty() && state.apps.isNotEmpty()) item { Text("No apps match.", style = MaterialTheme.typography.bodyMedium) }
                items(shown, key = { it.pkg }) { AppRow(it, onToggleApp) }
                }
                if (tab == 4) {
                    item { SectionLabel("Cleaning and speed") }
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 16.dp)) {
                                SettingRow("Night clean at 3 AM", "Cleans while charging, over 80% battery, with the screen off for 30 minutes.", state.nightClean, short = "While charging, with the screen off.") { onNightClean(it) }
                                RowDivider()
                                InstantRows()
                            }
                        }
                    }
                    item { SmoothnessCard() }
                    item { SectionLabel("Network and ad shield") }
                    item {
                        val c = LocalContext.current
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 16.dp)) {
                                SettingRow("Streaming priority", "While a video, music or game app is on screen, other apps share a small slice of the connection so the stream stays smooth. Streaming apps, banking and your protected apps are never slowed. Needs Usage Access and the shield switched on. Apps outside the limiter skip the ad shield.", state.limiter, short = "Keeps video, music and games smooth.") { onLimiter(it) }
                                RowDivider()
                                var fb by remember { mutableStateOf(AppSettings.foregroundBoost(c)) }
                                SettingRow("Foreground boost", "The app you are using gets first call on the connection: apps working in the background share a generous slice (about 8 Mbps) until you open them. The app on screen, streaming and game apps, banking and your protected apps are never slowed, and nothing is slowed on the home screen. Works with Streaming priority on.", fb, short = "The app you are using goes first.") { fb = it; AppSettings.setForegroundBoost(c, it) }
                                RowDivider()
                                var np by remember { mutableStateOf(AppSettings.nightPause(c)) }
                                SettingRow("Night data pause", "After the screen has been off for 30 minutes, apps in the shield wait for the connection instead of waking the phone; they catch up when you pick it up. Nothing is dropped. Banking, push alerts, streaming and game apps, and your protected apps are never paused. Applies the next time the shield is switched on.", np, short = "Background apps wait while you sleep.") { np = it; AppSettings.setNightPause(c, it) }
                                RowDivider()
                                SettingRow("Encrypted DNS", "The shield looks up websites over a private connection. Turn off if a network blocks it.", state.encryptedDns, short = "Website lookups stay private.") { onEncryptedDns(it) }
                                RowDivider()
                                var rd by remember { mutableStateOf(AppSettings.routerDns(c)) }
                                SettingRow("Fastest lookups (use my network's server)", "Asks your Wi-Fi or mobile network's own lookup server first. Usually the quickest, but those lookups are not private. The private lookup still backs it up if the network is slow. Off by default.", rd, short = "Quicker, but those lookups are not private.") { rd = it; AppSettings.setRouterDns(c, it) }
                                RowDivider()
                                var nx by remember { mutableStateOf(AppSettings.nxdomainReply(c)) }
                                SettingRow("Collapse blocked ads", "Blocked ad names are answered \"this site does not exist\", so most apps drop the ad slot instead of showing an empty frame. Turn off if an app misbehaves.", nx, short = "Removes the empty ad slot in most apps.") { nx = it; AppSettings.setNxdomainReply(c, it) }
                                RowDivider()
                                var sidestep by remember { mutableStateOf(AppSettings.blockSidestep(c)) }
                                SettingRow("Stop apps sneaking around the shield", "Turns away apps that try their own private lookup service, so their ad lookups go through the shield instead. Applies the next time the shield is switched on. Turn off if an app can no longer connect.", sidestep, short = "Turns away private lookup services.") { sidestep = it; AppSettings.setBlockSidestep(c, it) }
                                RowDivider()
                                var checks by remember { mutableStateOf(AppSettings.allowAdblockChecks(c)) }
                                SettingRow("Let ad-blocker checks through", "Lets the small scripts that sites use to detect ad blockers load, so you see the page instead of \"please allow ads on this site\". The ads themselves stay blocked. Turn off if you would rather see no extra advertising at all.", checks, short = "Fewer \"please allow ads\" walls.") { checks = it; AppSettings.setAllowAdblockChecks(c, it) }
                                RowDivider()
                                var hide by remember { mutableStateOf(AppSettings.hideAdBoxes(c)) }
                                SettingRow("Hide leftover ad boxes", "Covers empty boxes that apps label as ads with a plain panel. Needs the Apex Ad Box Hider switched on in Android's Accessibility settings. It never reads or stores what is on screen, and skips banking and protected apps. The space stays, only the box is hidden.", hide, short = "Covers empty ad boxes. Needs Accessibility.") { hide = it; AppSettings.setHideAdBoxes(c, it); if (it) openAdBoxAccess(c) }
                                RowDivider()
                                var hideN by remember { mutableStateOf(AppSettings.hideAdNotices(c)) }
                                SettingRow("Hide \"ads aren't displayed\" notices", "In web browsers, taps the close button on pop-ups that ask you to turn off your ad blocker (like the one on XDA). If a pop-up has no close button it is covered with a black panel. Uses the same Accessibility switch as above. It only checks for those few warning phrases, never stores or sends anything, and skips banking and protected apps.", hideN, short = "Closes ad-blocker pop-ups. Needs Accessibility.") { hideN = it; AppSettings.setHideAdNotices(c, it); if (it) openAdBoxAccess(c) }
                            }
                        }
                    }
                    item { SectionLabel("Shield tools") }
                    item { ShieldToolsRows() }
                    item { SectionLabel("Battery and about") }
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Heat warning at ${"%.0f".format(state.hotC)}°C", style = MaterialTheme.typography.titleMedium)
                                Text("You get an alert while charging when the battery gets this hot.", style = MaterialTheme.typography.bodySmall)
                                androidx.compose.material3.Slider(value = state.hotC, onValueChange = onHeat, valueRange = 38f..46f, steps = 7)
                            }
                        }
                    }
                    item { FootprintCard() }
                    item { VoiceCard() }
                    item { BackupCard() }
                    item {
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Version ${state.version}", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    QuietButton(onClick = onCheckUpdate, enabled = !state.checking, modifier = Modifier.heightIn(min = 44.dp)) { Text(if (state.checking) "Checking…" else "Check for updates") }
                                    QuietButton(onClick = onUpdateLists, enabled = !state.busy, modifier = Modifier.heightIn(min = 44.dp)) { Text("Update ad lists") }
                                }
                                QuietButton(onClick = onClearHistory, modifier = Modifier.heightIn(min = 44.dp)) { Text("Clear network log") }
                            }
                        }
                    }
                    item {
                        val c = LocalContext.current
                        var diag by remember { mutableStateOf(com.fitzy.apexcleaner.core.DiagLog.enabled(c)) }
                        ApexCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Diagnostic log", style = MaterialTheme.typography.titleMedium)
                                        Blurb("Off by default and costs nothing while off. Switch on, repeat the problem, then tap Send. Passwords, logins and keys are blanked out.")
                                    }
                                    ApexSwitch(checked = diag, onCheckedChange = { diag = it; com.fitzy.apexcleaner.core.DiagLog.setEnabled(c, it) })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    QuietButton(onClick = { com.fitzy.apexcleaner.core.DiagLog.export(c) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Send diagnostics") }
                                    QuietButton(onClick = { com.fitzy.apexcleaner.core.DiagLog.clear(c) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Clear log") }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            }
        }
    }
}

@Composable
private fun AppRow(app: AppEntry, onToggle: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.titleSmall)
            if (app.automatic) Text(if (app.banking) "Banking app: skips the shield" else "Automatically protected", style = MaterialTheme.typography.bodySmall)
        }
        ApexSwitch(checked = app.protectedByUser || app.automatic, onCheckedChange = { onToggle(app.pkg) }, enabled = !app.automatic)
    }
}

/** One figure beside the crest. */
@Composable
private fun Reading(label: String, pct: Int, good: Color = Accent) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text("$pct%", style = MaterialTheme.typography.headlineSmall, color = levelColor(pct, good))
    }
}

@Composable
internal fun LevelBar(pct: Int, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(Track, RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(pct.coerceIn(0, 100) / 100f).height(8.dp).background(color, RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun FigureRow(label: String, value: String, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f), style = style)
        Text(value, style = style, fontFamily = NumberFont)
    }
}

internal fun helperExplain(h: HelperState) = when (h) {
    HelperState.NotInstalled -> "Android 13 hides other apps' cache folders from normal apps. The free Shizuku helper app lets Apex Cleaner clear them safely, like SD Maid does on a rooted phone. It only ever removes cache files, never logins, settings or your photos."
    HelperState.NotRunning -> "Shizuku is installed but not started. Open it and tap Start, then come back here."
    HelperState.NeedsPermission -> "Shizuku is running. Tap below to let Apex Cleaner use it for deeper cache cleaning."
    HelperState.Ready -> "Deeper clean is on. Safe Clean now also clears other apps' cache folders."
}

internal fun helperButton(h: HelperState) = when (h) {
    HelperState.NotInstalled -> "Get the helper app"
    HelperState.NotRunning -> "Open the helper app"
    HelperState.NeedsPermission -> "Allow deeper clean"
    HelperState.Ready -> null
}

/** Line icons for the bottom bar, drawn from plain paths so no icon pack is needed. Order: Home, Shield, Storage, Apps, Settings. */
private val NavIcons: List<androidx.compose.ui.graphics.vector.ImageVector> = listOf(
    "Home" to "M3 11L12 4L21 11V20H3Z",
    "Shield" to "M12 3L20 6V12C20 17 16.5 20 12 21C7.5 20 4 17 4 12V6Z",
    "Storage" to "M4 6C4 4.3 7.6 3 12 3S20 4.3 20 6S16.4 9 12 9S4 7.7 4 6ZM4 6V18C4 19.7 7.6 21 12 21S20 19.7 20 18V6",
    "Apps" to "M4 4H11V11H4ZM13 4H20V11H13ZM4 13H11V20H4ZM13 13H20V20H13Z",
    "Settings" to "M4 7H14M18 7H20M4 17H6M10 17H20M16 5A2 2 0 1 0 16 9A2 2 0 1 0 16 5M8 15A2 2 0 1 0 8 19A2 2 0 1 0 8 15",
).map { (name, d) ->
    androidx.compose.ui.graphics.vector.ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toNodes(),
        stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
}

/** Heading that groups a long tab. */
@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun RowDivider() = HorizontalDivider(color = Edge)

/** Android's Accessibility screen, only when the ad box hider is not switched on there yet. */
private fun openAdBoxAccess(c: android.content.Context) {
    if (!com.fitzy.apexcleaner.net.AdBoxHider.isEnabled(c)) runCatching {
        c.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** A switch inside a panel: title, one short line, and the full explanation behind "More". */
@Composable
private fun SettingRow(title: String, full: String, on: Boolean, short: String = full, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Blurb(full, short)
        }
        ApexSwitch(checked = on, onCheckedChange = onChange)
    }
}

/** Privacy Mode (needs the Shizuku helper) and the optional charge-limit chime. Both off until switched on. */
@androidx.compose.runtime.Composable
private fun InstantRows() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var chime by remember { mutableStateOf(AppSettings.chargeChime(ctx)) }
    var privacy by remember { mutableStateOf(com.fitzy.apexcleaner.core.PrivacyMode.isOn(ctx)) }
    var pnote by remember { mutableStateOf("") }
    androidx.compose.foundation.layout.Column {
        SettingRow("Privacy Mode", "Blocks the camera and microphone for every app in one tap. Calls, voice assistants and video chats will not hear or see you until you switch it off. Clocks and alarms are not affected. Needs Android 12 or newer and the helper app running.", privacy, short = "Turns off camera and microphone for every app.") { on ->
            scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.fitzy.apexcleaner.core.PrivacyMode.set(ctx, on) }
                if (ok) { privacy = on; pnote = "" } else pnote = "Your phone did not accept it. Nothing was changed."
            }
        }
        if (pnote.isNotEmpty()) Text(pnote, style = MaterialTheme.typography.bodySmall, color = Warn)
        RowDivider()
        SettingRow("Charge chime", "A soft sound when charging reaches your limit.", chime) { on ->
            AppSettings.setChargeChime(ctx, on); chime = on
        }
    }
}
