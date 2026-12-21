package com.patipan.ipcameraviewer

import android.content.Context
import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

data class RtspEndpoint(val ip: String, val port: Int)

object LanScanner {
    private val commonRtspPorts = listOf(554, 8554, 10554, 7070)

    suspend fun scan(
        context: Context,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<RtspEndpoint> =
        withContext(Dispatchers.IO) {
            val cm = context.connectivity()
            val network = cm.wifiNetwork()
                ?: throw IllegalStateException("กรุณาเชื่อมต่อ Wi-Fi ก่อนค้นหา")

            val props = cm.getLinkProperties(network)
                ?: throw IllegalStateException("อ่านข้อมูล Wi-Fi ไม่ได้")
            val link = props.linkAddresses.firstOrNull {
                it.address is Inet4Address
            } ?: throw IllegalStateException("ไม่พบ IPv4 ของ Wi-Fi")

            val address = link.address as Inet4Address
            val prefix = link.prefixLength
            if (prefix !in 16..30) {
                throw IllegalStateException("Subnet /$prefix ไม่รองรับการสแกนแบบนี้")
            }

            val local = address.address.fold(0L) { acc, b ->
                (acc shl 8) or (b.toLong() and 0xff)
            }
            val hostBits = 32 - prefix
            val mask = (0xffffffffL shl hostBits) and 0xffffffffL
            val networkBase = local and mask
            val hostCount = (1L shl hostBits) - 2
            if (hostCount > 4094) {
                throw IllegalStateException("เครือข่ายมีขนาดใหญ่เกินขอบเขตการสแกน")
            }

            val semaphore = Semaphore(48)
            val done = AtomicInteger()
            coroutineScope {
                (1L..hostCount).map { offset ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val ip = toIpv4(networkBase + offset)
                            val found = commonRtspPorts.mapNotNull { port ->
                                ensureActive()
                                if (speaksRtsp(network, ip, port)) RtspEndpoint(ip, port)
                                else null
                            }
                            onProgress(done.incrementAndGet(), hostCount.toInt())
                            found
                        }
                    }
                }.awaitAll().flatten()
            }
        }

    private fun toIpv4(value: Long): String =
        "${(value shr 24) and 255}.${(value shr 16) and 255}." +
        "${(value shr 8) and 255}.${value and 255}"

    private fun speaksRtsp(network: Network, ip: String, port: Int): Boolean = try {
        network.socketFactory.createSocket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), 350)
            socket.soTimeout = 1000
            socket.getOutputStream().write(
                "OPTIONS rtsp://$ip:$port/ RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray()
            )
            val head = ByteArray(5)
            DataInputStream(socket.getInputStream()).readFully(head)
            String(head) == "RTSP/"
        }
    } catch (_: Exception) {
        false
    }
}
