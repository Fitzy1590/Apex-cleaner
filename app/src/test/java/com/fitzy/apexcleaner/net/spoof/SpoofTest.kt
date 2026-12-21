package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.SafeLists
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpoofTest {
    private val ovpn = "client\ndev tun\nproto tcp\nremote 1.2.3.4 443\ncipher AES-128-CBC\nauth SHA1\n<ca>\nx\n</ca>\n"
    private val b64 = Base64.getEncoder().encodeToString(ovpn.toByteArray())
    private val csv = "*vpn_servers\n#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64\n" +
        "a,1.1.1.1,900,42,100000,Japan,JP,3,1,1,1,x,op,m,$b64\n" +
        "b,2.2.2.2,500,30,100000,Japan,JP,3,1,1,1,x,op,m,$b64\n" +
        "c,3.3.3.3,700,-,100000,Korea Republic of,KR,3,1,1,1,x,op,m,$b64\n" +
        "bad,row\n" +
        "d,4.4.4.4,700,80,1,United States,US,3,1,1,1,x,op,m,\n*\n"

    @Test fun parsesRowsAndSkipsBadOnes() {
        val s = VpnGateFeed.parse(csv)
        assertEquals(3, s.size)
        assertEquals(-1, s[2].pingMs)
        assertEquals("JP", s[0].countryCode)
    }

    @Test fun emptyOrHeaderlessInputGivesNothing() {
        assertTrue(VpnGateFeed.parse("").isEmpty())
        assertTrue(VpnGateFeed.parse("<html>nope</html>").isEmpty())
    }

    @Test fun bestRelayPerCountryUsesKnownPingThenScore() {
        val c = VpnGateFeed.countries(VpnGateFeed.parse(csv))
        assertEquals(listOf("JP", "KR"), c.map { it.code })
        assertEquals("a", c[0].best.host)
        assertEquals(2, c[0].relays)
        assertEquals(-1, c[1].pingMs)
    }

    @Test fun flagFromCode() {
        assertEquals("\uD83C\uDDEF\uD83C\uDDF5", VpnGateFeed.flag("jp"))
        assertEquals("", VpnGateFeed.flag("J"))
    }

    @Test fun decodesProfile() {
        val p = OvpnProfile.parse(OvpnProfile.decode(b64)!!)
        assertEquals("1.2.3.4", p.host); assertEquals(443, p.port); assertTrue(p.tcp)
        assertNull(p.problem)
        assertNull(OvpnProfile.decode("%%%"))
    }

    @Test fun oldCipherIsRefusedWithReason() {
        val p = OvpnProfile.parse(ovpn.replace("AES-128-CBC", "BF-CBC"))
        assertNotNull(p.problem)
    }

    @Test fun bankingNamesMatchParentDomains() {
        val b = SafeLists.bankingDomains.toSet()
        assertTrue(SpoofPolicy.bankingName("www.chase.com.", b))
        assertTrue(SpoofPolicy.bankingName("secure.login.chase.com", b))
        assertFalse(SpoofPolicy.bankingName("example.org", b))
        assertFalse(SpoofPolicy.bankingName("com", b))
    }

    @Test fun routingRules() {
        assertEquals(SpoofRoute.OUTSIDE, SpoofPolicy.decide(true, true, false, true))
        assertEquals(SpoofRoute.OUTSIDE, SpoofPolicy.decide(false, false, true, false))
        assertEquals(SpoofRoute.BLOCKED, SpoofPolicy.decide(false, true, false, false))
        assertEquals(SpoofRoute.BLOCKED, SpoofPolicy.decide(false, false, false, true))
        assertEquals(SpoofRoute.RELAY, SpoofPolicy.decide(false, false, false, false))
    }
}
