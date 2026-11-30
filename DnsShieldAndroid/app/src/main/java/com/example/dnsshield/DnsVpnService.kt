package com.example.dnsshield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DNS-only local VPN. The TUN route points only to 10.77.0.1/32, so ordinary
 * application traffic does not traverse this interface.
 */
class DnsVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val isStopping = AtomicBoolean(false)

    @Volatile private var primaryDns: String = "1.1.1.1"
    @Volatile private var secondaryDns: String = "1.0.0.1"
    @Volatile private var blockAds: Boolean = true
    @Volatile private var blockTrackers: Boolean = true

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_UPDATE_CONFIG) {
            primaryDns = intent.getStringExtra(EXTRA_PRIMARY)?.trim().orEmpty().ifBlank { primaryDns }
            secondaryDns = intent.getStringExtra(EXTRA_SECONDARY)?.trim().orEmpty().ifBlank { primaryDns }
            blockAds = intent.getBooleanExtra(EXTRA_BLOCK_ADS, blockAds)
            blockTrackers = intent.getBooleanExtra(EXTRA_BLOCK_TRACKERS, blockTrackers)
            return START_NOT_STICKY
        }

        if (tun != null) return START_NOT_STICKY

        primaryDns = intent?.getStringExtra(EXTRA_PRIMARY)?.trim().orEmpty().ifBlank { "1.1.1.1" }
        secondaryDns = intent?.getStringExtra(EXTRA_SECONDARY)?.trim().orEmpty().ifBlank { primaryDns }
        blockAds = intent?.getBooleanExtra(EXTRA_BLOCK_ADS, true) ?: true
        blockTrackers = intent?.getBooleanExtra(EXTRA_BLOCK_TRACKERS, true) ?: true

        try {
            startDnsTunnel()
        } catch (error: Exception) {
            statusMessage.value = error.localizedMessage ?: "Unable to start DNS service"
            stopVpn()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startDnsTunnel() {
        val descriptor = Builder()
            .setSession("DNS Shield")
            .setMtu(1500)
            .setBlocking(true)
            .addAddress(TUN_ADDRESS, 32)
            .addRoute(DNS_GATEWAY, 32)
            .addDnsServer(DNS_GATEWAY)
            .establish() ?: error("Android did not create the local VPN interface")

        tun = descriptor
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        isRunning.value = true
        statusMessage.value = null
        isStopping.set(false)
        worker = Thread({ processTun(descriptor) }, "dns-shield-tun").apply {
            isDaemon = true
            start()
        }
    }

    private fun processTun(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(32 * 1024)

        try {
            while (!isStopping.get()) {
                val length = input.read(buffer)
                if (length <= 0) continue

                val query = DnsPacketCodec.parseIpv4Udp(buffer, length) ?: continue
                queryCount.value = queryCount.value + 1

                val response = if (DnsPacketCodec.isBlockedDomain(
                        query.domain,
                        blockAds,
                        blockTrackers
                    )
                ) {
                    blockedCount.value = blockedCount.value + 1
                    DnsPacketCodec.makeNxDomain(query.dnsPayload)
                } else {
                    forwardDns(query.dnsPayload)
                }

                if (response != null) {
                    val mtuSafeResponse = DnsPacketCodec.fitDnsResponseToMtu(response)
                    val packet = DnsPacketCodec.makeIpv4UdpResponse(query, mtuSafeResponse)
                    output.write(packet)
                }
            }
        } catch (error: Exception) {
            // Closing the TUN descriptor during normal disconnect also exits this loop.
            if (!isStopping.get()) {
                statusMessage.value = error.localizedMessage ?: "DNS tunnel stopped unexpectedly"
                stopSelf()
            }
        } finally {
            isRunning.value = false
        }
    }

    private fun forwardDns(payload: ByteArray): ByteArray? {
        val servers = listOf(primaryDns, secondaryDns).distinct().filter { isValidIpAddress(it) }
        if (servers.isEmpty()) return null

        val socket = DatagramSocket()
        try {
            if (!protect(socket)) return null
            socket.soTimeout = 3_500
            for (server in servers) {
                try {
                    val address = InetAddress.getByName(server)
                    socket.send(DatagramPacket(payload, payload.size, address, 53))
                    val responseBuffer = ByteArray(4096)
                    val responsePacket = DatagramPacket(responseBuffer, responseBuffer.size)
                    socket.receive(responsePacket)
                    return responsePacket.data.copyOfRange(
                        responsePacket.offset,
                        responsePacket.offset + responsePacket.length
                    )
                } catch (_: SocketTimeoutException) {
                    // Try the secondary resolver when the first one does not answer.
                } catch (_: Exception) {
                    // Try the next configured resolver.
                }
            }
        } finally {
            socket.close()
        }
        return null
    }

    private fun buildNotification(): Notification {
        createNotificationChannel()
        val stopIntent = Intent(this, DnsVpnService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            41,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_dns)
            .setContentTitle("DNS Shield")
            .setContentText("DNS protection is active")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Disconnect", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "DNS protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when DNS Shield is filtering DNS requests"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun stopVpn() {
        isStopping.set(true)
        isRunning.value = false
        worker?.interrupt()
        worker = null
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        stopVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.example.dnsshield.STOP"
        const val ACTION_UPDATE_CONFIG = "com.example.dnsshield.UPDATE_CONFIG"
        const val EXTRA_PRIMARY = "primary_dns"
        const val EXTRA_SECONDARY = "secondary_dns"
        const val EXTRA_BLOCK_ADS = "block_ads"
        const val EXTRA_BLOCK_TRACKERS = "block_trackers"

        private const val TUN_ADDRESS = "10.77.0.2"
        private const val DNS_GATEWAY = "10.77.0.1"
        private const val CHANNEL_ID = "dns_shield_vpn"
        private const val NOTIFICATION_ID = 2417

        val isRunning = MutableStateFlow(false)
        val queryCount = MutableStateFlow(0L)
        val blockedCount = MutableStateFlow(0L)
        val statusMessage = MutableStateFlow<String?>(null)
    }
}
