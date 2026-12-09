package com.example.data

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.io.File

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val sourceDir: String,
    val apkSizeMb: String,
    val isSystemApp: Boolean,
    val icon: ImageBitmap?,
)

data class BatteryTelemetry(
    val levelPercent: Int,
    val temperatureCelsius: Float,
    val temperatureFahrenheit: Float,
    val voltageMv: Int,
    val voltageVolts: Float,
    val chargingStatus: String,
    val isCharging: Boolean,
    val plugSource: String,
    val healthLabel: String,
    val currentMa: Int?,
    val technology: String,
)

class PowerToolsRepository(private val context: Context) {

    fun observeBatteryTelemetry(): Flow<BatteryTelemetry> = callbackFlow {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        fun parseIntent(intent: Intent?): BatteryTelemetry {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
            val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

            val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val tempC = tempTenths / 10f
            val tempF = (tempC * 9f / 5f) + 32f

            val rawVoltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            // Android reports mV on almost all devices, occasionally uV on rare kernels
            val voltageMv = if (rawVoltage > 100_000) rawVoltage / 1000 else rawVoltage
            val voltageV = voltageMv / 1000f

            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val statusLabel = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
                else -> "Unknown"
            }
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

            val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            val plugLabel = when (plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC / Fast Charger"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB Port"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless Pad"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
                else -> "On Battery"
            }

            val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
            val healthLabel = when (health) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> "Normal"
            }

            val rawCurrentUa = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                ?.takeIf { it != Int.MIN_VALUE && it != 0 }
            val currentMa = rawCurrentUa?.let { it / 1000 }

            val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
                ?.takeIf { it.isNotBlank() } ?: "Li-ion"

            return BatteryTelemetry(
                levelPercent = pct,
                temperatureCelsius = tempC,
                temperatureFahrenheit = tempF,
                voltageMv = voltageMv,
                voltageVolts = voltageV,
                chargingStatus = statusLabel,
                isCharging = isCharging,
                plugSource = plugLabel,
                healthLabel = healthLabel,
                currentMa = currentMa,
                technology = tech,
            )
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                trySend(parseIntent(intent))
            }
        }

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        trySend(parseIntent(sticky))

        awaitClose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    suspend fun loadInstalledUserApps(includeSystemApps: Boolean = false): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

            val seenPackages = HashSet<String>()
            val apps = mutableListOf<InstalledAppInfo>()

            for (resolveInfo in resolved) {
                val appInfo = resolveInfo.activityInfo?.applicationInfo ?: continue
                val pkg = appInfo.packageName ?: continue
                if (!seenPackages.add(pkg)) continue

                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystemApps && isSystem) continue

                val sourceDir = appInfo.sourceDir ?: continue
                val apkFile = File(sourceDir)
                if (!apkFile.exists()) continue

                val pkgInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                }.getOrNull()

                val label = runCatching { appInfo.loadLabel(pm).toString() }
                    .getOrDefault(pkg)
                    .ifBlank { pkg }

                val versionName = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
                val sizeMb = String.format("%.1f MB", apkFile.length() / (1024f * 1024f))
                val iconBitmap = runCatching { drawableToImageBitmap(appInfo.loadIcon(pm)) }.getOrNull()

                apps.add(
                    InstalledAppInfo(
                        packageName = pkg,
                        appName = label,
                        versionName = versionName,
                        sourceDir = sourceDir,
                        apkSizeMb = sizeMb,
                        isSystemApp = isSystem,
                        icon = iconBitmap,
                    ),
                )
            }

            apps.sortedBy { it.appName.lowercase() }
        }

    suspend fun extractApk(app: InstalledAppInfo): String = withContext(Dispatchers.IO) {
        val sourceFile = File(app.sourceDir)
        require(sourceFile.exists() && sourceFile.canRead()) {
            "Cannot read base APK at ${app.sourceDir}"
        }

        val safeName = app.appName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val safeVer = app.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val fileName = "${safeName}_v${safeVer}.apk"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/RootWiki_APKs",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create MediaStore entry for $fileName")

            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Failed to write extracted APK stream")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            "/sdcard/Download/RootWiki_APKs/$fileName"
        } else {
            val downloadDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "RootWiki_APKs",
            )
            val targetDir = if (downloadDir.exists() || downloadDir.mkdirs()) {
                downloadDir
            } else {
                File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "RootWiki_APKs",
                ).apply { mkdirs() }
            }
            val dest = File(targetDir, fileName)
            sourceFile.inputStream().use { input ->
                dest.outputStream().use { out ->
                    input.copyTo(out)
                }
            }
            dest.absolutePath
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
