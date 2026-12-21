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
    fun open(s: VpnGateServer, protectFd: (Int) -> Boolean): OvpnEngine {
        val text = OvpnProfile.decode(s.ovpnBase64) ?: throw OvpnException("Relay profile unreadable")
        OvpnEngine.protectFd = protectFd
        val c = OvpnEngine(text)
        c.connect()
        return c
    }
}
