package com.example.data

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class QrScannerRepository(private val context: Context) {

    fun createScannerOptions(): BarcodeScannerOptions {
        return BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_AZTEC,
                Barcode.FORMAT_PDF417,
            )
            .build()
    }

    suspend fun scanBarcodesFromImageUri(uri: Uri): Result<List<ScannedQrPayload>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val inputImage = InputImage.fromFilePath(context, uri)
                val scanner = BarcodeScanning.getClient(createScannerOptions())
                try {
                    val barcodes = suspendCancellableCoroutine<List<Barcode>> { cont ->
                        scanner.process(inputImage)
                            .addOnSuccessListener { results ->
                                if (cont.isActive) cont.resume(results)
                            }
                            .addOnFailureListener { error ->
                                if (cont.isActive) cont.resumeWithException(error)
                            }
                    }
                    barcodes.mapNotNull { parseBarcode(it) }
                } finally {
                    scanner.close()
                }
            }
        }

    fun parseBarcode(barcode: Barcode): ScannedQrPayload? {
        val raw = barcode.rawValue?.trim()?.takeIf { it.isNotEmpty() }
            ?: barcode.displayValue?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null

        val formatLabel = when (barcode.format) {
            Barcode.FORMAT_QR_CODE -> "QR_CODE"
            Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
            Barcode.FORMAT_AZTEC -> "AZTEC"
            Barcode.FORMAT_PDF417 -> "PDF417"
            else -> "2D_CODE"
        }

        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

        // 1. Wi-Fi Credentials
        val wifi = barcode.wifi
        if (barcode.valueType == Barcode.TYPE_WIFI || wifi != null || raw.startsWith("WIFI:", ignoreCase = true)) {
            val ssid = wifi?.ssid?.takeIf { it.isNotBlank() } ?: extractWifiTag(raw, "S") ?: "(Hidden SSID)"
            val password = wifi?.password ?: extractWifiTag(raw, "P").orEmpty()
            val encType = when (wifi?.encryptionType) {
                Barcode.WiFi.TYPE_WPA -> "WPA/WPA2/WPA3"
                Barcode.WiFi.TYPE_WEP -> "WEP (Legacy)"
                Barcode.WiFi.TYPE_OPEN -> "Open (None)"
                else -> extractWifiTag(raw, "T") ?: "Unknown"
            }
            val fields = buildList {
                add(QrFieldPair("SSID", ssid))
                add(QrFieldPair("Security", encType))
                if (password.isNotEmpty()) {
                    add(QrFieldPair("Password", password))
                }
            }
            return ScannedQrPayload(
                id = UUID.randomUUID().toString(),
                rawValue = raw,
                displayValue = "Wi-Fi: $ssid ($encType)",
                formatLabel = formatLabel,
                category = QrPayloadCategory.WIFI_CONFIG,
                parsedFields = fields,
                formattedDetail = buildString {
                    appendLine("SSID: $ssid")
                    appendLine("Security: $encType")
                    if (password.isNotEmpty()) append("Password: $password")
                }.trim(),
                actionUrl = null,
                scannedAtTimeLabel = timestamp,
            )
        }

        // 2. Configuration URL / Endpoint
        val urlBookmark = barcode.url?.url
        val detectedUrl = when {
            !urlBookmark.isNullOrBlank() -> urlBookmark.trim()
            isLikelyConfigUrl(raw) -> raw
            else -> null
        }
        if (detectedUrl != null) {
            val parsedUri = runCatching { Uri.parse(detectedUrl) }.getOrNull()
            val fields = buildList {
                parsedUri?.scheme?.let { add(QrFieldPair("Scheme", it.uppercase(Locale.US))) }
                parsedUri?.host?.takeIf { it.isNotBlank() }?.let { add(QrFieldPair("Host", it)) }
                parsedUri?.port?.takeIf { it > 0 }?.let { add(QrFieldPair("Port", it.toString())) }
                parsedUri?.encodedPath?.takeIf { it.isNotBlank() && it != "/" }?.let {
                    add(QrFieldPair("Path", it))
                }
                if (!parsedUri?.query.isNullOrBlank()) {
                    add(QrFieldPair("Query", parsedUri?.query.orEmpty()))
                }
            }
            return ScannedQrPayload(
                id = UUID.randomUUID().toString(),
                rawValue = raw,
                displayValue = barcode.url?.title?.takeIf { it.isNotBlank() } ?: detectedUrl,
                formatLabel = formatLabel,
                category = QrPayloadCategory.CONFIG_URL,
                parsedFields = fields,
                formattedDetail = detectedUrl,
                actionUrl = detectedUrl,
                scannedAtTimeLabel = timestamp,
            )
        }

        // 3. Diagnostic / JSON / Key-Value Telemetry
        val jsonPretty = tryPrettyFormatJson(raw)
        if (jsonPretty != null) {
            val fields = extractJsonTopLevelFields(raw)
            return ScannedQrPayload(
                id = UUID.randomUUID().toString(),
                rawValue = raw,
                displayValue = "JSON Diagnostic Payload (${fields.size} keys)",
                formatLabel = formatLabel,
                category = QrPayloadCategory.DIAGNOSTIC_TELEMETRY,
                parsedFields = fields,
                formattedDetail = jsonPretty,
                actionUrl = null,
                scannedAtTimeLabel = timestamp,
            )
        }

        val kvFields = extractDiagnosticKeyValuePairs(raw)
        if (kvFields.size >= 2 || looksLikeDiagnosticText(raw)) {
            return ScannedQrPayload(
                id = UUID.randomUUID().toString(),
                rawValue = raw,
                displayValue = if (kvFields.isNotEmpty()) {
                    "Diagnostic Telemetry (${kvFields.size} fields)"
                } else {
                    "Diagnostic Log / Config Block"
                },
                formatLabel = formatLabel,
                category = QrPayloadCategory.DIAGNOSTIC_TELEMETRY,
                parsedFields = kvFields,
                formattedDetail = raw,
                actionUrl = null,
                scannedAtTimeLabel = timestamp,
            )
        }

        // 4. Plain Text Fallback
        return ScannedQrPayload(
            id = UUID.randomUUID().toString(),
            rawValue = raw,
            displayValue = barcode.displayValue?.takeIf { it.isNotBlank() } ?: raw,
            formatLabel = formatLabel,
            category = QrPayloadCategory.PLAIN_TEXT,
            parsedFields = listOf(QrFieldPair("Characters", raw.length.toString())),
            formattedDetail = raw,
            actionUrl = null,
            scannedAtTimeLabel = timestamp,
        )
    }

    private fun isLikelyConfigUrl(text: String): Boolean {
        if (text.contains('\n') || text.contains(' ')) return false
        val lower = text.lowercase(Locale.US)
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("ws://") ||
            lower.startsWith("wss://") ||
            lower.startsWith("adb://") ||
            lower.startsWith("fastboot://") ||
            lower.startsWith("wg://") ||
            lower.startsWith("wireguard://")
    }

    private fun extractWifiTag(raw: String, tag: String): String? {
        val regex = Regex("""(?:^|[;:])$tag:((?:\\.|[^;])*)""", RegexOption.IGNORE_CASE)
        val match = regex.find(raw) ?: return null
        return match.groupValues[1]
            .replace("\\;", ";")
            .replace("\\:", ":")
            .replace("\\\\", "\\")
            .takeIf { it.isNotEmpty() }
    }

    private fun tryPrettyFormatJson(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("{") && trimmed.endsWith("}") ->
                runCatching { JSONObject(trimmed).toString(2) }.getOrNull()
            trimmed.startsWith("[") && trimmed.endsWith("]") ->
                runCatching { JSONArray(trimmed).toString(2) }.getOrNull()
            else -> null
        }
    }

    private fun extractJsonTopLevelFields(raw: String): List<QrFieldPair> {
        val obj = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<QrFieldPair>()
        val keys = obj.keys()
        while (keys.hasNext() && list.size < 12) {
            val k = keys.next()
            val v = obj.opt(k)?.toString().orEmpty()
            list.add(QrFieldPair(k, v))
        }
        return list
    }

    private fun extractDiagnosticKeyValuePairs(raw: String): List<QrFieldPair> {
        val lines = raw.split('\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val pairs = mutableListOf<QrFieldPair>()
        for (line in lines) {
            val sepIndex = when {
                line.contains('=') -> line.indexOf('=')
                line.contains(':') && !line.startsWith("http", ignoreCase = true) -> line.indexOf(':')
                else -> -1
            }
            if (sepIndex > 0 && sepIndex < line.length - 1) {
                val key = line.substring(0, sepIndex).trim()
                val value = line.substring(sepIndex + 1).trim()
                if (key.length in 1..40 && value.isNotEmpty()) {
                    pairs.add(QrFieldPair(key, value))
                }
            }
            if (pairs.size >= 12) break
        }
        return pairs
    }

    private fun looksLikeDiagnosticText(raw: String): Boolean {
        val lower = raw.lowercase(Locale.US)
        return lower.contains("kernel") ||
            lower.contains("build") ||
            lower.contains("selinux") ||
            lower.contains("bootloader") ||
            lower.contains("ro.") ||
            lower.contains("mac=") ||
            lower.contains("ip=") ||
            lower.contains("serial") ||
            lower.contains("adb ") ||
            lower.contains("fastboot ")
    }
}
