package com.example.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import kotlin.math.min

class OtgControllerRepository(private val context: Context) {

    private val usbManager: UsbManager?
        get() = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class BootloaderQueryResult(
        val status: BootloaderUnlockStatus,
        val rawOutput: String,
    )

    data class SelectedImageInfo(
        val uri: Uri,
        val fileName: String,
        val sizeBytes: Long,
        val suggestedPartition: OtgFlashPartition,
    )

    fun scanConnectedTargetDevices(): List<OtgTargetDevice> {
        val manager = usbManager ?: return emptyList()
        val deviceMap = runCatching { manager.deviceList }.getOrNull() ?: return emptyList()

        return deviceMap.values.mapNotNull { device ->
            val hasAdb = findInterface(device, ADB_SUBCLASS, ADB_PROTOCOL) != null
            val hasFastboot = findInterface(device, FASTBOOT_SUBCLASS, FASTBOOT_PROTOCOL) != null
            if (!hasAdb && !hasFastboot) {
                return@mapNotNull null
            }

            val hasPermission = runCatching { manager.hasPermission(device) }.getOrDefault(false)
            val mode = when {
                hasAdb && hasFastboot -> OtgConnectionMode.ADB_AND_FASTBOOT
                hasFastboot -> OtgConnectionMode.FASTBOOT
                hasAdb -> OtgConnectionMode.ADB
                else -> OtgConnectionMode.NONE
            }

            val product = runCatching { device.productName }.getOrNull()?.trim().orEmpty()
            val mfg = runCatching { device.manufacturerName }.getOrNull()?.trim().orEmpty()
            val serial = if (hasPermission) {
                runCatching { device.serialNumber }.getOrNull()?.trim().orEmpty()
            } else {
                ""
            }

            val displayName = when {
                product.isNotBlank() && mfg.isNotBlank() && !product.startsWith(mfg, ignoreCase = true) ->
                    "$mfg $product"
                product.isNotBlank() -> product
                mfg.isNotBlank() -> "$mfg Android Device"
                else -> "Android USB OTG Device"
            }

            OtgTargetDevice(
                deviceId = device.deviceId,
                systemDeviceName = device.deviceName,
                displayName = displayName,
                manufacturerName = mfg.ifBlank { "Android Target" },
                vendorIdHex = String.format("0x%04X", device.vendorId),
                productIdHex = String.format("0x%04X", device.productId),
                serialNumber = serial.ifBlank { if (hasPermission) "Unavailable" else "Grant permission to read" },
                hasUsbPermission = hasPermission,
                hasAdbInterface = hasAdb,
                hasFastbootInterface = hasFastboot,
                mode = mode,
            )
        }.sortedByDescending { it.hasFastbootInterface }
    }

