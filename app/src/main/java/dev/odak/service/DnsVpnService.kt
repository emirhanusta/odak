package dev.odak.service

import dev.odak.R
import dev.odak.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import dev.odak.OdakApp
import dev.odak.core.Rules
import dev.odak.ui.MainActivity
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Local DNS filter. The VPN only routes the address of a fake DNS server (10.111.222.2),
 * so the rest of the phone's traffic never enters it. If a DNS query is for a blocked domain,
 * the reply is NXDOMAIN ("no such domain"); otherwise the query is forwarded to the real DNS server.
 */
class DnsVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val pool = Executors.newFixedThreadPool(4)
    @Volatile private var stopping = false
    private val lastAttempt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(1, notification())
        }
        if (tun == null) establish()
        return START_STICKY
    }

    private fun establish() {
        val pfd = Builder()
            .setSession(tr(R.string.odak_site_filter))
            .addAddress(VPN_ADDRESS, 32)
            .addDnsServer(DNS_ADDRESS)
            .addRoute(DNS_ADDRESS, 32)
            .addDisallowedApplication(packageName)
            .setBlocking(true)
            .establish()
        if (pfd == null) {
            Log.w(TAG, "could not establish the VPN (no permission)")
            stopSelf()
            return
        }
        tun = pfd
        running = true
        stopping = false
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        reader = Thread({ readLoop(input, output) }, "odak-dns").apply { start() }
    }

    private fun readLoop(input: FileInputStream, output: FileOutputStream) {
        val buf = ByteArray(32767)
        while (!stopping) {
            val n = try { input.read(buf) } catch (e: Exception) { break }
            if (n <= 0) continue
            val packet = buf.copyOf(n)
            val q = DnsPacket.parseQuery(packet) ?: continue
            pool.execute { answer(q, output) }
        }
    }

    private fun answer(q: DnsPacket.Query, output: FileOutputStream) {
        val s = OdakApp.instance.store.current
        val now = System.currentTimeMillis()
        val reply: ByteArray? = if (q.name != null && Rules.domainBlocked(s, q.name, now)) {
            val site = s.blockedSites.firstOrNull { q.name == it || q.name.endsWith(".$it") } ?: q.name
            // Browsers ask for the same name repeatedly; count a site as at most one attempt per 30 s.
            val last = lastAttempt[site] ?: 0L
            if (now - last > 30_000) {
                lastAttempt[site] = now
                OdakApp.instance.store.recordAttempt("site:$site", now)
            }
            DnsPacket.nxdomain(q.dns)
        } else {
            forward(q.dns)
        }
        reply ?: return
        val ip = DnsPacket.buildUdpReply(q, reply)
        synchronized(output) {
            try { output.write(ip) } catch (e: Exception) { Log.w(TAG, "write failed", e) }
        }
    }

    private fun forward(dns: ByteArray): ByteArray? {
        for (upstream in UPSTREAMS) {
            try {
                DatagramSocket().use { sock ->
                    protect(sock)
                    sock.soTimeout = 4000
                    sock.send(DatagramPacket(dns, dns.size, InetSocketAddress(InetAddress.getByName(upstream), 53)))
                    val resp = ByteArray(4096)
                    val p = DatagramPacket(resp, resp.size)
                    sock.receive(p)
                    return resp.copyOf(p.length)
                }
            } catch (e: Exception) {
                Log.d(TAG, "upstream $upstream failed: ${e.message}")
            }
        }
        return null
    }

    private fun shutdown() {
        stopping = true
        running = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        reader?.interrupt()
        reader = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        shutdown()
        super.onRevoke()
    }

    override fun onDestroy() {
        shutdown()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.site_filter), NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(tr(R.string.odak_site_filter_is_on))
            .setContentText(tr(R.string.sites_on_your_block_lists_will))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "OdakVpn"
        private const val CHANNEL = "vpn"
        private const val ACTION_STOP = "dev.odak.STOP_VPN"
        const val VPN_ADDRESS = "10.111.222.1"
        const val DNS_ADDRESS = "10.111.222.2"
        private val UPSTREAMS = listOf("1.1.1.1", "8.8.8.8", "2606:4700:4700::1111")

        @Volatile
        var running = false
            private set

        fun start(context: Context) {
            context.startForegroundService(Intent(context, DnsVpnService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DnsVpnService::class.java).setAction(ACTION_STOP))
        }

        /** Restarts the filter if it should be on and the permission is still granted. */
        fun ensureRunning(context: Context) {
            val s = OdakApp.instance.store.current
            if (s.siteFilterEnabled && !running && prepare(context) == null) {
                try { start(context) } catch (e: Exception) { Log.w(TAG, "could not start", e) }
            }
        }
    }
}
