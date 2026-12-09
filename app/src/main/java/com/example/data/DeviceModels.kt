package com.example.data

enum class RootManagerType {
    KERNEL_SU,
    APATCH,
    MAGISK,
    MULTIPLE,
    NONE,
    NOT_CHECKED,
}

data class CameraSensorSpec(
    val cameraId: String,
    val facing: String,
    val megapixels: String,
    val apertures: String,
)

data class DeviceTelemetry(
    val hasRunRootCheck: Boolean,
    val isRooted: Boolean,
    val isPersistedRoot: Boolean,
    val rootDetail: String,
    val rootManagerType: RootManagerType,
    val rootManagerName: String,
    val rootManagerDetail: String,
    val selinuxStatus: String,
    val selinuxDetail: String,
    val kernelVersion: String,
    val kernelArch: String,
    val androidVersion: String,
    val androidSdkInt: Int,
    val securityPatch: String,
    val deviceModel: String,
    val deviceCodename: String,
    val socName: String,
    val abSlotSupported: Boolean?,
    val abSlotLabel: String,
    val abSlotDetail: String,
    val twrpLeakFound: Boolean,
    val foxLeakFound: Boolean,
    val securityLeakLabel: String,
    val securityLeakDetail: String,
    val cameraSpecs: List<CameraSensorSpec>,
)

enum class PowerAction(
    val title: String,
    val command: String,
    val displayCommand: String,
) {
    NORMAL("Normal Reboot", "reboot", "su -c reboot"),
    SOFT("Soft Reboot", "setprop ctl.restart zygote", "su -c setprop ctl.restart zygote"),
    RECOVERY("Reboot Recovery", "reboot recovery", "su -c reboot recovery"),
    BOOTLOADER("Reboot Bootloader", "reboot bootloader", "su -c reboot bootloader"),
    FASTBOOTD("Reboot Fastboot / Fastbootd", "reboot fastboot", "su -c reboot fastboot"),
}

enum class OtgConnectionMode(val label: String) {
    NONE("Disconnected"),
    ADB("ADB (USB Debugging)"),
    FASTBOOT("Fastboot (Bootloader)"),
    ADB_AND_FASTBOOT("ADB + Fastboot"),
}

enum class BootloaderUnlockStatus(val label: String) {
    UNKNOWN("Not Checked"),
    UNLOCKED("Unlocked"),
    LOCKED("Locked"),
    UNAVAILABLE_IN_ADB("Switch to Fastboot to Read"),
}

enum class OtgFlashPartition(val partitionName: String, val fileExample: String) {
    BOOT("boot", "boot.img"),
    INIT_BOOT("init_boot", "init_boot.img"),
}

enum class OtgRemoteAction(
    val title: String,
    val adbCommandLabel: String,
    val fastbootCommandLabel: String,
) {
    REBOOT_NORMAL(
        title = "Normal Reboot",
        adbCommandLabel = "adb reboot",
        fastbootCommandLabel = "fastboot reboot",
    ),
    REBOOT_RECOVERY(
        title = "Reboot Recovery",
        adbCommandLabel = "adb reboot recovery",
        fastbootCommandLabel = "fastboot reboot recovery",
    ),
    REBOOT_BOOTLOADER(
        title = "Reboot Bootloader",
        adbCommandLabel = "adb reboot bootloader",
        fastbootCommandLabel = "fastboot reboot bootloader",
    ),
    REBOOT_FASTBOOTD(
        title = "Reboot Fastboot / Fastbootd",
        adbCommandLabel = "adb reboot fastboot",
        fastbootCommandLabel = "fastboot reboot fastboot",
    ),
    TOGGLE_FLASHLIGHT(
        title = "Toggle Flashlight",
        adbCommandLabel = "adb shell cmd torch <1|0>",
        fastbootCommandLabel = "Requires ADB mode",
    ),
}

data class OtgTargetDevice(
    val deviceId: Int,
    val systemDeviceName: String,
    val displayName: String,
    val manufacturerName: String,
    val vendorIdHex: String,
    val productIdHex: String,
    val serialNumber: String,
    val hasUsbPermission: Boolean,
    val hasAdbInterface: Boolean,
    val hasFastbootInterface: Boolean,
    val mode: OtgConnectionMode,
)

sealed interface OtgFlashUiState {
    data object Idle : OtgFlashUiState
    data class Busy(
        val statusLine: String,
        val progressFraction: Float,
    ) : OtgFlashUiState
    data class Success(val message: String) : OtgFlashUiState
    data class Error(val message: String) : OtgFlashUiState
}

data class CapabilityAdvice(
    val headline: String,
    val targetPartition: String,
    val partitionGuidance: String,
    val kernelGuidance: String,
    val slotGuidance: String,
    val recommendedManagers: List<String>,
    val compatibleCustomRoms: List<String>,
)

sealed interface RootCheckUiState {
    data class Ready(
        val telemetry: DeviceTelemetry,
        val advice: CapabilityAdvice,
    ) : RootCheckUiState

    data class Checking(
        val previousTelemetry: DeviceTelemetry?,
        val previousAdvice: CapabilityAdvice?,
    ) : RootCheckUiState

    data class Error(
        val message: String,
        val fallbackTelemetry: DeviceTelemetry,
        val fallbackAdvice: CapabilityAdvice,
    ) : RootCheckUiState
}

data class TroubleshooterItem(
    val id: String,
    val title: String,
    val errorCode: String,
    val keywords: List<String>,
    val cause: String,
    val solution: String,
    val quickCommand: String? = null,
)

