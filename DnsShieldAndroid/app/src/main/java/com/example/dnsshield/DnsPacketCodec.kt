package com.example.dnsshield

/** Minimal IPv4/UDP DNS packet codec used by the local DNS-only VPN interface. */
internal object DnsPacketCodec {
    data class Query(
        val clientIp: ByteArray,
        val localDnsIp: ByteArray,
        val clientPort: Int,
        val dnsPayload: ByteArray,
        val domain: String
    )

    fun parseIpv4Udp(packet: ByteArray, packetLength: Int): Query? {
        if (packetLength < 28) return null
        if ((packet[0].toInt() ushr 4 and 0x0F) != 4) return null
        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || packetLength < ipHeaderLength + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP only

        val totalLength = readU16(packet, 2)
        if (totalLength < ipHeaderLength + 8 || totalLength > packetLength) return null

        val sourcePort = readU16(packet, ipHeaderLength)
        val destinationPort = readU16(packet, ipHeaderLength + 2)
        if (destinationPort != 53) return null

        val udpLength = readU16(packet, ipHeaderLength + 4)
        if (udpLength < 8 || ipHeaderLength + udpLength > totalLength) return null

        val dnsStart = ipHeaderLength + 8
        val dnsLength = udpLength - 8
        if (dnsLength < 17) return null
        val dnsPayload = packet.copyOfRange(dnsStart, dnsStart + dnsLength)
        val domain = parseQuestionName(dnsPayload) ?: return null

        return Query(
            clientIp = packet.copyOfRange(12, 16),
            localDnsIp = packet.copyOfRange(16, 20),
            clientPort = sourcePort,
            dnsPayload = dnsPayload,
            domain = domain
        )
    }

    fun makeNxDomain(query: ByteArray): ByteArray? {
        if (query.size < 17) return null
        val questionEnd = questionEndOffset(query) ?: return null
        if (questionEnd + 4 > query.size) return null

        val response = query.copyOfRange(0, questionEnd + 4)
        val originalFlags = readU16(response, 2)
        // QR=1, RA=1, preserve useful request flags, and set RCODE=3 (NXDOMAIN).
        val flags = ((originalFlags or 0x8080) and 0xFFF0) or 0x0003
        writeU16(response, 2, flags)
        writeU16(response, 4, 1) // QDCOUNT
        writeU16(response, 6, 0) // ANCOUNT
        writeU16(response, 8, 0) // NSCOUNT
        writeU16(response, 10, 0) // ARCOUNT
        return response
    }

    /** Keep the generated IPv4 packet within the configured TUN MTU. */
    fun fitDnsResponseToMtu(dnsResponse: ByteArray, mtu: Int = 1500): ByteArray {
        val maxDnsLength = (mtu - 20 - 8).coerceAtLeast(12)
        if (dnsResponse.size <= maxDnsLength) return dnsResponse
        val truncated = dnsResponse.copyOf(maxDnsLength)
        // DNS TC (truncated) flag: 0x0200 in the 16-bit flags field.
        truncated[2] = (truncated[2].toInt() or 0x02).toByte()
        return truncated
    }

    fun makeIpv4UdpResponse(query: Query, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLength = 20
        val udpHeaderLength = 8
        val totalLength = ipHeaderLength + udpHeaderLength + dnsResponse.size
        require(totalLength <= 65_535) { "DNS response is too large for one IPv4 packet" }

        val packet = ByteArray(totalLength)
        packet[0] = 0x45
        packet[1] = 0
        writeU16(packet, 2, totalLength)
        writeU16(packet, 4, 0) // identification
        writeU16(packet, 6, 0x4000) // don't fragment
        packet[8] = 64
        packet[9] = 17 // UDP
        packet[10] = 0
        packet[11] = 0
        query.localDnsIp.copyInto(packet, 12)
        query.clientIp.copyInto(packet, 16)

        val checksum = ipv4HeaderChecksum(packet, ipHeaderLength)
        writeU16(packet, 10, checksum)

        val udpOffset = ipHeaderLength
        writeU16(packet, udpOffset, 53)
        writeU16(packet, udpOffset + 2, query.clientPort)
        writeU16(packet, udpOffset + 4, udpHeaderLength + dnsResponse.size)
        writeU16(packet, udpOffset + 6, 0) // optional for IPv4 UDP
        dnsResponse.copyInto(packet, udpOffset + udpHeaderLength)
        return packet
    }

    fun isBlockedDomain(domain: String, blockAds: Boolean, blockTrackers: Boolean): Boolean {
        val normalized = domain.trimEnd('.').lowercase()
        if (blockAds && matchesDomain(normalized, AD_DOMAINS)) return true
        if (blockTrackers && matchesDomain(normalized, TRACKER_DOMAINS)) return true
        return false
    }

    private fun matchesDomain(domain: String, entries: Set<String>): Boolean =
        entries.any { domain == it || domain.endsWith(".$it") }

    private fun parseQuestionName(message: ByteArray): String? {
        val end = questionEndOffset(message) ?: return null
        if (end + 4 > message.size) return null
        val labels = mutableListOf<String>()
        var cursor = 12
        while (cursor < end) {
            val length = message[cursor].toInt() and 0xFF
            if (length == 0) break
            if (length and 0xC0 != 0 || cursor + 1 + length > end) return null
            val label = message.copyOfRange(cursor + 1, cursor + 1 + length)
                .toString(Charsets.US_ASCII)
            labels += label
            cursor += 1 + length
        }
        return labels.joinToString(".").lowercase().takeIf { it.isNotBlank() }
    }

    private fun questionEndOffset(message: ByteArray): Int? {
        if (message.size < 17 || readU16(message, 4) < 1) return null
        var cursor = 12
        while (cursor < message.size) {
            val length = message[cursor].toInt() and 0xFF
            cursor++
            if (length == 0) return cursor
            if (length and 0xC0 != 0 || length > 63 || cursor + length > message.size) return null
            cursor += length
        }
        return null
    }

    private fun ipv4HeaderChecksum(packet: ByteArray, length: Int): Int {
        var sum = 0L
        var index = 0
        while (index < length) {
            sum += (((packet[index].toInt() and 0xFF) shl 8) or
                (packet[index + 1].toInt() and 0xFF)).toLong()
            index += 2
        }
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun writeU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private val AD_DOMAINS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "adservice.google.com",
        "adnxs.com",
        "adform.net",
        "ads.yahoo.com",
        "taboola.com",
        "outbrain.com"
    )

    private val TRACKER_DOMAINS = setOf(
        "google-analytics.com",
        "googletagmanager.com",
        "segment.io",
        "amplitude.com",
        "mixpanel.com",
        "scorecardresearch.com",
        "hotjar.com",
        "clarity.ms"
    )
}
