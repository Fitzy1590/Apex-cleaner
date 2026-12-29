package com.fitzy.apexcleaner.net

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.fitzy.apexcleaner.core.ProtectedApps
import com.fitzy.apexcleaner.core.WhitelistStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** Live numbers for the screens. */
object ShieldStats {
    val running = MutableStateFlow(false)
    /** Set when the shield could not start, so the screen can say so instead of the switch silently staying off. */
    val failure = MutableStateFlow<String?>(null)
    val blocked = MutableStateFlow(0)
    /** Newest blocked names first, for the network log. */
    val recent = MutableStateFlow<List<String>>(emptyList())
    /** True while the speed limiter's full tunnel is up (limited apps go through it). */
    val limiterOn = MutableStateFlow(false)
    /** True while a priority app is on screen and other apps are being slowed. */
    val limiting = MutableStateFlow(false)
    /** How many names the loaded ad lists hold (0 until they finish loading) and how many lookups were seen since start. */
    val listNames = MutableStateFlow(0)
    val lookups = MutableStateFlow(0)
}

/**
 * Local DNS firewall. Only DNS lookups are sent into this tunnel (one fake DNS address), so all other
 * traffic goes straight to the network at full speed. Ads and trackers get an empty answer, banking and
 * phone-essential names are passed through untouched, and the rest is resolved over encrypted DNS (DoH)
 * with a plain fallback. This app and banking/protected apps skip the tunnel completely.
 */
