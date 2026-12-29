package com.fitzy.apexcleaner.net.spoof

import kotlinx.coroutines.flow.MutableStateFlow

/** What the Shield card shows. [wanted] lives in memory only, so Location Spoof is off after every restart or reboot. */
object SpoofState {
    val wanted = MutableStateFlow(false)
    val selected = MutableStateFlow<CountryOption?>(null)
    val message = MutableStateFlow<String?>(null)
    val connected = MutableStateFlow(false)
    /** True only while relays are still being tried. */
    val connecting = MutableStateFlow(false)
    /** The relay in use, and relays the owner asked to leave (this session only). */
    val relay = MutableStateFlow<String?>(null)
    val skipped = MutableStateFlow<Set<String>>(emptySet())
}

/** Opens a tunnel to one relay. Throws [OvpnException] with a plain reason. */
object SpoofEngine {
    /** Engine error codes, in everyday words. */
    fun plain(error: String?): String = when {
        error == null -> "No relay answered"
        "AUTH_FAILED" in error -> "The relay refused the sign-in"
        "TIMEOUT" in error || "did not answer" in error -> "The relay did not answer"
        else -> "Could not connect to the relay"
    }

    fun open(s: VpnGateServer, protectFd: (Int) -> Boolean): OvpnEngine {
        val text = OvpnProfile.decode(s.ovpnBase64) ?: throw OvpnException("Relay profile unreadable")
        OvpnEngine.protectFd = protectFd
        val c = OvpnEngine(text)
        c.connect()
        return c
    }
}
