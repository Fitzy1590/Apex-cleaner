package com.fitzy.apexcleaner.net.spoof

import kotlinx.coroutines.flow.MutableStateFlow

/** What the Shield card shows. [wanted] lives in memory only, so Location Spoof is off after every restart or reboot. */
object SpoofState {
    val wanted = MutableStateFlow(false)
    val selected = MutableStateFlow<CountryOption?>(null)
    val message = MutableStateFlow<String?>(null)
    val connected = MutableStateFlow(false)
}

/** Opens a tunnel to one relay. Throws [OvpnException] with a plain reason. */
object SpoofEngine {
    fun open(s: VpnGateServer, protectTcp: (java.net.Socket) -> Unit, protectUdp: (java.net.DatagramSocket) -> Unit): OvpnClient {
        SpoofDiag.add("try relay (list ping ${s.pingMs} ms, score ${s.score})")
        val text = OvpnProfile.decode(s.ovpnBase64) ?: throw OvpnException("Relay profile unreadable")
        val prof = OvpnProfile.parse(text)
        prof.problem?.let { SpoofDiag.add("profile refused: $it"); throw OvpnException(it) }
        val c = OvpnClient(text, prof, protectTcp, protectUdp)
        c.connect(12_000)
        return c
    }
}
