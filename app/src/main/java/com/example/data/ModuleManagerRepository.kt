package com.example.data

import android.content.Context

enum class RakaModule(
    val id: String,
    val title: String,
    val shortLabel: String,
    val description: String,
    val isDefaultEnabled: Boolean = false,
) {
    ROOT_SPECS(
        id = "root_specs",
        title = "Root & Device Specs",
        shortLabel = "Root",
        description = "Superuser scanner, SoC/kernel/SELinux, CameraManager specs, Power Hub & Architect card",
        isDefaultEnabled = true,
    ),
    FOCUS_BLOCKER(
        id = "focus_blocker",
        title = "Quit Addiction",
        shortLabel = "Detox",
        description = "Dual-Engine blocker for Instagram, Facebook, TikTok & YouTube, 7/10/21/30-day streak & 11 PM Night-Shield",
    ),
    WIFI_LAN_SCANNER(
        id = "wifi_lan_scanner",
        title = "Wi-Fi Security & LAN Scanner",
        shortLabel = "Wi-Fi",
        description = "Insecure/WPS Wi-Fi alerts, Nmap-style port/camera scanner, BLE radar & ML Kit QR scanner",
    ),
    PC_REMOTE_HID(
        id = "pc_remote_hid",
        title = "PC Remote HID",
        shortLabel = "PC HID",
        description = "USB /dev/hidg0 gadget + No-Root Bluetooth HID combo keyboard & mouse trackpad",
    ),
    TERMINAL_OTG(
        id = "terminal_otg",
        title = "Terminal & OTG Flasher",
        shortLabel = "Shell/OTG",
        description = "Mini Termux interactive shell (help/sysinfo/battery) & USB OTG boot flasher",
    ),
    DOWNLOADER(
        id = "downloader",
        title = "Media & File Downloader",
        shortLabel = "Download",
        description = "yt-dlp 403-fixed fast video & direct DownloadManager file downloads with clickable progress",
    ),
    HACKING_ROADMAP(
        id = "hacking_roadmap",
        title = "Ethical Hacking Roadmap",
        shortLabel = "Roadmap",
        description = "7-step progress checklist with YouTube/Lab links, Power Tools & Root Wiki",
    ),
    ;

    companion object {
        fun fromId(id: String): RakaModule? = entries.firstOrNull { it.id == id }
    }
}

class ModuleManagerRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasCompletedSetup(): Boolean {
        return runCatching { prefs.getBoolean(KEY_SETUP_COMPLETED, false) }.getOrDefault(false)
    }

    fun loadEnabledModules(): Set<RakaModule> {
        return runCatching {
            val stored = prefs.getStringSet(KEY_ENABLED_MODULES, null)
            if (stored == null) {
                setOf(RakaModule.ROOT_SPECS)
            } else {
                val mapped = stored.mapNotNull { RakaModule.fromId(it) }.toSet()
                mapped.ifEmpty { setOf(RakaModule.ROOT_SPECS) }
            }
        }.getOrDefault(setOf(RakaModule.ROOT_SPECS))
    }

    fun saveEnabledModules(
        modules: Set<RakaModule>,
        markSetupCompleted: Boolean = true,
    ): Set<RakaModule> {
        val safeModules = modules.ifEmpty { setOf(RakaModule.ROOT_SPECS) }
        runCatching {
            prefs.edit()
                .putStringSet(KEY_ENABLED_MODULES, safeModules.map { it.id }.toSet())
                .apply {
                    if (markSetupCompleted) {
                        putBoolean(KEY_SETUP_COMPLETED, true)
                    }
                }
                .apply()
        }
        return safeModules
    }

    companion object {
        private const val PREFS_NAME = "rakadroid_prefs"
        private const val KEY_SETUP_COMPLETED = "modular_setup_completed"
        private const val KEY_ENABLED_MODULES = "enabled_raka_modules"
    }
}
