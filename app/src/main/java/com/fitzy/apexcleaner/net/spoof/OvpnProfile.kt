package com.fitzy.apexcleaner.net.spoof

import java.util.Base64

/** The few facts we need from a relay's .ovpn profile. [problem] is a plain reason when Apex cannot use it. */
data class OvpnProfile(
    val host: String, val port: Int, val tcp: Boolean, val cipher: String, val auth: String, val lzo: Boolean, val hasCa: Boolean, val problem: String?,
) {
    companion object {
        fun decode(b64: String): String? = runCatching { String(Base64.getDecoder().decode(b64.filterNot { it.isWhitespace() }), Charsets.UTF_8) }.getOrNull()

        fun parse(text: String): OvpnProfile {
            var host = ""; var port = 1194; var tcp = false; var cipher = "BF-CBC"; var auth = "SHA1"; var lzo = false
            for (raw in text.lineSequence()) {
                val t = raw.trim().split(Regex("\\s+"))
                when (t[0]) {
                    "remote" -> if (host.isEmpty() && t.size >= 2) { host = t[1]; t.getOrNull(2)?.toIntOrNull()?.let { port = it } }
                    "proto" -> tcp = t.getOrNull(1)?.startsWith("tcp") == true
                    "cipher" -> t.getOrNull(1)?.let { cipher = it }
                    "auth" -> t.getOrNull(1)?.let { auth = it }
                    "comp-lzo" -> lzo = true
                }
            }
            val hasCa = text.contains("<ca>") && text.contains("</ca>")
            val problem = when {
                host.isEmpty() -> "Relay profile has no address"
                !hasCa -> "Relay profile has no certificate"
                text.contains("tls-auth") || text.contains("tls-crypt") -> "Relay profile uses an extra control key"
                cipher.uppercase() !in SUPPORTED -> "Relay uses an old cipher ($cipher)"
                else -> null
            }
            return OvpnProfile(host, port, tcp, cipher, auth, lzo, hasCa, problem)
        }

        /** Ciphers the planned tunnel will handle (decided in the engine step). */
        val SUPPORTED = setOf("AES-128-CBC", "AES-256-CBC")
    }
}
