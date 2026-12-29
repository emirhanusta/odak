package dev.odak.service

/** Minimal helpers to parse DNS queries inside IPv4/UDP and to build the reply packet. */
object DnsPacket {
    class Query(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dns: ByteArray,
        val name: String?,
    )

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    fun parseQuery(p: ByteArray): Query? {
        if (p.size < 28 || (p[0].toInt() shr 4) != 4) return null
        val ihl = (p[0].toInt() and 0x0F) * 4
        val total = minOf(u16(p, 2), p.size)
        if (p[9].toInt() != 17 || total < ihl + 8) return null // UDP only
        val dstPort = u16(p, ihl + 2)
        if (dstPort != 53) return null
        val dns = p.copyOfRange(ihl + 8, total)
        if (dns.size < 12) return null
        return Query(
            srcIp = p.copyOfRange(12, 16),
            dstIp = p.copyOfRange(16, 20),
            srcPort = u16(p, ihl),
            dstPort = dstPort,
            dns = dns,
            name = questionName(dns),
        )
    }

    /** Reads the domain name in the DNS question (questions do not use compression). */
    fun questionName(dns: ByteArray): String? {
        if (u16(dns, 4) < 1) return null
        var i = 12
        val parts = mutableListOf<String>()
        while (i < dns.size) {
            val len = dns[i].toInt() and 0xFF
            if (len == 0) return parts.joinToString(".").lowercase()
            if (len and 0xC0 != 0 || i + 1 + len > dns.size) return null
            parts += String(dns, i + 1, len, Charsets.US_ASCII)
            i += 1 + len
        }
        return null
    }

    /** Builds an NXDOMAIN reply that keeps the header and question of the query. */
    fun nxdomain(query: ByteArray): ByteArray {
        // Find the end of the question section (name + QTYPE + QCLASS)
        var i = 12
        while (i < query.size && query[i].toInt() != 0) i += 1 + (query[i].toInt() and 0xFF)
        val end = minOf(i + 5, query.size)
        val r = query.copyOfRange(0, end)
        r[2] = (0x80 or (query[2].toInt() and 0x79)).toByte() // QR=1, opcode and RD are kept
        r[3] = 0x83.toByte() // RA=1, RCODE=3 (NXDOMAIN)
        r[4] = 0; r[5] = 1 // QDCOUNT=1
        for (k in 6..11) r[k] = 0 // AN/NS/AR = 0
        return r
    }

    /** Wraps the DNS reply in an IPv4/UDP packet that goes back to the source of the query. */
    fun buildUdpReply(q: Query, payload: ByteArray): ByteArray {
        val total = 20 + 8 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[6] = 0x40 // Don't fragment
        p[8] = 64 // TTL
        p[9] = 17 // UDP
        System.arraycopy(q.dstIp, 0, p, 12, 4)
        System.arraycopy(q.srcIp, 0, p, 16, 4)
        val sum = checksum(p, 0, 20)
        p[10] = (sum shr 8).toByte(); p[11] = sum.toByte()
        p[20] = (q.dstPort shr 8).toByte(); p[21] = q.dstPort.toByte()
        p[22] = (q.srcPort shr 8).toByte(); p[23] = q.srcPort.toByte()
        val udpLen = 8 + payload.size
        p[24] = (udpLen shr 8).toByte(); p[25] = udpLen.toByte()
        // The UDP checksum is optional in IPv4; it is left at 0.
        System.arraycopy(payload, 0, p, 28, payload.size)
        return p
    }

    private fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i < off + len - 1) {
            sum += u16(b, i)
            i += 2
        }
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }
}
