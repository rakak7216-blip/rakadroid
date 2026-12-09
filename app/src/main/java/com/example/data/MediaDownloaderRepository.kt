package com.example.data

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class MediaFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
) {
    MP4_1080P("1080p MP4", "mp4", "video/mp4"),
    MP4_720P("720p MP4", "mp4", "video/mp4"),
    AUDIO_MP3("MP3 Audio", "mp3", "audio/mpeg"),
}

enum class DownloadTargetMode(val label: String) {
    AUTO("Auto Detect"),
    VIDEO_YTDLP("Video / Audio (yt-dlp)"),
    DIRECT_FILE("Direct File (APK/ZIP/IMG)"),
}

data class MediaInfoPreview(
    val url: String,
    val title: String,
    val uploader: String,
    val durationText: String,
    val thumbnailUrl: String?,
)

sealed interface MediaDownloadUiState {
    data object Idle : MediaDownloadUiState
    data class FetchingInfo(val url: String) : MediaDownloadUiState
    data class InfoReady(val info: MediaInfoPreview) : MediaDownloadUiState
    data class Downloading(
        val info: MediaInfoPreview?,
        val progressPercent: Float,
        val etaSeconds: Long,
        val statusLine: String,
        val processId: String,
        val isDirectFile: Boolean = false,
        val systemDownloadId: Long? = null,
    ) : MediaDownloadUiState

    data class Completed(
        val info: MediaInfoPreview?,
        val savedPath: String,
        val fileName: String,
        val contentUri: String? = null,
        val mimeType: String? = null,
        val isDirectFile: Boolean = false,
    ) : MediaDownloadUiState

    data class Error(
        val message: String,
        val lastInfo: MediaInfoPreview? = null,
    ) : MediaDownloadUiState
}

class MediaDownloaderRepository(private val context: Context) {

    private val initMutex = Mutex()
    private val downloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager

    @Volatile
    private var initialized = false

    fun isDirectFileUrl(url: String): Boolean {
        val cleanPath = runCatching {
            Uri.parse(url.trim()).path?.lowercase().orEmpty()
        }.getOrDefault(url.lowercase().substringBefore("?"))
        return DIRECT_FILE_EXTENSIONS.any { ext -> cleanPath.endsWith(ext) }
    }

