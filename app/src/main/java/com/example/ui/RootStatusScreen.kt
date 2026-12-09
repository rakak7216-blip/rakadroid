package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CameraSensorSpec
import com.example.data.CapabilityAdvice
import com.example.data.DeviceTelemetry
import com.example.data.PowerAction
import com.example.data.RakaModule
import com.example.data.RootCheckUiState
import com.example.data.RootManagerType
import com.example.data.TroubleshooterItem
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle

@Composable
fun RootStatusScreen(
    uiState: RootCheckUiState?,
    showSuperuserBanner: Boolean,
    enabledModules: Set<RakaModule>,
    moduleSummaries: Map<RakaModule, String>,
    troubleshooterQuery: String,
    troubleshooterItems: List<TroubleshooterItem>,
    onDismissSuperuserBanner: () -> Unit,
    onCheckRootClick: () -> Unit,
    onPowerReboot: (PowerAction) -> Unit,
    onNavigateToModule: (RakaModule) -> Unit,
    onTroubleshooterQueryChange: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isChecking = uiState is RootCheckUiState.Checking
    val telemetry: DeviceTelemetry?
    val advice: CapabilityAdvice?
    val errorBanner: String?

    when (uiState) {
        is RootCheckUiState.Ready -> {
            telemetry = uiState.telemetry
            advice = uiState.advice
            errorBanner = null
        }
        is RootCheckUiState.Checking -> {
            telemetry = uiState.previousTelemetry
            advice = uiState.previousAdvice
            errorBanner = null
        }
        is RootCheckUiState.Error -> {
            telemetry = uiState.fallbackTelemetry
            advice = uiState.fallbackAdvice
            errorBanner = uiState.message
        }
        null -> {
            telemetry = null
            advice = null
            errorBanner = null
        }
    }

    var pendingPowerAction by remember { mutableStateOf<PowerAction?>(null) }
    val haptic = LocalHapticFeedback.current

    if (pendingPowerAction != null) {
        val action = pendingPowerAction!!
        AlertDialog(
            onDismissRequest = { pendingPowerAction = null },
            icon = {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = "Confirm ${action.title}?")
            },
            text = {
                Text(
                    text = "RakaDroid will execute 'su -c ${action.command}'. Save any active work before rebooting.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        pendingPowerAction = null
                        onPowerReboot(action)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = action.title)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPowerAction = null }) {
                    Text(text = "Cancel")
                }
            },
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 640.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "superuser_granted_overlay") {
                AnimatedVisibility(
                    visible = showSuperuserBanner,
                    enter = fadeIn(tween(220)) + scaleIn(
                        initialScale = 0.88f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                    exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f),
                ) {
                    SuperuserActivatedBanner(onDismiss = onDismissSuperuserBanner)
                }
            }

            item(key = "hero_scanner_card") {
                RootScannerHeroCard(
                    telemetry = telemetry,
                    isScanning = isChecking,
                    onScanClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCheckRootClick()
                    },
                )
            }

            item(key = "architect_raka_card") {
                ArchitectRakaCard(onShowMessage = onShowMessage)
            }

            val extraModules = RakaModule.entries.filter {
                it != RakaModule.ROOT_SPECS && it in enabledModules
            }
            if (extraModules.isNotEmpty()) {
                item(key = "dynamic_enabled_modules_section") {
                    DynamicEnabledModulesCard(
                        modules = extraModules,
                        moduleSummaries = moduleSummaries,
                        onOpenModule = onNavigateToModule,
                    )
                }
            }

            if (!errorBanner.isNullOrBlank()) {
                item(key = "error_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = errorBanner,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            if (telemetry != null) {
                item(key = "security_leak_card") {
                    SecurityLeakCard(telemetry = telemetry)
                }

                item(key = "telemetry_grid") {
                    TelemetryCardsSection(
                        telemetry = telemetry,
                        isWide = isWide,
                    )
                }

                if (telemetry.cameraSpecs.isNotEmpty()) {
                    item(key = "camera_specs_card") {
                        CameraHardwareCard(cameras = telemetry.cameraSpecs)
                    }
                }
            }

            item(key = "quick_power_menu") {
                QuickPowerMenuCard(
                    isRooted = telemetry?.isRooted == true,
                    onRequestReboot = { action ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        pendingPowerAction = action
                    },
                )
            }

            if (advice != null) {
                item(key = "capability_advice") {
                    CapabilityAdviceCard(advice = advice)
                }
            }

            item(key = "instant_troubleshooter") {
                InstantTroubleshooterCard(
                    query = troubleshooterQuery,
                    items = troubleshooterItems,
                    onQueryChange = onTroubleshooterQueryChange,
                    onShowMessage = onShowMessage,
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun SuperuserActivatedBanner(
    onDismiss: () -> Unit,
) {
    val statusColors = LocalStatusColors.current

    Surface(
        color = statusColors.rooted.copy(alpha = 0.16f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, statusColors.rooted),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(20.dp), ambientColor = statusColors.rooted, spotColor = statusColors.rooted)
            .testTag("superuser_activated_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = statusColors.rooted.copy(alpha = 0.25f),
                shape = CircleShape,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = statusColors.rooted,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.superuser_banner_text),
                    style = MonoCodeTextStyle,
                    fontWeight = FontWeight.Bold,
                    color = statusColors.rooted,
                )
                Text(
                    text = "Persistent superuser session verified & saved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss banner",
                    tint = statusColors.rooted,
                )
            }
        }
    }
}

