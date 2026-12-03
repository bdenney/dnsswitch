package dev.dnsswitch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * A DNS-only VPN. It tells Android to use a fake DNS server address that is routed into
 * the VPN, and nothing else is routed into it: all other traffic keeps using the normal
 * network. Each DNS query that arrives is sent to Cloudflare (one.one.one.one) over
 * DNS-over-HTTPS, and the answer is written back as if the fake server had replied.
 */
class DnsVpnService : VpnService() {

    companion object {
        private const val TAG = "DnsVpn"
        const val ACTION_START = "dev.dnsswitch.START"
        const val ACTION_STOP = "dev.dnsswitch.STOP"

        private const val VPN_ADDRESS = "10.111.222.1"
        private const val FAKE_DNS = "10.111.222.2"

        private val DOH_ENDPOINTS = listOf(
            "https://1.1.1.1/dns-query",
            "https://1.0.0.1/dns-query",
        )

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            context.startService(Intent(context, DnsVpnService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DnsVpnService::class.java).setAction(ACTION_STOP))
        }

        private fun refreshTile(context: Context) {
            TileService.requestListeningState(
                context, ComponentName(context, DnsTileService::class.java)
            )
        }
    }

    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private var workers: ExecutorService? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
            // ACTION_START, or the system starting us for Always-on VPN (null/other action).
            else -> if (tun == null) startVpn()
        }
        return START_STICKY
    }

    private fun startVpn() {
        val pfd = try {
            Builder()
                .setSession(getString(R.string.app_name))
                .addAddress(VPN_ADDRESS, 32)
                .addRoute(FAKE_DNS, 32) // only the fake DNS server goes through the VPN
                .addDnsServer(FAKE_DNS)
                .addDisallowedApplication(packageName) // our DoH requests bypass the VPN
                .setBlocking(true)
                .establish()
        } catch (e: Exception) {
            Log.e(TAG, "establish failed", e)
            null
        }
        if (pfd == null) {
            // Not authorised (user hasn't accepted the VPN prompt) or revoked.
            stopSelf()
            return
        }

        tun = pfd
        workers = Executors.newFixedThreadPool(4)
        isRunning = true
        refreshTile(this)

        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        reader = Thread({ readLoop(input, output) }, "dns-vpn-reader").apply { start() }
    }

    private fun readLoop(input: FileInputStream, output: FileOutputStream) {
        val buffer = ByteArray(32767)
        try {
            while (!Thread.currentThread().isInterrupted) {
                val length = input.read(buffer)
                if (length < 0) break // tun closed
                if (length == 0) continue
                val packet = buffer.copyOf(length)
                val query = DnsPacket.parseQuery(packet) ?: continue
                workers?.execute {
                    val answer = resolve(query.dnsPayload) ?: return@execute
                    val reply = DnsPacket.buildReply(query, answer)
                    synchronized(output) {
                        try {
                            output.write(reply)
                        } catch (e: IOException) {
                            // tun closed while we were resolving
                        }
                    }
                }
            }
        } catch (e: IOException) {
            // tun closed: normal shutdown
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            // workers shut down: normal shutdown
        }
    }

    /** Sends the raw DNS message to Cloudflare via DNS-over-HTTPS (RFC 8484). */
    private fun resolve(dns: ByteArray): ByteArray? {
        for (endpoint in DOH_ENDPOINTS) {
            var conn: HttpsURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpsURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3000
                    readTimeout = 3000
                    setRequestProperty("Content-Type", "application/dns-message")
                    setRequestProperty("Accept", "application/dns-message")
                }
                conn.outputStream.use { it.write(dns) }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    return conn.inputStream.use { it.readBytes() }
                }
                Log.w(TAG, "$endpoint returned ${conn.responseCode}")
            } catch (e: IOException) {
                Log.w(TAG, "$endpoint failed: ${e.message}")
                conn?.disconnect()
            }
        }
        return null
    }

    private fun shutdown() {
        isRunning = false
        reader?.interrupt()
        reader = null
        workers?.shutdownNow()
        workers = null
        try {
            tun?.close()
        } catch (e: IOException) {
        }
        tun = null
        refreshTile(this)
    }

    /** Another VPN took over, or the user disconnected us from system settings. */
    override fun onRevoke() {
        shutdown()
        stopSelf()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }
}

/** Minimal IPv4/UDP handling for DNS packets on the tun interface. */
internal object DnsPacket {

    class Query(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsPayload: ByteArray,
    )

    /** Returns the query if the packet is IPv4/UDP to port 53, otherwise null. */
    fun parseQuery(p: ByteArray): Query? {
        if (p.size < 28) return null
        if ((p[0].toInt() shr 4) != 4) return null // IPv4 only
        val ihl = (p[0].toInt() and 0x0F) * 4
        if (p[9].toInt() != 17) return null // UDP only
        if (p.size < ihl + 8) return null
        val dstPort = u16(p, ihl + 2)
        if (dstPort != 53) return null
        val udpLength = u16(p, ihl + 4)
        val end = minOf(p.size, ihl + udpLength)
        if (end <= ihl + 8) return null
        return Query(
            srcIp = p.copyOfRange(12, 16),
            dstIp = p.copyOfRange(16, 20),
            srcPort = u16(p, ihl),
            dstPort = dstPort,
            dnsPayload = p.copyOfRange(ihl + 8, end),
        )
    }

    /** Builds the IPv4/UDP reply from the fake DNS server back to the asking app. */
    fun buildReply(q: Query, dns: ByteArray): ByteArray {
        val total = 20 + 8 + dns.size
        val r = ByteArray(total)
        // IPv4 header
        r[0] = 0x45
        put16(r, 2, total)
        r[6] = 0x40 // don't fragment
        r[8] = 64 // TTL
        r[9] = 17 // UDP
        System.arraycopy(q.dstIp, 0, r, 12, 4) // from: fake DNS server
        System.arraycopy(q.srcIp, 0, r, 16, 4) // to: the app that asked
        put16(r, 10, checksum(r, 0, 20))
        // UDP header (checksum 0 = none, allowed for IPv4)
        put16(r, 20, q.dstPort)
        put16(r, 22, q.srcPort)
        put16(r, 24, 8 + dns.size)
        System.arraycopy(dns, 0, r, 28, dns.size)
        return r
    }

    private fun u16(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun put16(b: ByteArray, i: Int, v: Int) {
        b[i] = (v shr 8).toByte()
        b[i + 1] = v.toByte()
    }

    private fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i < off + len - 1) {
            sum += u16(b, i)
            i += 2
        }
        if (len % 2 == 1) sum += (b[off + len - 1].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv().toInt() and 0xFFFF
    }
}
