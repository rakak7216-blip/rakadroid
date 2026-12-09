package com.example.data

object GuidesRepository {

    val allGuides: List<RootGuide> = listOf(
        RootGuide(
            id = "slot_ab",
            title = "Slot A vs Slot B",
            category = "Partitions & OTA",
            summary = "How Seamless Updates work on A/B devices, why inactive slots matter, and how to flash safely without soft-bricking.",
            tags = listOf("A/B", "Seamless Updates", "fastboot", "current-slot", "ro.build.ab_update"),
            sections = listOf(
                GuideSection(
                    heading = "Why Two Slots Exist",
                    points = listOf(
                        "Devices with ro.build.ab_update=true keep two copies of critical partitions: boot_a / boot_b, init_boot_a / init_boot_b, vendor_boot_a / vendor_boot_b, and system/vendor dynamic partitions.",
                        "While Android runs on Slot A, OTA updates patch Slot B in the background. On reboot, the bootloader switches the active slot to B—and automatically rolls back to A if the new slot fails to boot."
                    ),
                ),
                GuideSection(
                    heading = "Flashing & Root Preservation Rules",
                    points = listOf(
                        "Always verify which slot is currently active before flashing patched boot or init_boot images.",
                        "When flashing a custom ROM from recovery (ADB Sideload), the ROM installs to the INACTIVE slot. Reboot to recovery once to switch slots before flashing GApps or root zips.",
                        "After a stock OTA completes—before tapping Reboot—open Magisk/KernelSU/APatch and choose 'Install to Inactive Slot (After OTA)' to keep root."
                    ),
                ),
            ),
            commands = listOf(
                GuideCommand("Check active slot in fastboot", "fastboot getvar current-slot"),
                GuideCommand("Switch active slot manually", "fastboot --set-active=a"),
                GuideCommand("Flash to both slots at once", "fastboot flash --slot=all init_boot patched_init_boot.img"),
            ),
        ),
        RootGuide(
            id = "boot_vs_init_boot",
            title = "boot.img vs init_boot.img",
            category = "GKI & Ramdisk",
            summary = "Android 13+ moved the generic ramdisk into init_boot.img. Learn which image to extract and patch for your Android version.",
            tags = listOf("boot.img", "init_boot.img", "Android 13", "GKI 2.0", "ramdisk", "Magisk"),
            sections = listOf(
                GuideSection(
                    heading = "Android 12 and Earlier -> boot.img",
                    points = listOf(
                        "On Android 12 (API 32) and older, the first-stage ramdisk and Linux kernel image live together inside boot.img.",
                        "Magisk patches the ramdisk inside boot.img; APatch patches the kernel inside boot.img; KernelSU replaces the kernel or injects an LKM into boot.img."
                    ),
                ),
                GuideSection(
                    heading = "Android 13+ (GKI 2.0 Launch Devices) -> init_boot.img",
                    points = listOf(
                        "Starting with devices launching on Android 13 (API 33+) with GKI 2.0 kernels, Google separated the generic ramdisk out of boot.img into a dedicated init_boot.img partition.",
                        "For Magisk and KernelSU LKM mode on Android 13–16+, extract and patch init_boot.img—never flash a patched init_boot into boot or vice-versa!",
                        "Exception: Devices that originally shipped with Android 12 or older (and upgraded to Android 13/14/15) usually retain their ramdisk in boot.img and have no init_boot partition."
                    ),
                ),
                GuideSection(
                    heading = "Important APatch Distinction",
                    points = listOf(
                        "Unlike Magisk or KernelSU LKM, APatch patches the Linux kernel binary (KernelPatch) directly—so APatch ALWAYS patches boot.img (where the kernel lives), even on Android 14/15 devices that have init_boot.img."
                    ),
                ),
            ),
            commands = listOf(
                GuideCommand("Flash patched init_boot (Android 13+)", "fastboot flash init_boot patched_init_boot.img"),
                GuideCommand("Flash patched boot (Android <=12 or APatch)", "fastboot flash boot patched_boot.img"),
            ),
        ),
        RootGuide(
            id = "kernelsu_vs_apatch",
            title = "KernelSU vs APatch",
            category = "Root Solutions",
            summary = "Comparing kernel-space su (KernelSU) and KernelPatch boot-patching (APatch) for hiding, compatibility, and module support.",
            tags = listOf("KernelSU", "APatch", "Magisk", "GKI", "LKM", "KernelPatch", "/data/adb"),
            sections = listOf(
                GuideSection(
                    heading = "KernelSU (/data/adb/ksu)",
                    points = listOf(
                        "Runs su enforcement directly inside Linux kernel space, giving fine-grained per-app UID allowlisting (apps without permission don't even see su).",
                        "Supports GKI 2.0 (Linux 5.10+) via either Loadable Kernel Module (LKM) patching of init_boot.img or full GKI boot.img replacement, plus custom-compiled kernels for older devices.",
                        "Uses OverlayFS / Magic Mount for systemless modules and pairs with ZygiskNext or ReZygisk for Zygisk API support."
                    ),
                ),
                GuideSection(
                    heading = "APatch (/data/adb/ap)",
                    points = listOf(
                        "Combines Magisk-style boot.img patching with KernelPatch (KP), injecting superuser hooks directly into the kernel binary without requiring kernel source code.",
                        "Major advantage: Works on both GKI 2.0 AND legacy non-GKI kernels (Linux 3.18 through 6.x) where official KernelSU GKI images aren't available.",
                        "Supports APM (APatch Modules, compatible with most Magisk/KSU modules) as well as KPM (KernelPatch Modules) that run directly in kernel space."
                    ),
                ),
                GuideSection(
                    heading = "Which Should You Pick?",
                    points = listOf(
                        "Choose KernelSU if your device runs a GKI 2.0 kernel (5.10+) and you want the cleanest official LKM or custom-kernel su isolation.",
                        "Choose APatch if your device has an older pre-GKI kernel (<5.10), lacks KernelSU builds, or you want KPM kernel modules without compiling a kernel.",
                        "Choose Magisk (/data/adb/magisk) for maximum universal device/recovery compatibility and mature built-in Zygisk."
                    ),
                ),
            ),
        ),
        RootGuide(
            id = "flash_evolution_x",
            title = "Flashing Custom ROMs (Evolution X)",
            category = "Custom ROMs",
            summary = "Step-by-step clean install workflow for Evolution X: bootloader unlock, partitions, ADB sideload, and post-flash setup.",
            tags = listOf("Evolution X", "Custom ROM", "ADB Sideload", "Recovery", "boot", "vendor_boot", "dtbo"),
            sections = listOf(
                GuideSection(
                    heading = "1. Prerequisites & Backup",
                    points = listOf(
                        "Unlock the bootloader (this wipes all userdata). Enable Developer Options -> OEM Unlocking & USB Debugging.",
                        "Ensure your device is on the exact stock firmware / Android base version required by your maintainer's Evolution X XDA/Telegram post.",
                        "Download the Evolution X ROM zip and matching recovery/boot images (boot.img, vendor_boot.img, dtbo.img, or init_boot.img if listed by your device maintainer)."
                    ),
                ),
                GuideSection(
                    heading = "2. Flash Recovery & Boot Images",
                    points = listOf(
                        "Reboot to bootloader (adb reboot bootloader) and verify connection with fastboot devices.",
                        "Flash the Evolution X recovery/partition images exactly as instructed for your device (some devices bundle recovery in vendor_boot, others in boot or recovery)."
                    ),
                ),
                GuideSection(
                    heading = "3. Format Data & ADB Sideload",
                    points = listOf(
                        "Reboot into Evolution X Recovery -> Factory Reset -> Format Data / Factory Reset (mandatory for clean flash to avoid decryption bootloops).",
                        "Select Apply Update -> Apply from ADB, then sideload the Evolution X ROM zip from your PC.",
                        "If flashing a Vanilla build with separate GApps, reboot to recovery first (to switch A/B slots), then sideload GApps before rebooting to System."
                    ),
                ),
            ),
            commands = listOf(
                GuideCommand("Reboot to fastboot", "adb reboot bootloader"),
                GuideCommand("Flash vendor_boot (if required)", "fastboot flash vendor_boot vendor_boot.img"),
                GuideCommand("Boot/flash Evolution X recovery", "fastboot flash boot boot.img"),
                GuideCommand("Sideload ROM package", "adb sideload EvolutionX-package.zip"),
            ),
        ),
        RootGuide(
            id = "official_github_links",
            title = "Official GitHub Links",
            category = "Verified Sources",
            summary = "Direct links to official repositories for Magisk, KernelSU, APatch, Evolution X, and Android Platform Tools.",
            tags = listOf("GitHub", "Official", "Magisk", "KernelSU", "APatch", "Evolution X", "Download"),
            sections = listOf(
                GuideSection(
                    heading = "Verify Signatures & Releases",
                    points = listOf(
                        "Always download root managers, recovery images, and ROM builds exclusively from official GitHub repositories or maintainer threads—never third-party mirror sites."
                    ),
                ),
            ),
            links = listOf(
                GuideLink(
                    title = "KernelSU (tiann/KernelSU)",
                    subtitle = "Kernel-based root solution for Android GKI devices",
                    url = "https://github.com/tiann/KernelSU",
                    badge = "KernelSU",
                ),
                GuideLink(
                    title = "APatch (bmax121/APatch)",
                    subtitle = "Kernel-based and boot-patching root via KernelPatch",
                    url = "https://github.com/bmax121/APatch",
                    badge = "APatch",
                ),
                GuideLink(
                    title = "Magisk (topjohnwu/Magisk)",
                    subtitle = "The Magic Mask for Android systemless root",
                    url = "https://github.com/topjohnwu/Magisk",
                    badge = "Magisk",
                ),
                GuideLink(
                    title = "Evolution X Organization",
                    subtitle = "Official Evolution X source code, manifest & device trees",
                    url = "https://github.com/Evolution-X",
                    badge = "ROM",
                ),
                GuideLink(
                    title = "Evolution X Devices",
                    subtitle = "Official device trees and kernel repositories",
                    url = "https://github.com/Evolution-X-Devices",
                    badge = "Devices",
                ),
                GuideLink(
                    title = "Android SDK Platform Tools",
                    subtitle = "Official ADB & Fastboot binaries from Google",
                    url = "https://developer.android.com/tools/releases/platform-tools",
                    badge = "ADB/Fastboot",
                ),
            ),
        ),
    )
}
