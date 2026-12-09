package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.MediaDownloadUiState
import com.example.data.OtgControllerRepository
import com.example.data.RakaModule
import com.example.data.RoadmapAndTroubleshooterData
import com.example.data.RootCheckUiState
import com.example.ui.AmbientThemeGlowBackground
import com.example.ui.FocusShieldScreen
import com.example.ui.GlassSurfaceCard
import com.example.ui.GuidesLinksScreen
import com.example.ui.MediaDownloaderScreen
import com.example.ui.MiniTerminalScreen
import com.example.ui.ModuleSelectorScreen
import com.example.ui.OtgFlasherScreen
import com.example.ui.PcRemoteHidScreen
import com.example.ui.PowerToolsScreen
import com.example.ui.PushupChallengeScreen
import com.example.ui.QrScannerScreen
import com.example.ui.RoadmapScreen
import com.example.ui.RootStatusScreen
import com.example.ui.RootWikiViewModel
import com.example.ui.ThemeCustomizerBottomSheet
import com.example.ui.WifiLanScannerScreen
import com.example.ui.moduleIcon
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.RootWikiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private const val FIRST_LAUNCH_INTRO_VOICE = "Welcome to RakaDroid. Engineered by Raka."
private const val ROOT_GRANTED_VOICE = "Root permission granted. Your advanced superuser mode is now active."

private enum class TerminalOtgSubMode {
    MINI_TERMUX,
    OTG_FLASHER,
}

private enum class RoadmapSubMode {
    ROADMAP,
    POWER_TOOLS,
    ROOT_WIKI,
    QR_SCANNER,
}

class MainActivity : FragmentActivity() {

    private var isAppUnlockedState = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val lockEnabledAtLaunch = runCatching {
            val prefs = getSharedPreferences("rakadroid_prefs", MODE_PRIVATE)
            prefs.getBoolean("biometric_lock_enabled", false)
        }.getOrDefault(false)
        isAppUnlockedState.value = !lockEnabledAtLaunch

        if (lockEnabledAtLaunch) {
            triggerBiometricPrompt()
        }

        setContent {
            val viewModel: RootWikiViewModel = viewModel()
            val themeSettings by viewModel.themeSettings.collectAsStateWithLifecycle()

            LaunchedEffect(themeSettings.themeMode) {
                val isDark = themeSettings.themeMode == AppThemeMode.AMOLED_DARK
                runCatching {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                            )
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                            )
                        },
                    )
                }
            }

            RootWikiTheme(themeSettings = themeSettings) {
                if (isAppUnlockedState.value) {
                    RakaDroidApp(viewModel = viewModel)
                } else {
                    BiometricLockGateScreen(
                        onRetryUnlock = { triggerBiometricPrompt() },
                    )
                }
            }
        }
    }

    private fun triggerBiometricPrompt() {
        try {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL

            val canAuth = BiometricManager.from(this).canAuthenticate(authenticators)
            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                isAppUnlockedState.value = true
                return
            }

            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        isAppUnlockedState.value = true
                    }
                },
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock RakaDroid")
                .setSubtitle("Verify your identity to access RakaDroid modules")
                .setAllowedAuthenticators(authenticators)
                .build()

            prompt.authenticate(promptInfo)
        } catch (_: Throwable) {
            isAppUnlockedState.value = true
        }
    }
}

@Composable
private fun BiometricLockGateScreen(
    onRetryUnlock: () -> Unit,
) {
    AmbientThemeGlowBackground(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlassSurfaceCard(
                shape = RoundedCornerShape(24.dp),
                accentBorder = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("biometric_lock_gate"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                    Text(
                        text = "RakaDroid Locked",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Biometric authentication is active for your enabled modules.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onRetryUnlock,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock with Biometrics")
                    }
                }
            }
        }
    }
}

