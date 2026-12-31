package com.seetone.app.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class SmbDiscoveredServer(
    val host: String,
    val name: String,
    val port: Int = 445,
    val viaMdns: Boolean = false
) {
    val label: String
        get() = if (name.isBlank() || name == host) host else name
}

/**
 * Discovers SMB2/3 servers on the local LAN automatically using:
 * 1. Android NsdManager (mDNS `_smb._tcp.`)
 * 2. Fast parallel TCP port-445 sweep across the active local IPv4 /24 subnet(s)
 * 3. NetBIOS Node Status (UDP 137) + reverse DNS for friendly computer/NAS names
 */
object SmbDiscovery {

    private const val SMB_PORT = 445
    private const val SMB1_NETBIOS_PORT = 139
    private const val NBNS_PORT = 137
    private const val CONNECT_TIMEOUT_MS = 450
    private const val NBNS_TIMEOUT_MS = 500
    private const val MAX_CONCURRENT_PROBES = 48
    private const val MDNS_SERVICE_TYPE = "_smb._tcp."

    fun discoverServers(context: Context): Flow<List<SmbDiscoveredServer>> = channelFlow {
        val appContext = context.applicationContext
        val found = ConcurrentHashMap<String, SmbDiscoveredServer>()

        fun emitSnapshot() {
            val sorted = found.values.sortedWith(
                compareByDescending<SmbDiscoveredServer> { it.name != it.host }
                    .thenBy(NaturalNameComparator) { it.label }
                    .thenBy { it.host }
            )
            trySend(sorted)
        }

        fun upsert(ip: String, candidateName: String?, port: Int, fromMdns: Boolean) {
            val cleanIp = ip.trim()
            if (cleanIp.isEmpty()) return
            val cleanName = candidateName?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
            found.compute(cleanIp) { _, existing ->
                if (existing == null) {
                    SmbDiscoveredServer(
                        host = cleanIp,
                        name = cleanName ?: cleanIp,
                        port = port,
                        viaMdns = fromMdns
                    )
                } else {
                    val betterName = when {
                        !cleanName.isNullOrEmpty() && cleanName != cleanIp && (existing.name == existing.host || fromMdns) -> cleanName
                        else -> existing.name
                    }
                    existing.copy(
                        name = betterName,
                        port = if (fromMdns) port else existing.port,
                        viaMdns = existing.viaMdns || fromMdns
                    )
                }
            }
            emitSnapshot()
        }

        // Acquire multicast lock briefly so mDNS receives replies on devices that filter multicast
        val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("seetone_smb_mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_smb")) return
                runCatching {
                    @Suppress("DEPRECATION")
                    nsdManager?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = resolved.host?.hostAddress ?: return
                            val port = resolved.port.takeIf { it in 1..65535 } ?: SMB_PORT
                            upsert(host, resolved.serviceName, port, fromMdns = true)
                        }
                    })
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        val nsdStarted = runCatching {
            nsdManager?.discoverServices(MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            nsdManager != null
        }.getOrDefault(false)

        // Launch parallel TCP 445 sweep on local IPv4 /24 prefix(es)
        val sweepJob = launch(Dispatchers.IO) {
            val localTargets = getLocalSubnetTargets()
            val semaphore = Semaphore(MAX_CONCURRENT_PROBES)
            coroutineScope {
                localTargets.map { ip ->
                    async {
                        val detectedPort = semaphore.withPermit {
                            when {
                                probeTcpPort(ip, SMB_PORT, CONNECT_TIMEOUT_MS) -> SMB_PORT
                                probeTcpPort(ip, SMB1_NETBIOS_PORT, CONNECT_TIMEOUT_MS) -> SMB1_NETBIOS_PORT
                                else -> null
                            }
                        }
                        if (detectedPort != null) {
                            upsert(ip, null, detectedPort, fromMdns = false)
                            val resolvedName = resolveFriendlyName(ip)
                            if (resolvedName != null) {
                                upsert(ip, resolvedName, detectedPort, fromMdns = false)
                            }
                        }
                    }
                }.awaitAll()
            }
            // Keep mDNS open briefly in case a slow NAS responds after the sweep finishes
            delay(1_200L)
            if (nsdStarted) {
                runCatching { nsdManager?.stopServiceDiscovery(discoveryListener) }
            }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
            close()
        }

        awaitClose {
            sweepJob.cancel()
            if (nsdStarted) {
                runCatching { nsdManager?.stopServiceDiscovery(discoveryListener) }
            }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }

    private fun getLocalSubnetTargets(): List<String> {
        val prefixes = linkedSetOf<String>()
        val ownIps = hashSetOf<String>()

        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        ownIps.add(ip)
                        val prefix = ip.substringBeforeLast('.', "")
                        if (prefix.isNotEmpty()) prefixes.add(prefix)
                    }
                }
            }
        }

        val targets = mutableListOf<String>()
        for (prefix in prefixes) {
            for (host in 1..254) {
                val candidate = "$prefix.$host"
                if (candidate !in ownIps) {
                    targets.add(candidate)
                }
            }
        }
        return targets
    }

    private fun probeTcpPort(host: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun resolveFriendlyName(ip: String): String? = withContext(Dispatchers.IO) {
        queryNetBiosName(ip)?.let { return@withContext it }
        runCatching {
            val name = InetAddress.getByName(ip).canonicalHostName
            if (name.isNotBlank() && name != ip) name.substringBefore('.') else null
        }.getOrNull()
    }

    /**
     * Sends a 50-byte UDP 137 NBSTAT wildcard query and extracts the host's NetBIOS computer name.
     */
    private fun queryNetBiosName(ip: String): String? {
        return runCatching {
            val query = byteArrayOf(
                0x13, 0x37,             // Transaction ID
                0x00, 0x00,             // Flags: query
                0x00, 0x01,             // QDCOUNT = 1
                0x00, 0x00,             // ANCOUNT = 0
                0x00, 0x00,             // NSCOUNT = 0
                0x00, 0x00,             // ARCOUNT = 0
                0x20,                   // Name length (32 bytes encoded)
                // Encoded "*" padded with nulls (CKAAAA...AAAA)
                0x43, 0x4B,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x00,                   // End of name
                0x00, 0x21,             // Type: NBSTAT (0x0021)
                0x00, 0x01              // Class: IN
            )
            DatagramSocket().use { socket ->
                socket.soTimeout = NBNS_TIMEOUT_MS
                val target = InetAddress.getByName(ip)
                socket.send(DatagramPacket(query, query.size, target, NBNS_PORT))
                val respBuf = ByteArray(1024)
                val packet = DatagramPacket(respBuf, respBuf.size)
                socket.receive(packet)
                parseNetBiosNodeStatusName(respBuf, packet.length)
            }
        }.getOrNull()
    }

    /**
     * Parses a NetBIOS Node Status (NBSTAT) UDP response packet to extract the unique workstation/server name.
     */
    internal fun parseNetBiosNodeStatusName(bytes: ByteArray, length: Int): String? {
        if (length < 57) return null
        val numberOfNames = bytes[56].toInt() and 0xFF
        var offset = 57
        var fallback: String? = null

        for (i in 0 until numberOfNames) {
            if (offset + 18 > length) break
            val rawName = String(bytes, offset, 15, Charsets.US_ASCII).trim()
            val suffix = bytes[offset + 15].toInt() and 0xFF
            val flags = ((bytes[offset + 16].toInt() and 0xFF) shl 8) or (bytes[offset + 17].toInt() and 0xFF)
            val isGroup = (flags and 0x8000) != 0
            if (!isGroup && rawName.isNotEmpty()) {
                if (suffix == 0x20) return rawName // File Server Service name
                if (suffix == 0x00 && fallback == null) fallback = rawName // Workstation name
            }
            offset += 18
        }
        return fallback
    }
}
