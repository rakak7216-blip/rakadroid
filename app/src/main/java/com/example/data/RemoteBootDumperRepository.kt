package com.example.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

data class RemoteZipBootEntry(
    val fullPath: String,
    val fileName: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long,
    val isExtractableImage: Boolean,
)

sealed interface RemoteDumperUiState {
    data object Idle : RemoteDumperUiState
    data class Inspecting(val url: String) : RemoteDumperUiState
    data class EntriesReady(
        val url: String,
        val totalZipSizeBytes: Long,
        val entries: List<RemoteZipBootEntry>,
    ) : RemoteDumperUiState

    data class Extracting(
        val url: String,
        val totalZipSizeBytes: Long,
        val entries: List<RemoteZipBootEntry>,
        val activeEntryPath: String,
        val progressFraction: Float,
    ) : RemoteDumperUiState

    data class Extracted(
        val url: String,
        val totalZipSizeBytes: Long,
        val entries: List<RemoteZipBootEntry>,
        val savedPath: String,
        val fileName: String,
    ) : RemoteDumperUiState

    data class Error(val message: String) : RemoteDumperUiState
}

class RemoteBootDumperRepository(private val context: Context) {

    suspend fun inspectRemoteRomZip(urlString: String): Pair<Long, List<RemoteZipBootEntry>> =
        withContext(Dispatchers.IO) {
            val totalSize = fetchContentLength(urlString)
            require(totalSize > 22L) { "Remote file is too small or server does not report Content-Length." }

            // Fetch tail bytes (up to 65,557 bytes) to locate ZIP End of Central Directory (EOCD)
            val tailWindow = minOf(totalSize, 65_557L)
            val tailStart = totalSize - tailWindow
            val tailBytes = fetchByteRange(urlString, tailStart, totalSize - 1)

            val eocdOffsetInTail = findEocdOffset(tailBytes)
            require(eocdOffsetInTail >= 0) {
                "ZIP End-of-Central-Directory signature not found. Ensure the URL points directly to a .zip file and supports HTTP Range requests."
            }

            val eocdBuf = ByteBuffer.wrap(tailBytes, eocdOffsetInTail, tailBytes.size - eocdOffsetInTail)
                .order(ByteOrder.LITTLE_ENDIAN)
            val sig = eocdBuf.int
            require(sig == 0x06054b50) { "Invalid ZIP EOCD signature." }

            eocdBuf.short // disk number
            eocdBuf.short // start disk
            eocdBuf.short // entries on disk
            val totalEntries = eocdBuf.short.toInt() and 0xFFFF
            val cdSize = eocdBuf.int.toLong() and 0xFFFFFFFFL
            val cdOffset = eocdBuf.int.toLong() and 0xFFFFFFFFL

            require(cdSize > 0 && cdOffset >= 0 && cdOffset + cdSize <= totalSize) {
                "Zip64 or invalid Central Directory bounds (size=$cdSize, offset=$cdOffset)."
            }

            val cdBytes = fetchByteRange(urlString, cdOffset, cdOffset + cdSize - 1)
            val parsedEntries = parseCentralDirectory(cdBytes, totalEntries)

            val bootRelated = parsedEntries.filter { entry ->
                val lower = entry.fileName.lowercase()
                lower == "boot.img" ||
                    lower == "init_boot.img" ||
                    lower == "vendor_boot.img" ||
                    lower == "recovery.img" ||
                    lower == "payload.bin"
            }.sortedBy { entry ->
                when (entry.fileName.lowercase()) {
                    "init_boot.img" -> 0
                    "boot.img" -> 1
                    "vendor_boot.img" -> 2
                    "recovery.img" -> 3
                    else -> 4
                }
            }

            totalSize to bootRelated
        }

    suspend fun dumpBootEntry(
        urlString: String,
        entry: RemoteZipBootEntry,
        onProgress: (Float) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        require(entry.isExtractableImage) {
            "Direct extraction supports boot.img / init_boot.img / vendor_boot.img. Payload.bin OTAs require full payload extraction."
        }
        require(entry.compressionMethod == 0 || entry.compressionMethod == 8) {
            "Unsupported ZIP compression method (${entry.compressionMethod}). Only STORED (0) and DEFLATED (8) are supported."
        }

        // 1. Fetch 30-byte Local File Header to discover exact filename & extra field lengths
        val localHeader = fetchByteRange(
            urlString,
            entry.localHeaderOffset,
            entry.localHeaderOffset + 29L,
        )
        val lhBuf = ByteBuffer.wrap(localHeader).order(ByteOrder.LITTLE_ENDIAN)
        val lhSig = lhBuf.int
        require(lhSig == 0x04034b50) { "Invalid ZIP local file header signature." }
        lhBuf.position(26)
        val fileNameLen = lhBuf.short.toInt() and 0xFFFF
        val extraLen = lhBuf.short.toInt() and 0xFFFF

        val dataStart = entry.localHeaderOffset + 30L + fileNameLen + extraLen
        val dataEnd = dataStart + entry.compressedSize - 1L

        val outFileName = "${System.currentTimeMillis()}_${entry.fileName}"

        streamRangeToDownloads(
            urlString = urlString,
            startByte = dataStart,
            endByte = dataEnd,
            compressionMethod = entry.compressionMethod,
            expectedOutSize = entry.uncompressedSize,
            fileName = outFileName,
            onProgress = onProgress,
        )
    }

