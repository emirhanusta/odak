package dev.odak

import dev.odak.service.DnsPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DnsPacketTest {
    /** IPv4/UDP packet with an A query for youtube.com. */
    private fun queryPacket(): ByteArray {
        val name = "youtube.com".split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() } + 0.toByte()
        val dns = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) + name.toByteArray() + byteArrayOf(0, 1, 0, 1)
        val total = 28 + dns.size
        val ip = ByteArray(total)
        ip[0] = 0x45; ip[2] = (total shr 8).toByte(); ip[3] = total.toByte(); ip[8] = 64; ip[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(ip, 12)
        byteArrayOf(10, 111, 222.toByte(), 2).copyInto(ip, 16)
        ip[20] = 0xC3.toByte(); ip[21] = 0x50 // source port 50000
        ip[22] = 0; ip[23] = 53
        ip[24] = ((8 + dns.size) shr 8).toByte(); ip[25] = (8 + dns.size).toByte()
        dns.copyInto(ip, 28)
        return ip
    }

    @Test fun parsesQueryName() {
        val q = DnsPacket.parseQuery(queryPacket())
        assertNotNull(q)
        assertEquals("youtube.com", q!!.name)
        assertEquals(50000, q.srcPort)
    }

    @Test fun nxdomainKeepsIdAndQuestion() {
        val q = DnsPacket.parseQuery(queryPacket())!!
        val r = DnsPacket.nxdomain(q.dns)
        assertEquals(0x12, r[0].toInt()); assertEquals(0x34, r[1].toInt())
        assertEquals(0x81, r[2].toInt() and 0xFF) // QR + RD
        assertEquals(3, r[3].toInt() and 0x0F) // NXDOMAIN
        assertEquals(q.dns.size, r.size)
        assertEquals("youtube.com", DnsPacket.questionName(r))
    }

    @Test fun replySwapsAddressesAndHasValidChecksum() {
        val q = DnsPacket.parseQuery(queryPacket())!!
        val p = DnsPacket.buildUdpReply(q, DnsPacket.nxdomain(q.dns))
        assertEquals(2, p[15].toInt()) // source = DNS address
        assertEquals(1, p[19].toInt()) // destination = client
        assertEquals(53, ((p[20].toInt() and 0xFF) shl 8) or (p[21].toInt() and 0xFF))
        var sum = 0L
        for (i in 0 until 20 step 2) sum += ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        assertEquals(0xFFFF, sum.toInt())
    }
}
