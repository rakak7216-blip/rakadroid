package com.example.data

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Environment
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class RootScanOutcome(
    val telemetry: DeviceTelemetry,
    val advice: CapabilityAdvice,
    val newlyGrantedRoot: Boolean,
)

class RootInspectorRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasPlayedFirstLaunchIntro(): Boolean =
        prefs.getBoolean(KEY_FIRST_LAUNCH_INTRO, false)

    fun markFirstLaunchIntroPlayed() {
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH_INTRO, true).apply()
    }

    fun isBiometricLockEnabled(): Boolean =
        prefs.getBoolean(KEY_BIOMETRIC_LOCK, false)

    fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, enabled).apply()
    }

    suspend fun getInitialOrPersistedState(): Pair<DeviceTelemetry, CapabilityAdvice> =
        withContext(Dispatchers.IO) {
            val savedRooted = prefs.getBoolean(KEY_IS_ROOTED, false)
            val savedManagerName = prefs.getString(KEY_ROOT_MANAGER_NAME, null)
            val savedManagerDetail = prefs.getString(KEY_ROOT_MANAGER_DETAIL, null)
            val savedManagerType = prefs.getString(KEY_ROOT_MANAGER_TYPE, null)?.let { name ->
                RootManagerType.entries.firstOrNull { it.name == name }
            }
            val savedRootDetail = prefs.getString(KEY_ROOT_DETAIL, null)
            val savedSelinux = prefs.getString(KEY_SELINUX, null)
            val savedKernel = prefs.getString(KEY_KERNEL, null)

            val kernel = savedKernel?.takeIf { it.isNotBlank() } ?: readKernelNonRoot()
            val selinux = savedSelinux?.takeIf { it.isNotBlank() } ?: readSelinuxNonRoot()
            val abRaw = readSystemProperty("ro.build.ab_update")
            val slotSuffix = readSystemProperty("ro.boot.slot_suffix")
            val abSupported = parseAbSupport(abRaw)
            val (twrpFound, foxFound) = checkRecoveryLeaksNonRoot()
            val cameras = readCameraSpecs()

            val telemetry = if (savedRooted) {
                buildTelemetry(
                    hasRunRootCheck = true,
                    isRooted = true,
                    isPersistedRoot = true,
                    rootDetail = savedRootDetail ?: "uid=0(root) • Persisted Superuser Session",
                    rootManagerType = savedManagerType ?: RootManagerType.NONE,
                    rootManagerName = savedManagerName ?: "Root Active",
                    rootManagerDetail = savedManagerDetail ?: "Restored from persistent session",
                    selinuxRaw = selinux,
                    selinuxViaRoot = true,
                    kernelVersion = kernel,
                    abRaw = abRaw,
                    slotSuffix = slotSuffix,
                    abSupported = abSupported,
                    twrpLeakFound = twrpFound,
                    foxLeakFound = foxFound,
                    cameraSpecs = cameras,
                )
            } else {
                buildTelemetry(
                    hasRunRootCheck = false,
                    isRooted = false,
                    isPersistedRoot = false,
                    rootDetail = "Tap 'Scan Device' to request su access",
                    rootManagerType = RootManagerType.NOT_CHECKED,
                    rootManagerName = "Pending Scan",
                    rootManagerDetail = "Checks /data/adb/ksu, /data/adb/ap & /data/adb/magisk",
                    selinuxRaw = selinux,
                    selinuxViaRoot = false,
                    kernelVersion = kernel,
                    abRaw = abRaw,
                    slotSuffix = slotSuffix,
                    abSupported = abSupported,
                    twrpLeakFound = twrpFound,
                    foxLeakFound = foxFound,
                    cameraSpecs = cameras,
                )
            }
            telemetry to buildCapabilityAdvice(telemetry)
        }

    suspend fun quickDetectRootOnLaunch(): RootScanOutcome = withContext(Dispatchers.IO) {
        val previouslyRooted = prefs.getBoolean(KEY_IS_ROOTED, false)
        val (uidZero, uidLine) = runCatching {
            var process: Process? = null
            try {
                process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
                val finished = process.waitFor(2500, TimeUnit.MILLISECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    false to ""
                } else {
                    val out = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
                    val isRoot = process.exitValue() == 0 && (out.contains("uid=0") || out.trim() == "0")
                    isRoot to out
                }
            } finally {
                runCatching { process?.destroy() }
            }
        }.getOrDefault(false to "")

        if (uidZero) {
            // Run full probe to update root manager, kernel, and SELinux cleanly
            inspectRootAndDevice()
        } else {
            prefs.edit().putBoolean(KEY_IS_ROOTED, false).apply()
            val (baseTelemetry, advice) = getInitialOrPersistedState()
            val updated = baseTelemetry.copy(
                hasRunRootCheck = true,
                isRooted = false,
                isPersistedRoot = false,
                rootDetail = if (previouslyRooted) {
                    "su -c id unavailable • Switched to Engine: Normal"
                } else {
                    uidLine.ifBlank { "No su binary detected • Engine: Normal (Standard)" }
                },
            )
            RootScanOutcome(
                telemetry = updated,
                advice = advice,
                newlyGrantedRoot = false,
            )
        }
    }

    suspend fun inspectRootAndDevice(): RootScanOutcome =
        withContext(Dispatchers.IO) {
            val previouslyRooted = prefs.getBoolean(KEY_IS_ROOTED, false)
            val suProbe = executeSuProbe()
            val (nonRootTwrp, nonRootFox) = checkRecoveryLeaksNonRoot()
            val cameras = readCameraSpecs()

            if (suProbe.isRooted) {
                val kernel = suProbe.kernel.ifBlank { readKernelNonRoot() }
                val selinux = suProbe.selinux.ifBlank { readSelinuxNonRoot() }
                val abRaw = suProbe.abUpdate.ifBlank { readSystemProperty("ro.build.ab_update") }
                val slotSuffix = suProbe.slotSuffix.ifBlank { readSystemProperty("ro.boot.slot_suffix") }
                val abSupported = parseAbSupport(abRaw)
                val twrpFound = suProbe.hasTwrpLeak || nonRootTwrp
                val foxFound = suProbe.hasFoxLeak || nonRootFox

                val detectedManagers = buildList {
                    if (suProbe.hasKsu) add("KernelSU" to suProbe.ksuVer)
                    if (suProbe.hasAp) add("APatch" to suProbe.apVer)
                    if (suProbe.hasMagisk) add("Magisk" to suProbe.magiskVer)
                }

                val (managerType, managerName, managerDetail) = when {
                    detectedManagers.size > 1 -> {
                        val names = detectedManagers.joinToString(" + ") { (name, ver) ->
                            if (ver.isNotBlank()) "$name ($ver)" else name
                        }
                        Triple(
                            RootManagerType.MULTIPLE,
                            "Multiple ($names)",
                            "Found multiple /data/adb manager directories",
                        )
                    }
                    detectedManagers.size == 1 -> {
                        val (name, ver) = detectedManagers.first()
                        val type = when (name) {
                            "KernelSU" -> RootManagerType.KERNEL_SU
                            "APatch" -> RootManagerType.APATCH
                            else -> RootManagerType.MAGISK
                        }
                        val path = when (type) {
                            RootManagerType.KERNEL_SU -> "/data/adb/ksu"
                            RootManagerType.APATCH -> "/data/adb/ap"
                            else -> "/data/adb/magisk"
                        }
                        val detail = if (ver.isNotBlank()) "$path • v$ver" else "Detected at $path"
                        Triple(type, name, detail)
                    }
                    else -> Triple(
                        RootManagerType.NONE,
                        "Unknown / Custom su",
                        "Root granted, no standard directory in /data/adb",
                    )
                }

                val rootDetail = suProbe.uidLine.ifBlank { "uid=0(root) • su granted" }

                prefs.edit()
                    .putBoolean(KEY_IS_ROOTED, true)
                    .putString(KEY_ROOT_DETAIL, rootDetail)
                    .putString(KEY_ROOT_MANAGER_TYPE, managerType.name)
                    .putString(KEY_ROOT_MANAGER_NAME, managerName)
                    .putString(KEY_ROOT_MANAGER_DETAIL, managerDetail)
                    .putString(KEY_SELINUX, selinux)
                    .putString(KEY_KERNEL, kernel)
                    .apply()

                val telemetry = buildTelemetry(
                    hasRunRootCheck = true,
                    isRooted = true,
                    isPersistedRoot = false,
                    rootDetail = rootDetail,
                    rootManagerType = managerType,
                    rootManagerName = managerName,
                    rootManagerDetail = managerDetail,
                    selinuxRaw = selinux,
                    selinuxViaRoot = true,
                    kernelVersion = kernel,
                    abRaw = abRaw,
                    slotSuffix = slotSuffix,
                    abSupported = abSupported,
                    twrpLeakFound = twrpFound,
                    foxLeakFound = foxFound,
                    cameraSpecs = cameras,
                )
                RootScanOutcome(
                    telemetry = telemetry,
                    advice = buildCapabilityAdvice(telemetry),
                    newlyGrantedRoot = !previouslyRooted,
                )
            } else {
                prefs.edit().putBoolean(KEY_IS_ROOTED, false).apply()

                val kernel = readKernelNonRoot()
                val selinux = readSelinuxNonRoot()
                val abRaw = readSystemProperty("ro.build.ab_update")
                val slotSuffix = readSystemProperty("ro.boot.slot_suffix")
                val abSupported = parseAbSupport(abRaw)

                val telemetry = buildTelemetry(
                    hasRunRootCheck = true,
                    isRooted = false,
                    isPersistedRoot = false,
                    rootDetail = suProbe.failureReason,
                    rootManagerType = RootManagerType.NONE,
                    rootManagerName = "None Detected",
                    rootManagerDetail = "Requires root to inspect /data/adb/{ksu,ap,magisk}",
                    selinuxRaw = selinux,
                    selinuxViaRoot = false,
                    kernelVersion = kernel,
                    abRaw = abRaw,
                    slotSuffix = slotSuffix,
                    abSupported = abSupported,
                    twrpLeakFound = nonRootTwrp,
                    foxLeakFound = nonRootFox,
                    cameraSpecs = cameras,
                )
                RootScanOutcome(
                    telemetry = telemetry,
                    advice = buildCapabilityAdvice(telemetry),
                    newlyGrantedRoot = false,
                )
            }
        }

    suspend fun executePowerReboot(action: PowerAction): Result<Unit> = withContext(Dispatchers.IO) {
        var process: Process? = null
        try {
            process = ProcessBuilder("su", "-c", action.command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@withContext Result.failure(IllegalStateException("Root command timed out."))
            }
            val exitCode = process.exitValue()
            if (exitCode == 0) {
                Result.success(Unit)
            } else {
                val output = BufferedReader(InputStreamReader(process.inputStream)).use {
                    it.readText().trim()
                }
                Result.failure(
                    IllegalStateException(
                        output.ifBlank { "Superuser denied or reboot failed (exit $exitCode)." },
                    ),
                )
            }
        } catch (_: Exception) {
            Result.failure(
                IllegalStateException("Root (su) access is required for ${action.title}."),
            )
        } finally {
            runCatching { process?.destroy() }
        }
    }

    private fun readCameraSpecs(): List<CameraSensorSpec> {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return emptyList()
        return runCatching {
            cameraManager.cameraIdList.mapNotNull { id ->
                runCatching {
                    val chars = cameraManager.getCameraCharacteristics(id)
                    val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                        CameraCharacteristics.LENS_FACING_BACK -> "Rear"
                        CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                        CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                        else -> "Camera"
                    }
                    val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                    val mpText = if (pixelSize != null) {
                        val mp = (pixelSize.width.toDouble() * pixelSize.height.toDouble()) / 1_000_000.0
                        val rounded = (mp * 10.0).roundToInt() / 10.0
                        "$rounded MP"
                    } else {
                        "Unknown MP"
                    }
                    val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                    val apertureText = if (apertures != null && apertures.isNotEmpty()) {
                        apertures.joinToString(", ") { "f/$it" }
                    } else {
                        "f/Auto"
                    }
                    CameraSensorSpec(
                        cameraId = id,
                        facing = facing,
                        megapixels = mpText,
                        apertures = apertureText,
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private data class SuProbeResult(
        val isRooted: Boolean,
        val uidLine: String = "",
        val hasKsu: Boolean = false,
        val hasAp: Boolean = false,
        val hasMagisk: Boolean = false,
        val ksuVer: String = "",
        val apVer: String = "",
        val magiskVer: String = "",
        val selinux: String = "",
        val kernel: String = "",
        val abUpdate: String = "",
        val slotSuffix: String = "",
        val hasTwrpLeak: Boolean = false,
        val hasFoxLeak: Boolean = false,
        val failureReason: String = "No su binary or access denied",
    )

    private suspend fun executeSuProbe(): SuProbeResult = withContext(Dispatchers.IO) {
        val script = """
            echo "RW_UID=$(id -u 2>/dev/null)"
            echo "RW_ID=$(su -c id 2>/dev/null || id 2>/dev/null)"
            echo "RW_KSU=$([ -d /data/adb/ksu ] && echo 1 || echo 0)"
            echo "RW_AP=$([ -d /data/adb/ap ] && echo 1 || echo 0)"
            echo "RW_MAGISK=$([ -d /data/adb/magisk ] && echo 1 || echo 0)"
            echo "RW_KSU_VER=$(ksud -V 2>/dev/null || /data/adb/ksud -V 2>/dev/null)"
            echo "RW_AP_VER=$(apd -V 2>/dev/null || /data/adb/apd -V 2>/dev/null)"
            echo "RW_MAGISK_VER=$(magisk -v 2>/dev/null)"
            echo "RW_SELINUX=$(getenforce 2>/dev/null)"
            echo "RW_KERNEL=$(uname -r 2>/dev/null)"
            echo "RW_AB=$(getprop ro.build.ab_update 2>/dev/null)"
            echo "RW_SLOT=$(getprop ro.boot.slot_suffix 2>/dev/null)"
            echo "RW_TWRP=$([ -d /sdcard/TWRP ] || [ -d /storage/emulated/0/TWRP ] && echo 1 || echo 0)"
            echo "RW_FOX=$([ -d /sdcard/Fox ] || [ -d /storage/emulated/0/Fox ] && echo 1 || echo 0)"
            exit
        """.trimIndent()

        var process: Process? = null
        try {
            process = ProcessBuilder("su").redirectErrorStream(true).start()
            process.outputStream.bufferedWriter().use { writer ->
                writer.write(script)
                writer.newLine()
                writer.flush()
            }

            val output = withTimeoutOrNull(7_000L) {
                val readerDeferred = async(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
                }
                val finished = process.waitFor(6, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                }
                readerDeferred.await()
            } ?: run {
                process.destroyForcibly()
                return@withContext SuProbeResult(
                    isRooted = false,
                    failureReason = "Root request timed out or was dismissed",
                )
            }

            val map = mutableMapOf<String, String>()
            for (line in output) {
                val idx = line.indexOf('=')
                if (idx > 0 && line.startsWith("RW_")) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    map[key] = value
                }
            }

            val uid = map["RW_UID"]
            val isRoot = uid == "0"
            if (!isRoot) {
                return@withContext SuProbeResult(
                    isRooted = false,
                    failureReason = "Superuser permission denied or unavailable",
                )
            }

            SuProbeResult(
                isRooted = true,
                uidLine = map["RW_ID"].orEmpty(),
                hasKsu = map["RW_KSU"] == "1",
                hasAp = map["RW_AP"] == "1",
                hasMagisk = map["RW_MAGISK"] == "1",
                ksuVer = map["RW_KSU_VER"].orEmpty(),
                apVer = map["RW_AP_VER"].orEmpty(),
                magiskVer = map["RW_MAGISK_VER"].orEmpty(),
                selinux = map["RW_SELINUX"].orEmpty(),
                kernel = map["RW_KERNEL"].orEmpty(),
                abUpdate = map["RW_AB"].orEmpty(),
                slotSuffix = map["RW_SLOT"].orEmpty(),
                hasTwrpLeak = map["RW_TWRP"] == "1",
                hasFoxLeak = map["RW_FOX"] == "1",
            )
        } catch (_: SecurityException) {
            SuProbeResult(
                isRooted = false,
                failureReason = "su execution blocked by system policy",
            )
        } catch (_: Exception) {
            SuProbeResult(
                isRooted = false,
                failureReason = "su binary not found (unrooted device)",
            )
        } finally {
            runCatching { process?.destroy() }
        }
    }

    private fun checkRecoveryLeaksNonRoot(): Pair<Boolean, Boolean> {
        val extDir = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val twrpExists = runCatching {
            File("/sdcard/TWRP").exists() ||
                (extDir != null && File(extDir, "TWRP").exists())
        }.getOrDefault(false)

        val foxExists = runCatching {
            File("/sdcard/Fox").exists() ||
                (extDir != null && File(extDir, "Fox").exists())
        }.getOrDefault(false)

        return twrpExists to foxExists
    }

    private fun runNonRootCommand(vararg command: String): String {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return ""
            }
            if (process.exitValue() != 0) return ""
            BufferedReader(InputStreamReader(process.inputStream)).use {
                it.readText().trim()
            }
        } catch (_: Exception) {
            ""
        } finally {
            runCatching { process?.destroy() }
        }
    }

    private fun readKernelNonRoot(): String {
        val unameCmd = runNonRootCommand("uname", "-r")
        if (unameCmd.isNotBlank()) return unameCmd
        val osRelease = runCatching { Os.uname().release }.getOrNull().orEmpty()
        if (osRelease.isNotBlank()) return osRelease
        return System.getProperty("os.version").orEmpty().ifBlank { "Unavailable" }
    }

    private fun readSelinuxNonRoot(): String {
        val enforceCmd = runNonRootCommand("getenforce")
        if (enforceCmd.isNotBlank()) return enforceCmd
        val sysNode = runCatching {
            val file = File("/sys/fs/selinux/enforce")
            if (file.canRead()) {
                when (file.readText().trim()) {
                    "1" -> "Enforcing"
                    "0" -> "Permissive"
                    else -> ""
                }
            } else ""
        }.getOrNull().orEmpty()
        if (sysNode.isNotBlank()) return sysNode
        val bootProp = readSystemProperty("ro.boot.selinux")
        return when {
            bootProp.equals("permissive", ignoreCase = true) -> "Permissive (prop)"
            bootProp.equals("enforcing", ignoreCase = true) -> "Enforcing (prop)"
            else -> "Enforcing (Restricted)"
        }
    }

    private fun readSocName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL.orEmpty().trim()
            val socMfg = Build.SOC_MANUFACTURER.orEmpty().trim()
            if (soc.isNotBlank() && !soc.equals("unknown", ignoreCase = true)) {
                return if (socMfg.isNotBlank() && !socMfg.equals("unknown", ignoreCase = true)) {
                    "$socMfg $soc"
                } else {
                    soc
                }
            }
        }
        val boardPlatform = readSystemProperty("ro.board.platform")
        val chipName = readSystemProperty("ro.hardware.chipname")
        return chipName.ifBlank { boardPlatform }.ifBlank { Build.HARDWARE.orEmpty() }
            .ifBlank { "Unknown SoC" }
    }

    private fun readSystemProperty(key: String): String {
        val cmdVal = runNonRootCommand("getprop", key)
        if (cmdVal.isNotBlank()) return cmdVal
        return try {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseAbSupport(abRaw: String): Boolean? {
        return when {
            abRaw.equals("true", ignoreCase = true) -> true
            abRaw.equals("false", ignoreCase = true) -> false
            else -> null
        }
    }

    private fun buildTelemetry(
        hasRunRootCheck: Boolean,
        isRooted: Boolean,
        isPersistedRoot: Boolean,
        rootDetail: String,
        rootManagerType: RootManagerType,
        rootManagerName: String,
        rootManagerDetail: String,
        selinuxRaw: String,
        selinuxViaRoot: Boolean,
        kernelVersion: String,
        abRaw: String,
        slotSuffix: String,
        abSupported: Boolean?,
        twrpLeakFound: Boolean,
        foxLeakFound: Boolean,
        cameraSpecs: List<CameraSensorSpec>,
    ): DeviceTelemetry {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        val displayModel = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }.ifBlank { "Unknown Device" }

        val codename = Build.DEVICE.orEmpty().ifBlank { "unknown" }
        val socName = readSocName()
        val androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" }
        val sdkInt = Build.VERSION.SDK_INT
        val patch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "Unknown" }
        } else {
            "N/A"
        }

        val arch = runCatching { Os.uname().machine }.getOrNull().orEmpty()
            .ifBlank { Build.SUPPORTED_ABIS.firstOrNull().orEmpty() }

        val normalizedSelinux = when {
            selinuxRaw.contains("Enforcing", ignoreCase = true) -> "Enforcing"
            selinuxRaw.contains("Permissive", ignoreCase = true) -> "Permissive"
            selinuxRaw.contains("Disabled", ignoreCase = true) -> "Disabled"
            else -> selinuxRaw.ifBlank { "Unknown" }
        }

        val selinuxDetail = when {
            selinuxViaRoot -> "Live getenforce output"
            normalizedSelinux.contains("Restricted", ignoreCase = true) ->
                "SELinux node hidden without root"
            else -> "Detected via userspace / property"
        }

        val abLabel = when (abSupported) {
            true -> if (slotSuffix.isNotBlank()) "Supported (Active: $slotSuffix)" else "Supported (A/B)"
            false -> "Legacy A-Only"
            null -> "Not Reported"
        }

        val abDetail = when {
            abRaw.isNotBlank() && slotSuffix.isNotBlank() ->
                "ro.build.ab_update=$abRaw • slot=$slotSuffix"
            abRaw.isNotBlank() -> "ro.build.ab_update=$abRaw"
            else -> "ro.build.ab_update is empty"
        }

        val leakedFolders = buildList {
            if (twrpLeakFound) add("/sdcard/TWRP")
            if (foxLeakFound) add("/sdcard/Fox")
        }
        val securityLeakLabel = if (leakedFolders.isEmpty()) {
            "Clean (No Leak Folders)"
        } else {
            "Warning: ${leakedFolders.size} Folder${if (leakedFolders.size > 1) "s" else ""} Found"
        }
        val securityLeakDetail = if (leakedFolders.isEmpty()) {
            "No /sdcard/TWRP or /sdcard/Fox folders detected"
        } else {
            "Detected ${leakedFolders.joinToString(", ")} — rename or remove to hide recovery traces"
        }

        return DeviceTelemetry(
            hasRunRootCheck = hasRunRootCheck,
            isRooted = isRooted,
            isPersistedRoot = isPersistedRoot,
            rootDetail = rootDetail,
            rootManagerType = rootManagerType,
            rootManagerName = rootManagerName,
            rootManagerDetail = rootManagerDetail,
            selinuxStatus = normalizedSelinux,
            selinuxDetail = selinuxDetail,
            kernelVersion = kernelVersion,
            kernelArch = arch,
            androidVersion = "Android $androidRelease (API $sdkInt)",
            androidSdkInt = sdkInt,
            securityPatch = patch,
            deviceModel = displayModel,
            deviceCodename = codename,
            socName = socName,
            abSlotSupported = abSupported,
            abSlotLabel = abLabel,
            abSlotDetail = abDetail,
            twrpLeakFound = twrpLeakFound,
            foxLeakFound = foxLeakFound,
            securityLeakLabel = securityLeakLabel,
            securityLeakDetail = securityLeakDetail,
            cameraSpecs = cameraSpecs,
        )
    }

    private fun buildCapabilityAdvice(telemetry: DeviceTelemetry): CapabilityAdvice {
        val sdk = telemetry.androidSdkInt
        val kernelNumbers = parseKernelMajorMinor(telemetry.kernelVersion)
        val isGki2 = kernelNumbers != null &&
            (kernelNumbers.first > 5 || (kernelNumbers.first == 5 && kernelNumbers.second >= 10))

        val (targetPartition, partitionGuidance) = if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            "init_boot.img (Android 13+)" to
                "API $sdk detected: generic ramdisk lives in init_boot.img on GKI 2.0 launch devices. Patch init_boot.img for Magisk / KernelSU LKM, or boot.img for APatch (KernelPatch)."
        } else {
            "boot.img (Android 12 or older)" to
                "API $sdk detected: ramdisk resides inside boot.img. Patch boot.img with Magisk, APatch, or a custom KernelSU kernel."
        }

        val (kernelGuidance, managers) = when {
            kernelNumbers == null -> {
                "Kernel '${telemetry.kernelVersion}' detected. Magisk offers broadest support; check KernelSU GKI releases if 5.10+ or APatch for KernelPatch." to
                    listOf("Magisk", "KernelSU", "APatch")
            }
            isGki2 -> {
                "Linux ${kernelNumbers.first}.${kernelNumbers.second} (GKI 2.0): KernelSU (LKM/GKI), APatch (KernelPatch), and Magisk are all supported." to
                    listOf("KernelSU (GKI 2.0)", "APatch", "Magisk")
            }
            else -> {
                "Linux ${kernelNumbers.first}.${kernelNumbers.second} (Pre-GKI < 5.10): Official KernelSU GKI images won't boot without custom kernel compilation. Prefer APatch or Magisk." to
                    listOf("APatch", "Magisk", "Custom KernelSU")
            }
        }

        val slotGuidance = when (telemetry.abSlotSupported) {
            true -> {
                val active = telemetry.abSlotLabel.substringAfter("Active: ", "").removeSuffix(")")
                val suffixHint = if (active.startsWith("_")) active else "_a / _b"
                val imgName = if (sdk >= Build.VERSION_CODES.TIRAMISU) "init_boot" else "boot"
                "A/B Seamless Updates active. Flash patched image to active slot (fastboot flash $imgName$suffixHint patched.img). After OTA, install to inactive slot before reboot."
            }
            false -> "Legacy A-only layout. Flash directly to boot (fastboot flash boot patched.img) or use custom recovery."
            null -> "Verify active slot via 'fastboot getvar current-slot' before flashing."
        }

        val brand = telemetry.deviceModel.lowercase()
        val soc = telemetry.socName.lowercase()
        val romSuggestions = when {
            brand.contains("pixel") || soc.contains("tensor") ->
                listOf("Evolution X", "GrapheneOS", "CalyxOS", "crDroid", "LineageOS")
            brand.contains("xiaomi") || brand.contains("poco") || brand.contains("redmi") ->
                listOf("Evolution X", "HyperOS EU", "crDroid", "PixelOS", "LineageOS")
            brand.contains("oneplus") || brand.contains("nothing") || soc.contains("snapdragon") || soc.contains("qcom") ->
                listOf("Evolution X", "Nameless AOSP", "Paranoid Android", "crDroid", "LineageOS")
            else ->
                listOf("Evolution X", "LineageOS", "crDroid", "Project Treble GSI")
        }

        val headline = if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            "Use init_boot.img • ${if (isGki2) "GKI 2.0 Ready" else "Legacy Kernel"}"
        } else {
            "Use boot.img • ${if (isGki2) "GKI 2.0 Ready" else "Pre-GKI Kernel"}"
        }

        return CapabilityAdvice(
            headline = headline,
            targetPartition = targetPartition,
            partitionGuidance = partitionGuidance,
            kernelGuidance = kernelGuidance,
            slotGuidance = slotGuidance,
            recommendedManagers = managers,
            compatibleCustomRoms = romSuggestions,
        )
    }

    private fun parseKernelMajorMinor(kernel: String): Pair<Int, Int>? {
        val match = Regex("""^(\d+)\.(\d+)""").find(kernel.trim()) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        return major to minor
    }

    companion object {
        private const val PREFS_NAME = "rakadroid_prefs"
        private const val KEY_FIRST_LAUNCH_INTRO = "has_played_first_launch_intro"
        private const val KEY_IS_ROOTED = "persisted_is_rooted"
        private const val KEY_ROOT_DETAIL = "persisted_root_detail"
        private const val KEY_ROOT_MANAGER_TYPE = "persisted_root_manager_type"
        private const val KEY_ROOT_MANAGER_NAME = "persisted_root_manager_name"
        private const val KEY_ROOT_MANAGER_DETAIL = "persisted_root_manager_detail"
        private const val KEY_SELINUX = "persisted_selinux"
        private const val KEY_KERNEL = "persisted_kernel"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock_enabled"
    }
}