data class RoadmapStep(
    val stepNumber: Int,
    val id: String,
    val title: String,
    val focusSummary: String,
    val youtubeQuery: String,
    val labLabel: String,
    val labUrl: String,
)

data class GuideCommand(
    val label: String,
    val command: String,
)

data class GuideLink(
    val title: String,
    val subtitle: String,
    val url: String,
    val badge: String,
)

data class GuideSection(
    val heading: String,
    val points: List<String>,
)

data class RootGuide(
    val id: String,
    val title: String,
    val category: String,
    val summary: String,
    val tags: List<String>,
    val sections: List<GuideSection>,
    val commands: List<GuideCommand> = emptyList(),
    val links: List<GuideLink> = emptyList(),
)

enum class WifiRiskLevel(val label: String, val severityRank: Int) {
    CRITICAL_OPEN("CRITICAL RISK: Open Unencrypted Wi-Fi", 0),
    HIGH_WEP_TKIP("HIGH RISK", 1),
    WARNING_WPS("WARNING: WPS Enabled", 2),
    SECURE("SECURE", 3),
}

data class WifiSecurityAuditItem(
    val ssid: String,
    val bssid: String,
    val capabilities: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val riskLevel: WifiRiskLevel,
    val riskBadge: String,
    val hasWps: Boolean,
)

data class PortServiceInfo(
    val port: Int,
    val serviceName: String,
)

data class NetworkHostInfo(
    val ipAddress: String,
    val macAddress: String,
    val openPorts: List<Int>,
    val openPortInfos: List<PortServiceInfo>,
    val latencyMs: Long?,
    val isCameraSuspect: Boolean,
    val sourceLabel: String,
)

data class LocalNetworkSummary(
    val localIp: String,
    val subnetPrefix: String,
    val ssidLabel: String,
)

data class BleProximityDevice(
    val name: String,
    val macAddress: String,
    val rssiDbm: Int,
    val estimatedMeters: Double,
    val lastSeenMs: Long,
)

enum class HidTransportMode(val label: String) {
    AUTO("Auto (Hybrid)"),
    USB_GADGET("USB HID (Root)"),
    BLUETOOTH_HID("Bluetooth HID (No Root)"),
}

data class PairedBtHost(
    val name: String,
    val address: String,
)

data class BluetoothHidUiState(
    val isSupported: Boolean = false,
    val hasPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isProfileBound: Boolean = false,
    val isAppRegistered: Boolean = false,
    val connectedHostName: String? = null,
    val connectedHostAddress: String? = null,
    val pairedHosts: List<PairedBtHost> = emptyList(),
    val statusDetail: String = "Bluetooth HID idle",
)

data class HidGadgetStatus(
    val keyboardPresent: Boolean,
    val mousePresent: Boolean,
    val detail: String,
)

data class TerminalEntry(
    val id: Long,
    val command: String,
    val isRoot: Boolean,
    val output: String,
    val exitCode: Int,
)

data class FocusDomainCheckResult(
    val inputUrl: String,
    val normalizedHost: String,
    val isBlocked: Boolean,
    val reason: String,
)

data class AppUsageStatItem(
    val packageName: String,
    val appName: String,
    val totalForegroundMs: Long,
)

data class StrictTargetApp(
    val displayName: String,
    val packageName: String,
    val categoryTag: String,
)

data class FocusShieldState(
    val isDeviceAdminActive: Boolean = false,
    val adminLockStartMs: Long = 0L,
    val remainingLockMs: Long = 0L,
    val strictLockUntilMs: Long = 0L,
    val isUninstallBlockedRoot: Boolean = false,
    val challengeDaysTarget: Int = 0,
    val challengeStartMs: Long = 0L,
    val challengeCurrentDay: Int = 0,
    val challengeRemainingMs: Long = 0L,
    val shortsBlockerEnabled: Boolean = false,
    val adultBlockerEnabled: Boolean = false,
    val nightShieldScheduleEnabled: Boolean = false,
    val isNightWindowActiveNow: Boolean = false,
    val familyDnsApplied: Boolean = false,
    val familyDnsStatusLabel: String = "family.adguard-dns.com (Ready)",
    val hostsBlockingApplied: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
    val focusSessionEndMs: Long = 0L,
    val focusSessionDurationMin: Int = 0,
    val socialLimiterEnabled: Boolean = false,
    val socialUsageTodayMs: Long = 0L,
    val socialPassUntilMs: Long = 0L,
    val hasUsageStatsPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isBackgroundGuardRunning: Boolean = false,
    val totalScreenTimeTodayMs: Long = 0L,
    val topUsedAppsToday: List<AppUsageStatItem> = emptyList(),
    val lastStatusMessage: String? = null,
)

enum class QrPayloadCategory(val label: String) {
    CONFIG_URL("Configuration URL"),
    WIFI_CONFIG("Wi-Fi Credentials"),
    DIAGNOSTIC_TELEMETRY("Diagnostic Info"),
    PLAIN_TEXT("Text Payload"),
}

data class QrFieldPair(
    val label: String,
    val value: String,
)

data class ScannedQrPayload(
    val id: String,
    val rawValue: String,
    val displayValue: String,
    val formatLabel: String,
    val category: QrPayloadCategory,
    val parsedFields: List<QrFieldPair> = emptyList(),
    val formattedDetail: String,
    val actionUrl: String? = null,
    val scannedAtTimeLabel: String,
)

