package com.example.ui

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.RakaDeviceAdminReceiver
import com.example.data.FocusDomainCheckResult
import com.example.data.FocusShieldRepository
import com.example.data.FocusShieldState
import com.example.data.InstalledAppInfo
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusShieldScreen(
    isRooted: Boolean,
    focusState: FocusShieldState,
    installedApps: List<InstalledAppInfo>,
    domainCheckInput: String,
    domainCheckResult: FocusDomainCheckResult?,
    onRefreshFocusState: () -> Unit,
    onDeactivateAdmin: () -> Unit,
    onStartStrictChallenge: (Int) -> Unit,
    onCompleteStrictChallenge: () -> Unit,
    onToggleNightShield: (Boolean) -> Unit,
    onApplyFamilyDnsRoot: () -> Unit,
    onToggleSocialLimiter: (Boolean) -> Unit,
    onStartBackgroundGuard: () -> Unit,
    onToggleShortsBlocker: (Boolean) -> Unit,
    onToggleAdultBlocker: (Boolean) -> Unit,
    onApplyRootHostsBlocker: () -> Unit,
    onDomainCheckInputChange: (String) -> Unit,
    onCheckDomain: () -> Unit,
    onStartFocusTimer: (Int) -> Unit,
    onToggleBlockedPackage: (String) -> Unit,
    onSelectAllBig4Targets: () -> Unit,
    onForceStopSelectedRoot: () -> Unit,
    onToggleRootUninstallBlock: (Boolean) -> Unit,
    onSuspendSelectedAppsRoot: (Boolean) -> Unit,
    buildActivateAdminIntent: () -> Intent,
    onOpenPushupChallenge: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val statusColors = LocalStatusColors.current

    var appFilterQuery by remember { mutableStateOf("") }
    var permissionGuideExpanded by rememberSaveable { mutableStateOf(true) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var wasPassActiveInUi by remember(focusState.socialPassUntilMs) {
        mutableStateOf(focusState.socialPassUntilMs > System.currentTimeMillis())
    }

    LaunchedEffect(
        focusState.isDeviceAdminActive,
        focusState.adminLockStartMs,
        focusState.focusSessionEndMs,
        focusState.challengeStartMs,
        focusState.socialPassUntilMs,
    ) {
        while (true) {
            val currentMs = System.currentTimeMillis()
            nowMs = currentMs
            if (wasPassActiveInUi && focusState.socialPassUntilMs in 1..currentMs) {
                wasPassActiveInUi = false
                onRefreshFocusState()
            }
            delay(1_000L)
        }
    }

    val settingsReturnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onRefreshFocusState()
    }

    val liveRemainingLockMs = if (focusState.isDeviceAdminActive && focusState.adminLockStartMs > 0L) {
        (RakaDeviceAdminReceiver.LOCK_DURATION_MS - (nowMs - focusState.adminLockStartMs))
            .coerceAtLeast(0L)
    } else {
        0L
    }
    val isAdminLockActive = focusState.isDeviceAdminActive && liveRemainingLockMs > 0L

    val liveChallengeRemainingMs = if (focusState.challengeDaysTarget > 0 && focusState.challengeStartMs > 0L) {
        ((focusState.challengeDaysTarget * RakaDeviceAdminReceiver.LOCK_DURATION_MS) -
            (nowMs - focusState.challengeStartMs)).coerceAtLeast(0L)
    } else {
        0L
    }
    val isChallengeActive = focusState.challengeDaysTarget > 0 && liveChallengeRemainingMs > 0L
    val liveChallengeDay = if (focusState.challengeDaysTarget > 0 && focusState.challengeStartMs > 0L) {
        val elapsedDays = ((nowMs - focusState.challengeStartMs).coerceAtLeast(0L) /
            RakaDeviceAdminReceiver.LOCK_DURATION_MS).toInt()
        (elapsedDays + 1).coerceIn(1, focusState.challengeDaysTarget)
    } else {
        0
    }
    val isAnyStrictLockActive = isAdminLockActive || isChallengeActive || (nowMs < focusState.strictLockUntilMs)

    val liveFocusRemainingMs = if (focusState.focusSessionEndMs > nowMs) {
        focusState.focusSessionEndMs - nowMs
    } else {
        0L
    }

    val liveSocialPassRemainingMs = if (focusState.socialPassUntilMs > nowMs) {
        focusState.socialPassUntilMs - nowMs
    } else {
        0L
    }
    val isSocialPassActive = liveSocialPassRemainingMs > 0L

    val filteredApps = remember(installedApps, appFilterQuery) {
        val q = appFilterQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Animated 'Quit Addiction' Hero Header & Glowing Streak Shield
            item(key = "quit_addiction_hero_header") {
                QuitAddictionStreakHeroCard(
                    isRooted = isRooted,
                    isChallengeActive = isChallengeActive,
                    challengeCurrentDay = liveChallengeDay,
                    challengeTargetDays = focusState.challengeDaysTarget,
                    challengeRemainingMs = liveChallengeRemainingMs,
                    studyRemainingMs = liveFocusRemainingMs,
                    isAnyStrictLockActive = isAnyStrictLockActive,
                )
            }

            // 1B. Unbreakable Streak Settings Lock Banner + AI Camera Pushup 5-Min Pass Card
            item(key = "pushup_social_pass_card") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimatedVisibility(visible = isChallengeActive) {
                        GlassSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            accentBorder = statusColors.warning,
                            modifier = Modifier.testTag("streak_settings_locked_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = statusColors.warning,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Streak Settings Locked (Day $liveChallengeDay of ${focusState.challengeDaysTarget})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Porn Blocker, Night Shield, Device Admin & App Lock toggles are permanently disabled until your streak ends.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }
                        }
                    }

                    val passAccent = if (isSocialPassActive) statusColors.rooted else MaterialTheme.colorScheme.secondary
                    GlassSurfaceCard(
                        shape = RoundedCornerShape(20.dp),
                        accentBorder = passAccent.copy(alpha = 0.85f),
                        modifier = Modifier.testTag("pushup_social_pass_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(spring())
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = passAccent.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.FitnessCenter,
                                            contentDescription = null,
                                            tint = passAccent,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isSocialPassActive) {
                                            "5-Min Social & Reels Pass Active"
                                        } else {
                                            "AI Pushup Break Challenge"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = if (isSocialPassActive) {
                                            "Social/Reels unblocked for ${formatDurationMmSs(liveSocialPassRemainingMs)} • Admin, Adult DNS & Settings remain LOCKED."
                                        } else {
                                            "Only pauses Social/Reels for 5 mins. Uninstall Lock, Adult DNS & Streak Settings stay 100% LOCKED."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSocialPassActive) statusColors.rooted else Color(0xFFB0BEC5),
                                    )
                                }
                            }

                            if (isSocialPassActive) {
                                LinearProgressIndicator(
                                    progress = {
                                        (liveSocialPassRemainingMs.toFloat() / FocusShieldRepository.SOCIAL_PASS_DURATION_MS.toFloat())
                                            .coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(CircleShape),
                                    color = statusColors.rooted,
                                    trackColor = Color(0xFF1E242E),
                                )
                            }

                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenPushupChallenge()
                                },
                                enabled = !isSocialPassActive,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pushup_pass_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FitnessCenter,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isSocialPassActive) {
                                        "Social Pass Active (${formatDurationMmSs(liveSocialPassRemainingMs)} left)"
                                    } else {
                                        "Need a Break? Do 5 Pushups for 5-Min Pass"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Interactive Expandable 'Setup Required Permissions' Guide Card
            item(key = "setup_permissions_guide_card") {
                val grantedCount = listOf(
                    focusState.hasUsageStatsPermission,
                    focusState.isDeviceAdminActive,
                    focusState.hasOverlayPermission,
                    focusState.isIgnoringBatteryOptimizations,
                ).count { it }
                val guideAccent = if (grantedCount == 4) statusColors.rooted else statusColors.warning

                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = guideAccent.copy(alpha = 0.7f),
                    modifier = Modifier.testTag("setup_permissions_guide_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(spring())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { permissionGuideExpanded = !permissionGuideExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Setup Required Permissions",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = "$grantedCount / 4 Shields Armed • Tap items to grant",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (grantedCount == 4) statusColors.rooted else statusColors.warning,
                                )
                            }
                            IconButton(onClick = { permissionGuideExpanded = !permissionGuideExpanded }) {
                                Icon(
                                    imageVector = if (permissionGuideExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = "Toggle permissions guide",
                                    tint = Color.White,
                                )
                            }
                        }

                        AnimatedVisibility(visible = permissionGuideExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                PermissionStepRow(
                                    stepNumber = 1,
                                    title = "Usage & Foreground Monitor",
                                    description = "Tracks screen time, 5-min IG/FB/TikTok/YT limit & prevents Settings/Play Store uninstall tampering.",
                                    granted = focusState.hasUsageStatsPermission,
                                    icon = Icons.Filled.PhoneAndroid,
                                    onTapEnable = {
                                        runCatching {
                                            settingsReturnLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                        }.onFailure {
                                            onShowMessage("Open Android Settings > Usage Access for RakaDroid.")
                                        }
                                    },
                                )
                                PermissionStepRow(
                                    stepNumber = 2,
                                    title = "Device Admin Lock",
                                    description = "Locks app uninstallation for 24h or until your 7/10/21/30-day streak finishes.",
                                    granted = focusState.isDeviceAdminActive,
                                    icon = Icons.Filled.AdminPanelSettings,
                                    onTapEnable = {
                                        runCatching {
                                            settingsReturnLauncher.launch(buildActivateAdminIntent())
                                        }.onFailure {
                                            onShowMessage("Device Admin screen unavailable.")
                                        }
                                    },
                                )
                                PermissionStepRow(
                                    stepNumber = 3,
                                    title = "Display Over Apps",
                                    description = "Shows full-screen Study Lock, 5-min social kill & anti-tamper lock alerts.",
                                    granted = focusState.hasOverlayPermission,
                                    icon = Icons.Filled.Security,
                                    onTapEnable = {
                                        runCatching {
                                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}"),
                                                )
                                            } else {
                                                Intent(Settings.ACTION_SETTINGS)
                                            }
                                            settingsReturnLauncher.launch(intent)
                                        }.onFailure {
                                            onShowMessage("Overlay settings unavailable.")
                                        }
                                    },
                                )
                                PermissionStepRow(
                                    stepNumber = 4,
                                    title = "Battery Optimization Exemption",
                                    description = "Keeps 11:00 PM Night-Shield & ForegroundGuardService alive without Doze killing it.",
                                    granted = focusState.isIgnoringBatteryOptimizations,
                                    icon = Icons.Filled.BatteryChargingFull,
                                    onTapEnable = {
                                        runCatching {
                                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            settingsReturnLauncher.launch(intent)
                                        }.onFailure {
                                            onShowMessage("Battery whitelist prompt unavailable.")
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 3. Big 4 Target Platforms Card (Instagram, Facebook, TikTok, YouTube Reels)
            item(key = "big4_targets_card") {
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    modifier = Modifier.testTag("big4_targets_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Target Apps Blocker (Big 4)",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (isRooted) {
                                        "Root Engine: su pm suspend & am force-stop"
                                    } else {
                                        "Normal Engine: Usage Monitor + Overlay Shield"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectAllBig4Targets()
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Arm All 4")
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FocusShieldRepository.QUIT_ADDICTION_TARGETS.forEach { target ->
                                val armed = target.packageName in focusState.blockedPackages
                                FilterChip(
                                    selected = armed,
                                    enabled = !isChallengeActive,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleBlockedPackage(target.packageName)
                                    },
                                    label = {
                                        Text(
                                            text = "${target.displayName} (${target.categoryTag})",
                                            color = if (armed) Color.White else Color(0xFFB0BEC5),
                                        )
                                    },
                                    modifier = Modifier.testTag("target_chip_${target.packageName}"),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSuspendSelectedAppsRoot(true)
                                },
                                enabled = focusState.blockedPackages.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Freeze (su)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onForceStopSelectedRoot()
                                },
                                enabled = focusState.blockedPackages.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Kill (su)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // 4. 7 / 10 / 21 / 30-Day Strict Challenge Controls Card
            item(key = "strict_challenge_card") {
                val challengeAccent = when {
                    isChallengeActive -> statusColors.rooted
                    focusState.challengeDaysTarget > 0 -> statusColors.info
                    else -> MaterialTheme.colorScheme.primary
                }
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = challengeAccent,
                    modifier = Modifier.testTag("strict_challenge_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(spring())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = challengeAccent.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.LocalFireDepartment,
                                            contentDescription = null,
                                            tint = challengeAccent,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "Strict Detox Challenge",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Locked No Porn & No Reels streak (7 / 10 / 21 / 30 Days)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }
                        }

                        if (!isChallengeActive && focusState.challengeDaysTarget == 0) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(7, 10, 21, 30).forEach { days ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onStartStrictChallenge(days)
                                        },
                                        label = {
                                            Text(
                                                text = "$days Days Strict",
                                                color = Color.White,
                                            )
                                        },
                                        modifier = Modifier.testTag("challenge_${days}d_chip"),
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onCompleteStrictChallenge,
                                enabled = !isChallengeActive,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = if (isChallengeActive) Icons.Filled.Lock else Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isChallengeActive) {
                                        "Locked until Day ${focusState.challengeDaysTarget} Finishes"
                                    } else {
                                        "Complete & Unlock Challenge"
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 5. Unbreakable Multi-Vector Anti-Uninstall & Root pm set-uninstall-blocked Card
            item(key = "uninstall_protection_card") {
                val lockAccent = when {
                    isAnyStrictLockActive -> statusColors.rooted
                    focusState.isDeviceAdminActive -> statusColors.info
                    else -> MaterialTheme.colorScheme.primary
                }
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = lockAccent,
                    modifier = Modifier.testTag("focus_admin_lock_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(spring())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = lockAccent.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isAnyStrictLockActive) Icons.Filled.Lock else Icons.Filled.AdminPanelSettings,
                                            contentDescription = null,
                                            tint = lockAccent,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "Anti-Uninstall & Force-Stop Shield",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Guards Settings, PackageInstaller & Play Store + Root pm uninstall block",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }
                            Surface(
                                color = lockAccent.copy(alpha = 0.18f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, lockAccent),
                            ) {
                                Text(
                                    text = if (isAnyStrictLockActive) "LOCKED" else if (focusState.isDeviceAdminActive) "ARMED" else "OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = lockAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        if (focusState.isDeviceAdminActive || focusState.strictLockUntilMs > nowMs) {
                            val lockRemain = maxOf(
                                liveRemainingLockMs,
                                liveChallengeRemainingMs,
                                (focusState.strictLockUntilMs - nowMs).coerceAtLeast(0L),
                            )
                            Surface(
                                color = statusColors.codeBackground,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, lockAccent.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = if (lockRemain > 0L) {
                                            "strict_lock_until: ${formatDurationDaysHms(lockRemain)} remaining"
                                        } else {
                                            "Strict lock complete. Deactivation unlocked."
                                        },
                                        style = MonoCodeTextStyle,
                                        fontWeight = FontWeight.Bold,
                                        color = if (lockRemain > 0L) statusColors.rooted else statusColors.info,
                                    )
                                    Text(
                                        text = "Root Uninstall Block: ${if (focusState.isUninstallBlockedRoot) "ON (pm set-uninstall-blocked)" else "Standby"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (!focusState.isDeviceAdminActive) {
                                        runCatching {
                                            settingsReturnLauncher.launch(buildActivateAdminIntent())
                                        }.onFailure {
                                            onShowMessage("Device Admin screen unavailable on this ROM.")
                                        }
                                    } else {
                                        onRefreshFocusState()
                                        onShowMessage("Device Admin Uninstall Protection is already active.")
                                    }
                                },
                                enabled = !focusState.isDeviceAdminActive,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("activate_device_admin_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enable 24h Lock")
                            }

                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDeactivateAdmin()
                                },
                                enabled = focusState.isDeviceAdminActive && !isAnyStrictLockActive,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (!isAnyStrictLockActive && focusState.isDeviceAdminActive) {
                                        statusColors.warning
                                    } else {
                                        Color(0xFFB0BEC5)
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("deactivate_device_admin_button"),
                            ) {
                                Icon(
                                    imageVector = if (isAnyStrictLockActive) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isAnyStrictLockActive) "Strict Locked" else "Deactivate",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onStartBackgroundGuard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (focusState.isBackgroundGuardRunning) "Guard Active" else "Arm Guard",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    onToggleRootUninstallBlock(!focusState.isUninstallBlockedRoot)
                                },
                                enabled = !(isChallengeActive && focusState.isUninstallBlockedRoot),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    when {
                                        isChallengeActive && focusState.isUninstallBlockedRoot -> "Streak Locked"
                                        focusState.isUninstallBlockedRoot -> "Release Root Lock"
                                        else -> "Root Lock Pkg"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 6. 11:00 PM Auto Night-Shield & Auto Family DNS
            item(key = "night_shield_dns_card") {
                val nightAccent = if (focusState.isNightWindowActiveNow) {
                    statusColors.rooted
                } else {
                    MaterialTheme.colorScheme.secondary
                }
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = if (focusState.nightShieldScheduleEnabled) nightAccent else null,
                    modifier = Modifier.testTag("night_shield_dns_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = nightAccent.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.NightsStay,
                                            contentDescription = null,
                                            tint = nightAccent,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "11:00 PM Auto Night-Shield & DNS",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = if (focusState.isNightWindowActiveNow) {
                                            "Night Window ACTIVE (11:00 PM – 6:00 AM)"
                                        } else {
                                            "Daily AlarmManager 11:00 PM – 6:00 AM + AdGuard Family DNS"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }
                            Switch(
                                checked = focusState.nightShieldScheduleEnabled,
                                onCheckedChange = onToggleNightShield,
                                enabled = !isChallengeActive,
                                modifier = Modifier.testTag("night_shield_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Auto Family DNS (${FocusShieldRepository.ADGUARD_FAMILY_DNS})",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                            RootRequiredBadge(isRooted = isRooted)
                        }

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onApplyFamilyDnsRoot()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apply_family_dns_root_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Dns,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Lock Private DNS: family.adguard-dns.com (su)")
                        }

                        Surface(
                            color = statusColors.codeBackground,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    clipboard.setText(AnnotatedString(FocusShieldRepository.ADGUARD_FAMILY_DNS))
                                    onShowMessage("Copied ${FocusShieldRepository.ADGUARD_FAMILY_DNS} — paste in Settings > Private DNS")
                                    runCatching {
                                        settingsReturnLauncher.launch(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Normal Engine Adult DNS Setup",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Tap to copy: ${FocusShieldRepository.ADGUARD_FAMILY_DNS}",
                                        style = MonoCodeTextStyle,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy DNS hostname",
                                    tint = Color(0xFFB0BEC5),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 7. Study Lock (15m / 30m / 1h), 5-Min Social Limiter & Hosts/URL Filter
            item(key = "focus_guard_card") {
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = if (liveFocusRemainingMs > 0L) statusColors.rooted else null,
                    modifier = Modifier.testTag("focus_shield_controls_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Deep Study Lock & Domain Blocker",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = "15m / 30m / 1h lock + 5-min IG/FB/TikTok/YT cap + /system/etc/hosts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                        }

                        Surface(
                            color = statusColors.codeBackground,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = if (liveFocusRemainingMs > 0L) {
                                            "Deep Study Lock Active: ${formatDurationHms(liveFocusRemainingMs)}"
                                        } else {
                                            "Deep Study Lock (15m / 30m / 1h)"
                                        },
                                        style = MonoCodeTextStyle,
                                        color = if (liveFocusRemainingMs > 0L) statusColors.rooted else Color.White,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { onStartFocusTimer(15) },
                                        label = { Text("15m Sprint", color = Color.White) },
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { onStartFocusTimer(30) },
                                        label = { Text("30m Study", color = Color.White) },
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { onStartFocusTimer(60) },
                                        label = { Text("1h Deep Lock", color = Color.White) },
                                    )
                                    if (liveFocusRemainingMs > 0L) {
                                        FilterChip(
                                            selected = true,
                                            enabled = !isChallengeActive,
                                            onClick = { onStartFocusTimer(0) },
                                            label = { Text(if (isChallengeActive) "Locked (Streak)" else "Stop Lock") },
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "5-Min Social & Reels Kill",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (isChallengeActive) {
                                        "LOCKED by Strict Streak • Usage: ${formatShortHm(focusState.socialUsageTodayMs)}"
                                    } else {
                                        "Today's social usage: ${formatShortHm(focusState.socialUsageTodayMs)} / 5m cap"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            Switch(
                                checked = focusState.socialLimiterEnabled,
                                onCheckedChange = onToggleSocialLimiter,
                                enabled = !isChallengeActive,
                                modifier = Modifier.testTag("social_limiter_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Short-Form Reels & Shorts Guard",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (isChallengeActive) {
                                        "LOCKED by Strict Streak • TikTok / IG / FB / YT Shorts blocked"
                                    } else {
                                        "Blocks TikTok domains & IG/FB/YouTube Shorts URLs"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            Switch(
                                checked = focusState.shortsBlockerEnabled,
                                onCheckedChange = onToggleShortsBlocker,
                                enabled = !isChallengeActive,
                                modifier = Modifier.testTag("shorts_blocker_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Adult / Porn Domain Blocker",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (isChallengeActive) {
                                        "LOCKED by Strict Streak • Hosts & Adult DNS enforced"
                                    } else {
                                        "Blocks adult domains via /system/etc/hosts (Root) & URL guard"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            Switch(
                                checked = focusState.adultBlockerEnabled,
                                onCheckedChange = onToggleAdultBlocker,
                                enabled = !isChallengeActive,
                                modifier = Modifier.testTag("adult_blocker_switch"),
                            )
                        }

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onApplyRootHostsBlocker()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apply_hosts_blocker_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Block,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (focusState.adultBlockerEnabled || focusState.shortsBlockerEnabled) {
                                    "Inject Blocklist into /system/etc/hosts (su)"
                                } else {
                                    "Clear RakaDroid /system/etc/hosts Rules (su)"
                                },
                            )
                        }

                        OutlinedTextField(
                            value = domainCheckInput,
                            onValueChange = onDomainCheckInputChange,
                            placeholder = {
                                Text("Test URL or domain (e.g. youtube.com/shorts or example.com)…")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = highContrastTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedButton(
                            onClick = onCheckDomain,
                            enabled = domainCheckInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Verify URL Against Quit Addiction Rules")
                        }

                        if (domainCheckResult != null) {
                            val resColor = if (domainCheckResult.isBlocked) {
                                statusColors.warning
                            } else {
                                statusColors.rooted
                            }
                            Surface(
                                color = resColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, resColor),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (domainCheckResult.isBlocked) {
                                            Icons.Filled.Warning
                                        } else {
                                            Icons.Filled.CheckCircle
                                        },
                                        contentDescription = null,
                                        tint = resColor,
                                    )
                                    Column {
                                        Text(
                                            text = domainCheckResult.normalizedHost.ifBlank { domainCheckResult.inputUrl },
                                            style = MonoCodeTextStyle,
                                            fontWeight = FontWeight.Bold,
                                            color = resColor,
                                        )
                                        Text(
                                            text = domainCheckResult.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 8. Today's Screen Time Card (UsageStatsManager)
            item(key = "screen_time_today_card") {
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("screen_time_today_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Today's Screen Time",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (focusState.hasUsageStatsPermission) {
                                        "Total active usage: ${formatShortHm(focusState.totalScreenTimeTodayMs)}"
                                    } else {
                                        "Grant Usage Access to display live screen time & top apps"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (focusState.hasUsageStatsPermission) {
                                        onRefreshFocusState()
                                    } else {
                                        runCatching {
                                            settingsReturnLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(if (focusState.hasUsageStatsPermission) "Refresh" else "Grant")
                            }
                        }

                        if (focusState.hasUsageStatsPermission && focusState.topUsedAppsToday.isNotEmpty()) {
                            focusState.topUsedAppsToday.take(5).forEach { stat ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stat.appName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = formatShortHm(stat.totalForegroundMs),
                                        style = MonoCodeTextStyle,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 9. Custom App Selector List
            item(key = "app_blocker_header") {
                GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom App Lock List",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = "${focusState.blockedPackages.size} app(s) selected for Study Lock & Freeze",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB0BEC5),
                                )
                            }
                            OutlinedButton(
                                onClick = { onSuspendSelectedAppsRoot(false) },
                                enabled = focusState.blockedPackages.isNotEmpty() && !isChallengeActive,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(if (isChallengeActive) "Locked" else "Unfreeze (su)")
                            }
                        }

                        OutlinedTextField(
                            value = appFilterQuery,
                            onValueChange = { appFilterQuery = it },
                            placeholder = { Text("Search any installed app to lock…") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingIcon = {
                                if (appFilterQuery.isNotEmpty()) {
                                    IconButton(onClick = { appFilterQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = highContrastTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            items(items = filteredApps.take(40), key = { "focus_${it.packageName}" }) { app ->
                val isSelected = app.packageName in focusState.blockedPackages
                GlassSurfaceCard(
                    shape = RoundedCornerShape(16.dp),
                    accentBorder = if (isSelected) statusColors.warning else null,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isChallengeActive) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleBlockedPackage(app.packageName)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (app.icon != null) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.appName,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Android,
                                contentDescription = app.appName,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = app.packageName,
                                style = MonoCodeTextStyle,
                                color = Color(0xFFB0BEC5),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Checkbox(
                            checked = isSelected,
                            enabled = !isChallengeActive,
                            onCheckedChange = { onToggleBlockedPackage(app.packageName) },
                        )
                    }
                }
            }

            item(key = "focus_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun QuitAddictionStreakHeroCard(
    isRooted: Boolean,
    isChallengeActive: Boolean,
    challengeCurrentDay: Int,
    challengeTargetDays: Int,
    challengeRemainingMs: Long,
    studyRemainingMs: Long,
    isAnyStrictLockActive: Boolean,
) {
    val statusColors = LocalStatusColors.current
    val shieldColor = when {
        isChallengeActive || isAnyStrictLockActive -> statusColors.rooted
        studyRemainingMs > 0L -> statusColors.info
        else -> MaterialTheme.colorScheme.primary
    }

    val infiniteTransition = rememberInfiniteTransition(label = "streak_shield_pulse")
    val ringPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring_pulse",
    )
    val shieldScale by animateFloatAsState(
        targetValue = if (isChallengeActive || studyRemainingMs > 0L) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "shield_scale",
    )

    GlassSurfaceCard(
        shape = RoundedCornerShape(22.dp),
        accentBorder = shieldColor,
        modifier = Modifier
            .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = shieldColor, spotColor = shieldColor)
            .testTag("quit_addiction_hero_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .scale(shieldScale),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        drawCircle(
                            color = shieldColor.copy(alpha = (1f - ringPulse) * 0.6f),
                            radius = r * (0.45f + 0.55f * ringPulse),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                    Surface(
                        color = shieldColor.copy(alpha = 0.2f),
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, shieldColor),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = shieldColor,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isChallengeActive) {
                            "Day $challengeCurrentDay of $challengeTargetDays • Addiction Shield Active"
                        } else if (studyRemainingMs > 0L) {
                            "Deep Study Lock Active"
                        } else {
                            "Quit Addiction Shield"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = if (isRooted) {
                            "Root Engine Active • OS-level pm suspend & force-stop ready"
                        } else {
                            "Normal Engine Active • UsageStats & Overlay Shield ready"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB0BEC5),
                    )
                }
            }

            if (isChallengeActive && challengeTargetDays > 0) {
                val totalMs = challengeTargetDays * RakaDeviceAdminReceiver.LOCK_DURATION_MS
                val elapsed = (totalMs - challengeRemainingMs).coerceAtLeast(0L)
                val pct = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { pct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = shieldColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                Text(
                    text = "Remaining Streak Lock: ${formatDurationDaysHms(challengeRemainingMs)}",
                    style = MonoCodeTextStyle,
                    color = shieldColor,
                )
            } else if (studyRemainingMs > 0L) {
                Text(
                    text = "Study Lock Countdown: ${formatDurationHms(studyRemainingMs)}",
                    style = MonoCodeTextStyle,
                    color = shieldColor,
                )
            }
        }
    }
}

@Composable
private fun PermissionStepRow(
    stepNumber: Int,
    title: String,
    description: String,
    granted: Boolean,
    icon: ImageVector,
    onTapEnable: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val accent = if (granted) statusColors.rooted else statusColors.warning

    Surface(
        color = statusColors.codeBackground,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onTapEnable() },
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = accent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$stepNumber. $title",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB0BEC5),
                )
            }
            Surface(
                color = accent.copy(alpha = 0.18f),
                shape = CircleShape,
                border = BorderStroke(1.dp, accent),
            ) {
                Text(
                    text = if (granted) "Granted" else "Tap to Enable",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

private fun formatDurationMmSs(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d", m, s)
}

private fun formatDurationHms(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d:%02d", h, m, s)
}

private fun formatDurationDaysHms(ms: Long): String {
    val days = ms / 86_400_000L
    val rem = ms % 86_400_000L
    return if (days > 0L) {
        "${days}d ${formatDurationHms(rem)}"
    } else {
        formatDurationHms(rem)
    }
}

private fun formatShortHm(ms: Long): String {
    val mins = (ms / 60_000L).coerceAtLeast(0L)
    val h = mins / 60L
    val m = mins % 60L
    return if (h > 0L) "${h}h ${m}m" else "${m}m"
}