    fun inferFileNameAndMime(url: String): Pair<String, String> {
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull()
        val rawName = uri?.lastPathSegment
            ?.takeIf { it.isNotBlank() && it.contains(".") }
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?: "RakaDroid_File_${System.currentTimeMillis()}.bin"
        val ext = rawName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "apk" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                "pdf" -> "application/pdf"
                else -> "application/octet-stream"
            }
        return rawName to mime
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (!initialized) {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(context.applicationContext)
                    FFmpeg.getInstance().init(context.applicationContext)
                    initialized = true
                }
            }
        }
    }

    suspend fun updateEngine(): String = withContext(Dispatchers.IO) {
        ensureInitialized()
        val status = YoutubeDL.getInstance().updateYoutubeDL(
            context.applicationContext,
            YoutubeDL.UpdateChannel.STABLE,
        )
        when (status) {
            YoutubeDL.UpdateStatus.DONE -> "yt-dlp engine updated to latest stable release!"
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp engine is already up to date."
            else -> "Engine update check completed."
        }
    }

    suspend fun fetchVideoInfo(url: String): MediaInfoPreview = withContext(Dispatchers.IO) {
        if (isDirectFileUrl(url)) {
            val (fileName, mime) = inferFileNameAndMime(url)
            return@withContext MediaInfoPreview(
                url = url,
                title = fileName,
                uploader = "Direct HTTP File ($mime)",
                durationText = "Direct File",
                thumbnailUrl = null,
            )
        }

        ensureInitialized()
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--extractor-args", "youtube:player_client=android,mweb")
        }
        val info = YoutubeDL.getInstance().getInfo(request)
        val durationSec = info.duration
        val formattedDuration = if (durationSec > 0) {
            val hours = durationSec / 3600
            val mins = (durationSec % 3600) / 60
            val secs = durationSec % 60
            if (hours > 0) {
                String.format("%d:%02d:%02d", hours, mins, secs)
            } else {
                String.format("%02d:%02d", mins, secs)
            }
        } else {
            "Live / Unknown"
        }

        MediaInfoPreview(
            url = url,
            title = info.title?.takeIf { it.isNotBlank() } ?: "Untitled Media",
            uploader = info.uploader?.takeIf { it.isNotBlank() } ?: "Unknown Creator",
            durationText = formattedDuration,
            thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
        )
    }

    data class DirectDownloadOutcome(
        val savedPath: String,
        val fileName: String,
        val contentUri: String?,
        val mimeType: String,
    )

    suspend fun downloadDirectFile(
        url: String,
        onStarted: (downloadId: Long, fileName: String) -> Unit,
        onProgress: (progressPercent: Float, statusLine: String) -> Unit,
    ): DirectDownloadOutcome = withContext(Dispatchers.IO) {
        val dm = downloadManager
            ?: error("Android DownloadManager service unavailable.")

        val (fileName, mimeType) = inferFileNameAndMime(url)
        val uri = Uri.parse(url.trim())
        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setDescription("Downloading via RakaDroid Universal Downloader")
            setMimeType(mimeType)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
            runCatching {
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "RakaDroid_Files/$fileName",
                )
            }.onFailure {
                setDestinationInExternalFilesDir(
                    context,
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName,
                )
            }
        }

        val downloadId = dm.enqueue(request)
        onStarted(downloadId, fileName)

        while (currentCoroutineContext().isActive) {
            val query = DownloadManager.Query().setFilterById(downloadId)
            val cursor = dm.query(query)
            var finishedSuccess = false
            var failureReason: String? = null

            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val bytesIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)

                    val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_PENDING
                    val downloaded = if (bytesIdx >= 0) c.getLong(bytesIdx) else 0L
                    val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
                    val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else 0

                    val pct = if (total > 0L) {
                        ((downloaded.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 100f)
                    } else {
                        0f
                    }
                    val dlMb = downloaded / (1024f * 1024f)
                    val totalMbText = if (total > 0L) {
                        String.format("%.2f MB", total / (1024f * 1024f))
                    } else {
                        "Unknown size"
                    }
                    val line = String.format(
                        "DownloadManager: %.2f MB / %s • Tap card to view",
                        dlMb,
                        totalMbText,
                    )

                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            onProgress(100f, "Download finished: $fileName")
                            finishedSuccess = true
                        }
                        DownloadManager.STATUS_FAILED -> {
                            failureReason = "DownloadManager failed (code $reason)"
                        }
                        DownloadManager.STATUS_PAUSED -> {
                            onProgress(pct, "Paused (waiting for network)…")
                        }
                        else -> {
                            onProgress(pct, line)
                        }
                    }
                } else {
                    failureReason = "Download removed or cancelled."
                }
            }

            if (finishedSuccess) {
                val downloadedUri = runCatching { dm.getUriForDownloadedFile(downloadId)?.toString() }.getOrNull()
                return@withContext DirectDownloadOutcome(
                    savedPath = "/sdcard/Download/RakaDroid_Files/$fileName",
                    fileName = fileName,
                    contentUri = downloadedUri,
                    mimeType = mimeType,
                )
            }
            if (failureReason != null) {
                error(failureReason!!)
            }

            delay(350L)
        }

        dm.remove(downloadId)
        error("Download cancelled")
    }

    fun cancelDirectDownload(downloadId: Long) {
        runCatching {
            downloadManager?.remove(downloadId)
        }
    }

    data class MediaDownloadOutcome(
        val savedPath: String,
        val fileName: String,
        val contentUri: String?,
    )

    suspend fun downloadMedia(
        url: String,
        format: MediaFormat,
        processId: String,
        onProgress: (progressPercent: Float, etaSeconds: Long, statusLine: String) -> Unit,
    ): MediaDownloadOutcome = withContext(Dispatchers.IO) {
        ensureInitialized()

        val tempDir = File(context.cacheDir, "ytdl_tmp_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val request = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("--restrict-filenames")
                addOption("--extractor-args", "youtube:player_client=android,mweb")
                addOption("--concurrent-fragments", "8")
                addOption("-o", "${tempDir.absolutePath}/%(title).80s.%(ext)s")
                when (format) {
                    MediaFormat.MP4_1080P -> {
                        addOption(
                            "-f",
                            "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080][ext=mp4]/best[height<=1080]",
                        )
                        addOption("--merge-output-format", "mp4")
                    }
                    MediaFormat.MP4_720P -> {
                        addOption(
                            "-f",
                            "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720][ext=mp4]/best[height<=720]",
                        )
                        addOption("--merge-output-format", "mp4")
                    }
                    MediaFormat.AUDIO_MP3 -> {
                        addOption("-x")
                        addOption("--audio-format", "mp3")
                        addOption("--audio-quality", "0")
                    }
                }
            }

            YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                val clamped = progress.coerceIn(0f, 100f)
                onProgress(clamped, etaInSeconds, line.orEmpty())
            }

            val outputFile = tempDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.maxByOrNull { it.length() }
                ?: error("Download finished, but output media file was not found.")

            saveFileToDownloads(outputFile, format.mimeType)
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    fun cancelDownload(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    private fun saveFileToDownloads(sourceFile: File, mimeType: String): MediaDownloadOutcome {
        val fileName = sourceFile.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/RakaDroid_Media",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create MediaStore download entry.")

            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Unable to open MediaStore output stream.")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            return MediaDownloadOutcome(
                savedPath = "/sdcard/Download/RakaDroid_Media/$fileName",
                fileName = fileName,
                contentUri = uri.toString(),
            )
        } else {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "RakaDroid_Media",
            )
            val targetDir = if (publicDir.exists() || publicDir.mkdirs()) {
                publicDir
            } else {
                File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "RakaDroid_Media",
                ).apply { mkdirs() }
            }
            val destFile = File(targetDir, fileName)
            sourceFile.inputStream().use { input ->
                destFile.outputStream().use { out ->
                    input.copyTo(out)
                }
            }
            return MediaDownloadOutcome(
                savedPath = destFile.absolutePath,
                fileName = fileName,
                contentUri = null,
            )
        }
    }

    companion object {
        private val DIRECT_FILE_EXTENSIONS = listOf(
            ".zip", ".img", ".apk", ".pdf", ".bin", ".tar", ".gz", ".xz", ".iso", ".7z", ".deb", ".sh", ".txt",
        )
    }
}
