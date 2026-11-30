package com.example.dnsshield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketCodecTest {
    @Test
    fun parsesIpv4UdpDnsQuestion() {
        val dns = dnsQuery("ads.example.com")
        val packet = ipv4UdpPacket(dns)
        val query = DnsPacketCodec.parseIpv4Udp(packet, packet.size)

        assertNotNull(query)
        assertEquals("ads.example.com", query?.domain)
        assertEquals(12345, query?.clientPort)
    }

    @Test
    fun createsNxDomainAnswerWithQuestionPreserved() {
        val dns = dnsQuery("ads.example.com")
        val response = DnsPacketCodec.makeNxDomain(dns)

        assertNotNull(response)
        assertEquals(dns[0], response!![0])
        assertEquals(dns[1], response[1])
        assertEquals(0x81, response[2].toInt() and 0xFF)
        assertEquals(0x83, response[3].toInt() and 0xFF)
        assertEquals(1, response[5].toInt() and 0xFF)
        assertTrue(response.size < 512)
    }

    @Test
    fun matchesSubdomainsForBlockRules() {
        assertTrue(DnsPacketCodec.isBlockedDomain("img.doubleclick.net", true, false))
        assertTrue(!DnsPacketCodec.isBlockedDomain("notdoubleclick.net", true, false))
    }


    @Test
    fun trimsOversizedDnsResponsesAndSetsTruncatedFlag() {
        val oversized = ByteArray(2000)
        oversized[2] = 0x81.toByte()
        val trimmed = DnsPacketCodec.fitDnsResponseToMtu(oversized)
        assertEquals(1472, trimmed.size)
        assertTrue((trimmed[2].toInt() and 0x02) != 0)
    }

    private fun dnsQuery(domain: String): ByteArray {
        val question = domain.split('.').flatMap { label ->
            listOf(label.length.toByte()) + label.toByteArray(Charsets.US_ASCII).toList()
        }.toByteArray() + byteArrayOf(0, 0, 1, 0, 1)
        return byteArrayOf(
            0x12, 0x34, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00
        ) + question
    }

    private fun ipv4UdpPacket(dns: ByteArray): ByteArray {
        val packet = ByteArray(20 + 8 + dns.size)
        packet[0] = 0x45
        val total = packet.size
        packet[2] = (total ushr 8).toByte()
        packet[3] = total.toByte()
        packet[8] = 64
        packet[9] = 17
        packet[12] = 10
        packet[15] = 2
        packet[16] = 10
        packet[19] = 1
        packet[20] = 0x30
        packet[21] = 0x39
        packet[22] = 0
        packet[23] = 53
        val udpLength = 8 + dns.size
        packet[24] = (udpLength ushr 8).toByte()
        packet[25] = udpLength.toByte()
        dns.copyInto(packet, 28)
        return packet
    }
}