class ApexVpnService : VpnService() {
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var running = false
    /** Set by a stop request so a start still in progress does not leave the shield on. */
    @Volatile private var stopRequested = false
    // Lookups mostly wait on the network: enough threads that slow ones never hold up cached answers; idle threads exit.
    private val pool = java.util.concurrent.ThreadPoolExecutor(32, 32, 30, java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue<Runnable>()).apply { allowCoreThreadTimeOut(true) }
    /** Recent real answers, so returning to an app or page does not wait on the network again. */
    private val dnsCache = DnsCache()
    private val relayPool = Executors.newCachedThreadPool()
    /** Asks several lookup servers and takes the first good answer. */
    private val upstream = DnsUpstream(relayPool)
    /** Names being refreshed in the background right now (so one name is never refreshed twice at once). */
    private val refreshing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var dnsTicks = 0
    private class Router(val net: android.net.Network, val addr: InetAddress)
    @Volatile private var router: Router? = null
    @Volatile private var routerAt = 0L
    private val timer = Executors.newSingleThreadScheduledExecutor()
    /** Starting the shield (reading the app list, ad lists, opening the tunnel) never runs on the screen thread. */
    private val starter = Executors.newSingleThreadExecutor()
    private val life = Any()
    private val ticks = java.util.concurrent.CopyOnWriteArrayList<java.util.concurrent.ScheduledFuture<*>>()
    @Volatile private var tunOut: FileOutputStream? = null
    private val down = PaceGate()
    private val up = PaceGate()
    @Volatile private var flows: FlowTable? = null
    @Volatile private var priority: Set<String> = emptySet()
    @Volatile private var visibleUids: Set<Int> = emptySet()
    /** Streaming, sport and game apps in the tunnel: never paced, even in the background. */
    @Volatile private var priorityUids: Set<Int> = emptySet()
    private val tracker = ForegroundTracker()
    private var lastEvents = 0L
    @Volatile private var screenOffSince = 0L
    @Volatile private var home: Set<String> = emptySet()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { if (!intent.getBooleanExtra(EXTRA_KEEP_SPOOF, false)) com.fitzy.apexcleaner.net.spoof.SpoofState.wanted.value = false; stopRequested = true; stop(); return START_NOT_STICKY }
        stopRequested = false
        runCatching { starter.execute { synchronized(life) { if (!running) runCatching { start() }.onFailure { ShieldStats.failure.value = FAIL_TEXT; stop() }; if (stopRequested) stop() } } }
        return START_STICKY
    }

    private fun start() {
        val wantLimiter = com.fitzy.apexcleaner.core.AppSettings.limiter(this) || com.fitzy.apexcleaner.core.AppSettings.nightPause(this)
        val limited = if (wantLimiter) runCatching { StreamingApps.limitedApps(this) }.getOrDefault(emptySet()) else emptySet()
        // Limiter mode: only the limited apps enter the tunnel (all their traffic, so it can be paced).
        // Priority apps, banking, push and system apps stay outside it and run at full speed.
        // Location Spoof (on only when switched on this session): every non-bypassed app enters the tunnel; flows go to the relay or, if it is down, straight out.
        spoofWanted = com.fitzy.apexcleaner.net.spoof.SpoofState.wanted.value
        spoofUids = com.fitzy.apexcleaner.core.AppSettings.spoofApps(this).takeIf { spoofWanted && it.isNotEmpty() }?.let { uidsOf(it) }
        spoofFlows.clear()
        val full = limited.isNotEmpty() || spoofWanted
        runCatching { SidestepGuard.loadBypass(FilterLists.loadExtra(this, "doh_bypass_names.lst"), FilterLists.loadExtra(this, "doh_bypass_ips.lst")) }
        val b = Builder().setSession("Apex Shield").addAddress(LOCAL_ADDR, 32).addDnsServer(FAKE_DNS).setBlocking(true).setMtu(1500)
        if (spoofWanted) {
            b.setMtu(1400); b.addRoute("0.0.0.0", 0); runCatching { b.addRoute("::", 0) }
            bypassPackages().forEach { runCatching { b.addDisallowedApplication(it) } }
        } else if (full) {
            b.addRoute("0.0.0.0", 0)
            limited.forEach { runCatching { b.addAllowedApplication(it) } }
        } else {
            b.addRoute(FAKE_DNS, 32)
            // Without this Android blocks all IPv6 for apps in a VPN that only has IPv4 addresses.
            b.allowFamily(android.system.OsConstants.AF_INET6)
            // Public lookup servers some apps call by address: their traffic comes here so plain lookups are filtered and encrypted ones are turned away.
            if (com.fitzy.apexcleaner.core.AppSettings.blockSidestep(this)) SidestepGuard.addressesToRoute().forEach { runCatching { b.addRoute(it, 32) } }
            bypassPackages().forEach { runCatching { b.addDisallowedApplication(it) } }
        }
        ShieldStats.failure.value = null
        tun = b.establish() ?: run { ShieldStats.failure.value = FAIL_TEXT; stopSelf(); return }
        tunOut = FileOutputStream(tun!!.fileDescriptor)
        running = true; ShieldStats.running.value = true; ShieldStats.limiterOn.value = limited.isNotEmpty()
        ShieldRules.ensureLoaded(this)
        // Start with the small built-in list so lookups work at once; the big lists are swapped in below.
        val engine = FilterEngine.withDefaults()
        ShieldRules.apply(this, engine); ShieldRules.live = engine
        AdBlock.ensureLoaded(this)
        com.fitzy.apexcleaner.core.Notifier.refresh(this, force = true)
        // Lookups are quick from the first second: load what was remembered last time, refresh the busiest names, open the encrypted connections.
        runCatching { loadCache() }
        relayPool.execute { runCatching { prefetch(30); warm() } }
        // One 15 s tick: lookups upkeep, plus the "ads blocked today" card (updates only if something changed; shows when a pause ends).
        ticks += timer.scheduleWithFixedDelay({ runCatching { dnsTick() }; runCatching { com.fitzy.apexcleaner.core.Notifier.refresh(this) } }, 15, 15, java.util.concurrent.TimeUnit.SECONDS)
        if (full) startLimiter()
        // Big ad lists load in the background (and download first if this is the first run).
        Thread({
            runCatching { if (!FilterLists.hasLists(this) || !FilterLists.hasExtras(this)) FilterLists.update(this) }
            runCatching {
                SidestepGuard.loadBypass(FilterLists.loadExtra(this, "doh_bypass_names.lst"), FilterLists.loadExtra(this, "doh_bypass_ips.lst"))
                com.fitzy.apexcleaner.net.mitm.CosmeticRules.loadEasyList(FilterLists.loadExtra(this, "easylist.lst"))
            }
            runCatching { ShieldRules.reloadLists(this); ShieldRules.apply(this, ShieldRules.live); ShieldStats.listNames.value = ShieldRules.live?.blocks?.size ?: 0 }
            // Lists older than a week refresh by themselves, but only on an unmetered connection.
            runCatching {
                val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                if (FilterLists.isStale(this) && !cm.isActiveNetworkMetered && FilterLists.update(this) > 0) {
                    ShieldRules.reloadLists(this); ShieldRules.apply(this, ShieldRules.live); ShieldStats.listNames.value = ShieldRules.live?.blocks?.size ?: 0
                }
            }
        }, "apex-lists").start()
        Thread({ loop(engine, full) }, "apex-dns").start()
        if (spoofWanted) startSpoof()
    }

    private fun startLimiter() {
        val host = object : RelayHost {
            override fun toApp(packet: ByteArray) { TrafficLog.addPacket(packet, packet.size); tunOut?.let { o -> synchronized(o) { runCatching { o.write(packet) } } } }
            override fun keepOutside(s: java.net.Socket) = protect(s)
            override fun keepOutside(s: DatagramSocket) = protect(s)
            override val down get() = this@ApexVpnService.down
            override val up get() = this@ApexVpnService.up
            override val pool get() = relayPool
            override fun ownerUid(proto: Int, appIp: ByteArray, appPort: Int, serverIp: ByteArray, serverPort: Int): Int =
                if (android.os.Build.VERSION.SDK_INT < 29) -1 else runCatching {
                    val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                    cm.getConnectionOwnerUid(if (proto == 6) 6 else 17,
                        java.net.InetSocketAddress(InetAddress.getByAddress(appIp), appPort), java.net.InetSocketAddress(InetAddress.getByAddress(serverIp), serverPort))
                }.getOrDefault(-1)
            override fun uidOnScreen(uid: Int) = uid >= 0 && (uid in visibleUids || uid in priorityUids)
            override fun mitm(uid: Int, serverPort: Int) = com.fitzy.apexcleaner.net.mitm.MitmEngine.gateFor(this@ApexVpnService,
                com.fitzy.apexcleaner.net.mitm.MitmEngine.isBrowserUid(this@ApexVpnService, uid), serverPort) { ShieldRules.live }
            override fun refuseConnection(serverIp: ByteArray, port: Int) = com.fitzy.apexcleaner.core.AppSettings.blockSidestep(this@ApexVpnService) && !AdBlock.isPaused() &&
                SidestepGuard.refuses(serverIp.joinToString(".") { (it.toInt() and 0xff).toString() }, port)
            override fun refuseQuic(uid: Int) = com.fitzy.apexcleaner.net.mitm.MitmEngine.active(this@ApexVpnService) && com.fitzy.apexcleaner.net.mitm.MitmEngine.isBrowserUid(this@ApexVpnService, uid)
            override fun flowDone(proto: Int, uid: Int, serverIp: ByteArray, serverPort: Int, up: Long, down: Long) {
                if (!TrafficLog.recording || (up == 0L && down == 0L)) return
                TrafficLog.addFlow(FlowEntry(System.currentTimeMillis(), appLabel(uid), if (proto == 6) "TCP" else "UDP", TrafficLog.nameFor(serverIp), serverPort, up, down, false))
            }
        }
        flows = FlowTable(host)
        priority = runCatching { StreamingApps.priorityApps(this) }.getOrDefault(emptySet())
        lastEvents = System.currentTimeMillis() - 3_600_000L
        var tick = 0
        home = homeApps()
        var lastVisible: Set<String>? = null
        priorityUids = uidsOf(priority)
        // Checked every second so an app you switch to is recognised as "on screen" (and never slowed) almost at once.
        ticks += timer.scheduleWithFixedDelay({
            runCatching {
                // Screen off (TV standby): no usage-log polling; it catches up from lastEvents when the screen returns.
                val interactive = (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
                if (interactive) pollForeground()
                val enabled = com.fitzy.apexcleaner.core.AppSettings.limiter(this)
                val boost = com.fitzy.apexcleaner.core.AppSettings.foregroundBoost(this)
                val fg = tracker.visible.firstOrNull { it in priority || StreamingApps.looksLikeStreaming(it) } ?: tracker.current
                val vis = tracker.visible
                if (vis != lastVisible) { visibleUids = uidsOf(vis); lastVisible = vis }
                val isPri = { p: String -> p in priority || StreamingApps.looksLikeStreaming(p) }
                val isHome = { p: String -> p in home }
                val nowMs = System.currentTimeMillis()
                if (interactive) screenOffSince = 0L else if (screenOffSince == 0L) screenOffSince = nowMs
                val night = com.fitzy.apexcleaner.core.NightPause.active(com.fitzy.apexcleaner.core.AppSettings.nightPause(this), screenOffSince, nowMs)
                down.setRate(if (night) com.fitzy.apexcleaner.core.NightPause.DOWN else LimiterPolicy.downRate(enabled, fg, isPri, boost, isHome))
                up.setRate(if (night) com.fitzy.apexcleaner.core.NightPause.UP else LimiterPolicy.upRate(enabled, fg, isPri, boost, isHome))
                ShieldStats.limiting.value = down.rate > 0
                if (++tick % 30 == 0) flows?.sweep()
                // Reading every app's label is slow: do it on the worker pool so this 1 s tick (on-screen detection, pacing) never stalls.
                if (tick % 300 == 0) relayPool.execute { runCatching { priority = StreamingApps.priorityApps(this); priorityUids = uidsOf(priority); home = homeApps() } }
            }
        }, 1, 1, java.util.concurrent.TimeUnit.SECONDS)
    }

    @Volatile private var spoofWanted = false
    /** Apps the owner picked for the relay; null means all. Everything else goes straight out, still inside the shield. */
    @Volatile private var spoofUids: Set<Int>? = null
    /** Per connection: does its app use the relay. Only touched by the packet loop. */
    private val spoofFlows = HashMap<String, Boolean>()

    private fun usesRelay(p: ByteArray, h: Packets.Header): Boolean {
        val chosen = spoofUids ?: return true
        if (android.os.Build.VERSION.SDK_INT < 29 || (h.proto != Packets.TCP && h.proto != Packets.UDP) || p.size < h.ihl + 4) return true
        val sport = Packets.u16(p, h.ihl); val dport = Packets.u16(p, h.ihl + 2)
        if (spoofFlows.size > 4096) spoofFlows.clear()
        return spoofFlows.getOrPut("${h.proto}:$sport:${ipKey(h.dst)}:$dport") {
            val uid = runCatching {
                (getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).getConnectionOwnerUid(h.proto,
                    java.net.InetSocketAddress(InetAddress.getByAddress(h.src), sport), java.net.InetSocketAddress(InetAddress.getByAddress(h.dst), dport))
            }.getOrDefault(-1)
            com.fitzy.apexcleaner.net.spoof.SpoofPolicy.picked(uid, chosen)
        }
    }
    @Volatile private var spoof: com.fitzy.apexcleaner.net.spoof.OvpnEngine? = null
    /** Addresses answered for banking names: they always stay outside the relay (key = address as Int, value = expiry). */
    private val bankIps = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val bankSet by lazy { (SafeLists.bankingDomains + SafeLists.essentialDomains).toSet() }
    private fun ipKey(a: ByteArray) = ((a[0].toInt() and 0xff) shl 24) or ((a[1].toInt() and 0xff) shl 16) or ((a[2].toInt() and 0xff) shl 8) or (a[3].toInt() and 0xff)

    /** One packet while Location Spoof is on: banking addresses go straight out; the rest to the relay; if the relay is not up, straight out too (never a dead network). */
    private fun spoofRoute(p: ByteArray, h: Packets.Header) {
        val bank = (bankIps[ipKey(h.dst)] ?: 0L) > System.currentTimeMillis()
        val cl = spoof
        val tip = cl?.tunnelIp
        if (com.fitzy.apexcleaner.net.spoof.SpoofPolicy.decide(false, false, bank, false) == com.fitzy.apexcleaner.net.spoof.SpoofRoute.RELAY && cl != null && tip != null && cl.alive && usesRelay(p, h)) {
            val q = p.copyOf()
            if (com.fitzy.apexcleaner.net.spoof.PacketNat.rewrite(q, tip, true) && cl.send(q)) return
        }
        flows?.onPacket(p, h)
    }

    /** Raised on every start and stop, so a connect attempt left over from before never touches the new session. */
    @Volatile private var spoofRun = 0

    private fun startSpoof() {
        val st = com.fitzy.apexcleaner.net.spoof.SpoofState
        val run = ++spoofRun
        fun stale() = !running || run != spoofRun
        st.connected.value = false; st.connecting.value = true; st.message.value = null
        Thread({
            var err = "No relay answered"
            val code = com.fitzy.apexcleaner.core.AppSettings.spoofCountry(this)
            // Free relays come and go: try each one, then fetch a fresh list and go round once more.
            for (round in 0..1) {
                val c = runCatching { com.fitzy.apexcleaner.net.spoof.VpnGateFeed.load(this, force = round > 0) }.getOrDefault(emptyList()).firstOrNull { it.code == code }
                if (c == null) { err = "No relay list for that country right now"; continue }
                val all = c.candidates.ifEmpty { listOf(c.best) }
                if (all.all { it.ip in st.skipped.value }) st.skipped.value = emptySet()
                // The relay that was speed tested goes first, so the country runs at the speed shown.
                val tested = com.fitzy.apexcleaner.net.spoof.SpeedTest.load(this)[code]?.ip
                val relays = com.fitzy.apexcleaner.net.spoof.RelayRank.sorted(all.filter { it.ip !in st.skipped.value }).sortedBy { it.ip != tested }
                for ((i, s) in relays.withIndex()) {
                    if (stale()) return@Thread
                    st.message.value = if (round == 0 && i == 0) null else "That relay did not work. Trying another…"
                    try {
                        val cl = com.fitzy.apexcleaner.net.spoof.SpoofEngine.open(s) { fd -> protect(fd) }
                        // Only call it connected once web traffic really gets through; a dead relay would leave every page not loading.
                        if (stale() || !com.fitzy.apexcleaner.net.spoof.RelayProbe.passes(cl)) {
                            cl.close()
                            err = "The relay had no internet"
                            continue
                        }
                        cl.onPacket = { ip ->
                            val out = tunOut
                            if (out != null && cl.tunnelIp != null && ip.size >= 20 && ip[16] == cl.tunnelIp!![0] && ip[17] == cl.tunnelIp!![1] && ip[18] == cl.tunnelIp!![2] && ip[19] == cl.tunnelIp!![3] &&
                                com.fitzy.apexcleaner.net.spoof.PacketNat.rewrite(ip, LOCAL_BYTES, false)) synchronized(out) { runCatching { out.write(ip) } }
                        }
                        cl.onClosed = { why -> if (run == spoofRun) { spoof = null; st.connected.value = false; st.message.value = "$why. Your normal connection is in use. Switch Location Spoof off and on to try again." } }
                        if (stale()) { cl.close(); return@Thread }
                        if (!cl.alive) { err = "Relay connection lost"; continue }
                        spoof = cl; st.relay.value = s.ip; st.connected.value = true; st.connecting.value = false; st.message.value = null
                        return@Thread
                    } catch (e: com.fitzy.apexcleaner.net.spoof.OvpnException) { err = com.fitzy.apexcleaner.net.spoof.SpoofEngine.plain(e.message) }
                    catch (_: LinkageError) {
                        if (!stale()) { st.connecting.value = false; st.message.value = "This version of the app is missing the location engine. Using your normal connection." }
                        return@Thread
                    }
                }
            }
            if (stale()) return@Thread
            st.connecting.value = false
            st.message.value = "$err. Using your normal connection. Switch Location Spoof off and on to try again, or pick another country."
        }, "apex-spoof").start()
    }

    private fun uidsOf(pkgs: Set<String>): Set<Int> = pkgs.mapNotNull { runCatching { packageManager.getPackageUid(it, 0) }.getOrNull() }.toSet()

    /** Home-screen apps (launchers). */
    private fun homeApps(): Set<String> = runCatching {
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    /** Which app is on screen now, from Android's usage log. Needs Usage Access; without it nothing is slowed. */
    private fun pollForeground() {
        val um = getSystemService(USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val now = System.currentTimeMillis()
        val ev = um.queryEvents(lastEvents, now); lastEvents = now
        val e = android.app.usage.UsageEvents.Event()
        while (ev.hasNextEvent()) { ev.getNextEvent(e); tracker.onEvent(e.packageName, e.eventType) }
    }

    private fun bypassPackages(): Set<String> =
        setOf(packageName) + SafeLists.bankingBypassPackages + SafeLists.assistantBypassPackages + ProtectedApps.ALWAYS_PROTECTED + WhitelistStore(this).all()

    private fun loop(engine: FilterEngine, full: Boolean) {
        val fd = tun ?: return
        val input = FileInputStream(fd.fileDescriptor)
        val output = tunOut ?: FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        var count = 0
        var sidestep = com.fitzy.apexcleaner.core.AppSettings.blockSidestep(this)
        try {
            while (running) {
                val n = input.read(buf)
                if (n <= 0) continue
                TrafficLog.addPacket(buf, n)
                val pkt = buf.copyOf(n)
                val h = Packets.header(pkt)
                // The switch is re-read every 64 packets instead of on every packet.
                if (++count and 63 == 0) sidestep = com.fitzy.apexcleaner.core.AppSettings.blockSidestep(this)
                val isDns = h != null && h.proto == Packets.UDP && n >= h.ihl + 4 && Packets.u16(pkt, h.ihl + 2) == 53 &&
                    (h.dst.contentEquals(FAKE_DNS_BYTES) || sidestep)
                // A bad packet or a full thread pool must never end the loop or the app.
                runCatching {
                    when {
                        h == null || isDns -> pool.execute { runCatching { handle(pkt, engine, output) } }
                        full -> if (spoofWanted) spoofRoute(pkt, h) else flows?.onPacket(pkt, h)
                        // DNS-only mode: anything else that arrives is a hard-wired public lookup server (for example encrypted lookups by address). Refuse at once so the app falls back to the phone's lookup.
                        h.proto == Packets.TCP -> Packets.resetFor(pkt, h)?.let { r -> synchronized(output) { output.write(r) } }
                        else -> Unit
                    }
                }
            }
        } catch (_: Throwable) { /* tunnel closed */ } finally { if (tun === fd) stop() } // a restarted shield owns a new tunnel
    }

    private fun handle(p: ByteArray, engine: FilterEngine, out: FileOutputStream) {
        if (p.size < 28 || (p[0].toInt() shr 4) != 4 || p[9].toInt() != 17) return
        val ihl = (p[0].toInt() and 15) * 4
        val dport = (p[ihl + 2].toInt() and 0xff shl 8) or (p[ihl + 3].toInt() and 0xff)
        if (dport != 53 || p.size < ihl + 8) return
        val dns = p.copyOfRange(ihl + 8, p.size)
        val q = DnsPacket.parseQuestion(dns) ?: return
        val paused = AdBlock.isPaused()
        // Apps that try a private encrypted-lookup service are turned away so they use the phone's lookup (which is filtered).
        // Firefox is told "does not exist" for its canary name, the official way to keep it on the phone's lookup.
        if (!paused && com.fitzy.apexcleaner.core.AppSettings.blockSidestep(this) && !engine.userAllow.matches(q.name) && !engine.isProtected(q.name) &&
            (q.name == SidestepGuard.FIREFOX_CANARY || SidestepGuard.isPrivateLookupName(q.name))) {
            ShieldRules.record(this, q.name, true); ShieldStats.lookups.update { it + 1 }
            synchronized(out) { out.write(wrap(p, ihl, DnsPacket.nxdomainResponse(dns, q))) }
            return
        }
        // Quiet hours (PIN-locked time rules). Protected names are never touched. Not counted as ads; the 15-minute pause does not lift them.
        if (!engine.isProtected(q.name)) {
            val c = java.util.Calendar.getInstance()
            if (QuietHours.blocks(this, q.name, c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE))) {
                ShieldRules.record(this, q.name, true); ShieldStats.lookups.update { it + 1 }
                if (TrafficLog.recording) TrafficLog.addFlow(FlowEntry(System.currentTimeMillis(), dnsAsker(p, ihl), "DNS", q.name, 53, 0, 0, true, "Quiet hours"))
                synchronized(out) { out.write(wrap(p, ihl, DnsPacket.nxdomainResponse(dns, q))) }
                return
            }
        }
        // While paused, every name is answered normally; the lists come back by themselves when the 15 minutes end.
        val rawVerdict = engine.decide(q.name)
        // Ad-blocker detection scripts may load (so sites show the page, not "please allow ads"); your own Block choice still wins.
        val letThrough = rawVerdict == FilterEngine.Verdict.BLOCK && com.fitzy.apexcleaner.core.AppSettings.allowAdblockChecks(this) &&
            AdblockCheckNames.matches(q.name) && !engine.userDeny.matches(q.name)
        val verdict = if (letThrough) FilterEngine.Verdict.SAFE_PASSTHROUGH else rawVerdict
        var block = !paused && (verdict == FilterEngine.Verdict.BLOCK ||
            (verdict == FilterEngine.Verdict.ALLOW && MetaAds.isMetaAdName(q.name) && metaAdAsker(p, ihl)))
        var answer: ByteArray? = null
        if (!block) {
            answer = resolve(dns, q)
            // See through disguises: a harmless-looking name that is really an alias of a listed tracker is blocked too.
            if (!paused && answer != null && verdict == FilterEngine.Verdict.ALLOW) {
                val aliases = DnsPacket.cnameTargets(answer)
                if (aliases.isNotEmpty() && engine.decideWithAliases(q.name, aliases) == FilterEngine.Verdict.BLOCK) block = true
            }
        }
        if (spoofWanted && !block && answer != null && com.fitzy.apexcleaner.net.spoof.SpoofPolicy.bankingName(q.name, bankSet)) {
            val until = System.currentTimeMillis() + 600_000L
            DnsPacket.addresses(answer).forEach { if (it.size == 4) bankIps[ipKey(it)] = until }
        }
        ShieldRules.record(this, q.name, block); ShieldStats.lookups.update { it + 1 }
        if (block) {
            AdBlock.recordBlocked(this); ShieldStats.blocked.update { it + 1 }
            ShieldRules.appLog.recordBlocked(dnsAsker(p, ihl), q.name, System.currentTimeMillis())
            ShieldStats.recent.update { (listOf(q.name) + it).distinct().take(40) }
            answer = if (com.fitzy.apexcleaner.core.AppSettings.nxdomainReply(this)) DnsPacket.nxdomainResponse(dns, q) else DnsPacket.blockedResponse(dns, dns.size, q)
        }
        if (TrafficLog.recording) {
            if (!block && answer != null) DnsPacket.addresses(answer).forEach { TrafficLog.learn(it, q.name) }
            TrafficLog.addFlow(FlowEntry(System.currentTimeMillis(), dnsAsker(p, ihl), "DNS", q.name, 53, 0, 0, block, if (block) "Ad or tracker list" else ""))
        }
        answer ?: return
        synchronized(out) { out.write(wrap(p, ihl, answer)) }
    }

    /** True when the app asking is an ordinary non-Meta, non-browser app, so Meta ad names can be blocked for it. */
    private fun metaAdAsker(p: ByteArray, ihl: Int): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val sport = (p[ihl].toInt() and 0xff shl 8) or (p[ihl + 1].toInt() and 0xff)
        val uid = cm.getConnectionOwnerUid(17, java.net.InetSocketAddress(InetAddress.getByAddress(p.copyOfRange(12, 16)), sport),
            java.net.InetSocketAddress(InetAddress.getByAddress(FAKE_DNS_BYTES), 53))
        val pkgs = packageManager.getPackagesForUid(uid)?.toList().orEmpty()
        MetaAds.shouldBlockFor("graph.facebook.com", pkgs) { AdNoticeRules.isBrowser(it) }
    }.getOrDefault(false)

    /** Cached answer at once (even one that just ran out, while a fresh one is fetched); otherwise ask the servers. */
    private fun resolve(query: ByteArray, q: DnsPacket.Question): ByteArray? {
        val hit = dnsCache.lookup(query, q)
        if (hit != null) { if (hit.stale) refresh(query, q); return hit.answer }
        val a = fetch(query)
        if (a != null) dnsCache.put(q, a, query)
        return a
    }

    /** Fetches a new answer in the background and swaps it into the cache. */
    private fun refresh(query: ByteArray, q: DnsPacket.Question) {
        val k = "${q.name}|${q.type}"
        if (!refreshing.add(k)) return
        val copy = query.copyOf()
        runCatching { relayPool.execute { try { fetch(copy)?.let { dnsCache.put(q, it, copy) } } finally { refreshing.remove(k) } } }.onFailure { refreshing.remove(k) }
    }

    /** Refreshes the busiest names that are about to run out (never ones you have since blocked). */
    private fun prefetch(limit: Int) {
        val engine = ShieldRules.live
        dnsCache.dueForRefresh(limit).forEach { qb ->
            val q = DnsPacket.parseQuestion(qb) ?: return@forEach
            if (engine?.decide(q.name) == FilterEngine.Verdict.BLOCK) return@forEach
            refresh(qb, q)
        }
    }

    /** Every 15 seconds: refresh favourites (screen on only), keep encrypted connections warm, save the cache now and then. */
    private fun dnsTick() {
        dnsTicks++
        if (bankIps.isNotEmpty()) { val t = System.currentTimeMillis(); bankIps.entries.removeIf { it.value < t } }
        if ((getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive) {
            prefetch(15)
            if (dnsTicks % 3 == 0) relayPool.execute { runCatching { warm() } }
        }
        if (dnsTicks % 20 == 0) relayPool.execute { runCatching { saveCache() } }
    }

    /** A tiny lookup to each encrypted server, so the secure connection is already open when a real lookup needs it. */
    private fun warm() {
        if (!com.fitzy.apexcleaner.core.AppSettings.encryptedDns(this)) return
        val ping = byteArrayOf(0x5A, 0x5A, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 1)
        doh(ping, DOH_CLOUDFLARE); doh(ping, DOH_GOOGLE)
    }

    private fun cacheFile() = java.io.File(filesDir, "dns_cache.bin")
    private fun loadCache() { val f = cacheFile(); if (f.isFile && f.length() < 8_000_000) dnsCache.import(f.readBytes()) }
    private fun saveCache() {
        if (dnsCache.size == 0) return
        val tmp = java.io.File(filesDir, "dns_cache.tmp")
        tmp.writeBytes(dnsCache.export()); if (!tmp.renameTo(cacheFile())) tmp.delete()
    }

    /**
     * Asks the lookup servers, fastest plan first. Encrypted lookups go to two encrypted servers (the second only if the first is
     * slow); plain lookups only as a late fallback. With "Use my network's lookup server" on, the router or carrier answers first.
     */
    private fun fetch(query: ByteArray): ByteArray? {
        val enc = com.fitzy.apexcleaner.core.AppSettings.encryptedDns(this)
        val r = if (com.fitzy.apexcleaner.core.AppSettings.routerDns(this)) routerDns() else null
        val cf = DnsUpstream.Source { doh(it, DOH_CLOUDFLARE) }
        val gg = DnsUpstream.Source { doh(it, DOH_GOOGLE) }
        val p1 = DnsUpstream.Source { udp(it, FALLBACK_DNS, null) }
        val p2 = DnsUpstream.Source { udp(it, FALLBACK_DNS_2, null) }
        val rs = DnsUpstream.Source { udp(it, r!!.addr.hostAddress!!, r.net) }
        val plan = ArrayList<DnsUpstream.Attempt>()
        fun add(delayMs: Long, s: DnsUpstream.Source) { plan += DnsUpstream.Attempt(delayMs, s) }
        if (enc) {
            if (r != null) { add(0, rs); add(250, cf); add(400, gg); add(1500, p1) } else { add(0, cf); add(120, gg); add(1200, p1) }
        } else {
            if (r != null) { add(0, rs); add(200, p1); add(350, p2) } else { add(0, p1); add(120, p2) }
        }
        return upstream.resolve(query, plan)
    }

    /** The lookup server of the Wi-Fi, cable or mobile network underneath the shield (found again every 30 seconds). */
    private fun routerDns(): Router? {
        val t = System.currentTimeMillis()
        if (t - routerAt < 30_000) return router
        routerAt = t
        router = runCatching {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            cm.allNetworks.mapNotNull { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) || !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@mapNotNull null
                val a = cm.getLinkProperties(n)?.dnsServers?.firstOrNull { it is java.net.Inet4Address && !it.address.contentEquals(FAKE_DNS_BYTES) && !it.isLoopbackAddress && !it.isAnyLocalAddress }
                    ?: return@mapNotNull null
                val home = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
                (if (home) 0 else 1) to Router(n, a)
            }.minByOrNull { it.first }?.second
        }.getOrNull()
        return router
    }

    /** One encrypted lookup. The connection is kept open by the system between lookups. */
    private fun doh(query: ByteArray, url: String): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpsURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.useCaches = false; c.connectTimeout = 2500; c.readTimeout = 2500
        c.setRequestProperty("Content-Type", "application/dns-message"); c.setRequestProperty("Accept", "application/dns-message")
        c.outputStream.use { it.write(query) }
        if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else { runCatching { c.errorStream?.close() }; null }
    }.getOrNull()

    private fun udp(query: ByteArray, host: String, net: android.net.Network?): ByteArray? = runCatching {
        DatagramSocket().use { s ->
            net?.bindSocket(s)
            s.soTimeout = 2500
            s.connect(InetAddress.getByName(host), 53) // only that server's replies are accepted
            s.send(DatagramPacket(query, query.size))
            val r = DatagramPacket(ByteArray(4096), 4096); s.receive(r); r.data.copyOf(r.length)
        }
    }.getOrNull()

    /** Builds the reply packet: addresses and ports swapped, new IPv4 header checksum, UDP checksum left at 0. */
    private val uidPkg = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private fun appLabel(uid: Int): String = if (uid < 0) "unknown app" else uidPkg.getOrPut(uid) { runCatching { packageManager.getPackagesForUid(uid)?.firstOrNull() }.getOrNull() ?: "uid $uid" }

    /** Names the app behind a DNS question for Live Traffic; only called while recording. */
    private fun dnsAsker(p: ByteArray, ihl: Int): String = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 29) return "unknown app"
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val sport = (p[ihl].toInt() and 0xff shl 8) or (p[ihl + 1].toInt() and 0xff)
        appLabel(cm.getConnectionOwnerUid(17, java.net.InetSocketAddress(InetAddress.getByAddress(p.copyOfRange(12, 16)), sport), java.net.InetSocketAddress(InetAddress.getByAddress(p.copyOfRange(16, 20)), 53)))
    }.getOrDefault("unknown app")

    private fun wrap(req: ByteArray, ihl: Int, payload: ByteArray): ByteArray {
        val total = 20 + 8 + payload.size
        val o = ByteArray(total)
        o[0] = 0x45; o[2] = (total shr 8).toByte(); o[3] = total.toByte(); o[8] = 64; o[9] = 17
        System.arraycopy(req, 16, o, 12, 4); System.arraycopy(req, 12, o, 16, 4)
        var sum = 0
        for (i in 0 until 20 step 2) sum += (o[i].toInt() and 0xff shl 8) or (o[i + 1].toInt() and 0xff)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        val ck = sum.inv() and 0xffff; o[10] = (ck shr 8).toByte(); o[11] = ck.toByte()
        System.arraycopy(req, ihl + 2, o, 20, 2); System.arraycopy(req, ihl, o, 22, 2)
        val ul = 8 + payload.size; o[24] = (ul shr 8).toByte(); o[25] = ul.toByte()
        System.arraycopy(payload, 0, o, 28, payload.size)
        TrafficLog.addPacket(o, o.size)
        return o
    }

    private fun stop() {
        runCatching { tunOut = null }
        ticks.forEach { it.cancel(false) }; ticks.clear()
        running = false; ShieldStats.running.value = false; ShieldStats.limiterOn.value = false; ShieldStats.limiting.value = false; ShieldStats.listNames.value = 0
        runCatching { saveCache() }
        runCatching { spoof?.close() }; spoof = null; spoofWanted = false; spoofRun++; com.fitzy.apexcleaner.net.spoof.SpoofState.connecting.value = false; com.fitzy.apexcleaner.net.spoof.SpoofState.connected.value = false; bankIps.clear()
        ShieldRules.live = null; dnsCache.clear(); ShieldRules.save(this); AdBlock.save(this); flows?.closeAll(); flows = null
        runCatching { tun?.close() }; tun = null
        com.fitzy.apexcleaner.core.Notifier.refresh(this, force = true)
        stopSelf()
    }

    override fun onRevoke() { stop() }
    override fun onDestroy() { running = false; ShieldStats.running.value = false; pool.shutdownNow(); relayPool.shutdownNow(); timer.shutdownNow(); starter.shutdownNow(); super.onDestroy() }

    companion object {
        const val FAIL_TEXT = "The ad shield could not start. Android may have switched its VPN permission to another app. Turn the shield on again and accept the permission."
        const val ACTION_STOP = "com.fitzy.apexcleaner.STOP_SHIELD"
        const val EXTRA_KEEP_SPOOF = "keep_spoof"
        private const val LOCAL_ADDR = "10.111.222.1"
        private const val FAKE_DNS = "10.111.222.2"
        private val LOCAL_BYTES = byteArrayOf(10, 111.toByte(), 222.toByte(), 1)
        private val FAKE_DNS_BYTES = byteArrayOf(10, 111.toByte(), 222.toByte(), 2)
        // Encrypted servers are reached by address (no extra name lookup first); both publish certificates for these addresses.
        private const val DOH_CLOUDFLARE = "https://1.1.1.1/dns-query"
        private const val DOH_GOOGLE = "https://8.8.8.8/dns-query"
        private const val FALLBACK_DNS = "1.1.1.1"
        private const val FALLBACK_DNS_2 = "8.8.8.8"

        fun start(ctx: Context) { ctx.startService(Intent(ctx, ApexVpnService::class.java)) }
        fun stop(ctx: Context, keepSpoof: Boolean = false) { ctx.startService(Intent(ctx, ApexVpnService::class.java).setAction(ACTION_STOP).putExtra(EXTRA_KEEP_SPOOF, keepSpoof)) }
    }
}
