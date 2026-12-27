package com.kindledrop.app.network

import com.kindledrop.app.data.DiscoveredDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

object KindleScanner {

    /**
     * Scans local Wi-Fi and Android hotspot /24 subnets for SSH servers (such as KOReader's
     * built-in Dropbear server on port 2222). Returns devices whose banner starts with "SSH-".
     */
    suspend fun scanForKindle(
        port: Int,
        onProgress: (scanned: Int, total: Int) -> Unit,
        onFound: (DiscoveredDevice) -> Unit
    ): List<DiscoveredDevice> = withContext(Dispatchers.IO) {
        val candidateIps = LinkedHashSet<String>()
        val selfIps = HashSet<String>()

        // 1. Collect IPs from ARP cache first (fast hint when readable)
        readArpIps().forEach { candidateIps.add(it) }

        // 2. Collect local IPv4 subnets from Wi-Fi / hotspot / tether interfaces
        val localSubnets = getLocalSubnets(selfIps)
        for (subnet in localSubnets) {
            for (host in 1..254) {
                val ip = "$subnet.$host"
                if (ip !in selfIps) {
                    candidateIps.add(ip)
                }
            }
        }

        // Common Android hotspot fallback subnet if interface discovery returned nothing
        if (candidateIps.isEmpty()) {
            for (fallback in listOf("192.168.43", "192.168.137", "10.42.0")) {
                for (host in 2..254) {
                    candidateIps.add("$fallback.$host")
                }
            }
        }

        val targets = candidateIps.toList()
        val total = targets.size
        val scanned = AtomicInteger(0)
        val semaphore = Semaphore(48)
        val found = mutableListOf<DiscoveredDevice>()

        onProgress(0, total)

        coroutineScope {
            val jobs = targets.map { ip ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val device = probeSshPort(ip, port)
                        val count = scanned.incrementAndGet()
                        if (count % 8 == 0 || count == total || device != null) {
                            onProgress(count, total)
                        }
                        if (device != null) {
                            synchronized(found) {
                                found.add(device)
                            }
                            onFound(device)
                        }
                        device
                    }
                }
            }
            jobs.awaitAll()
        }

        found.sortedBy { ipSortKey(it.ip) }
    }

    private fun probeSshPort(ip: String, port: Int, timeoutMs: Int = 350): DiscoveredDevice? {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                socket.soTimeout = 450
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val banner = reader.readLine()?.trim() ?: ""
                if (banner.startsWith("SSH-", ignoreCase = true)) {
                    DiscoveredDevice(ip = ip, port = port, banner = banner)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun readArpIps(): List<String> {
        val arpFile = File("/proc/net/arp")
        if (!arpFile.canRead()) return emptyList()
        return runCatching {
            arpFile.readLines()
                .drop(1)
                .mapNotNull { line ->
                    val parts = line.trim().split(Regex("\\s+"))
                    if (parts.size >= 4 && parts[2] != "0x0") {
                        parts[0].takeIf { isPrivateIpv4(it) }
                    } else null
                }
        }.getOrDefault(emptyList())
    }

    private fun getLocalSubnets(selfIps: MutableSet<String>): List<String> {
        val preferred = mutableListOf<String>()
        val other = mutableListOf<String>()

        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("tun") || name.startsWith("dummy")
                ) {
                    continue
                }
                val isHotspotOrWifi = name.startsWith("wlan") || name.startsWith("ap") ||
                    name.startsWith("swlan") || name.startsWith("softap") ||
                    name.startsWith("wifi") || name.startsWith("tether") ||
                    name.startsWith("rndis") || name.startsWith("eth")

                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (!isPrivateIpv4(ip)) continue
                        selfIps.add(ip)
                        val subnet = ip.substringBeforeLast('.')
                        if (isHotspotOrWifi) {
                            if (subnet !in preferred) preferred.add(subnet)
                        } else {
                            if (subnet !in other && subnet !in preferred) other.add(subnet)
                        }
                    }
                }
            }
        }

        return preferred + other
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return (a == 10) || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }

    private fun ipSortKey(ip: String): Long {
        val parts = ip.split('.').map { it.toLongOrNull() ?: 0L }
        if (parts.size != 4) return 0L
        return (parts[0] shl 24) + (parts[1] shl 16) + (parts[2] shl 8) + parts[3]
    }
}
