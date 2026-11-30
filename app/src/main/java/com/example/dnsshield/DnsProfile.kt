package com.example.dnsshield

data class DnsProfile(
    val id: String,
    val title: String,
    val subtitle: String,
    val primary: String,
    val secondary: String
)

val builtInProfiles = listOf(
    DnsProfile(
        id = "cloudflare",
        title = "Cloudflare",
        subtitle = "Fast and privacy-focused",
        primary = "1.1.1.1",
        secondary = "1.0.0.1"
    ),
    DnsProfile(
        id = "google",
        title = "Google DNS",
        subtitle = "Reliable public DNS",
        primary = "8.8.8.8",
        secondary = "8.8.4.4"
    ),
    DnsProfile(
        id = "adguard",
        title = "AdGuard DNS",
        subtitle = "DNS-level ad and tracker filtering",
        primary = "94.140.14.14",
        secondary = "94.140.15.15"
    )
)

fun isValidIpAddress(value: String): Boolean {
    val input = value.trim()
    if (input.isEmpty()) return false

    val ipv4Parts = input.split('.')
    if (ipv4Parts.size == 4 && ipv4Parts.all { part ->
            part.isNotEmpty() && part.all(Char::isDigit) && part.toIntOrNull() in 0..255
        }
    ) return true

    // Only permit IPv6 literal characters here, so getByName never performs a DNS lookup.
    if (!input.contains(':') || !input.matches(Regex("[0-9a-fA-F:]+"))) return false
    return runCatching { java.net.InetAddress.getByName(input) is java.net.Inet6Address }
        .getOrDefault(false)
}