    private fun fetchContentLength(urlString: String): Long {
        val headConn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            val code = headConn.responseCode
            val len = headConn.contentLengthLong
            if (code in 200..299 && len > 0L) {
                return len
            }
        } finally {
            headConn.disconnect()
        }

        // Fallback: probe byte 0-0 to parse Content-Range: bytes 0-0/<total>
        val rangeConn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            val code = rangeConn.responseCode
            val contentRange = rangeConn.getHeaderField("Content-Range")
            if (code == HttpURLConnection.HTTP_PARTIAL && !contentRange.isNullOrBlank()) {
                val total = contentRange.substringAfterLast('/').trim().toLongOrNull()
                if (total != null && total > 0L) return total
            }
            error("Server does not support HTTP Range requests (HTTP $code).")
        } finally {
            rangeConn.disconnect()
        }
    }

    private fun fetchByteRange(urlString: String, start: Long, end: Long): ByteArray {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Range", "bytes=$start-$end")
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            val code = conn.responseCode
            require(code == HttpURLConnection.HTTP_PARTIAL || code == HttpURLConnection.HTTP_OK) {
                "Server rejected HTTP Range request (HTTP $code)."
            }
            return conn.inputStream.use { input ->
                val expected = (end - start + 1L).toInt().coerceAtLeast(1024)
                val out = ByteArrayOutputStream(expected)
                val buffer = ByteArray(16_384)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun streamRangeToDownloads(
        urlString: String,
        startByte: Long,
        endByte: Long,
        compressionMethod: Int,
        expectedOutSize: Long,
        fileName: String,
        onProgress: (Float) -> Unit,
    ): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Range", "bytes=$startByte-$endByte")
            setRequestProperty("Accept-Encoding", "identity")
        }

        try {
            val code = conn.responseCode
            require(code == HttpURLConnection.HTTP_PARTIAL) {
                "Remote server did not honor byte-range request (HTTP $code)."
            }

            val rawInput = conn.inputStream
            val sourceStream: InputStream = if (compressionMethod == 8) {
                InflaterInputStream(rawInput, Inflater(true), 32_768)
            } else {
                rawInput
            }

            return writeToDownloads(fileName) { outputStream ->
                sourceStream.use { input ->
                    val buffer = ByteArray(32_768)
                    var totalWritten = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        outputStream.write(buffer, 0, read)
                        totalWritten += read
                        if (expectedOutSize > 0) {
                            onProgress((totalWritten.toFloat() / expectedOutSize.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                onProgress(1f)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun writeToDownloads(
        fileName: String,
        writer: (OutputStream) -> Unit,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/RakaDroid_Images",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create MediaStore output file.")

            resolver.openOutputStream(uri)?.use(writer)
                ?: error("Unable to open MediaStore output stream.")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            return "/sdcard/Download/RakaDroid_Images/$fileName"
        } else {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "RakaDroid_Images",
            )
            val targetDir = if (publicDir.exists() || publicDir.mkdirs()) {
                publicDir
            } else {
                File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "RakaDroid_Images",
                ).apply { mkdirs() }
            }
            val destFile = File(targetDir, fileName)
            destFile.outputStream().use(writer)
            return destFile.absolutePath
        }
    }

    private fun findEocdOffset(tailBytes: ByteArray): Int {
        for (i in tailBytes.size - 22 downTo 0) {
            if (tailBytes[i] == 0x50.toByte() &&
                tailBytes[i + 1] == 0x4b.toByte() &&
                tailBytes[i + 2] == 0x05.toByte() &&
                tailBytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun parseCentralDirectory(cdBytes: ByteArray, expectedEntries: Int): List<RemoteZipBootEntry> {
        val entries = mutableListOf<RemoteZipBootEntry>()
        val buf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
        var count = 0
        while (buf.remaining() >= 46 && count < expectedEntries) {
            val sig = buf.int
            if (sig != 0x02014b50) break
            buf.short // version made by
            buf.short // version needed
            buf.short // flags
            val method = buf.short.toInt() and 0xFFFF
            buf.short // mod time
            buf.short // mod date
            buf.int // crc32
            val compSize = buf.int.toLong() and 0xFFFFFFFFL
            val uncompSize = buf.int.toLong() and 0xFFFFFFFFL
            val nameLen = buf.short.toInt() and 0xFFFF
            val extraLen = buf.short.toInt() and 0xFFFF
            val commentLen = buf.short.toInt() and 0xFFFF
            buf.short // disk number start
            buf.short // internal attrs
            buf.int // external attrs
            val localOffset = buf.int.toLong() and 0xFFFFFFFFL

            if (buf.remaining() < nameLen + extraLen + commentLen) break
            val nameBytes = ByteArray(nameLen)
            buf.get(nameBytes)
            buf.position(buf.position() + extraLen + commentLen)

            val fullPath = String(nameBytes, Charsets.UTF_8)
            val shortName = fullPath.substringAfterLast('/')
            entries.add(
                RemoteZipBootEntry(
                    fullPath = fullPath,
                    fileName = shortName,
                    compressionMethod = method,
                    compressedSize = compSize,
                    uncompressedSize = uncompSize,
                    localHeaderOffset = localOffset,
                    isExtractableImage = shortName.endsWith(".img", ignoreCase = true),
                ),
            )
            count++
        }
        return entries
    }
}