@Composable
private fun RootScannerHeroCard(
    telemetry: DeviceTelemetry?,
    isScanning: Boolean,
    onScanClick: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val (badgeLabel, badgeColor, badgeIcon) = when {
        telemetry == null || !telemetry.hasRunRootCheck -> Triple(
            stringResource(R.string.status_not_checked),
            statusColors.info,
            Icons.Filled.Terminal,
        )
        telemetry.isRooted -> Triple(
            stringResource(R.string.status_rooted),
            statusColors.rooted,
            Icons.Filled.GppGood,
        )
        else -> Triple(
            stringResource(R.string.status_unrooted),
            statusColors.unrooted,
            Icons.Filled.GppBad,
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radar_pulse")
    val pulse1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isScanning) 1100 else 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse1",
    )
    val pulse2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isScanning) 1100 else 2400,
                delayMillis = if (isScanning) 550 else 1200,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse2",
    )

    GlassSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (telemetry?.isRooted == true) {
                    Modifier.shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(20.dp),
                        ambientColor = statusColors.rooted,
                        spotColor = statusColors.rooted,
                    )
                } else {
                    Modifier
                },
            )
            .testTag("root_hero_card"),
        shape = RoundedCornerShape(20.dp),
        accentBorder = if (telemetry?.isRooted == true) statusColors.rooted else MaterialTheme.colorScheme.primary,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_rootwiki_hero),
                contentDescription = stringResource(R.string.hero_banner_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(20.dp)),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                            ),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val radarColor = if (isScanning) MaterialTheme.colorScheme.primary else badgeColor
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val maxRadius = size.minDimension / 2f
                                drawCircle(
                                    color = radarColor.copy(alpha = (1f - pulse1) * 0.55f),
                                    radius = maxRadius * (0.35f + 0.65f * pulse1),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                                drawCircle(
                                    color = radarColor.copy(alpha = (1f - pulse2) * 0.4f),
                                    radius = maxRadius * (0.35f + 0.65f * pulse2),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                            Surface(
                                color = badgeColor.copy(alpha = 0.18f),
                                shape = CircleShape,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Radar,
                                        contentDescription = null,
                                        tint = if (isScanning) MaterialTheme.colorScheme.primary else badgeColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.hero_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = badgeColor.copy(alpha = 0.20f),
                        shape = CircleShape,
                        border = BorderStroke(1.2.dp, badgeColor.copy(alpha = 0.75f)),
                        modifier = Modifier.testTag("root_status_badge"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = badgeIcon,
                                contentDescription = badgeLabel,
                                tint = badgeColor,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                            )
                        }
                    }
                }

                val isRootEngine = telemetry?.isRooted == true
                val enginePillColor = if (isRootEngine) statusColors.rooted else statusColors.info
                Surface(
                    color = enginePillColor.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, enginePillColor.copy(alpha = 0.75f)),
                    modifier = Modifier.testTag("hero_engine_mode_pill"),
                ) {
                    Text(
                        text = if (isRootEngine) {
                            stringResource(R.string.engine_root_pill)
                        } else {
                            stringResource(R.string.engine_normal_pill)
                        },
                        style = MonoCodeTextStyle,
                        fontWeight = FontWeight.Bold,
                        color = enginePillColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                AnimatedContent(
                    targetState = telemetry?.rootDetail
                        ?: stringResource(R.string.status_not_checked_desc),
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                    },
                    label = "root_detail_text",
                ) { detailText ->
                    Text(
                        text = detailText,
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Button(
                    onClick = onScanClick,
                    enabled = !isScanning,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_device_button"),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.btn_scanning),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (telemetry?.hasRunRootCheck == true) {
                                stringResource(R.string.btn_rescan_device)
                            } else {
                                stringResource(R.string.btn_scan_device)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchitectRakaCard(
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("architect_raka_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.architect_badge),
                        style = MonoCodeTextStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.architect_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/8801883729279")),
                            )
                        }.onFailure {
                            onShowMessage("WhatsApp: 01883729279")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("raka_whatsapp_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Chat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_whatsapp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runCatching {
                            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:rakak7216@gmail.com")
                                putExtra(Intent.EXTRA_SUBJECT, "RakaDroid Feedback")
                            }
                            context.startActivity(emailIntent)
                        }.onFailure {
                            onShowMessage("Email: rakak7216@gmail.com")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("raka_email_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Email,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_email),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DynamicEnabledModulesCard(
    modules: List<RakaModule>,
    moduleSummaries: Map<RakaModule, String>,
    onOpenModule: (RakaModule) -> Unit,
) {
    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("dynamic_modules_dashboard_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Active Modules (${modules.size + 1} Enabled)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            modules.forEach { module ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenModule(module) }
                        .testTag("dashboard_module_card_${module.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = moduleIcon(module),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = module.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = moduleSummaries[module] ?: module.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityLeakCard(
    telemetry: DeviceTelemetry,
) {
    val statusColors = LocalStatusColors.current
    val hasLeak = telemetry.twrpLeakFound || telemetry.foxLeakFound
    val accent = if (hasLeak) statusColors.warning else statusColors.rooted

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = accent,
        modifier = Modifier.testTag("security_leak_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                color = accent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (hasLeak) Icons.Filled.Warning else Icons.Filled.FolderOff,
                        contentDescription = stringResource(R.string.label_security_leaks),
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.label_security_leaks),
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                )
                Text(
                    text = telemetry.securityLeakLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = telemetry.securityLeakDetail,
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CameraHardwareCard(
    cameras: List<CameraSensorSpec>,
) {
    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("camera_specs_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.label_camera_specs),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "${cameras.size} logical/physical sensor${if (cameras.size == 1) "" else "s"} detected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            cameras.forEach { cam ->
                Surface(
                    color = LocalStatusColors.current.codeBackground,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${cam.facing} (ID ${cam.cameraId})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${cam.megapixels} • ${cam.apertures}",
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPowerMenuCard(
    isRooted: Boolean,
    onRequestReboot: (PowerAction) -> Unit,
) {
    val statusColors = LocalStatusColors.current

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("quick_power_menu_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = statusColors.unrooted.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.PowerSettingsNew,
                            contentDescription = null,
                            tint = statusColors.unrooted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_quick_power_menu),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "1-tap local root (su) reboot controls with confirmation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RootRequiredBadge(isRooted = isRooted)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PowerAction.entries.forEach { action ->
                    val accent = when (action) {
                        PowerAction.NORMAL -> MaterialTheme.colorScheme.primary
                        PowerAction.SOFT -> MaterialTheme.colorScheme.secondary
                        PowerAction.RECOVERY -> statusColors.unrooted
                        PowerAction.BOOTLOADER -> statusColors.warning
                        PowerAction.FASTBOOTD -> statusColors.info
                    }
                    val icon = when (action) {
                        PowerAction.NORMAL -> Icons.Filled.PowerSettingsNew
                        PowerAction.SOFT -> Icons.Filled.RestartAlt
                        PowerAction.RECOVERY -> Icons.Filled.BuildCircle
                        PowerAction.BOOTLOADER -> Icons.Filled.Terminal
                        PowerAction.FASTBOOTD -> Icons.Filled.DeveloperBoard
                    }

                    Surface(
                        color = statusColors.codeBackground,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onRequestReboot(action) }
                            .testTag("btn_power_${action.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = accent.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = action.title,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = action.displayCommand,
                                    style = MonoCodeTextStyle,
                                    color = accent,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryCardsSection(
    telemetry: DeviceTelemetry,
    isWide: Boolean,
) {
    val statusColors = LocalStatusColors.current

    val rootStatusColor = when {
        !telemetry.hasRunRootCheck -> statusColors.info
        telemetry.isRooted -> statusColors.rooted
        else -> statusColors.unrooted
    }
    val rootStatusValue = when {
        !telemetry.hasRunRootCheck -> stringResource(R.string.status_not_checked)
        telemetry.isRooted -> stringResource(R.string.status_rooted)
        else -> stringResource(R.string.status_unrooted)
    }

    val managerColor = when (telemetry.rootManagerType) {
        RootManagerType.KERNEL_SU,
        RootManagerType.APATCH,
        RootManagerType.MAGISK,
        RootManagerType.MULTIPLE,
        -> statusColors.rooted
        RootManagerType.NOT_CHECKED -> statusColors.info
        RootManagerType.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val selinuxColor = when {
        telemetry.selinuxStatus.contains("Enforcing", ignoreCase = true) -> statusColors.rooted
        telemetry.selinuxStatus.contains("Permissive", ignoreCase = true) -> statusColors.unrooted
        telemetry.selinuxStatus.contains("Disabled", ignoreCase = true) -> statusColors.warning
        else -> statusColors.info
    }

    val abColor = when (telemetry.abSlotSupported) {
        true -> statusColors.info
        false -> MaterialTheme.colorScheme.secondary
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val cards = listOf(
        TelemetryCardItem(
            tag = "card_root_status",
            label = stringResource(R.string.label_root_status),
            value = rootStatusValue,
            detail = telemetry.rootDetail,
            icon = Icons.Filled.AdminPanelSettings,
            accent = rootStatusColor,
        ),
        TelemetryCardItem(
            tag = "card_root_manager",
            label = stringResource(R.string.label_root_manager),
            value = telemetry.rootManagerName,
            detail = telemetry.rootManagerDetail,
            icon = Icons.Filled.BuildCircle,
            accent = managerColor,
        ),
        TelemetryCardItem(
            tag = "card_selinux_status",
            label = stringResource(R.string.label_selinux_status),
            value = telemetry.selinuxStatus,
            detail = telemetry.selinuxDetail,
            icon = Icons.Filled.Shield,
            accent = selinuxColor,
        ),
        TelemetryCardItem(
            tag = "card_kernel_version",
            label = stringResource(R.string.label_kernel_version),
            value = telemetry.kernelVersion,
            detail = "uname -r • Arch: ${telemetry.kernelArch}",
            icon = Icons.Filled.Memory,
            accent = MaterialTheme.colorScheme.secondary,
        ),
        TelemetryCardItem(
            tag = "card_android_version",
            label = stringResource(R.string.label_android_version),
            value = telemetry.androidVersion,
            detail = "Security patch: ${telemetry.securityPatch}",
            icon = Icons.Filled.Android,
            accent = MaterialTheme.colorScheme.primary,
        ),
        TelemetryCardItem(
            tag = "card_device_model",
            label = stringResource(R.string.label_device_model),
            value = telemetry.deviceModel,
            detail = "SoC: ${telemetry.socName} • ${telemetry.deviceCodename}",
            icon = Icons.Filled.PhoneAndroid,
            accent = MaterialTheme.colorScheme.secondary,
        ),
        TelemetryCardItem(
            tag = "card_ab_slot",
            label = stringResource(R.string.label_ab_slot),
            value = telemetry.abSlotLabel,
            detail = telemetry.abSlotDetail,
            icon = Icons.Filled.SwapHoriz,
            accent = abColor,
        ),
    )

    if (isWide) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cards.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { item ->
                        TelemetryInfoCard(
                            item = item,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cards.forEach { item ->
                TelemetryInfoCard(
                    item = item,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private data class TelemetryCardItem(
    val tag: String,
    val label: String,
    val value: String,
    val detail: String,
    val icon: ImageVector,
    val accent: Color,
)

@Composable
private fun TelemetryInfoCard(
    item: TelemetryCardItem,
    modifier: Modifier = Modifier,
) {
    GlassSurfaceCard(
        modifier = modifier.testTag(item.tag),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                color = item.accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = item.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = item.value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.detail,
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapabilityAdviceCard(
    advice: CapabilityAdvice,
) {
    val statusColors = LocalStatusColors.current

    GlassSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("capability_advice_card"),
        shape = RoundedCornerShape(20.dp),
        accentBorder = MaterialTheme.colorScheme.primary,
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
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.TipsAndUpdates,
                            contentDescription = stringResource(R.string.label_capability_advice),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_capability_advice),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = advice.headline,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Surface(
                color = statusColors.codeBackground,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeveloperBoard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Target Image: ${advice.targetPartition}",
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            AdviceDetailBlock(
                heading = "Partition & Ramdisk Strategy",
                body = advice.partitionGuidance,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            AdviceDetailBlock(
                heading = "Kernel Compatibility",
                body = advice.kernelGuidance,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            AdviceDetailBlock(
                heading = "Slot & Flashing Guidance",
                body = advice.slotGuidance,
            )

            if (advice.recommendedManagers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Recommended Root Solutions",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        advice.recommendedManagers.forEach { manager ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                shape = CircleShape,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = manager,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (advice.compatibleCustomRoms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Compatible Custom ROM Suggestions",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        advice.compatibleCustomRoms.forEach { rom ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = rom,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdviceDetailBlock(
    heading: String,
    body: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstantTroubleshooterCard(
    query: String,
    items: List<TroubleshooterItem>,
    onQueryChange: (String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val copiedToast = stringResource(R.string.copy_command_toast)

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("instant_troubleshooter_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Troubleshoot,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.troubleshooter_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Instant diagnosis for flashing, integrity & 403 errors",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.troubleshooter_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = highContrastTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("troubleshooter_input"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("403", "bootloop", "play integrity", "fastboot", "vbmeta").forEach { preset ->
                    AssistChip(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onQueryChange(if (query.equals(preset, ignoreCase = true)) "" else preset)
                        },
                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }

            items.take(if (query.isBlank()) 2 else items.size).forEach { entry ->
                Surface(
                    color = statusColors.codeBackground,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = entry.errorCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = "Cause: ${entry.cause}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Fix: ${entry.solution}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!entry.quickCommand.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        clipboardManager.setText(AnnotatedString(entry.quickCommand))
                                        onShowMessage(copiedToast)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = entry.quickCommand,
                                        style = MonoCodeTextStyle,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy command",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
