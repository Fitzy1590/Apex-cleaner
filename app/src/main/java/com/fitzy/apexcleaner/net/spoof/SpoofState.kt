package com.fitzy.apexcleaner.net.spoof

import kotlinx.coroutines.flow.MutableStateFlow

/** What the Shield card shows. Connecting needs the tunnel engine, which is the next build step: until then [engineReady] is false. */
object SpoofState {
    const val engineReady = false
    val selected = MutableStateFlow<CountryOption?>(null)
    val message = MutableStateFlow<String?>(null)
    val connected = MutableStateFlow(false)
}
