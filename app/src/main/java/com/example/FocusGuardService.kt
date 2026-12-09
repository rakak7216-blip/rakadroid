package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.data.FocusShieldRepository
import com.example.data.NightShieldScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FocusGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private lateinit var repository: FocusShieldRepository

    private var windowManager: WindowManager? = null
    private var activeOverlayView: View? = null
    private var lastTriggerMs: Long = 0L
    private var lastDnsEnforceMs: Long = 0L
    private var wasStudyTimerActive: Boolean = false
    private var wasSocialPassActive: Boolean = false

    override fun onCreate() {
        super.onCreate()
        repository = FocusShieldRepository(applicationContext)
        windowManager = runCatching {
            getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        }.getOrNull()
        ensureSilentNotificationChannel()
        startForegroundSafely(buildSilentNotification("Dual-Engine Quit Addiction Shield active"))
        _isRunning.value = true
        startMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val state = repository.loadState()
            if (System.currentTimeMillis() < state.strictLockUntilMs ||
                state.challengeRemainingMs > 0L ||
                state.remainingLockMs > 0L
            ) {
                startForegroundSafely(
                    buildSilentNotification("Strict Mode Active: Protected until streak ends"),
                )
                return START_STICKY
            }
            stopSelfSafely()
            return START_NOT_STICKY
        }
        startForegroundSafely(buildStatusSummaryNotification())
        return START_STICKY
    }

    override fun onDestroy() {
        removeOverlaySafely()
        monitorJob?.cancel()
        serviceScope.cancel()
        _isRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundSafely(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopSelfSafely() {
        _isRunning.value = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            stopSelf()
        }
    }

    private fun startMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                var sleepMs = 1_400L
                try {
                    val prefs = applicationContext.getSharedPreferences(
                        RakaDeviceAdminReceiver.PREFS_NAME,
                        Context.MODE_PRIVATE,
                    )
                    val isRooted = prefs.getBoolean("persisted_is_rooted", false)
                    val state = repository.loadState()
                    val now = System.currentTimeMillis()
                    val strictLockActive = now < state.strictLockUntilMs ||
                        state.remainingLockMs > 0L ||
                        state.challengeRemainingMs > 0L
                    val studyActive = state.focusSessionEndMs > now
                    val isSocialPassActive = state.socialPassUntilMs > now
                    val passJustExpired = wasSocialPassActive && !isSocialPassActive
                    wasSocialPassActive = isSocialPassActive

                    if (passJustExpired) {
                        repository.clearSocialPassIfExpired()
                        lastTriggerMs = 0L
                        if (isRooted) {
                            repository.relockSocialAppsAfterPassWithRoot(
                                blockedPackages = state.blockedPackages,
                                resuspend = studyActive,
                                forceStopSocial = studyActive || state.socialLimiterEnabled || state.challengeRemainingMs > 0L,
                            )
                        }
                    }

                    // Auto-restore suspended packages only when Study Timer ends (and no Strict Challenge locks them)
                    if (wasStudyTimerActive && !studyActive && isRooted && state.blockedPackages.isNotEmpty() && state.challengeRemainingMs <= 0L) {
                        repository.suspendSelectedAppsWithRoot(state.blockedPackages, suspend = false)
                        repository.startFocusSession(0)
                    }
                    wasStudyTimerActive = studyActive

                    // Root Watchdog: Keep AdGuard Family DNS & pm set-uninstall-blocked enforced even during 5-min social pass
                    val enforceDns = state.challengeRemainingMs > 0L ||
                        (state.nightShieldScheduleEnabled && NightShieldScheduler.isWithinNightWindowNow())
                    if (isRooted && (enforceDns || strictLockActive) && (now - lastDnsEnforceMs > 60_000L)) {
                        lastDnsEnforceMs = now
                        if (enforceDns) {
                            repository.applyFamilyDnsWithRoot()
                        }
                        if (strictLockActive && !state.isUninstallBlockedRoot) {
                            repository.setUninstallBlockedWithRoot(true)
                        }
                    }

                    // Auto-release root uninstall block only when strictLockUntilMs expires
                    if (isRooted && !strictLockActive && state.isUninstallBlockedRoot) {
                        repository.setUninstallBlockedWithRoot(false)
                    }

                    // Foreground inspection (Anti-Tamper, Study Timer Fallback, 5-Min Social Kill)
                    if (state.hasUsageStatsPermission) {
                        val fg = repository.getForegroundEventInfo()
                        if (fg != null) {
                            val (fgPkg, fgClass) = fg
                            if (fgPkg != packageName) {
                                evaluateForegroundPolicy(
                                    fgPkg = fgPkg,
                                    fgClass = fgClass,
                                    isRooted = isRooted,
                                    strictLockActive = strictLockActive,
                                    studyActive = studyActive,
                                    isSocialPassActive = isSocialPassActive,
                                    passJustExpired = passJustExpired,
                                    blockedPackages = state.blockedPackages,
                                    socialLimiterEnabled = state.socialLimiterEnabled,
                                    socialUsageTodayMs = state.socialUsageTodayMs,
                                )
                            }
                        }
                    }

                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildStatusSummaryNotification())

                    if (isSocialPassActive) {
                        sleepMs = (state.socialPassUntilMs - System.currentTimeMillis()).coerceIn(250L, 1_000L)
                    }
                } catch (_: Throwable) {
                    // Keep monitor loop resilient
                }
                delay(sleepMs)
            }
        }
    }

    private suspend fun evaluateForegroundPolicy(
        fgPkg: String,
        fgClass: String,
        isRooted: Boolean,
        strictLockActive: Boolean,
        studyActive: Boolean,
        isSocialPassActive: Boolean,
        passJustExpired: Boolean,
        blockedPackages: Set<String>,
        socialLimiterEnabled: Boolean,
        socialUsageTodayMs: Long,
    ) {
        val now = System.currentTimeMillis()
        if (!passJustExpired && now - lastTriggerMs < 2_200L) return

        // 1. Multi-Vector Anti-Uninstall & Anti-Tamper Guard (Always Active — NEVER paused by Pushup Pass)
        if (strictLockActive) {
            val lowerClass = fgClass.lowercase()
            val isPackageInstaller = fgPkg == "com.android.packageinstaller" ||
                fgPkg == "com.google.android.packageinstaller"
            val isSettingsTamper = fgPkg == "com.android.settings" && (
                lowerClass.contains("installedappdetails") ||
                    lowerClass.contains("manageapplications") ||
                    lowerClass.contains("deviceadmin") ||
                    lowerClass.contains("appinfo") ||
                    lowerClass.contains("accessibility")
                )
            val isPlayStoreTamper = fgPkg == "com.android.vending" && (
                lowerClass.contains("uninstall") ||
                    lowerClass.contains("appinfo") ||
                    lowerClass.contains("inlineappinstall")
                )

            if (isPackageInstaller || isSettingsTamper || isPlayStoreTamper) {
                lastTriggerMs = now
                triggerShieldBlocker(
                    title = "Strict Mode Active: Locked until streak ends",
                    detail = "Uninstall, Deactivate Device Admin, and Force Stop screens are locked by RakaDroid Anti-Uninstall Protection.",
                    interceptedPkg = "$fgPkg ($fgClass)",
                )
                return
            }
        }

        val isSocialPackage = fgPkg in FocusShieldRepository.SOCIAL_MEDIA_PACKAGES

        // 2. Study Timer Distracting App Shield (temporarily bypass ONLY social apps during valid 5-Min Pass)
        if (studyActive && fgPkg in blockedPackages && !(isSocialPassActive && isSocialPackage)) {
            lastTriggerMs = now
            if (isRooted) {
                runCatching {
                    ProcessBuilder("su", "-c", "am force-stop $fgPkg").start()
                }
            }
            triggerShieldBlocker(
                title = if (passJustExpired && isSocialPackage) {
                    "5-Min Pushup Pass Expired — Social Re-Locked"
                } else {
                    "Study Focus Lock Active"
                },
                detail = "Distracting app blocked until your RakaDroid Deep Study Timer finishes.",
                interceptedPkg = fgPkg,
            )
            return
        }

        // 3. 5-Minute Daily Social & Reels Kill (paused ONLY while 5-Min Pushup Pass is active)
        if (!isSocialPassActive &&
            socialLimiterEnabled &&
            isSocialPackage &&
            (passJustExpired || socialUsageTodayMs >= FocusShieldRepository.SOCIAL_DAILY_LIMIT_MS)
        ) {
            lastTriggerMs = now
            if (isRooted) {
                runCatching {
                    ProcessBuilder("su", "-c", "am force-stop $fgPkg").start()
                }
            }
            triggerShieldBlocker(
                title = if (passJustExpired) {
                    "5-Min Pushup Pass Expired — Social & Reels Re-Locked"
                } else {
                    "5-Min Social & Reels Limit Reached"
                },
                detail = if (isRooted) {
                    "Terminated via Root (am force-stop). Social & Reels protection automatically re-engaged."
                } else {
                    "5-minute Pushup Pass ended or daily quota reached. Quit Addiction Shield active."
                },
                interceptedPkg = fgPkg,
            )
        }
    }

    private suspend fun triggerShieldBlocker(
        title: String,
        detail: String,
        interceptedPkg: String,
    ) {
        val canOverlay = runCatching { Settings.canDrawOverlays(this@FocusGuardService) }.getOrDefault(false)
        if (canOverlay && windowManager != null) {
            showOverlayShield(title, detail, interceptedPkg)
        } else {
            StrictShieldOverlayActivity.launch(
                context = applicationContext,
                title = title,
                detail = detail,
                interceptedPackage = interceptedPkg,
            )
        }
    }

    private suspend fun showOverlayShield(
        title: String,
        detail: String,
        interceptedPkg: String,
    ) = withContext(Dispatchers.Main) {
        runCatching {
            removeOverlayOnMain()

            val container = LinearLayout(this@FocusGuardService).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#EB000000"))
                setPadding(dp(24), dp(24), dp(24), dp(24))
            }

            val card = LinearLayout(this@FocusGuardService).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(22), dp(24), dp(22), dp(22))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#121418"))
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(2), Color.parseColor("#FF5252"))
                }
            }

            val titleTv = TextView(this@FocusGuardService).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
            }
            val detailTv = TextView(this@FocusGuardService).apply {
                text = "$detail\n\nTarget: $interceptedPkg"
                setTextColor(Color.parseColor("#B0BEC5"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(18))
            }
            val homeBtn = Button(this@FocusGuardService).apply {
                text = "Return to Home Screen"
                setTextColor(Color.BLACK)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#00E676"))
                    cornerRadius = dp(14).toFloat()
                }
                setPadding(dp(18), dp(12), dp(18), dp(12))
                setOnClickListener {
                    removeOverlayOnMain()
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            },
                        )
                    }
                }
            }

            card.addView(titleTv)
            card.addView(detailTv)
            card.addView(homeBtn)
            container.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )

            windowManager?.addView(container, params)
            activeOverlayView = container
        }
    }

    private fun removeOverlaySafely() {
        serviceScope.launch(Dispatchers.Main) {
            removeOverlayOnMain()
        }
    }

    private fun removeOverlayOnMain() {
        runCatching {
            activeOverlayView?.let { view ->
                windowManager?.removeViewImmediate(view)
            }
            activeOverlayView = null
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }

    private fun ensureSilentNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "RakaDroid Quit Addiction Shield",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Silent persistent protection for Detox Streak, Study Lock & Night Shield"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildStatusSummaryNotification(): Notification {
        val state = repository.loadState()
        val now = System.currentTimeMillis()
        val isRooted = getSharedPreferences(RakaDeviceAdminReceiver.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("persisted_is_rooted", false)
        val engineTag = if (isRooted) "ENGINE: ROOT" else "ENGINE: NORMAL"

        val statusPart = when {
            state.socialPassUntilMs > now -> {
                val remSec = ((state.socialPassUntilMs - now) / 1_000L).coerceAtLeast(0L)
                val mm = remSec / 60L
                val ss = remSec % 60L
                String.format("5-Min Social Pass (%02d:%02d left) • Admin & DNS Locked", mm, ss)
            }
            state.challengeRemainingMs > 0L ->
                "Day ${state.challengeCurrentDay} of ${state.challengeDaysTarget} • Addiction Shield Active"
            state.focusSessionEndMs > now ->
                "Deep Study Lock Active"
            state.nightShieldScheduleEnabled && NightShieldScheduler.isWithinNightWindowNow() ->
                "11 PM Night-Shield & Family DNS Active"
            state.remainingLockMs > 0L ->
                "24h Anti-Uninstall Lock Active"
            else -> "Instagram • FB • TikTok • YT Guard Armed"
        }

        return buildSilentNotification("$engineTag • $statusPart")
    }

    private fun buildSilentNotification(contentText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("RakaDroid Quit Addiction")
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "rakadroid_focus_guard_channel"
        private const val NOTIFICATION_ID = 7041
        private const val ACTION_STOP = "com.example.action.STOP_FOCUS_GUARD"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, FocusGuardService::class.java)
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun stopIfUnlocked(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, FocusGuardService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            }
        }
    }
}
