package com.example.data

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process as AndroidProcess
import android.provider.Settings
import com.example.FocusGuardService
import com.example.RakaDeviceAdminReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Calendar
import java.util.concurrent.TimeUnit

class FocusShieldRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(
        RakaDeviceAdminReceiver.PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    private val adminComponent = ComponentName(context, RakaDeviceAdminReceiver::class.java)
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    fun getAdminComponentName(): ComponentName = adminComponent

    fun hasUsageStatsPermission(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    AndroidProcess.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    AndroidProcess.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun hasOverlayPermission(): Boolean {
        return runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    fun loadState(): FocusShieldState {
        val now = System.currentTimeMillis()
        val isAdminActive = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)
        var lockStart = runCatching {
            prefs.getLong(RakaDeviceAdminReceiver.KEY_ADMIN_LOCK_START_MS, 0L)
        }.getOrDefault(0L)
        if (isAdminActive && lockStart == 0L) {
            lockStart = now
            runCatching {
                prefs.edit()
                    .putLong(RakaDeviceAdminReceiver.KEY_ADMIN_LOCK_START_MS, lockStart)
                    .putLong(
                        RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL,
                        maxOf(prefs.getLong(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL, 0L), now + RakaDeviceAdminReceiver.LOCK_DURATION_MS),
                    )
                    .apply()
            }
        }
        val remaining = if (isAdminActive && lockStart > 0L) {
            (RakaDeviceAdminReceiver.LOCK_DURATION_MS - (now - lockStart)).coerceAtLeast(0L)
        } else {
            0L
        }

        val challengeDays = runCatching {
            prefs.getInt(RakaDeviceAdminReceiver.KEY_CHALLENGE_DAYS, 0)
        }.getOrDefault(0)
        val challengeStart = runCatching {
            prefs.getLong(RakaDeviceAdminReceiver.KEY_CHALLENGE_START_MS, 0L)
        }.getOrDefault(0L)
        val challengeRemaining = if (challengeDays > 0 && challengeStart > 0L) {
            ((challengeDays * RakaDeviceAdminReceiver.LOCK_DURATION_MS) - (now - challengeStart))
                .coerceAtLeast(0L)
        } else {
            0L
        }
        val challengeCurrentDay = if (challengeDays > 0 && challengeStart > 0L) {
            val elapsedDays = ((now - challengeStart).coerceAtLeast(0L) / RakaDeviceAdminReceiver.LOCK_DURATION_MS).toInt()
            (elapsedDays + 1).coerceIn(1, challengeDays)
        } else {
            0
        }

        val strictLockUntil = maxOf(
            runCatching { prefs.getLong(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL, 0L) }.getOrDefault(0L),
            if (isAdminActive && lockStart > 0L) lockStart + RakaDeviceAdminReceiver.LOCK_DURATION_MS else 0L,
            if (challengeDays > 0 && challengeStart > 0L) {
                challengeStart + challengeDays * RakaDeviceAdminReceiver.LOCK_DURATION_MS
            } else 0L,
        )

        val nightScheduleEnabled = runCatching {
            prefs.getBoolean(KEY_NIGHT_SHIELD_SCHEDULE, false)
        }.getOrDefault(false)
        val nightActiveNow = nightScheduleEnabled && NightShieldScheduler.isWithinNightWindowNow()

        val hasUsagePerm = hasUsageStatsPermission()
        val usageSummary = if (hasUsagePerm) queryTodayScreenTimeInternal() else UsageScreenSummary()

        val savedDnsApplied = runCatching { prefs.getBoolean(KEY_FAMILY_DNS_APPLIED, false) }.getOrDefault(false)
        val dnsStatusLabel = if (savedDnsApplied) {
            "Active: $ADGUARD_FAMILY_DNS"
        } else {
            "$ADGUARD_FAMILY_DNS (Standby)"
        }

        val blockedPkgs = runCatching {
            if (!prefs.contains(KEY_BLOCKED_PACKAGES)) {
                val defaults = QUIT_ADDICTION_TARGETS.map { it.packageName }.toSet()
                prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, defaults).apply()
                defaults
            } else {
                prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()
            }
        }.getOrDefault(QUIT_ADDICTION_TARGETS.map { it.packageName }.toSet())

        val savedSocialPassUntil = runCatching {
            prefs.getLong(KEY_SOCIAL_PASS_UNTIL, 0L)
        }.getOrDefault(0L)
        val activeSocialPassUntil = if (savedSocialPassUntil > now) {
            savedSocialPassUntil
        } else {
            if (savedSocialPassUntil > 0L) {
                runCatching { prefs.edit().remove(KEY_SOCIAL_PASS_UNTIL).apply() }
            }
            0L
        }

        return FocusShieldState(
            isDeviceAdminActive = isAdminActive,
            adminLockStartMs = lockStart,
            remainingLockMs = remaining,
            strictLockUntilMs = strictLockUntil,
            isUninstallBlockedRoot = runCatching { prefs.getBoolean(KEY_UNINSTALL_BLOCKED_ROOT, false) }.getOrDefault(false),
            challengeDaysTarget = challengeDays,
            challengeStartMs = challengeStart,
            challengeCurrentDay = challengeCurrentDay,
            challengeRemainingMs = challengeRemaining,
            shortsBlockerEnabled = runCatching { prefs.getBoolean(KEY_SHORTS_BLOCKER, false) }.getOrDefault(false),
            adultBlockerEnabled = runCatching { prefs.getBoolean(KEY_ADULT_BLOCKER, false) }.getOrDefault(false),
            nightShieldScheduleEnabled = nightScheduleEnabled,
            isNightWindowActiveNow = nightActiveNow,
            familyDnsApplied = savedDnsApplied,
            familyDnsStatusLabel = dnsStatusLabel,
            hostsBlockingApplied = runCatching { prefs.getBoolean(KEY_HOSTS_APPLIED, false) }.getOrDefault(false),
            blockedPackages = blockedPkgs,
            focusSessionEndMs = runCatching { prefs.getLong(KEY_FOCUS_SESSION_END_MS, 0L) }.getOrDefault(0L),
            focusSessionDurationMin = runCatching { prefs.getInt(KEY_FOCUS_SESSION_MIN, 0) }.getOrDefault(0),
            socialLimiterEnabled = runCatching { prefs.getBoolean(KEY_SOCIAL_LIMITER, false) }.getOrDefault(false),
            socialUsageTodayMs = usageSummary.socialMs,
            socialPassUntilMs = activeSocialPassUntil,
            hasUsageStatsPermission = hasUsagePerm,
            hasOverlayPermission = hasOverlayPermission(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(),
            isBackgroundGuardRunning = FocusGuardService.isRunning.value,
            totalScreenTimeTodayMs = usageSummary.totalMs,
            topUsedAppsToday = usageSummary.topApps,
        )
    }

    fun isStrictChallengeActive(): Boolean {
        val now = System.currentTimeMillis()
        val challengeDays = runCatching {
            prefs.getInt(RakaDeviceAdminReceiver.KEY_CHALLENGE_DAYS, 0)
        }.getOrDefault(0)
        val challengeStart = runCatching {
            prefs.getLong(RakaDeviceAdminReceiver.KEY_CHALLENGE_START_MS, 0L)
        }.getOrDefault(0L)
        if (challengeDays <= 0 || challengeStart <= 0L) return false
        return (now - challengeStart) < (challengeDays * RakaDeviceAdminReceiver.LOCK_DURATION_MS)
    }

    fun grantFiveMinuteSocialPass(): Long {
        val untilMs = System.currentTimeMillis() + SOCIAL_PASS_DURATION_MS
        runCatching {
            prefs.edit().putLong(KEY_SOCIAL_PASS_UNTIL, untilMs).apply()
        }
        FocusGuardService.start(context)
        return untilMs
    }

    fun clearSocialPassIfExpired(): Boolean {
        val untilMs = runCatching { prefs.getLong(KEY_SOCIAL_PASS_UNTIL, 0L) }.getOrDefault(0L)
        if (untilMs in 1..System.currentTimeMillis()) {
            runCatching { prefs.edit().remove(KEY_SOCIAL_PASS_UNTIL).apply() }
            return true
        }
        return false
    }

    fun startStrictChallenge(days: Int) {
        val validDays = when (days) {
            7, 10, 21, 30 -> days
            else -> 7
        }
        val now = System.currentTimeMillis()
        val challengeUntil = now + validDays * RakaDeviceAdminReceiver.LOCK_DURATION_MS
        runCatching {
            val prevUntil = prefs.getLong(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL, 0L)
            prefs.edit()
                .putInt(RakaDeviceAdminReceiver.KEY_CHALLENGE_DAYS, validDays)
                .putLong(RakaDeviceAdminReceiver.KEY_CHALLENGE_START_MS, now)
                .putLong(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL, maxOf(prevUntil, challengeUntil))
                .putBoolean(KEY_SHORTS_BLOCKER, true)
                .putBoolean(KEY_ADULT_BLOCKER, true)
                .putBoolean(KEY_SOCIAL_LIMITER, true)
                .apply()
        }
        FocusGuardService.start(context)
    }

    fun completeChallengeIfUnlocked(): Result<String> {
        val state = loadState()
        if (state.challengeDaysTarget <= 0) {
            return Result.success("No strict challenge is active.")
        }
        if (System.currentTimeMillis() < state.strictLockUntilMs && state.challengeRemainingMs > 0L) {
            return Result.failure(
                IllegalStateException(
                    "Strict Mode Active: Locked until Day ${state.challengeDaysTarget} streak completes.",
                ),
            )
        }
        runCatching {
            prefs.edit()
                .remove(RakaDeviceAdminReceiver.KEY_CHALLENGE_DAYS)
                .remove(RakaDeviceAdminReceiver.KEY_CHALLENGE_START_MS)
                .apply()
        }
        return Result.success("Congratulations! ${state.challengeDaysTarget}-Day Strict Challenge completed.")
    }

    fun deactivateDeviceAdminIfUnlocked(): Result<String> {
        val state = loadState()
        if (!state.isDeviceAdminActive) {
            return Result.success("Device Admin protection is already inactive.")
        }
        if (System.currentTimeMillis() < state.strictLockUntilMs ||
            state.remainingLockMs > 0L ||
            state.challengeRemainingMs > 0L
        ) {
            return Result.failure(
                IllegalStateException("Strict Mode Active: Locked until 24h timer & challenge streak end."),
            )
        }
        return runCatching {
            dpm?.removeActiveAdmin(adminComponent)
            prefs.edit()
                .remove(RakaDeviceAdminReceiver.KEY_ADMIN_LOCK_START_MS)
                .remove(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL)
                .apply()
            "Uninstall protection deactivated."
        }
    }

    fun setShortsBlockerEnabled(enabled: Boolean): Boolean {
        if (isStrictChallengeActive() && !enabled) return false
        runCatching { prefs.edit().putBoolean(KEY_SHORTS_BLOCKER, enabled).apply() }
        if (enabled) FocusGuardService.start(context)
        return true
    }

    fun setAdultBlockerEnabled(enabled: Boolean): Boolean {
        if (isStrictChallengeActive() && !enabled) return false
        runCatching { prefs.edit().putBoolean(KEY_ADULT_BLOCKER, enabled).apply() }
        if (enabled) FocusGuardService.start(context)
        return true
    }

    fun setSocialLimiterEnabled(enabled: Boolean): Boolean {
        if (isStrictChallengeActive() && !enabled) return false
        runCatching { prefs.edit().putBoolean(KEY_SOCIAL_LIMITER, enabled).apply() }
        if (enabled) FocusGuardService.start(context)
        return true
    }

    fun setNightShieldScheduleEnabled(enabled: Boolean): Boolean {
        if (isStrictChallengeActive()) return false
        runCatching {
            prefs.edit().putBoolean(KEY_NIGHT_SHIELD_SCHEDULE, enabled).apply()
            if (enabled) {
                NightShieldScheduler.scheduleDailyAlarms(context)
                if (NightShieldScheduler.isWithinNightWindowNow()) {
                    prefs.edit()
                        .putBoolean(KEY_SHORTS_BLOCKER, true)
                        .putBoolean(KEY_ADULT_BLOCKER, true)
                        .apply()
                    FocusGuardService.start(context)
                }
            } else {
                NightShieldScheduler.cancelDailyAlarms(context)
            }
        }
        return true
    }

    fun toggleBlockedPackage(packageName: String): Set<String> {
        val current = runCatching {
            prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toMutableSet()
        }.getOrNull() ?: mutableSetOf()
        if (isStrictChallengeActive()) {
            return current.toSet()
        }
        if (packageName in current) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        runCatching { prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, current).apply() }
        return current.toSet()
    }

    fun selectAllBig4Targets(): Set<String> {
        val current = runCatching {
            prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toMutableSet()
        }.getOrNull() ?: mutableSetOf()
        QUIT_ADDICTION_TARGETS.forEach { current.add(it.packageName) }
        runCatching { prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, current).apply() }
        return current.toSet()
    }

    fun startFocusSession(durationMinutes: Int): Long {
        if (isStrictChallengeActive() && durationMinutes <= 0) {
            return runCatching { prefs.getLong(KEY_FOCUS_SESSION_END_MS, 0L) }.getOrDefault(0L)
        }
        val endMs = if (durationMinutes <= 0) 0L else System.currentTimeMillis() + durationMinutes * 60_000L
        runCatching {
            prefs.edit()
                .putLong(KEY_FOCUS_SESSION_END_MS, endMs)
                .putInt(KEY_FOCUS_SESSION_MIN, durationMinutes.coerceAtLeast(0))
                .apply()
        }
        if (durationMinutes > 0) {
            FocusGuardService.start(context)
        }
        return endMs
    }

    suspend fun applyFamilyDnsWithRoot(): Result<String> = withContext(Dispatchers.IO) {
        val cmd = "settings put global private_dns_mode hostname && settings put global private_dns_specifier $ADGUARD_FAMILY_DNS"
        val (exitCode, output) = runSuScript(cmd)
        if (exitCode == 0) {
            runCatching { prefs.edit().putBoolean(KEY_FAMILY_DNS_APPLIED, true).apply() }
            Result.success("Private DNS locked to $ADGUARD_FAMILY_DNS via Root")
        } else {
            Result.failure(
                IllegalStateException(
                    output.ifBlank { "Root (su) required to set Private DNS automatically." },
                ),
            )
        }
    }

    suspend fun setUninstallBlockedWithRoot(blocked: Boolean): Result<String> = withContext(Dispatchers.IO) {
        val strictUntil = runCatching {
            prefs.getLong(RakaDeviceAdminReceiver.KEY_STRICT_LOCK_UNTIL, 0L)
        }.getOrDefault(0L)
        if (!blocked && System.currentTimeMillis() < strictUntil) {
            return@withContext Result.failure(
                IllegalStateException("Strict Mode Active: Root anti-uninstall lock cannot be removed until streak ends."),
            )
        }
        val pkg = context.packageName.replace(Regex("[^A-Za-z0-9._]"), "")
        val flag = if (blocked) "true" else "false"
        val (exitCode, output) = runSuScript(
            "pm set-uninstall-blocked --user 0 $pkg $flag 2>/dev/null || pm set-uninstall-blocked $pkg $flag",
        )
        if (exitCode == 0) {
            runCatching { prefs.edit().putBoolean(KEY_UNINSTALL_BLOCKED_ROOT, blocked).apply() }
            Result.success(
                if (blocked) {
                    "Root OS Uninstall Block locked for $pkg"
                } else {
                    "Root OS Uninstall Block released for $pkg"
                },
            )
        } else {
            Result.failure(
                IllegalStateException(output.ifBlank { "Root (su) required for pm set-uninstall-blocked." }),
            )
        }
    }

    suspend fun forceStopPackagesWithRoot(packages: Set<String>): Result<String> = withContext(Dispatchers.IO) {
        if (packages.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No packages selected."))
        }
        val script = packages.joinToString("\n") { pkg ->
            val clean = pkg.replace(Regex("[^A-Za-z0-9._]"), "")
            "am force-stop $clean"
        }
        val (exitCode, output) = runSuScript(script)
        if (exitCode == 0) {
            Result.success("Force-stopped ${packages.size} distracting app(s) via Root")
        } else {
            Result.failure(IllegalStateException(output.ifBlank { "Root (su) required for am force-stop." }))
        }
    }

    fun checkUrlAgainstBlocklist(
        rawInput: String,
        adultFilterEnabled: Boolean,
        shortsFilterEnabled: Boolean,
    ): FocusDomainCheckResult {
        val trimmed = rawInput.trim()
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { Uri.parse(withScheme) }.getOrNull()
        val host = uri?.host?.lowercase()?.removePrefix("www.")
            ?: trimmed.lowercase().substringBefore("/")
        val fullLower = trimmed.lowercase()

        if (adultFilterEnabled || true) {
            val matchedDomain = ADULT_BLOCK_DOMAINS.firstOrNull { domain ->
                host == domain || host.endsWith(".$domain")
            }
            val matchedKeyword = ADULT_KEYWORDS.firstOrNull { kw ->
                fullLower.contains(kw)
            }
            if (matchedDomain != null || matchedKeyword != null) {
                return FocusDomainCheckResult(
                    inputUrl = trimmed,
                    normalizedHost = host,
                    isBlocked = true,
                    reason = "Blocked by Quit Addiction Adult/Porn Filter (${matchedDomain ?: matchedKeyword}).",
                )
            }
        }

        if (shortsFilterEnabled) {
            val isShortsOrReels = fullLower.contains("youtube.com/shorts") ||
                fullLower.contains("youtu.be/shorts") ||
                fullLower.contains("instagram.com/reels") ||
                fullLower.contains("instagram.com/reel") ||
                fullLower.contains("facebook.com/reel") ||
                fullLower.contains("tiktok.com") ||
                fullLower.contains("fb.watch")
            if (isShortsOrReels) {
                return FocusDomainCheckResult(
                    inputUrl = trimmed,
                    normalizedHost = host,
                    isBlocked = true,
                    reason = "Blocked by Short-Form Video Guard (IG Reels / FB Reels / TikTok / YT Shorts).",
                )
            }
        }

        return FocusDomainCheckResult(
            inputUrl = trimmed,
            normalizedHost = host,
            isBlocked = false,
            reason = "Domain/URL allowed by current Quit Addiction rules.",
        )
    }

    suspend fun applyHostsBlockerWithRoot(
        enableAdultDomains: Boolean,
        enableShortFormDomains: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        val domains = buildList {
            if (enableAdultDomains) addAll(ADULT_BLOCK_DOMAINS)
            if (enableShortFormDomains) addAll(SHORT_FORM_DOMAINS)
        }.distinct()

        val hostsBlock = if (domains.isEmpty()) {
            ""
        } else {
            buildString {
                appendLine(HOSTS_MARKER_START)
                domains.forEach { d ->
                    appendLine("0.0.0.0 $d")
                    appendLine("0.0.0.0 www.$d")
                }
                append(HOSTS_MARKER_END)
            }
        }

        val script = buildString {
            appendLine("HOSTS=/system/etc/hosts")
            appendLine("if [ ! -f \$HOSTS ]; then HOSTS=/etc/hosts; fi")
            appendLine("mount -o rw,remount / 2>/dev/null || mount -o rw,remount /system 2>/dev/null || true")
            appendLine("TMP=/data/local/tmp/rakadroid_hosts.tmp")
            appendLine("awk '/$HOSTS_MARKER_START/{flag=1;next}/$HOSTS_MARKER_END/{flag=0;next}!flag' \$HOSTS > \$TMP 2>/dev/null || cp \$HOSTS \$TMP")
            if (hostsBlock.isNotEmpty()) {
                appendLine("cat <<'EOF' >> \$TMP")
                appendLine(hostsBlock)
                appendLine("EOF")
            }
            appendLine("cp \$TMP \$HOSTS && chmod 644 \$HOSTS && rm -f \$TMP")
        }

        val (exitCode, output) = runSuScript(script)
        if (exitCode == 0) {
            runCatching { prefs.edit().putBoolean(KEY_HOSTS_APPLIED, domains.isNotEmpty()).apply() }
            if (domains.isEmpty()) {
                Result.success("Removed RakaDroid entries from /system/etc/hosts")
            } else {
                Result.success("Blocked ${domains.size} domains in /system/etc/hosts")
            }
        } else {
            Result.failure(
                IllegalStateException(
                    output.ifBlank {
                        "Root (su) & RW /system (or Magisk/KernelSU Systemless Hosts module) required."
                    },
                ),
            )
        }
    }

    suspend fun suspendSelectedAppsWithRoot(
        packages: Set<String>,
        suspend: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!suspend && isStrictChallengeActive()) {
            return@withContext Result.failure(
                IllegalStateException("Strict Mode Active: Apps stay locked until your streak ends (use 5 Pushups for a 5-min break)."),
            )
        }
        if (packages.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least one distracting app first."))
        }
        val cmdWord = if (suspend) "suspend" else "unsuspend"
        val script = packages.joinToString("\n") { pkg ->
            val clean = pkg.replace(Regex("[^A-Za-z0-9._]"), "")
            val killLine = if (suspend) "am force-stop $clean 2>/dev/null || true; " else ""
            "${killLine}pm $cmdWord --user 0 $clean 2>/dev/null || pm $cmdWord $clean"
        }
        val (exitCode, output) = runSuScript(script)
        if (exitCode == 0) {
            Result.success(
                if (suspend) {
                    "Frozen ${packages.size} app(s) at OS level via pm suspend."
                } else {
                    "Unfrozen ${packages.size} app(s) via pm unsuspend."
                },
            )
        } else {
            Result.failure(IllegalStateException(output.ifBlank { "Root (su) required for pm $cmdWord." }))
        }
    }

    suspend fun unsuspendSocialAppsForPassWithRoot(
        blockedPackages: Set<String>,
    ): Result<String> = withContext(Dispatchers.IO) {
        val socialTargets = (blockedPackages intersect SOCIAL_MEDIA_PACKAGES)
            .ifEmpty { QUIT_ADDICTION_TARGETS.map { it.packageName }.toSet() }
        val script = socialTargets.joinToString("\n") { pkg ->
            val clean = pkg.replace(Regex("[^A-Za-z0-9._]"), "")
            "pm unsuspend --user 0 $clean 2>/dev/null || pm unsuspend $clean"
        }
        val (exitCode, output) = runSuScript(script)
        if (exitCode == 0) {
            Result.success("Social/Reels apps temporarily resumed for 5 minutes.")
        } else {
            Result.failure(IllegalStateException(output.ifBlank { "Root unsuspend unavailable" }))
        }
    }

    suspend fun relockSocialAppsAfterPassWithRoot(
        blockedPackages: Set<String>,
        resuspend: Boolean,
        forceStopSocial: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        val socialTargets = (blockedPackages intersect SOCIAL_MEDIA_PACKAGES)
            .ifEmpty { SOCIAL_MEDIA_PACKAGES }
        val script = socialTargets.joinToString("\n") { pkg ->
            val clean = pkg.replace(Regex("[^A-Za-z0-9._]"), "")
            buildString {
                if (forceStopSocial || resuspend) {
                    append("am force-stop $clean 2>/dev/null || true")
                }
                if (resuspend && pkg in blockedPackages) {
                    if (isNotEmpty()) append("; ")
                    append("(pm suspend --user 0 $clean 2>/dev/null || pm suspend $clean)")
                }
            }
        }
        if (script.isBlank()) return@withContext Result.success("No social targets to re-lock.")
        val (exitCode, output) = runSuScript(script)
        if (exitCode == 0) {
            Result.success("5-Minute Social Pass expired — Social/Reels re-locked.")
        } else {
            Result.failure(IllegalStateException(output.ifBlank { "Root re-lock unavailable" }))
        }
    }

    fun getForegroundEventInfo(lookbackMs: Long = 12_000L): Pair<String, String>? {
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
            val end = System.currentTimeMillis()
            val start = end - lookbackMs
            val events = usm.queryEvents(start, end)
            val event = UsageEvents.Event()
            var lastPkg: String? = null
            var lastClass: String? = null
            var lastTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                @Suppress("DEPRECATION")
                val isForeground = event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
                if (isForeground && event.timeStamp >= lastTs && !event.packageName.isNullOrBlank()) {
                    lastTs = event.timeStamp
                    lastPkg = event.packageName
                    lastClass = event.className.orEmpty()
                }
            }
            if (lastPkg != null) lastPkg to lastClass.orEmpty() else null
        }.getOrNull()
    }

    private data class UsageScreenSummary(
        val totalMs: Long = 0L,
        val socialMs: Long = 0L,
        val topApps: List<AppUsageStatItem> = emptyList(),
    )

    private fun queryTodayScreenTimeInternal(): UsageScreenSummary {
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return UsageScreenSummary()
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDay = cal.timeInMillis
            val now = System.currentTimeMillis()
            val aggregated = usm.queryAndAggregateUsageStats(startOfDay, now) ?: emptyMap()
            val pm = context.packageManager

            var totalMs = 0L
            var socialMs = 0L
            val items = mutableListOf<AppUsageStatItem>()

            aggregated.values.forEach { stat ->
                val pkg = stat.packageName ?: return@forEach
                val fgMs = stat.totalTimeInForeground
                if (fgMs <= 5_000L) return@forEach
                totalMs += fgMs
                if (pkg in SOCIAL_MEDIA_PACKAGES) {
                    socialMs += fgMs
                }
                val label = runCatching {
                    val info = pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                    pm.getApplicationLabel(info).toString()
                }.getOrElse {
                    runCatching {
                        @Suppress("DEPRECATION")
                        val info = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(info).toString()
                    }.getOrDefault(pkg.substringAfterLast('.'))
                }
                items.add(AppUsageStatItem(packageName = pkg, appName = label, totalForegroundMs = fgMs))
            }

            UsageScreenSummary(
                totalMs = totalMs,
                socialMs = socialMs,
                topApps = items.sortedByDescending { it.totalForegroundMs }.take(8),
            )
        }.getOrDefault(UsageScreenSummary())
    }

    private fun runSuScript(script: String): Pair<Int, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
            val finished = process.waitFor(6, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return 124 to "Root command timed out."
            }
            val text = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
            process.exitValue() to text
        } catch (t: Throwable) {
            1 to (t.localizedMessage ?: "Root shell (su) unavailable")
        } finally {
            runCatching { process?.destroy() }
        }
    }

    companion object {
        const val ADGUARD_FAMILY_DNS = "family.adguard-dns.com"
        const val SOCIAL_DAILY_LIMIT_MS = 5 * 60_000L // 5-minute daily social limiter
        const val SOCIAL_PASS_DURATION_MS = 300_000L // 5-minute pushup break pass

        const val PKG_INSTAGRAM = "com.instagram.android"
        const val PKG_FACEBOOK = "com.facebook.katana"
        const val PKG_TIKTOK = "com.zhiliaoapp.musically"
        const val PKG_YOUTUBE = "com.google.android.youtube"

        val QUIT_ADDICTION_TARGETS = listOf(
            StrictTargetApp("Instagram", PKG_INSTAGRAM, "Reels"),
            StrictTargetApp("Facebook", PKG_FACEBOOK, "Reels"),
            StrictTargetApp("TikTok", PKG_TIKTOK, "Short Video"),
            StrictTargetApp("YouTube", PKG_YOUTUBE, "Shorts"),
        )

        const val KEY_SHORTS_BLOCKER = "focus_shorts_blocker"
        const val KEY_ADULT_BLOCKER = "focus_adult_blocker"
        const val KEY_HOSTS_APPLIED = "focus_hosts_applied"
        const val KEY_BLOCKED_PACKAGES = "focus_blocked_packages"
        const val KEY_FOCUS_SESSION_END_MS = "focus_session_end_ms"
        const val KEY_FOCUS_SESSION_MIN = "focus_session_duration_min"
        const val KEY_NIGHT_SHIELD_SCHEDULE = "night_shield_schedule_enabled"
        const val KEY_FAMILY_DNS_APPLIED = "family_dns_applied"
        const val KEY_SOCIAL_LIMITER = "social_media_5min_limiter"
        const val KEY_UNINSTALL_BLOCKED_ROOT = "uninstall_blocked_root"
        const val KEY_SOCIAL_PASS_UNTIL = "social_pass_until"

        private const val HOSTS_MARKER_START = "# RAKADROID_FOCUS_SHIELD_START"
        private const val HOSTS_MARKER_END = "# RAKADROID_FOCUS_SHIELD_END"

        val SOCIAL_MEDIA_PACKAGES = setOf(
            PKG_YOUTUBE,
            PKG_INSTAGRAM,
            PKG_FACEBOOK,
            "com.facebook.lite",
            PKG_TIKTOK,
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.snapchat.android",
        )

        val ADULT_BLOCK_DOMAINS = listOf(
            "pornhub.com",
            "xvideos.com",
            "xnxx.com",
            "xhamster.com",
            "redtube.com",
            "youporn.com",
            "spankbang.com",
            "eporner.com",
            "brazzers.com",
            "chaturbate.com",
            "onlyfans.com",
        )

        val SHORT_FORM_DOMAINS = listOf(
            "tiktok.com",
            "vm.tiktok.com",
        )

        private val ADULT_KEYWORDS = listOf(
            "porn",
            "xxx",
            "xvideos",
            "xnxx",
            "xhamster",
            "redtube",
            "youporn",
            "nsfw",
        )
    }
}
