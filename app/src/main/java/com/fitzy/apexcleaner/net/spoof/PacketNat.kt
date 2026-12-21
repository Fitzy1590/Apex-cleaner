package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.Packets

/** Swaps one address of an IPv4 packet in place and fixes the checksums (TCP, UDP and the IP header; ICMP has no address in its checksum). */
object PacketNat {
    private fun fix(old: Int, neu: Int, sum: Int): Int {
        // RFC 1624 incremental update, one 16-bit word at a time.
        var s = (sum.inv() and 0xffff) + (old.inv() and 0xffff) + neu
        while (s shr 16 != 0) s = (s and 0xffff) + (s shr 16)
        return s.inv() and 0xffff
    }

    /** [srcSide] true rewrites the source address, false the destination. Returns false when the packet is not a plain IPv4 packet. */
    fun rewrite(p: ByteArray, addr: ByteArray, srcSide: Boolean): Boolean {
        val h = Packets.header(p) ?: return false
        val at = if (srcSide) 12 else 16
        val o1 = Packets.u16(p, at); val o2 = Packets.u16(p, at + 2)
        val n1 = Packets.u16(addr, 0); val n2 = Packets.u16(addr, 2)
        System.arraycopy(addr, 0, p, at, 4)
        Packets.put16(p, 10, fix(o2, n2, fix(o1, n1, Packets.u16(p, 10))))
        val l4 = when (h.proto) { Packets.TCP -> h.ihl + 16; Packets.UDP -> h.ihl + 6; else -> -1 }
        if (l4 >= 0 && p.size >= l4 + 2) {
            val old = Packets.u16(p, l4)
            if (!(h.proto == Packets.UDP && old == 0)) {
                var c = fix(o2, n2, fix(o1, n1, old))
                if (h.proto == Packets.UDP && c == 0) c = 0xffff
                Packets.put16(p, l4, c)
            }
        }
        return true
    }
}