@Composable
private fun CyberMascotHeaderBadge() {
    val infiniteTransition = rememberInfiniteTransition(label = "mascot_glow")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_alpha",
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Box(
        modifier = Modifier
            .size(38.dp)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = primary,
                spotColor = secondary,
            )
            .border(
                width = 2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = glowAlpha),
                        secondary.copy(alpha = glowAlpha),
                    ),
                ),
                shape = CircleShape,
            )
            .padding(2.dp)
            .testTag("cyber_mascot_header_icon"),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_cyber_mascot),
            contentDescription = stringResource(R.string.cd_cyber_mascot),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RakaDroidApp(
    viewModel: RootWikiViewModel,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val showModuleSetup by viewModel.showModuleSetup.collectAsStateWithLifecycle()
    val hasCompletedModuleSetup by viewModel.hasCompletedModuleSetup.collectAsStateWithLifecycle()
    val enabledModules by viewModel.enabledModules.collectAsStateWithLifecycle()
    val visibleModules = remember(enabledModules) {
        RakaModule.entries.filter { it in enabledModules }.ifEmpty { listOf(RakaModule.ROOT_SPECS) }
    }

    var selectedModule by rememberSaveable { mutableStateOf(visibleModules.first()) }
    var terminalOtgMode by rememberSaveable { mutableStateOf(TerminalOtgSubMode.MINI_TERMUX) }
    var roadmapSubMode by rememberSaveable { mutableStateOf(RoadmapSubMode.ROADMAP) }
    var showThemeCustomizer by rememberSaveable { mutableStateOf(false) }
    var showPushupChallenge by rememberSaveable { mutableStateOf(false) }
    var isTtsReady by remember { mutableStateOf(false) }
    var ttsInstance by remember { mutableStateOf<TextToSpeech?>(null) }

    LaunchedEffect(visibleModules) {
        if (selectedModule !in visibleModules) {
            selectedModule = visibleModules.first()
        }
    }

    val themeSettings by viewModel.themeSettings.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showSuperuserBanner by viewModel.showSuperuserBanner.collectAsStateWithLifecycle()
    val troubleshooterQuery by viewModel.troubleshooterQuery.collectAsStateWithLifecycle()
    val troubleshooterItems by viewModel.filteredTroubleshooterItems.collectAsStateWithLifecycle()

    val isRooted = when (val s = uiState) {
        is RootCheckUiState.Ready -> s.telemetry.isRooted
        is RootCheckUiState.Checking -> s.previousTelemetry?.isRooted == true
        is RootCheckUiState.Error -> s.fallbackTelemetry.isRooted
        null -> false
    }

    val networkSummary by viewModel.networkSummary.collectAsStateWithLifecycle()
    val wifiAuditResults by viewModel.wifiAuditResults.collectAsStateWithLifecycle()
    val isScanningWifiSecurity by viewModel.isScanningWifiSecurity.collectAsStateWithLifecycle()
    val subnetHosts by viewModel.subnetHosts.collectAsStateWithLifecycle()
    val isScanningSubnet by viewModel.isScanningSubnet.collectAsStateWithLifecycle()
    val subnetScanProgress by viewModel.subnetScanProgress.collectAsStateWithLifecycle()
    val hidStatus by viewModel.hidStatus.collectAsStateWithLifecycle()
    val hidTransportMode by viewModel.hidTransportMode.collectAsStateWithLifecycle()
    val btHidState by viewModel.btHidState.collectAsStateWithLifecycle()
    val hidTextInput by viewModel.hidTextInput.collectAsStateWithLifecycle()
    val bleDevices by viewModel.bleDevices.collectAsStateWithLifecycle()
    val isScanningBle by viewModel.isScanningBle.collectAsStateWithLifecycle()
    val bleStatusMessage by viewModel.bleStatusMessage.collectAsStateWithLifecycle()

    val terminalInput by viewModel.terminalInput.collectAsStateWithLifecycle()
    val terminalUseRoot by viewModel.terminalUseRoot.collectAsStateWithLifecycle()
    val terminalWorkingPath by viewModel.terminalWorkingPath.collectAsStateWithLifecycle()
    val isRunningTerminalCmd by viewModel.isRunningTerminalCmd.collectAsStateWithLifecycle()
    val terminalEntries by viewModel.terminalEntries.collectAsStateWithLifecycle()

    val otgDevices by viewModel.otgDevices.collectAsStateWithLifecycle()
    val selectedOtgDevice by viewModel.selectedOtgDevice.collectAsStateWithLifecycle()
    val otgBootloaderStatus by viewModel.otgBootloaderStatus.collectAsStateWithLifecycle()
    val otgBootloaderRawOutput by viewModel.otgBootloaderRawOutput.collectAsStateWithLifecycle()
    val isQueryingOtgBootloader by viewModel.isQueryingOtgBootloader.collectAsStateWithLifecycle()
    val otgRemoteTorchOn by viewModel.otgRemoteTorchOn.collectAsStateWithLifecycle()
    val selectedOtgImage by viewModel.selectedOtgImage.collectAsStateWithLifecycle()
    val selectedOtgPartition by viewModel.selectedOtgPartition.collectAsStateWithLifecycle()
    val otgFlashState by viewModel.otgFlashState.collectAsStateWithLifecycle()
    val otgLogs by viewModel.otgLogs.collectAsStateWithLifecycle()

    val mediaUrl by viewModel.mediaUrl.collectAsStateWithLifecycle()
    val selectedMediaFormat by viewModel.selectedMediaFormat.collectAsStateWithLifecycle()
    val downloadTargetMode by viewModel.downloadTargetMode.collectAsStateWithLifecycle()
    val mediaState by viewModel.mediaState.collectAsStateWithLifecycle()
    val isUpdatingEngine by viewModel.isUpdatingEngine.collectAsStateWithLifecycle()

    val completedRoadmapIds by viewModel.completedRoadmapIds.collectAsStateWithLifecycle()
    val focusShieldState by viewModel.focusShieldState.collectAsStateWithLifecycle()
    val focusDomainInput by viewModel.focusDomainInput.collectAsStateWithLifecycle()
    val focusDomainCheckResult by viewModel.focusDomainCheckResult.collectAsStateWithLifecycle()
    val qrLatestScan by viewModel.qrLatestScan.collectAsStateWithLifecycle()
    val qrScanHistory by viewModel.qrScanHistory.collectAsStateWithLifecycle()
    val isScanningQrFromImage by viewModel.isScanningQrFromImage.collectAsStateWithLifecycle()

    val biometricLockEnabled by viewModel.biometricLockEnabled.collectAsStateWithLifecycle()
    val romZipUrl by viewModel.romZipUrl.collectAsStateWithLifecycle()
    val remoteDumperState by viewModel.remoteDumperState.collectAsStateWithLifecycle()
    val batteryTelemetry by viewModel.batteryTelemetry.collectAsStateWithLifecycle()
    val allInstalledApps by viewModel.allInstalledApps.collectAsStateWithLifecycle()
    val installedApps by viewModel.filteredInstalledApps.collectAsStateWithLifecycle()
    val appSearchQuery by viewModel.appSearchQuery.collectAsStateWithLifecycle()
    val includeSystemApps by viewModel.includeSystemApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val extractingPackages by viewModel.extractingPackages.collectAsStateWithLifecycle()
    val extractedAppPaths by viewModel.extractedAppPaths.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val filteredGuides by viewModel.filteredGuides.collectAsStateWithLifecycle()
    val expandedGuideIds by viewModel.expandedGuideIds.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val statusColors = LocalStatusColors.current

    fun showToast(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun speakMaleVoice(text: String, utteranceId: String) {
        runCatching {
            val tts = ttsInstance
            if (tts != null && isTtsReady) {
                tts.setPitch(0.85f)
                tts.setSpeechRate(0.95f)
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } else {
                showToast(text)
            }
        }.onFailure {
            showToast(text)
        }
    }

    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.values.any { it }) {
            viewModel.refreshNetworkSummary()
            viewModel.refreshHidGadgetStatus()
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            val permissionsToRequest = buildList {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_SCAN)
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.NEARBY_WIFI_DEVICES)
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.filter { perm ->
                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
            }

            if (permissionsToRequest.isNotEmpty()) {
                runtimePermissionsLauncher.launch(permissionsToRequest.toTypedArray())
            }
        }
    }

    // USB Host attach/detach & permission BroadcastReceiver
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                runCatching {
                    when (intent?.action) {
                        UsbManager.ACTION_USB_DEVICE_ATTACHED,
                        UsbManager.ACTION_USB_DEVICE_DETACHED,
                        -> viewModel.refreshOtgDevices(autoQueryIfFastboot = true)
                        OtgControllerRepository.ACTION_USB_PERMISSION -> {
                            val usbDev = IntentCompat.getParcelableExtra(
                                intent,
                                UsbManager.EXTRA_DEVICE,
                                UsbDevice::class.java,
                            )
                            val devId = usbDev?.deviceId ?: intent.getIntExtra(
                                OtgControllerRepository.EXTRA_DEVICE_ID,
                                -1,
                            )
                            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                            viewModel.onOtgUsbPermissionBroadcast(devId, granted)
                        }
                    }
                }
            }
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                addAction(OtgControllerRepository.ACTION_USB_PERMISSION)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }

        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Deep Male English TextToSpeech System
    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        runCatching {
            engine = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching {
                        val langResult = engine?.setLanguage(Locale.US)
                        if (langResult != TextToSpeech.LANG_MISSING_DATA &&
                            langResult != TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            val maleVoice = engine?.voices?.firstOrNull { voice ->
                                voice.locale.language == "en" && !voice.isNetworkConnectionRequired && (
                                    voice.name.contains("male", ignoreCase = true) ||
                                        voice.name.contains("-m-", ignoreCase = true) ||
                                        voice.name.contains("iol", ignoreCase = true) ||
                                        voice.name.contains("iom", ignoreCase = true) ||
                                        voice.name.contains("rjs", ignoreCase = true)
                                    )
                            }
                            if (maleVoice != null) {
                                engine?.voice = maleVoice
                            }
                            engine?.setPitch(0.85f)
                            engine?.setSpeechRate(0.95f)
                            isTtsReady = true

                            if (viewModel.shouldPlayFirstLaunchIntro()) {
                                viewModel.markFirstLaunchIntroPlayed()
                                engine?.speak(
                                    FIRST_LAUNCH_INTRO_VOICE,
                                    TextToSpeech.QUEUE_FLUSH,
                                    null,
                                    "rakadroid_first_launch",
                                )
                            }
                        }
                    }
                }
            }
            ttsInstance = engine
        }

        onDispose {
            runCatching {
                engine?.stop()
                engine?.shutdown()
            }
            ttsInstance = null
            isTtsReady = false
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.rootNewlyGrantedEvent.collect {
            speakMaleVoice(ROOT_GRANTED_VOICE, "rakadroid_root_granted")
        }
    }

    LaunchedEffect(showSuperuserBanner) {
        if (showSuperuserBanner) {
            delay(6_000)
            viewModel.dismissSuperuserBanner()
        }
    }

    if (showModuleSetup) {
        ModuleSelectorScreen(
            initialSelection = enabledModules,
            isFirstLaunchSetup = !hasCompletedModuleSetup,
            onApplyModules = { selected ->
                viewModel.applyEnabledModules(selected)
                showToast("Active modules updated (${selected.size} enabled)")
            },
            onCancel = if (hasCompletedModuleSetup) viewModel::closeModuleSetup else null,
        )
        return
    }

    if (showPushupChallenge) {
        PushupChallengeScreen(
            onSpeakFeedback = { phrase ->
                speakMaleVoice(phrase, "rakadroid_pushup_${System.currentTimeMillis()}")
            },
            onChallengeCompleted = {
                viewModel.grantSocialPassAfterPushups(::showToast)
                showPushupChallenge = false
            },
            onCancel = {
                showPushupChallenge = false
                showToast("Pushup challenge canceled — Social & Reels remain locked.")
            },
        )
        return
    }

    if (selectedModule != visibleModules.first()) {
        BackHandler {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            selectedModule = visibleModules.first()
        }
    }

    val moduleSummaries = remember(
        focusShieldState,
        networkSummary,
        wifiAuditResults,
        subnetHosts,
        btHidState,
        hidStatus,
        otgDevices,
        mediaState,
        completedRoadmapIds,
    ) {
        val totalRoadmap = RoadmapAndTroubleshooterData.ethicalHackingRoadmap.size
        mapOf(
            RakaModule.FOCUS_BLOCKER to when {
                focusShieldState.challengeDaysTarget > 0 ->
                    "Day ${focusShieldState.challengeCurrentDay} of ${focusShieldState.challengeDaysTarget} • Streak Active"
                focusShieldState.isDeviceAdminActive ->
                    "24h Uninstall Lock Active • ${focusShieldState.blockedPackages.size} app(s)"
                focusShieldState.nightShieldScheduleEnabled ->
                    "11:00 PM Night-Shield Armed • ${focusShieldState.blockedPackages.size} app(s)"
                else -> "Detox streak, 11 PM Night-Shield & Study Timer"
            },
            RakaModule.WIFI_LAN_SCANNER to (
                networkSummary?.let { "${it.ssidLabel} • ${subnetHosts.size} LAN host(s)" }
                    ?: "Audit Wi-Fi security, LAN ports & QR codes"
                ),
            RakaModule.PC_REMOTE_HID to (
                btHidState.connectedHostName?.let { "Bluetooth HID connected: $it" }
                    ?: if (hidStatus?.keyboardPresent == true) "USB /dev/hidg0 gadget ready"
                    else "USB HID + No-Root Bluetooth HID controller"
                ),
            RakaModule.TERMINAL_OTG to "${otgDevices.size} USB OTG target(s) • Interactive shell",
            RakaModule.DOWNLOADER to when (val m = mediaState) {
                is MediaDownloadUiState.Downloading -> "Downloading ${m.progressPercent.toInt()}%"
                is MediaDownloadUiState.Completed -> "Saved: ${m.fileName}"
                else -> "yt-dlp video & direct DownloadManager"
            },
            RakaModule.HACKING_ROADMAP to "${completedRoadmapIds.size} / $totalRoadmap steps completed",
        )
    }

    AmbientThemeGlowBackground(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 720.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CenterAlignedTopAppBar(
                            navigationIcon = {
                                Box(modifier = Modifier.padding(start = 12.dp)) {
                                    CyberMascotHeaderBadge()
                                }
                            },
                            title = {
                                Text(
                                    text = selectedModule.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        speakMaleVoice(FIRST_LAUNCH_INTRO_VOICE, "rakadroid_replay_intro")
                                    },
                                    modifier = Modifier.testTag("replay_voice_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = stringResource(R.string.cd_replay_voice),
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.openModuleSetup()
                                    },
                                    modifier = Modifier.testTag("top_bar_modules_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DashboardCustomize,
                                        contentDescription = stringResource(R.string.cd_manage_modules),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showThemeCustomizer = true
                                    },
                                    modifier = Modifier.testTag("theme_settings_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = stringResource(R.string.cd_theme_customizer),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = statusColors.glassSurface,
                                titleContentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                        )

                        // Persistent Top Dual-Engine Mode Pill Badge
                        val engineColor = if (isRooted) statusColors.rooted else statusColors.info
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                color = engineColor.copy(alpha = 0.16f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, engineColor.copy(alpha = 0.7f)),
                                modifier = Modifier.testTag("engine_mode_pill"),
                            ) {
                                Text(
                                    text = if (isRooted) {
                                        stringResource(R.string.engine_root_pill)
                                    } else {
                                        stringResource(R.string.engine_normal_pill)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = engineColor,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!useNavigationRail && visibleModules.size >= 2) {
                        DynamicBottomModuleBar(
                            modules = visibleModules,
                            selectedModule = selectedModule,
                            onSelectModule = { mod ->
                                if (selectedModule != mod) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedModule = mod
                                }
                            },
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavigationRail && visibleModules.size >= 2) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = statusColors.glassSurface,
                        ) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            visibleModules.forEach { mod ->
                                val selected = selectedModule == mod
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (selectedModule != mod) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedModule = mod
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = moduleIcon(mod),
                                            contentDescription = mod.title,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = mod.shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_tab_${mod.id}"),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = selectedModule,
                            transitionSpec = {
                                (fadeIn(tween(200)) + slideInVertically(spring()) { it / 28 })
                                    .togetherWith(fadeOut(tween(130)))
                            },
                            label = "rakadroid_module_transition",
                        ) { mod ->
                            when (mod) {
                                RakaModule.ROOT_SPECS -> {
                                    RootStatusScreen(
                                        uiState = uiState,
                                        showSuperuserBanner = showSuperuserBanner,
                                        enabledModules = enabledModules,
                                        moduleSummaries = moduleSummaries,
                                        troubleshooterQuery = troubleshooterQuery,
                                        troubleshooterItems = troubleshooterItems,
                                        onDismissSuperuserBanner = viewModel::dismissSuperuserBanner,
                                        onCheckRootClick = viewModel::checkRootAndDevice,
                                        onPowerReboot = { action ->
                                            viewModel.triggerPowerReboot(action, ::showToast)
                                        },
                                        onNavigateToModule = { target ->
                                            if (target in visibleModules) {
                                                selectedModule = target
                                            }
                                        },
                                        onTroubleshooterQueryChange = viewModel::onTroubleshooterQueryChange,
                                        onShowMessage = ::showToast,
                                    )
                                }

                                RakaModule.FOCUS_BLOCKER -> {
                                    FocusShieldScreen(
                                        isRooted = isRooted,
                                        focusState = focusShieldState,
                                        installedApps = allInstalledApps,
                                        domainCheckInput = focusDomainInput,
                                        domainCheckResult = focusDomainCheckResult,
                                        onRefreshFocusState = viewModel::refreshFocusShieldState,
                                        onDeactivateAdmin = {
                                            viewModel.deactivateDeviceAdmin(::showToast)
                                        },
                                        onStartStrictChallenge = { days ->
                                            viewModel.startStrictChallenge(days, ::showToast)
                                        },
                                        onCompleteStrictChallenge = {
                                            viewModel.completeStrictChallenge(::showToast)
                                        },
                                        onToggleNightShield = { enabled ->
                                            viewModel.toggleNightShieldSchedule(enabled, ::showToast)
                                        },
                                        onApplyFamilyDnsRoot = {
                                            viewModel.applyFamilyDnsWithRoot(::showToast)
                                        },
                                        onToggleSocialLimiter = { enabled ->
                                            viewModel.toggleSocialLimiter(enabled, ::showToast)
                                        },
                                        onStartBackgroundGuard = {
                                            viewModel.startBackgroundGuardService(::showToast)
                                        },
                                        onToggleShortsBlocker = viewModel::toggleShortsBlocker,
                                        onToggleAdultBlocker = viewModel::toggleAdultBlocker,
                                        onApplyRootHostsBlocker = {
                                            viewModel.applyRootHostsBlocker(::showToast)
                                        },
                                        onDomainCheckInputChange = viewModel::onFocusDomainInputChange,
                                        onCheckDomain = viewModel::checkFocusDomain,
                                        onStartFocusTimer = { mins ->
                                            viewModel.startFocusSession(mins, ::showToast)
                                        },
                                        onToggleBlockedPackage = viewModel::toggleFocusBlockedPackage,
                                        onSelectAllBig4Targets = {
                                            viewModel.selectAllBig4Targets(::showToast)
                                        },
                                        onForceStopSelectedRoot = {
                                            viewModel.forceStopSelectedRoot(::showToast)
                                        },
                                        onToggleRootUninstallBlock = { blocked ->
                                            viewModel.toggleRootUninstallBlock(blocked, ::showToast)
                                        },
                                        onSuspendSelectedAppsRoot = { suspend ->
                                            viewModel.suspendSelectedAppsWithRoot(suspend, ::showToast)
                                        },
                                        buildActivateAdminIntent = viewModel::buildActivateDeviceAdminIntent,
                                        onOpenPushupChallenge = {
                                            showPushupChallenge = true
                                        },
                                        onShowMessage = ::showToast,
                                    )
                                }

                                RakaModule.WIFI_LAN_SCANNER -> {
                                    WifiLanScannerScreen(
                                        networkSummary = networkSummary,
                                        wifiAuditResults = wifiAuditResults,
                                        isScanningWifiSecurity = isScanningWifiSecurity,
                                        subnetHosts = subnetHosts,
                                        isScanningSubnet = isScanningSubnet,
                                        subnetScanProgress = subnetScanProgress,
                                        bleDevices = bleDevices,
                                        isScanningBle = isScanningBle,
                                        bleStatusMessage = bleStatusMessage,
                                        onRefreshNetworkSummary = viewModel::refreshNetworkSummary,
                                        onScanWifiSecurity = { viewModel.scanWifiSecurity(::showToast) },
                                        onStartSubnetScan = { viewModel.startSubnetAudit(::showToast) },
                                        onToggleBleScan = viewModel::toggleBleScan,
                                        qrScannerContent = {
                                            QrScannerScreen(
                                                scannerOptions = remember { viewModel.getQrScannerOptions() },
                                                latestScan = qrLatestScan,
                                                scanHistory = qrScanHistory,
                                                isScanningFromImage = isScanningQrFromImage,
                                                onLiveBarcodeDetected = viewModel::onLiveBarcodeDetected,
                                                onScanFromImageUri = { uri ->
                                                    viewModel.scanQrFromGalleryUri(uri, ::showToast)
                                                },
                                                onSelectHistoryItem = viewModel::selectQrHistoryItem,
                                                onClearHistory = viewModel::clearQrHistory,
                                                onResetCooldown = viewModel::resetQrCooldown,
                                                onSendUrlToDownloader = { url ->
                                                    viewModel.onMediaUrlChange(url)
                                                    if (RakaModule.DOWNLOADER in visibleModules) {
                                                        selectedModule = RakaModule.DOWNLOADER
                                                        showToast("Loaded scanned URL into Downloader")
                                                    } else {
                                                        showToast("Enable Downloader module to download this URL")
                                                    }
                                                },
                                                onShowMessage = ::showToast,
                                            )
                                        },
                                    )
                                }

                                RakaModule.PC_REMOTE_HID -> {
                                    PcRemoteHidScreen(
                                        isRooted = isRooted,
                                        hidStatus = hidStatus,
                                        hidTransportMode = hidTransportMode,
                                        btHidState = btHidState,
                                        hidTextInput = hidTextInput,
                                        onRefreshHidStatus = viewModel::refreshHidGadgetStatus,
                                        onSelectHidTransportMode = viewModel::selectHidTransportMode,
                                        onMountUsbConfigFs = { viewModel.mountUsbHidConfigFs(::showToast) },
                                        onEnableBluetoothHid = { viewModel.enableBluetoothHid(::showToast) },
                                        onConnectBtHost = { addr -> viewModel.connectBtHidHost(addr, ::showToast) },
                                        onDisconnectBtHost = viewModel::disconnectBtHidHost,
                                        onHidShortcutCtrlAltT = { viewModel.sendHidCtrlAltT(::showToast) },
                                        onHidShortcutWinR = { viewModel.sendHidWinR(::showToast) },
                                        onHidTextChange = viewModel::onHidTextInputChange,
                                        onSendHidText = { viewModel.sendHidTextToPc(::showToast) },
                                        onHidMouseMove = viewModel::sendHidMouseMove,
                                        onHidLeftClick = { viewModel.sendHidMouseClick(false, ::showToast) },
                                        onHidRightClick = { viewModel.sendHidMouseClick(true, ::showToast) },
                                    )
                                }

                                RakaModule.TERMINAL_OTG -> {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilterChip(
                                                selected = terminalOtgMode == TerminalOtgSubMode.MINI_TERMUX,
                                                onClick = { terminalOtgMode = TerminalOtgSubMode.MINI_TERMUX },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Terminal,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("Mini Termux") },
                                                modifier = Modifier.testTag("chip_mini_termux"),
                                            )
                                            FilterChip(
                                                selected = terminalOtgMode == TerminalOtgSubMode.OTG_FLASHER,
                                                onClick = { terminalOtgMode = TerminalOtgSubMode.OTG_FLASHER },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Usb,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("OTG Flasher") },
                                                modifier = Modifier.testTag("chip_otg_flasher"),
                                            )
                                        }
                                        when (terminalOtgMode) {
                                            TerminalOtgSubMode.MINI_TERMUX -> {
                                                MiniTerminalScreen(
                                                    isRooted = isRooted,
                                                    commandInput = terminalInput,
                                                    useRootShell = terminalUseRoot,
                                                    workingPath = terminalWorkingPath,
                                                    isRunning = isRunningTerminalCmd,
                                                    entries = terminalEntries,
                                                    onCommandInputChange = viewModel::onTerminalInputChange,
                                                    onToggleRootShell = viewModel::onToggleTerminalRoot,
                                                    onRunCommand = viewModel::runTerminalCommand,
                                                    onClearOutput = viewModel::clearTerminalEntries,
                                                    onShowMessage = ::showToast,
                                                )
                                            }
                                            TerminalOtgSubMode.OTG_FLASHER -> {
                                                OtgFlasherScreen(
                                                    devices = otgDevices,
                                                    selectedDevice = selectedOtgDevice,
                                                    bootloaderStatus = otgBootloaderStatus,
                                                    bootloaderRawOutput = otgBootloaderRawOutput,
                                                    isQueryingBootloader = isQueryingOtgBootloader,
                                                    remoteTorchOn = otgRemoteTorchOn,
                                                    selectedImage = selectedOtgImage,
                                                    selectedPartition = selectedOtgPartition,
                                                    flashState = otgFlashState,
                                                    otgLogs = otgLogs,
                                                    onScanDevices = { viewModel.refreshOtgDevices(autoQueryIfFastboot = true) },
                                                    onSelectDevice = viewModel::selectOtgDevice,
                                                    onRequestPermission = { devId ->
                                                        viewModel.requestOtgUsbPermission(devId, ::showToast)
                                                    },
                                                    onQueryBootloaderStatus = viewModel::queryOtgBootloaderStatus,
                                                    onExecuteRemoteAction = { action ->
                                                        viewModel.executeOtgRemoteAction(action, ::showToast)
                                                    },
                                                    onImagePicked = viewModel::onOtgImagePicked,
                                                    onSelectPartition = viewModel::selectOtgPartition,
                                                    onConfirmFlash = {
                                                        viewModel.flashSelectedOtgImage(::showToast)
                                                    },
                                                    onClearLogs = viewModel::clearOtgLogs,
                                                    onShowMessage = ::showToast,
                                                )
                                            }
                                        }
                                    }
                                }

                                RakaModule.DOWNLOADER -> {
                                    MediaDownloaderScreen(
                                        url = mediaUrl,
                                        selectedFormat = selectedMediaFormat,
                                        downloadMode = downloadTargetMode,
                                        mediaState = mediaState,
                                        isUpdatingEngine = isUpdatingEngine,
                                        onUrlChange = viewModel::onMediaUrlChange,
                                        onFormatSelected = viewModel::onMediaFormatSelected,
                                        onDownloadModeSelected = viewModel::onDownloadTargetModeSelected,
                                        onFetchInfo = viewModel::fetchMediaInfo,
                                        onStartDownload = viewModel::startMediaDownload,
                                        onCancelDownload = viewModel::cancelMediaDownload,
                                        onUpdateEngine = {
                                            viewModel.updateDownloaderEngine(::showToast)
                                        },
                                        onShowMessage = ::showToast,
                                    )
                                }

                                RakaModule.HACKING_ROADMAP -> {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilterChip(
                                                selected = roadmapSubMode == RoadmapSubMode.ROADMAP,
                                                onClick = { roadmapSubMode = RoadmapSubMode.ROADMAP },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Security,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("Roadmap") },
                                                modifier = Modifier.testTag("chip_hacking_roadmap"),
                                            )
                                            FilterChip(
                                                selected = roadmapSubMode == RoadmapSubMode.POWER_TOOLS,
                                                onClick = { roadmapSubMode = RoadmapSubMode.POWER_TOOLS },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Build,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("Power Tools") },
                                                modifier = Modifier.testTag("chip_power_tools"),
                                            )
                                            FilterChip(
                                                selected = roadmapSubMode == RoadmapSubMode.ROOT_WIKI,
                                                onClick = { roadmapSubMode = RoadmapSubMode.ROOT_WIKI },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.MenuBook,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("Wiki") },
                                                modifier = Modifier.testTag("chip_root_wiki"),
                                            )
                                            FilterChip(
                                                selected = roadmapSubMode == RoadmapSubMode.QR_SCANNER,
                                                onClick = { roadmapSubMode = RoadmapSubMode.QR_SCANNER },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.QrCodeScanner,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                label = { Text("QR Scanner") },
                                                modifier = Modifier.testTag("chip_qr_scanner"),
                                            )
                                        }
                                        when (roadmapSubMode) {
                                            RoadmapSubMode.ROADMAP -> {
                                                RoadmapScreen(
                                                    completedStepIds = completedRoadmapIds,
                                                    onToggleStep = viewModel::toggleRoadmapStep,
                                                    onShowMessage = ::showToast,
                                                )
                                            }
                                            RoadmapSubMode.POWER_TOOLS -> {
                                                PowerToolsScreen(
                                                    biometricLockEnabled = biometricLockEnabled,
                                                    onToggleBiometricLock = viewModel::setBiometricLockEnabled,
                                                    romZipUrl = romZipUrl,
                                                    remoteDumperState = remoteDumperState,
                                                    onRomZipUrlChange = viewModel::onRomZipUrlChange,
                                                    onInspectRemoteZip = viewModel::inspectRemoteRomZip,
                                                    onDumpRemoteEntry = { entry ->
                                                        viewModel.dumpRemoteBootEntry(entry, ::showToast)
                                                    },
                                                    batteryTelemetry = batteryTelemetry,
                                                    apps = installedApps,
                                                    appSearchQuery = appSearchQuery,
                                                    includeSystemApps = includeSystemApps,
                                                    isLoadingApps = isLoadingApps,
                                                    extractingPackages = extractingPackages,
                                                    extractedAppPaths = extractedAppPaths,
                                                    onAppSearchQueryChange = viewModel::onAppSearchQueryChange,
                                                    onToggleSystemApps = viewModel::toggleIncludeSystemApps,
                                                    onRefreshApps = viewModel::refreshInstalledApps,
                                                    onExtractApk = { app ->
                                                        viewModel.extractApk(app, ::showToast)
                                                    },
                                                    onShowMessage = ::showToast,
                                                )
                                            }
                                            RoadmapSubMode.ROOT_WIKI -> {
                                                GuidesLinksScreen(
                                                    searchQuery = searchQuery,
                                                    guides = filteredGuides,
                                                    expandedGuideIds = expandedGuideIds,
                                                    onSearchQueryChange = viewModel::onSearchQueryChange,
                                                    onToggleGuide = viewModel::toggleGuideExpanded,
                                                    onShowMessage = ::showToast,
                                                )
                                            }
                                            RoadmapSubMode.QR_SCANNER -> {
                                                QrScannerScreen(
                                                    scannerOptions = remember { viewModel.getQrScannerOptions() },
                                                    latestScan = qrLatestScan,
                                                    scanHistory = qrScanHistory,
                                                    isScanningFromImage = isScanningQrFromImage,
                                                    onLiveBarcodeDetected = viewModel::onLiveBarcodeDetected,
                                                    onScanFromImageUri = { uri ->
                                                        viewModel.scanQrFromGalleryUri(uri, ::showToast)
                                                    },
                                                    onSelectHistoryItem = viewModel::selectQrHistoryItem,
                                                    onClearHistory = viewModel::clearQrHistory,
                                                    onResetCooldown = viewModel::resetQrCooldown,
                                                    onSendUrlToDownloader = { url ->
                                                        viewModel.onMediaUrlChange(url)
                                                        if (RakaModule.DOWNLOADER in visibleModules) {
                                                            selectedModule = RakaModule.DOWNLOADER
                                                            showToast("Loaded scanned URL into Downloader")
                                                        } else {
                                                            showToast("Enable Downloader module to download this URL")
                                                        }
                                                    },
                                                    onShowMessage = ::showToast,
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
        }
    }

    if (showThemeCustomizer) {
        ThemeCustomizerBottomSheet(
            themeSettings = themeSettings,
            biometricLockEnabled = biometricLockEnabled,
            enabledModuleCount = enabledModules.size,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectAccentColor = viewModel::setAccentColor,
            onToggleDynamicColor = viewModel::setUseDynamicColor,
            onToggleBiometricLock = { enabled ->
                runCatching {
                    val canAuth = BiometricManager.from(context).canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                    )
                    if (enabled && canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                        showToast("Set up Fingerprint or Screen Lock in Android Settings first.")
                    } else {
                        viewModel.setBiometricLockEnabled(enabled)
                        showToast(if (enabled) "Fingerprint App Lock enabled" else "Fingerprint App Lock disabled")
                    }
                }.onFailure {
                    showToast("Biometric authentication unavailable on this device.")
                }
            },
            onOpenModuleManager = viewModel::openModuleSetup,
            onDismiss = { showThemeCustomizer = false },
        )
    }
}

@Composable
private fun DynamicBottomModuleBar(
    modules: List<RakaModule>,
    selectedModule: RakaModule,
    onSelectModule: (RakaModule) -> Unit,
) {
    val statusColors = LocalStatusColors.current

    if (modules.size <= 5) {
        NavigationBar(
            containerColor = statusColors.glassSurface,
            tonalElevation = 0.dp,
        ) {
            modules.forEach { mod ->
                val selected = selectedModule == mod
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectModule(mod) },
                    icon = {
                        Icon(
                            imageVector = moduleIcon(mod),
                            contentDescription = mod.title,
                        )
                    },
                    label = {
                        Text(
                            text = mod.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.testTag("nav_tab_${mod.id}"),
                )
            }
        }
    } else {
        Surface(
            color = statusColors.glassSurface,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    modules.forEach { mod ->
                        val selected = selectedModule == mod
                        Column(
                            modifier = Modifier
                                .widthIn(min = 70.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { onSelectModule(mod) }
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("nav_tab_${mod.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = moduleIcon(mod),
                                contentDescription = mod.title,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = mod.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
