package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow

class NetHardwareLabRepository(private val context: Context) {

    // ---- 1. Nearby Wi-Fi Security & WPS Audit ----

    @SuppressLint("MissingPermission")
    suspend fun scanNearbyWifiSecurity(): Result<List<WifiSecurityAuditItem>> =
        withContext(Dispatchers.IO) {
            val hasLoc = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val hasNearbyWifi = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                ) == PackageManager.PERMISSION_GRANTED

            if (!hasLoc && !hasNearbyWifi) {
                return@withContext Result.failure(
                    IllegalStateException("Location or Nearby Wi-Fi permission required to read Wi-Fi scan results."),
                )
            }

            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return@withContext Result.failure(IllegalStateException("WifiManager unavailable."))

            @Suppress("DEPRECATION")
            runCatching { wifiManager.startScan() }

            val rawResults = runCatching { wifiManager.scanResults.orEmpty() }.getOrDefault(emptyList())
            val items = rawResults
                .distinctBy { "${it.BSSID}_${it.SSID}" }
                .map { sr ->
                    val caps = sr.capabilities.orEmpty()
                    val upper = caps.uppercase()
                    val hasWps = upper.contains("WPS")
                    val hasWepOrTkip = upper.contains("WEP") || upper.contains("TKIP")
                    val hasModernAuth = upper.contains("WPA") ||
                        upper.contains("PSK") ||
                        upper.contains("SAE") ||
                        upper.contains("EAP") ||
                        upper.contains("OWE")

                    val riskLevel = when {
                        !hasModernAuth && !upper.contains("WEP") -> WifiRiskLevel.CRITICAL_OPEN
                        hasWepOrTkip -> WifiRiskLevel.HIGH_WEP_TKIP
                        hasWps -> WifiRiskLevel.WARNING_WPS
                        else -> WifiRiskLevel.SECURE
                    }

                    val ssidText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        sr.wifiSsid?.toString()?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }
                            ?: sr.SSID?.takeIf { it.isNotBlank() }
                            ?: "<Hidden SSID>"
                    } else {
                        @Suppress("DEPRECATION")
                        sr.SSID?.takeIf { it.isNotBlank() } ?: "<Hidden SSID>"
                    }

                    WifiSecurityAuditItem(
                        ssid = ssidText,
                        bssid = sr.BSSID ?: "00:00:00:00:00:00",
                        capabilities = caps.ifBlank { "[OPEN]" },
                        rssiDbm = sr.level,
                        frequencyMhz = sr.frequency,
                        riskLevel = riskLevel,
                        riskBadge = riskLevel.label,
                        hasWps = hasWps,
                    )
                }
                .sortedWith(compareBy<WifiSecurityAuditItem> { it.riskLevel.severityRank }.thenByDescending { it.rssiDbm })

            Result.success(items)
        }

    // ---- 2. Nmap-Style LAN & Camera Auditor ----

    @SuppressLint("MissingPermission")
    suspend fun getLocalNetworkSummary(): LocalNetworkSummary = withContext(Dispatchers.IO) {
        val localIp = resolveLocalIpv4Address() ?: "192.168.1.100"
        val parts = localIp.split(".")
        val prefix = if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else "192.168.1"

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val rawSsid = runCatching {
            val hasLoc = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                @Suppress("DEPRECATION")
                wifiManager?.connectionInfo?.ssid?.removeSurrounding("\"")
            } else {
                null
            }
        }.getOrNull()

        val ssid = when {
            rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>" -> "Active LAN / Wi-Fi"
            else -> rawSsid
        }
        LocalNetworkSummary(
            localIp = localIp,
            subnetPrefix = prefix,
            ssidLabel = ssid,
        )
    }

    suspend fun scanSubnetAndCameras(
        subnetPrefix: String,
        localIp: String,
        onProgress: (Float) -> Unit,
    ): List<NetworkHostInfo> = withContext(Dispatchers.IO) {
        val arpMap = readArpAndNeighborTable()
        val semaphore = Semaphore(32)
        val total = 254
        val scannedCount = AtomicInteger(0)

        val discovered = (1..total).map { octet ->
            async {
                val ip = "$subnetPrefix.$octet"
                semaphore.withPermit {
                    val macFromArp = arpMap[ip]
                    val startNs = System.nanoTime()
                    val openPorts = probePorts(ip, AUDIT_PORTS)
                    var latencyMs: Long? = if (openPorts.isNotEmpty()) {
                        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    } else {
                        null
                    }

                    val icmpReachable = if (openPorts.isEmpty()) {
                        val icmpStart = System.nanoTime()
                        val ok = runCatching { InetAddress.getByName(ip).isReachable(140) }
                            .getOrDefault(false)
                        if (ok) {
                            latencyMs = ((System.nanoTime() - icmpStart) / 1_000_000L).coerceAtLeast(1L)
                        }
                        ok
                    } else {
                        true
                    }

                    val isReachable = openPorts.isNotEmpty() || macFromArp != null || icmpReachable

                    val host = if (isReachable || ip == localIp) {
                        val cameraSuspect = openPorts.any { it == 554 || it == 8000 }
                        val portInfos = openPorts.map { port ->
                            PortServiceInfo(
                                port = port,
                                serviceName = PORT_SERVICE_MAP[port] ?: "TCP",
                            )
                        }
                        val source = when {
                            ip == localIp -> "This Device"
                            macFromArp != null && openPorts.isNotEmpty() -> "ARP + Nmap Probe"
                            macFromArp != null -> "ARP Neighbor"
                            openPorts.isNotEmpty() -> "TCP Service Probe"
                            else -> "ICMP Reachable"
                        }
                        NetworkHostInfo(
                            ipAddress = ip,
                            macAddress = macFromArp ?: "Unknown MAC",
                            openPorts = openPorts,
                            openPortInfos = portInfos,
                            latencyMs = latencyMs,
                            isCameraSuspect = cameraSuspect,
                            sourceLabel = source,
                        )
                    } else {
                        null
                    }
                    val count = scannedCount.incrementAndGet()
                    if (count % 8 == 0 || count == total) {
                        onProgress(count.toFloat() / total.toFloat())
                    }
                    host
                }
            }
        }.awaitAll().filterNotNull()

        // Include any extra ARP entries not in the primary /24 subnet
        val existingIps = discovered.map { it.ipAddress }.toSet()
        val extraArp = arpMap.entries
            .filter { (ip, _) -> ip !in existingIps }
            .map { (ip, mac) ->
                val startNs = System.nanoTime()
                val ports = probePorts(ip, AUDIT_PORTS)
                val latency = if (ports.isNotEmpty()) {
                    ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                } else {
                    null
                }
                NetworkHostInfo(
                    ipAddress = ip,
                    macAddress = mac,
                    openPorts = ports,
                    openPortInfos = ports.map { PortServiceInfo(it, PORT_SERVICE_MAP[it] ?: "TCP") },
                    latencyMs = latency,
                    isCameraSuspect = ports.any { it == 554 || it == 8000 },
                    sourceLabel = "/proc/net/arp",
                )
            }

        (discovered + extraArp).sortedBy { host ->
            host.ipAddress.substringAfterLast(".").toIntOrNull() ?: 999
        }
    }

    private fun probePorts(ip: String, ports: List<Int>): List<Int> {
        val open = mutableListOf<Int>()
        for (port in ports) {
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.connect(InetSocketAddress(ip, port), 180)
                open.add(port)
            } catch (_: Exception) {
            } finally {
                runCatching { socket?.close() }
            }
        }
        return open
    }

    private fun readArpAndNeighborTable(): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val arpLines = runCatching {
            val file = File("/proc/net/arp")
            if (file.canRead()) file.readLines() else emptyList()
        }.getOrDefault(emptyList())

        parseArpLines(arpLines, map)

        if (map.isEmpty()) {
            val rootArp = runSuOutput("cat /proc/net/arp 2>/dev/null || ip neigh show 2>/dev/null")
            parseArpLines(rootArp, map)
        }
        return map
    }

    private fun parseArpLines(lines: List<String>, out: MutableMap<String, String>) {
        val ipRegex = Regex("""\b(\d{1,3}(?:\.\d{1,3}){3})\b""")
        val macRegex = Regex("""\b([0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5})\b""")
        for (line in lines) {
            val ip = ipRegex.find(line)?.groupValues?.get(1) ?: continue
            val mac = macRegex.find(line)?.groupValues?.get(1) ?: continue
            if (mac != "00:00:00:00:00:00") {
                out[ip] = mac.uppercase()
            }
        }
    }

    private fun resolveLocalIpv4Address(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (intf.name.contains("wlan", ignoreCase = true)) {
                            return host
                        }
                        if (fallback == null) fallback = host
                    }
                }
            }
            fallback
        }.getOrNull()
    }

    // ---- 3. USB HID Controller (Root: /dev/hidg0 & /dev/hidg1 + ConfigFS Auto-Mount) ----

    suspend fun inspectHidGadgets(): HidGadgetStatus = withContext(Dispatchers.IO) {
        val out = runSuOutput(
            "echo KBD=$([ -e /dev/hidg0 ] && echo 1 || echo 0); " +
                "echo MSE=$([ -e /dev/hidg1 ] && echo 1 || echo 0)",
        )
        val kbd = out.any { it.trim() == "KBD=1" }
        val mse = out.any { it.trim() == "MSE=1" }
        val detail = when {
            kbd && mse -> "/dev/hidg0 (Keyboard) & /dev/hidg1 (Mouse) active"
            kbd -> "/dev/hidg0 (Keyboard) detected; /dev/hidg1 missing"
            mse -> "/dev/hidg1 (Mouse) detected; /dev/hidg0 missing"
            else -> "No /dev/hidg0 or /dev/hidg1 nodes found. Tap 'Mount ConfigFS HID' (Root) or use Bluetooth HID (No Root)."
        }
        HidGadgetStatus(keyboardPresent = kbd, mousePresent = mse, detail = detail)
    }

    suspend fun mountUsbHidGadgetConfigFs(): Result<String> = withContext(Dispatchers.IO) {
        val script = """
            if [ -e /dev/hidg0 ] && [ -e /dev/hidg1 ]; then
                echo "ALREADY_ACTIVE"
                exit 0
            fi
            G=/config/usb_gadget/g1
            if [ ! -d /config/usb_gadget ]; then
                mkdir -p /config 2>/dev/null || true
                mount -t configfs none /config 2>/dev/null || true
            fi
            if [ ! -d /config/usb_gadget ]; then
                echo "NO_CONFIGFS"
                exit 2
            fi
            mkdir -p ${"$"}G/functions/hid.usb0 ${"$"}G/functions/hid.usb1 2>/dev/null || true
            echo 1 > ${"$"}G/functions/hid.usb0/protocol 2>/dev/null || true
            echo 1 > ${"$"}G/functions/hid.usb0/subclass 2>/dev/null || true
            echo 8 > ${"$"}G/functions/hid.usb0/report_length 2>/dev/null || true
            echo 2 > ${"$"}G/functions/hid.usb1/protocol 2>/dev/null || true
            echo 1 > ${"$"}G/functions/hid.usb1/subclass 2>/dev/null || true
            echo 4 > ${"$"}G/functions/hid.usb1/report_length 2>/dev/null || true
            ln -sf ${"$"}G/functions/hid.usb0 ${"$"}G/configs/b.1/hid.usb0 2>/dev/null || true
            ln -sf ${"$"}G/functions/hid.usb1 ${"$"}G/configs/b.1/hid.usb1 2>/dev/null || true
            UDC=$(ls /sys/class/udc | head -n 1)
            if [ -n "${"$"}UDC" ] && [ -d "${"$"}G" ]; then
                echo "" > ${"$"}G/UDC 2>/dev/null || true
                echo "${"$"}UDC" > ${"$"}G/UDC 2>/dev/null || true
            fi
            if [ -e /dev/hidg0 ] || [ -e /dev/hidg1 ]; then
                echo "MOUNTED"
                exit 0
            fi
            echo "KERNEL_NO_FHID"
            exit 3
        """.trimIndent()

        var process: Process? = null
        try {
            process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@withContext Result.failure(IllegalStateException("ConfigFS mount timed out."))
            }
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
            when {
                output.contains("ALREADY_ACTIVE") -> Result.success("/dev/hidg0 & /dev/hidg1 already active.")
                output.contains("MOUNTED") -> Result.success("USB ConfigFS HID Gadget mounted!")
                output.contains("NO_CONFIGFS") -> Result.failure(
                    IllegalStateException("ConfigFS not exposed by kernel. Use Bluetooth HID fallback below."),
                )
                else -> Result.failure(
                    IllegalStateException("Kernel lacks CONFIG_USB_CONFIGFS_F_HID. Use Bluetooth HID fallback below."),
                )
            }
        } catch (_: Exception) {
            Result.failure(IllegalStateException("Root (su) required for ConfigFS USB HID. Use Bluetooth HID (No Root)!"))
        } finally {
            runCatching { process?.destroy() }
        }
    }

    suspend fun sendHidShortcut(modifier: Int, keyCode: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val press = byteArrayOf(
                modifier.toByte(),
                0,
                keyCode.toByte(),
                0, 0, 0, 0, 0,
            )
            val release = ByteArray(8)
            writeHidReports("/dev/hidg0", listOf(press, release))
        }

    suspend fun sendHidText(text: String, appendEnter: Boolean = true): Result<Int> =
        withContext(Dispatchers.IO) {
            val reports = mutableListOf<ByteArray>()
            var sentChars = 0
            for (ch in text) {
                val mapped = mapAsciiToHid(ch) ?: continue
                reports.add(byteArrayOf(mapped.first.toByte(), 0, mapped.second.toByte(), 0, 0, 0, 0, 0))
                reports.add(ByteArray(8))
                sentChars++
            }
            if (appendEnter) {
                reports.add(byteArrayOf(0, 0, 0x28, 0, 0, 0, 0, 0)) // Enter
                reports.add(ByteArray(8))
            }
            if (reports.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No supported ASCII characters to send."))
            }
            writeHidReports("/dev/hidg0", reports).map { sentChars }
        }

    suspend fun sendHidMouseDelta(dx: Int, dy: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val clampedX = dx.coerceIn(-127, 127).toByte()
            val clampedY = dy.coerceIn(-127, 127).toByte()
            val report = byteArrayOf(0, clampedX, clampedY, 0)
            writeHidReports("/dev/hidg1", listOf(report))
        }

    suspend fun sendHidMouseClick(rightClick: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val buttonMask: Byte = if (rightClick) 0x02 else 0x01
            val press = byteArrayOf(buttonMask, 0, 0, 0)
            val release = byteArrayOf(0, 0, 0, 0)
            writeHidReports("/dev/hidg1", listOf(press, release))
        }

    private fun writeHidReports(devicePath: String, reports: List<ByteArray>): Result<Unit> {
        var process: Process? = null
        return try {
            val cmdBuilder = StringBuilder()
            cmdBuilder.append("if [ ! -e ").append(devicePath).append(" ]; then echo 'MISSING_NODE'; exit 2; fi\n")
            for (rep in reports) {
                val hexEscapes = rep.joinToString("") { b ->
                    String.format("\\x%02x", b.toInt() and 0xFF)
                }
                cmdBuilder.append("printf '").append(hexEscapes).append("' > ").append(devicePath).append("\n")
            }
            cmdBuilder.append("exit 0\n")

            process = ProcessBuilder("su", "-c", cmdBuilder.toString())
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return Result.failure(IllegalStateException("Root HID write timed out."))
            }
            val code = process.exitValue()
            if (code == 0) {
                Result.success(Unit)
            } else {
                val err = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
                if (err.contains("MISSING_NODE")) {
                    Result.failure(IllegalStateException("$devicePath missing. Switch to Bluetooth HID (No Root) or mount ConfigFS."))
                } else {
                    Result.failure(IllegalStateException(err.ifBlank { "Root access or $devicePath write failed (exit $code)." }))
                }
            }
        } catch (_: Exception) {
            Result.failure(IllegalStateException("Root (su) required for $devicePath. Switch to Bluetooth HID (No Root)!"))
        } finally {
            runCatching { process?.destroy() }
        }
    }

    // ---- 4. Bluetooth Proximity Scanner ----

    sealed interface BleScanEvent {
        data class DeviceFound(val device: BleProximityDevice) : BleScanEvent
        data class Error(val message: String) : BleScanEvent
    }

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun observeBleScan(): Flow<BleScanEvent> = callbackFlow {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null) {
            trySend(BleScanEvent.Error("Bluetooth hardware not available on this device."))
            close()
            return@callbackFlow
        }
        if (!adapter.isEnabled) {
            trySend(BleScanEvent.Error("Bluetooth is turned OFF. Enable Bluetooth to scan nearby BLE devices."))
            close()
            return@callbackFlow
        }
        if (!hasBlePermissions()) {
            trySend(BleScanEvent.Error("Bluetooth Scan / Location permission required."))
            close()
            return@callbackFlow
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            trySend(BleScanEvent.Error("BluetoothLeScanner unavailable."))
            close()
            return@callbackFlow
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val hasConnect = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.BLUETOOTH_CONNECT,
                    ) == PackageManager.PERMISSION_GRANTED

                val rawName = if (hasConnect) {
                    runCatching { dev.name }.getOrNull()
                } else {
                    null
                } ?: result.scanRecord?.deviceName

                val txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    result.txPower != ScanResult.TX_POWER_NOT_PRESENT
                ) {
                    result.txPower
                } else {
                    -59
                }

                val meters = estimateDistanceMeters(txPower = txPower, rssi = result.rssi)
                trySend(
                    BleScanEvent.DeviceFound(
                        BleProximityDevice(
                            name = rawName?.takeIf { it.isNotBlank() } ?: "Unnamed BLE Device",
                            macAddress = dev.address ?: "00:00:00:00:00:00",
                            rssiDbm = result.rssi,
                            estimatedMeters = meters,
                            lastSeenMs = System.currentTimeMillis(),
                        ),
                    ),
                )
            }

            override fun onScanFailed(errorCode: Int) {
                trySend(BleScanEvent.Error("BLE scan failed with code $errorCode."))
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val started = runCatching {
            scanner.startScan(null, settings, callback)
            true
        }.getOrElse { err ->
            trySend(BleScanEvent.Error(err.localizedMessage ?: "Unable to start BLE scan."))
            false
        }

        awaitClose {
            if (started) {
                runCatching { scanner.stopScan(callback) }
            }
        }
    }

    private fun estimateDistanceMeters(txPower: Int, rssi: Int): Double {
        if (rssi >= 0) return 0.1
        val exponent = (txPower - rssi).toDouble() / (10.0 * 2.2)
        return 10.0.pow(exponent).coerceIn(0.1, 60.0)
    }

    private fun runSuOutput(script: String): List<String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
            val finished = process.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return emptyList()
            }
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { process?.destroy() }
        }
    }

    companion object {
        val AUDIT_PORTS = listOf(21, 22, 23, 53, 80, 443, 554, 8000, 8080)

        val PORT_SERVICE_MAP = mapOf(
            21 to "FTP",
            22 to "SSH",
            23 to "Telnet",
            53 to "DNS",
            80 to "HTTP",
            443 to "HTTPS",
            554 to "RTSP",
            8000 to "IP Cam",
            8080 to "HTTP-Alt",
        )

        fun mapAsciiToHid(ch: Char): Pair<Int, Int>? {
            val shift = 0x02
            return when (ch) {
                in 'a'..'z' -> 0 to (0x04 + (ch - 'a'))
                in 'A'..'Z' -> shift to (0x04 + (ch - 'A'))
                in '1'..'9' -> 0 to (0x1E + (ch - '1'))
                '0' -> 0 to 0x27
                ' ' -> 0 to 0x2C
                '\n' -> 0 to 0x28
                '-' -> 0 to 0x2D
                '_' -> shift to 0x2D
                '=' -> 0 to 0x2E
                '+' -> shift to 0x2E
                '[' -> 0 to 0x2F
                ']' -> 0 to 0x30
                '\\' -> 0 to 0x31
                ';' -> 0 to 0x33
                ':' -> shift to 0x33
                '\'' -> 0 to 0x34
                '"' -> shift to 0x34
                ',' -> 0 to 0x36
                '.' -> 0 to 0x37
                '/' -> 0 to 0x38
                '?' -> shift to 0x38
                '!' -> shift to 0x1E
                '@' -> shift to 0x1F
                '#' -> shift to 0x20
                '$' -> shift to 0x21
                '%' -> shift to 0x22
                '&' -> shift to 0x24
                '*' -> shift to 0x25
                '(' -> shift to 0x26
                ')' -> shift to 0x27
                else -> null
            }
        }
    }
}