    fun requestUsbPermission(deviceId: Int): Boolean {
        val manager = usbManager ?: return false
        val device = runCatching {
            manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
        }.getOrNull() ?: return false

        val intent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_DEVICE_ID, deviceId)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getBroadcast(context, deviceId, intent, flags)
        return runCatching {
            manager.requestPermission(device, pendingIntent)
            true
        }.getOrDefault(false)
    }

    fun inspectSelectedImageUri(uri: Uri): SelectedImageInfo {
        var name = "boot.img"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        if (name == "boot.img") {
            uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let {
                name = it
            }
        }
        val suggested = if (name.contains("init_boot", ignoreCase = true)) {
            OtgFlashPartition.INIT_BOOT
        } else {
            OtgFlashPartition.BOOT
        }
        return SelectedImageInfo(
            uri = uri,
            fileName = name,
            sizeBytes = size,
            suggestedPartition = suggested,
        )
    }

    suspend fun queryBootloaderUnlockStatus(deviceId: Int): Result<BootloaderQueryResult> =
        withContext(Dispatchers.IO) {
            try {
                val device = findUsbDevice(deviceId)
                    ?: return@withContext Result.failure(IllegalStateException("OTG device disconnected."))
                val manager = usbManager
                    ?: return@withContext Result.failure(IllegalStateException("UsbManager unavailable."))
                if (!manager.hasPermission(device)) {
                    return@withContext Result.failure(IllegalStateException("USB host permission not granted."))
                }

                val fbEndpoints = findInterface(device, FASTBOOT_SUBCLASS, FASTBOOT_PROTOCOL)
                if (fbEndpoints == null) {
                    return@withContext Result.success(
                        BootloaderQueryResult(
                            status = BootloaderUnlockStatus.UNAVAILABLE_IN_ADB,
                            rawOutput = "Device is in ADB mode. Tap 'Reboot Bootloader' to query fastboot getvar unlocked.",
                        ),
                    )
                }

                val connection = manager.openDevice(device)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open USB connection."))
                try {
                    if (!connection.claimInterface(fbEndpoints.usbInterface, true)) {
                        return@withContext Result.failure(IllegalStateException("Failed to claim Fastboot USB interface."))
                    }
                    try {
                        val response = sendFastbootSimpleCommand(
                            connection = connection,
                            epOut = fbEndpoints.epOut,
                            epIn = fbEndpoints.epIn,
                            command = "getvar:unlocked",
                        )
                        val cleanValue = response.payload.trim().lowercase()
                        val status = when {
                            cleanValue.startsWith("yes") || cleanValue == "true" || cleanValue == "1" ->
                                BootloaderUnlockStatus.UNLOCKED
                            cleanValue.startsWith("no") || cleanValue == "false" || cleanValue == "0" ->
                                BootloaderUnlockStatus.LOCKED
                            else -> BootloaderUnlockStatus.UNKNOWN
                        }
                        Result.success(
                            BootloaderQueryResult(
                                status = status,
                                rawOutput = "fastboot getvar unlocked -> ${response.rawStatus}",
                            ),
                        )
                    } finally {
                        runCatching { connection.releaseInterface(fbEndpoints.usbInterface) }
                    }
                } finally {
                    runCatching { connection.close() }
                }
            } catch (t: Throwable) {
                Result.failure(IllegalStateException(t.localizedMessage ?: "Failed to query bootloader lock status"))
            }
        }

    suspend fun executeRemoteAction(
        deviceId: Int,
        action: OtgRemoteAction,
        torchEnable: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val device = findUsbDevice(deviceId)
                ?: return@withContext Result.failure(IllegalStateException("No connected USB OTG device found."))
            val manager = usbManager
                ?: return@withContext Result.failure(IllegalStateException("UsbManager unavailable."))
            if (!manager.hasPermission(device)) {
                return@withContext Result.failure(IllegalStateException("Grant USB Host permission first."))
            }

            val fbEndpoints = findInterface(device, FASTBOOT_SUBCLASS, FASTBOOT_PROTOCOL)
            val adbEndpoints = findInterface(device, ADB_SUBCLASS, ADB_PROTOCOL)

            if (action == OtgRemoteAction.TOGGLE_FLASHLIGHT) {
                if (adbEndpoints == null) {
                    return@withContext Result.failure(
                        IllegalStateException("Flashlight toggle requires ADB (USB Debugging) mode, not Fastboot."),
                    )
                }
                val torchArg = if (torchEnable) "1" else "0"
                val shellCmd = "cmd torch $torchArg"
                val adbResult = executeAdbStreamCommand(
                    manager = manager,
                    device = device,
                    endpoints = adbEndpoints,
                    service = "shell:$shellCmd",
                )
                return@withContext adbResult.map { out ->
                    val stateLabel = if (torchEnable) "ON" else "OFF"
                    "Executed: adb shell $shellCmd -> Torch $stateLabel${if (out.isNotBlank()) " ($out)" else ""}"
                }
            }

            if (fbEndpoints != null) {
                val fbCmd = when (action) {
                    OtgRemoteAction.REBOOT_NORMAL -> "reboot"
                    OtgRemoteAction.REBOOT_RECOVERY -> "reboot-recovery"
                    OtgRemoteAction.REBOOT_BOOTLOADER -> "reboot-bootloader"
                    OtgRemoteAction.REBOOT_FASTBOOTD -> "reboot-fastboot"
                    OtgRemoteAction.TOGGLE_FLASHLIGHT -> ""
                }
                val connection = manager.openDevice(device)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open USB device."))
                return@withContext try {
                    if (!connection.claimInterface(fbEndpoints.usbInterface, true)) {
                        Result.failure(IllegalStateException("Could not claim Fastboot interface."))
                    } else {
                        try {
                            val resp = sendFastbootSimpleCommand(connection, fbEndpoints.epOut, fbEndpoints.epIn, fbCmd)
                            if (resp.isOkay) {
                                Result.success("Sent '${action.fastbootCommandLabel}' -> ${resp.rawStatus}")
                            } else {
                                Result.failure(IllegalStateException("${action.fastbootCommandLabel} failed: ${resp.rawStatus}"))
                            }
                        } finally {
                            runCatching { connection.releaseInterface(fbEndpoints.usbInterface) }
                        }
                    }
                } finally {
                    runCatching { connection.close() }
                }
            }

            if (adbEndpoints != null) {
                val adbService = when (action) {
                    OtgRemoteAction.REBOOT_NORMAL -> "reboot:"
                    OtgRemoteAction.REBOOT_RECOVERY -> "reboot:recovery"
                    OtgRemoteAction.REBOOT_BOOTLOADER -> "reboot:bootloader"
                    OtgRemoteAction.REBOOT_FASTBOOTD -> "reboot:fastboot"
                    OtgRemoteAction.TOGGLE_FLASHLIGHT -> "shell:cmd torch 1"
                }
                val adbResult = executeAdbStreamCommand(
                    manager = manager,
                    device = device,
                    endpoints = adbEndpoints,
                    service = adbService,
                )
                return@withContext adbResult.map { out ->
                    "Sent '${action.adbCommandLabel}'${if (out.isNotBlank()) " -> $out" else " -> OK"}"
                }
            }

            Result.failure(IllegalStateException("Neither ADB nor Fastboot USB interface found on device."))
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.localizedMessage ?: "OTG command failed cleanly"))
        }
    }

    suspend fun flashImageSafely(
        deviceId: Int,
        imageUri: Uri,
        fileName: String,
        partition: OtgFlashPartition,
        onProgress: (Float, String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        var connection: UsbDeviceConnection? = null
        var claimedInterface: UsbInterface? = null

        try {
            val device = findUsbDevice(deviceId)
                ?: return@withContext Result.failure(IllegalStateException("Connected OTG device lost."))
            val manager = usbManager
                ?: return@withContext Result.failure(IllegalStateException("UsbManager unavailable."))
            if (!manager.hasPermission(device)) {
                return@withContext Result.failure(IllegalStateException("Grant USB Host permission before flashing."))
            }

            val fbEndpoints = findInterface(device, FASTBOOT_SUBCLASS, FASTBOOT_PROTOCOL)
                ?: return@withContext Result.failure(
                    IllegalStateException("Target device must be in Fastboot (Bootloader) mode to flash ${partition.partitionName}.img."),
                )

            onProgress(0.05f, "Staging $fileName safely…")
            tempFile = File.createTempFile("otg_flash_", ".img", context.cacheDir)
            val imageBytesCount = copyUriToTempFile(imageUri, tempFile)
            if (imageBytesCount <= 0L) {
                return@withContext Result.failure(IllegalStateException("Selected image file is empty or unreadable."))
            }
            if (imageBytesCount > MAX_FLASH_IMAGE_BYTES) {
                return@withContext Result.failure(
                    IllegalStateException("Image exceeds 512 MB safety limit (${imageBytesCount / (1024 * 1024)} MB)."),
                )
            }

            connection = manager.openDevice(device)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open USB device for flashing."))
            if (!connection.claimInterface(fbEndpoints.usbInterface, true)) {
                return@withContext Result.failure(IllegalStateException("Failed to claim Fastboot USB interface."))
            }
            claimedInterface = fbEndpoints.usbInterface

            // Step 1: fastboot download:<size_hex>
            val downloadCmd = String.format("download:%08x", imageBytesCount)
            onProgress(0.10f, "Sending $downloadCmd (${imageBytesCount / (1024 * 1024)} MB)…")
            val downloadBytes = downloadCmd.toByteArray(Charsets.US_ASCII)
            val cmdSent = connection.bulkTransfer(fbEndpoints.epOut, downloadBytes, downloadBytes.size, 8_000)
            if (cmdSent < 0) {
                return@withContext Result.failure(IllegalStateException("USB bulk transfer error sending download header."))
            }

            val dataAck = readFastbootResponse(connection, fbEndpoints.epIn, timeoutMs = 10_000)
            if (!dataAck.isDataReady) {
                return@withContext Result.failure(
                    IllegalStateException("Device rejected download request: ${dataAck.rawStatus}"),
                )
            }

            // Step 2: Stream image payload in 16KB USB chunks
            val buffer = ByteArray(USB_FLASH_CHUNK_SIZE)
            var totalSent = 0L
            FileInputStream(tempFile).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    var offset = 0
                    while (offset < read) {
                        val sliceLen = min(USB_FLASH_CHUNK_SIZE, read - offset)
                        val chunk = if (offset == 0 && sliceLen == buffer.size) {
                            buffer
                        } else {
                            buffer.copyOfRange(offset, offset + sliceLen)
                        }
                        val transferred = connection.bulkTransfer(fbEndpoints.epOut, chunk, sliceLen, 15_000)
                        if (transferred <= 0) {
                            return@withContext Result.failure(
                                IllegalStateException("USB transfer interrupted at ${(totalSent * 100 / imageBytesCount)}%."),
                            )
                        }
                        offset += transferred
                        totalSent += transferred
                    }
                    val frac = 0.12f + (0.76f * (totalSent.toFloat() / imageBytesCount.toFloat()))
                    onProgress(frac.coerceIn(0.12f, 0.88f), "Uploading $fileName to target RAM (${(totalSent * 100 / imageBytesCount)}%)…")
                }
            }

            val uploadAck = readFastbootResponse(connection, fbEndpoints.epIn, timeoutMs = 20_000)
            if (!uploadAck.isOkay) {
                return@withContext Result.failure(
                    IllegalStateException("Target device upload verification failed: ${uploadAck.rawStatus}"),
                )
            }

            // Step 3: fastboot flash:<partition>
            val flashCmd = "flash:${partition.partitionName}"
            onProgress(0.92f, "Writing ${partition.partitionName} partition ($flashCmd)…")
            val flashResult = sendFastbootSimpleCommand(
                connection = connection,
                epOut = fbEndpoints.epOut,
                epIn = fbEndpoints.epIn,
                command = flashCmd,
                timeoutMs = 30_000,
            )

            return@withContext if (flashResult.isOkay) {
                onProgress(1f, "Flashed $fileName -> ${partition.partitionName}!")
                Result.success(
                    "Successfully ran 'fastboot flash ${partition.partitionName} $fileName' (${flashResult.rawStatus})",
                )
            } else {
                Result.failure(
                    IllegalStateException("fastboot flash ${partition.partitionName} failed: ${flashResult.rawStatus}"),
                )
            }
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(t.localizedMessage ?: "Flashing aborted safely without crashing."),
            )
        } finally {
            if (connection != null && claimedInterface != null) {
                runCatching { connection.releaseInterface(claimedInterface) }
            }
            runCatching { connection?.close() }
            runCatching { tempFile?.delete() }
        }
    }

    private fun copyUriToTempFile(uri: Uri, destination: File): Long {
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destination).use { output ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_FLASH_IMAGE_BYTES) {
                        return total
                    }
                    output.write(buf, 0, read)
                }
                output.flush()
            }
        } ?: throw IllegalStateException("Could not open selected image stream.")
        return total
    }

    private data class UsbEndpointPair(
        val usbInterface: UsbInterface,
        val epIn: UsbEndpoint,
        val epOut: UsbEndpoint,
    )

    private fun findUsbDevice(deviceId: Int): UsbDevice? {
        val manager = usbManager ?: return null
        return runCatching {
            manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
        }.getOrNull()
    }

    private fun findInterface(device: UsbDevice, subclass: Int, protocol: Int): UsbEndpointPair? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC &&
                intf.interfaceSubclass == subclass &&
                intf.interfaceProtocol == protocol
            ) {
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                for (e in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                        else if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
                    }
                }
                if (epIn != null && epOut != null) {
                    return UsbEndpointPair(intf, epIn, epOut)
                }
            }
        }
        return null
    }

    private data class FastbootResponse(
        val isOkay: Boolean,
        val isDataReady: Boolean,
        val payload: String,
        val rawStatus: String,
    )

    private fun sendFastbootSimpleCommand(
        connection: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        command: String,
        timeoutMs: Int = 8_000,
    ): FastbootResponse {
        val cmdBytes = command.toByteArray(Charsets.US_ASCII)
        val sent = connection.bulkTransfer(epOut, cmdBytes, cmdBytes.size, timeoutMs)
        if (sent < 0) {
            return FastbootResponse(
                isOkay = false,
                isDataReady = false,
                payload = "",
                rawStatus = "USB write failed ($sent)",
            )
        }
        return readFastbootResponse(connection, epIn, timeoutMs)
    }

    private fun readFastbootResponse(
        connection: UsbDeviceConnection,
        epIn: UsbEndpoint,
        timeoutMs: Int,
    ): FastbootResponse {
        val buffer = ByteArray(256)
        val infoNotes = mutableListOf<String>()

        repeat(32) {
            val len = connection.bulkTransfer(epIn, buffer, buffer.size, timeoutMs)
            if (len < 4) {
                return FastbootResponse(
                    isOkay = false,
                    isDataReady = false,
                    payload = "",
                    rawStatus = "No response from Fastboot bootloader (len=$len)",
                )
            }
            val text = String(buffer, 0, len, Charsets.US_ASCII)
            val prefix = text.take(4)
            val body = if (text.length > 4) text.substring(4) else ""
            when (prefix) {
                "INFO" -> infoNotes.add(body.trim())
                "OKAY" -> {
                    val combined = if (infoNotes.isNotEmpty() && body.isBlank()) {
                        infoNotes.joinToString(" | ")
                    } else {
                        body
                    }
                    return FastbootResponse(
                        isOkay = true,
                        isDataReady = false,
                        payload = combined,
                        rawStatus = "OKAY $combined".trim(),
                    )
                }
                "DATA" -> {
                    return FastbootResponse(
                        isOkay = false,
                        isDataReady = true,
                        payload = body,
                        rawStatus = "DATA $body".trim(),
                    )
                }
                "FAIL" -> {
                    return FastbootResponse(
                        isOkay = false,
                        isDataReady = false,
                        payload = body,
                        rawStatus = "FAIL $body".trim(),
                    )
                }
                else -> {
                    return FastbootResponse(
                        isOkay = false,
                        isDataReady = false,
                        payload = text,
                        rawStatus = text,
                    )
                }
            }
        }

        return FastbootResponse(
            isOkay = false,
            isDataReady = false,
            payload = "",
            rawStatus = "Fastboot response timeout",
        )
    }

    // Minimal ADB USB Packet Implementation (CNXN / AUTH / OPEN / WRTE / OKAY / CLSE)
    private data class AdbMessage(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray,
    )

    private fun executeAdbStreamCommand(
        manager: UsbManager,
        device: UsbDevice,
        endpoints: UsbEndpointPair,
        service: String,
    ): Result<String> {
        val connection = manager.openDevice(device)
            ?: return Result.failure(IllegalStateException("Unable to open USB ADB connection."))

        return try {
            if (!connection.claimInterface(endpoints.usbInterface, true)) {
                return Result.failure(IllegalStateException("Failed to claim USB ADB interface."))
            }
            try {
                val (privateKey, adbPublicKeyBytes) = getOrCreateAdbRsaKeyPair()
                val banner = "host::features=shell_v2,cmd\u0000".toByteArray(Charsets.UTF_8)
                writeAdbMessage(connection, endpoints.epOut, A_CNXN, A_VERSION, ADB_MAX_DATA, banner)

                var connected = false
                var sentSignature = false
                var attempts = 0
                while (!connected && attempts < 10) {
                    attempts++
                    val msg = readAdbMessage(connection, endpoints.epIn, timeoutMs = 4_500)
                        ?: return Result.failure(
                            IllegalStateException("Timed out waiting for target ADB handshake. Unlock & accept USB Debugging on the other phone."),
                        )
                    when (msg.command) {
                        A_CNXN -> connected = true
                        A_AUTH -> {
                            when (msg.arg0) {
                                ADB_AUTH_TOKEN -> {
                                    if (!sentSignature) {
                                        sentSignature = true
                                        val sig = signAdbToken(privateKey, msg.payload)
                                        writeAdbMessage(connection, endpoints.epOut, A_AUTH, ADB_AUTH_SIGNATURE, 0, sig)
                                    } else {
                                        writeAdbMessage(connection, endpoints.epOut, A_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, adbPublicKeyBytes)
                                    }
                                }
                                else -> {
                                    writeAdbMessage(connection, endpoints.epOut, A_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, adbPublicKeyBytes)
                                }
                            }
                        }
                    }
                }

                if (!connected) {
                    return Result.failure(
                        IllegalStateException("Accept 'Allow USB debugging?' dialog on the connected device, then tap again."),
                    )
                }

                val localId = 1
                val servicePayload = (service + "\u0000").toByteArray(Charsets.UTF_8)
                writeAdbMessage(connection, endpoints.epOut, A_OPEN, localId, 0, servicePayload)

                val outputBuffer = ByteArrayOutputStream()
                var remoteId = 0
                var streamClosed = false
                var packets = 0
                while (!streamClosed && packets < 40) {
                    packets++
                    val msg = readAdbMessage(connection, endpoints.epIn, timeoutMs = 4_000) ?: break
                    when (msg.command) {
                        A_OKAY -> {
                            if (remoteId == 0) remoteId = msg.arg0
                        }
                        A_WRTE -> {
                            if (msg.payload.isNotEmpty()) {
                                outputBuffer.write(msg.payload)
                            }
                            if (remoteId == 0) remoteId = msg.arg0
                            writeAdbMessage(connection, endpoints.epOut, A_OKAY, localId, remoteId, ByteArray(0))
                        }
                        A_CLSE -> {
                            streamClosed = true
                        }
                    }
                }

                if (remoteId != 0 && !streamClosed) {
                    writeAdbMessage(connection, endpoints.epOut, A_CLSE, localId, remoteId, ByteArray(0))
                }

                Result.success(outputBuffer.toString("UTF-8").trim())
            } finally {
                runCatching { connection.releaseInterface(endpoints.usbInterface) }
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.localizedMessage ?: "ADB USB error"))
        } finally {
            runCatching { connection.close() }
        }
    }

    private fun writeAdbMessage(
        connection: UsbDeviceConnection,
        epOut: UsbEndpoint,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray,
    ) {
        var checksum = 0
        for (b in payload) {
            checksum += (b.toInt() and 0xFF)
        }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command)
            .putInt(arg0)
            .putInt(arg1)
            .putInt(payload.size)
            .putInt(checksum)
            .putInt(command xor -1)
            .array()

        val hdrRes = connection.bulkTransfer(epOut, header, header.size, 4_000)
        if (hdrRes < 0) throw IllegalStateException("ADB USB header transfer failed ($hdrRes)")
        if (payload.isNotEmpty()) {
            val dataRes = connection.bulkTransfer(epOut, payload, payload.size, 4_000)
            if (dataRes < 0) throw IllegalStateException("ADB USB payload transfer failed ($dataRes)")
        }
    }

    private fun readAdbMessage(
        connection: UsbDeviceConnection,
        epIn: UsbEndpoint,
        timeoutMs: Int,
    ): AdbMessage? {
        val header = ByteArray(24)
        val hdrRead = connection.bulkTransfer(epIn, header, header.size, timeoutMs)
        if (hdrRead < 24) return null

        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val dataLen = bb.int
        bb.int // crc32
        bb.int // magic

        if (dataLen < 0 || dataLen > ADB_MAX_DATA) return null
        val payload = ByteArray(dataLen)
        var offset = 0
        while (offset < dataLen) {
            val chunk = ByteArray(dataLen - offset)
            val read = connection.bulkTransfer(epIn, chunk, chunk.size, timeoutMs)
            if (read <= 0) break
            System.arraycopy(chunk, 0, payload, offset, read)
            offset += read
        }
        return AdbMessage(command, arg0, arg1, payload)
    }

    private fun getOrCreateAdbRsaKeyPair(): Pair<PrivateKey, ByteArray> {
        val savedPrivB64 = prefs.getString(KEY_ADB_PRIVATE_PKCS8, null)
        val savedPubB64 = prefs.getString(KEY_ADB_PUBLIC_STRUCT, null)
        if (!savedPrivB64.isNullOrBlank() && !savedPubB64.isNullOrBlank()) {
            val loaded = runCatching {
                val privBytes = Base64.decode(savedPrivB64, Base64.NO_WRAP)
                val privKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val pubBytes = (savedPubB64 + " rakadroid@android\u0000").toByteArray(Charsets.UTF_8)
                privKey to pubBytes
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val rsaPub = kp.public as RSAPublicKey
        val adbPubStruct = encodeAndroidAdbPublicKey(rsaPub)
        val adbPubB64 = Base64.encodeToString(adbPubStruct, Base64.NO_WRAP)
        val privB64 = Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP)

        prefs.edit()
            .putString(KEY_ADB_PRIVATE_PKCS8, privB64)
            .putString(KEY_ADB_PUBLIC_STRUCT, adbPubB64)
            .apply()

        return kp.private to (adbPubB64 + " rakadroid@android\u0000").toByteArray(Charsets.UTF_8)
    }

    private fun signAdbToken(privateKey: PrivateKey, token: ByteArray): ByteArray {
        val signature = Signature.getInstance("SHA1withRSA")
        signature.initSign(privateKey)
        signature.update(token)
        return signature.sign()
    }

    private fun encodeAndroidAdbPublicKey(pubKey: RSAPublicKey): ByteArray {
        val numWords = 64 // 2048-bit key = 64 32-bit words
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n = pubKey.modulus
        val r = BigInteger.ONE.shiftLeft(2048)
        val rr = r.multiply(r).mod(n)
        val n0inv = r32.subtract(n.modInverse(r32)).toInt()

        val out = ByteBuffer.allocate(4 + 4 + (numWords * 4) + (numWords * 4) + 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(numWords)
        out.putInt(n0inv)

        var remN = n
        val mask = r32.subtract(BigInteger.ONE)
        for (i in 0 until numWords) {
            out.putInt(remN.and(mask).toInt())
            remN = remN.shiftRight(32)
        }
        var remRR = rr
        for (i in 0 until numWords) {
            out.putInt(remRR.and(mask).toInt())
            remRR = remRR.shiftRight(32)
        }
        out.putInt(pubKey.publicExponent.toInt())
        return out.array()
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.example.rakadroid.USB_PERMISSION"
        const val EXTRA_DEVICE_ID = "extra_device_id"

        private const val PREFS_NAME = "rakadroid_prefs"
        private const val KEY_ADB_PRIVATE_PKCS8 = "adb_rsa_private_pkcs8"
        private const val KEY_ADB_PUBLIC_STRUCT = "adb_rsa_public_struct"

        private const val ADB_SUBCLASS = 0x42
        private const val ADB_PROTOCOL = 0x01
        private const val FASTBOOT_SUBCLASS = 0x42
        private const val FASTBOOT_PROTOCOL = 0x03

        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_VERSION = 0x01000001
        private const val ADB_MAX_DATA = 64 * 1024

        private const val ADB_AUTH_TOKEN = 1
        private const val ADB_AUTH_SIGNATURE = 2
        private const val ADB_AUTH_RSAPUBLICKEY = 3

        private const val USB_FLASH_CHUNK_SIZE = 16 * 1024
        private const val MAX_FLASH_IMAGE_BYTES = 512L * 1024L * 1024L
    }
}
