package com.example.data

import android.content.Context
import android.net.Uri

class RoadmapPreferencesRepository(context: Context) {
    private val prefs = context.getSharedPreferences("rakadroid_prefs", Context.MODE_PRIVATE)

    fun getCompletedStepIds(): Set<String> =
        prefs.getStringSet(KEY_ROADMAP_COMPLETED, emptySet())?.toSet() ?: emptySet()

    fun saveCompletedStepIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_ROADMAP_COMPLETED, ids).apply()
    }

    companion object {
        private const val KEY_ROADMAP_COMPLETED = "roadmap_completed_steps"
    }
}

object RoadmapAndTroubleshooterData {

    val ethicalHackingRoadmap: List<RoadmapStep> = listOf(
        RoadmapStep(
            stepNumber = 1,
            id = "networking",
            title = "Computer Networking",
            focusSummary = "OSI model, TCP/IP, DNS, HTTP/TLS, subnetting, ports, and packet routing fundamentals.",
            youtubeQuery = "Computer Networking full course ethical hacking TCP IP",
            labLabel = "Google / Lab",
            labUrl = "https://www.google.com/search?q=Computer+Networking+TCP+IP+OSI+model+cybersecurity+lab",
        ),
        RoadmapStep(
            stepNumber = 2,
            id = "kali_linux",
            title = "Kali Linux & Terminal",
            focusSummary = "Bash shell, Linux permissions, systemd, SSH, package management, and networking utilities.",
            youtubeQuery = "Kali Linux and Linux terminal commands for beginners",
            labLabel = "Google / Lab",
            labUrl = "https://www.kali.org/docs/",
        ),
        RoadmapStep(
            stepNumber = 3,
            id = "python_scripting",
            title = "Python & Scripting",
            focusSummary = "Automating socket checks, HTTP requests, log parsing, and defensive security tooling in Python.",
            youtubeQuery = "Python scripting for cybersecurity automation",
            labLabel = "Google / Lab",
            labUrl = "https://www.google.com/search?q=Python+scripting+for+cybersecurity+exercises",
        ),
        RoadmapStep(
            stepNumber = 4,
            id = "recon_scanning",
            title = "Recon & Scanning (Nmap/Wireshark)",
            focusSummary = "Service enumeration, port scanning theory, PCAP traffic analysis, and TLS/DNS inspection.",
            youtubeQuery = "Nmap and Wireshark tutorial cybersecurity",
            labLabel = "Google / Lab",
            labUrl = "https://nmap.org/book/man.html",
        ),
        RoadmapStep(
            stepNumber = 5,
            id = "web_security",
            title = "Web Security (OWASP/Burp Suite)",
            focusSummary = "OWASP Top 10, authentication flaws, XSS/CSRF/SQLi defense, and HTTP proxy traffic inspection.",
            youtubeQuery = "OWASP Top 10 and Burp Suite PortSwigger Academy tutorial",
            labLabel = "Google / Lab",
            labUrl = "https://portswigger.net/web-security",
        ),
        RoadmapStep(
            stepNumber = 6,
            id = "system_android_security",
            title = "System & Android Security (Metasploit/JADX)",
            focusSummary = "APK static analysis with JADX, AndroidManifest security auditing, and defensive hardening.",
            youtubeQuery = "Android security APK analysis JADX tutorial",
            labLabel = "Google / Lab",
            labUrl = "https://mas.owasp.org/MASTG/",
        ),
        RoadmapStep(
            stepNumber = 7,
            id = "ctf_bug_bounty",
            title = "CTF & Bug Bounty (TryHackMe/HackTheBox)",
            focusSummary = "Hands-on legal practice labs, responsible vulnerability disclosure, and security write-ups.",
            youtubeQuery = "TryHackMe HackTheBox beginner walkthrough guide",
            labLabel = "Google / Lab",
            labUrl = "https://tryhackme.com/",
        ),
    )

    fun buildYoutubeSearchUrl(query: String): String =
        "https://www.youtube.com/results?search_query=${Uri.encode(query)}"

    val troubleshooterEntries: List<TroubleshooterItem> = listOf(
        TroubleshooterItem(
            id = "http_403",
            title = "YouTube HTTP 403 Forbidden",
            errorCode = "HTTP 403",
            keywords = listOf("403", "forbidden", "youtube", "yt-dlp", "download"),
            cause = "YouTube blocks default web client signatures or stale yt-dlp extractors with HTTP 403.",
            solution = "RakaDroid injects --extractor-args youtube:player_client=android,mweb and --concurrent-fragments 8 automatically. Tap 'Update Engine' in the Download tab if YouTube rotated signatures.",
        ),
        TroubleshooterItem(
            id = "bootloop",
            title = "Bootloop After Flashing Image or Module",
            errorCode = "BOOTLOOP",
            keywords = listOf("bootloop", "stuck", "logo", "fastboot", "magisk", "module", "init_boot", "boot"),
            cause = "Flashing init_boot.img into boot (or vice versa), incompatible Magisk/KSU module, or missing Format Data after ROM install.",
            solution = "Hold Power + Vol Down to enter Bootloader/Recovery. Flash your unmodified stock boot/init_boot, or boot into Safe Mode to auto-disable Magisk/KernelSU modules.",
            quickCommand = "fastboot flash init_boot stock_init_boot.img",
        ),
        TroubleshooterItem(
            id = "play_integrity",
            title = "Play Integrity / Banking App Detection",
            errorCode = "INTEGRITY",
            keywords = listOf("play", "integrity", "banking", "safetynet", "twrp", "fox", "zygisk", "detect"),
            cause = "Unlocked bootloader state, visible /sdcard/TWRP or /sdcard/Fox folders, or unconfigured DenyList/Unmount.",
            solution = "Rename or delete /sdcard/TWRP and /sdcard/Fox, enable Zygisk/ZygiskNext + Play Integrity Fix, and enable KernelSU Umount Modules for banking apps.",
        ),
        TroubleshooterItem(
            id = "fastboot_waiting",
            title = "Fastboot Stuck on < waiting for any device >",
            errorCode = "USB / DRIVER",
            keywords = listOf("waiting", "fastboot", "device", "driver", "usb", "adb"),
            cause = "Missing Google USB Bootloader interface driver on Windows or faulty USB-C hub/cable.",
            solution = "Use a direct USB-A to USB-C cable on a motherboard port, install latest Google USB Driver / Platform Tools, and check Device Manager.",
            quickCommand = "fastboot devices",
        ),
        TroubleshooterItem(
            id = "dm_verity",
            title = "dm-verity / Your Device is Corrupt",
            errorCode = "VBMETA",
            keywords = listOf("verity", "vbmeta", "corrupt", "orange state", "dm-verity"),
            cause = "Modified boot/vendor/system partitions without disabling verity/verification flags on vbmeta.",
            solution = "Flash stock vbmeta with --disable-verity --disable-verification only when explicitly required by your ROM/recovery guide.",
            quickCommand = "fastboot --disable-verity --disable-verification flash vbmeta vbmeta.img",
        ),
    )
}
