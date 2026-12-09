package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class MiniTerminalRepository(private val context: Context) {

    private var workingDir: File = File("/")

    fun currentPath(): String = workingDir.absolutePath

    suspend fun executeCommand(
        rawCommand: String,
        useRoot: Boolean,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return@withContext 0 to ""

        // Built-in interactive helper commands
        when (cmd.lowercase()) {
            "help", "?" -> return@withContext 0 to buildHelpText()
            "sysinfo" -> return@withContext 0 to buildSysInfoText()
            "battery" -> return@withContext 0 to buildBatteryText()
        }

        // Handle simple 'cd <path>' locally to maintain shell directory context
        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val targetArg = cmd.removePrefix("cd").trim().ifEmpty { "/" }
            val resolved = if (targetArg.startsWith("/")) {
                File(targetArg)
            } else {
                File(workingDir, targetArg).canonicalFile
            }
            return@withContext if (resolved.exists() && resolved.isDirectory) {
                workingDir = resolved
                0 to "pwd -> ${workingDir.absolutePath}"
            } else {
                1 to "cd: $targetArg: No such directory"
            }
        }

        val shellBinary = if (useRoot) "su" else "sh"
        var process: Process? = null
        try {
            val builder = ProcessBuilder(shellBinary, "-c", cmd).redirectErrorStream(true)
            if (workingDir.exists() && workingDir.isDirectory) {
                builder.directory(workingDir)
            }
            process = builder.start()

            val lines = withTimeoutOrNull(12_000L) {
                val readerDeferred = async(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        reader.readLines().take(250)
                    }
                }
                val finished = process.waitFor(11, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                }
                readerDeferred.await()
            } ?: run {
                process.destroyForcibly()
                return@withContext 124 to "Command timed out after 12s."
            }

            val exitCode = runCatching { process.exitValue() }.getOrDefault(-1)
            val body = lines.joinToString("\n").ifBlank {
                if (exitCode == 0) "(command completed with no output)" else "(exit code $exitCode)"
            }
            exitCode to body
        } catch (t: Throwable) {
            val msg = if (useRoot) {
                "Failed to invoke 'su' (device unrooted or permission denied): ${t.localizedMessage.orEmpty()}"
            } else {
                t.localizedMessage ?: "Shell execution failed"
            }
            1 to msg
        } finally {
            runCatching { process?.destroy() }
        }
    }

    private fun buildHelpText(): String = buildString {
        appendLine("RakaDroid Mini Termux — Command Reference")
        appendLine("────────────────────────────────────────")
        appendLine("[Built-in Utilities]")
        appendLine("  help       Show this command reference")
        appendLine("  sysinfo    Device model, SoC, Kernel, RAM & su check")
        appendLine("  battery    Live BatteryManager voltage, temp & draw")
        appendLine("  clear      Clear terminal output history")
        appendLine("  cd <dir>   Change working directory")
        appendLine("")
        appendLine("[Network & Hardware]")
        appendLine("  ip a                 List network interfaces & IPs")
        appendLine("  ip neigh             Show ARP / neighbor table")
        appendLine("  df -h                Show mounted storage partitions")
        appendLine("  uname -a             Kernel build & architecture")
        appendLine("")
        appendLine("[Root (# SU Toggle Required)]")
        appendLine("  id                   Verify uid=0(root) superuser")
        appendLine("  getenforce           Check SELinux Enforcing/Permissive")
        appendLine("  ls /data/adb         Inspect KernelSU / APatch / Magisk")
    }.trimEnd()

    private fun buildSysInfoText(): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024f * 1024f * 1024f)
        val availRamGb = memInfo.availMem / (1024f * 1024f * 1024f)
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && it != "unknown" } ?: Build.HARDWARE
        } else {
            Build.HARDWARE
        }
        val suAvailable = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/ksu/bin/su")
            .any { File(it).exists() }

        return buildString {
            appendLine("Device    : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("SoC / ABI : $soc (${Build.SUPPORTED_ABIS.joinToString(", ")})")
            appendLine("Android   : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Kernel    : ${System.getProperty("os.version") ?: "Unknown"}")
            appendLine("RAM       : ${String.format("%.2f / %.2f GB free", availRamGb, totalRamGb)}")
            appendLine("su binary : ${if (suAvailable) "Detected" else "Not detected (Unrooted)"}")
        }.trimEnd()
    }

    private fun buildBatteryText(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val pct = if (level >= 0) (level * 100) / scale else -1
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val rawMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val mv = if (rawMv > 100_000) rawMv / 1000 else rawMv
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
        val status = when (intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            else -> "Not Charging"
        }

        return buildString {
            appendLine("Battery Level : $pct%")
            appendLine("Status        : $status")
            appendLine("Temperature   : ${String.format("%.1f °C", tempC)}")
            appendLine("Voltage       : $mv mV (${String.format("%.3f V", mv / 1000f)})")
            if (currentUa != null) {
                appendLine("Current Now   : ${currentUa / 1000} mA")
            }
        }.trimEnd()
    }
}
