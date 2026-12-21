package com.fitzy.apexcleaner.net.spoof

/** Where one piece of traffic goes while Location Spoof is on. Bank, protected and blocked rules always win over the relay. */
enum class SpoofRoute { OUTSIDE, RELAY, BLOCKED }

object SpoofPolicy {
    fun bankingName(name: String, banking: Set<String>): Boolean {
        var n = name.trim().trimEnd('.').lowercase()
        while (true) {
            if (n in banking) return true
            val i = n.indexOf('.')
            if (i < 0 || n.indexOf('.', i + 1) < 0) return false
            n = n.substring(i + 1)
        }
    }

    /** [bypassApp]: bank, push, clock, launcher, listener, alarm, protected or whitelisted app. [bankIp]: address recently answered for a banking name. */
    fun decide(bypassApp: Boolean, blockedName: Boolean, bankIp: Boolean, ipv6: Boolean): SpoofRoute = when {
        bypassApp || bankIp -> SpoofRoute.OUTSIDE
        blockedName || ipv6 -> SpoofRoute.BLOCKED
        else -> SpoofRoute.RELAY
    }
}
