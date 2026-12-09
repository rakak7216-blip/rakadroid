package com.example.ui

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FocusGuardService
import com.example.data.BatteryTelemetry
import com.example.data.BleProximityDevice
import com.example.data.BluetoothHidManager
import com.example.data.BluetoothHidUiState
import com.example.data.BootloaderUnlockStatus
import com.example.data.CapabilityAdvice
import com.example.data.DeviceTelemetry
import com.example.data.DownloadTargetMode
import com.example.data.FocusDomainCheckResult
import com.example.data.FocusShieldRepository
import com.example.data.FocusShieldState
import com.example.data.NightShieldScheduler
import com.example.data.GuidesRepository
import com.example.data.HidGadgetStatus
import com.example.data.HidTransportMode
import com.example.data.InstalledAppInfo
import com.example.data.LocalNetworkSummary
import com.example.data.MediaDownloadUiState
import com.example.data.MediaDownloaderRepository
import com.example.data.MediaFormat
import com.example.data.MediaInfoPreview
import com.example.data.MiniTerminalRepository
import com.example.data.ModuleManagerRepository
import com.example.data.NetHardwareLabRepository
import com.example.data.NetworkHostInfo
import com.example.data.OtgControllerRepository
import com.example.data.OtgFlashPartition
import com.example.data.OtgFlashUiState
import com.example.data.OtgRemoteAction
import com.example.data.OtgTargetDevice
import com.example.data.PowerAction
import com.example.data.PowerToolsRepository
import com.example.data.QrScannerRepository
import com.example.data.RakaModule
import com.example.data.RemoteBootDumperRepository
import com.example.data.RemoteDumperUiState
import com.example.data.RemoteZipBootEntry
import com.example.data.RoadmapAndTroubleshooterData
import com.example.data.RoadmapPreferencesRepository
import com.example.data.RootCheckUiState
import com.example.data.RootGuide
import com.example.data.RootInspectorRepository
import com.example.data.ScannedQrPayload
import com.example.data.TerminalEntry
import com.example.data.ThemePreferencesRepository
import com.example.data.TroubleshooterItem
import com.example.data.WifiSecurityAuditItem
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.example.ui.theme.AppAccentColor
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ThemeSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class RootWikiViewModel(application: Application) : AndroidViewModel(application) {

    private val rootRepository = RootInspectorRepository(application)
    private val otgRepository = OtgControllerRepository(application)
    private val netLabRepository = NetHardwareLabRepository(application)
    private val btHidManager = BluetoothHidManager(application)
    private val terminalRepository = MiniTerminalRepository(application)
    private val themeRepository = ThemePreferencesRepository(application)
    private val mediaRepository = MediaDownloaderRepository(application)
    private val powerToolsRepository = PowerToolsRepository(application)
    private val remoteDumperRepository = RemoteBootDumperRepository(application)
    private val roadmapPrefsRepository = RoadmapPreferencesRepository(application)
    private val focusShieldRepository = FocusShieldRepository(application)
    private val qrScannerRepository = QrScannerRepository(application)
    private val moduleManagerRepository = ModuleManagerRepository(application)

    // On-Demand Modular Architecture State
    private val _hasCompletedModuleSetup = MutableStateFlow(moduleManagerRepository.hasCompletedSetup())
    val hasCompletedModuleSetup: StateFlow<Boolean> = _hasCompletedModuleSetup.asStateFlow()

    private val _showModuleSetup = MutableStateFlow(!moduleManagerRepository.hasCompletedSetup())
    val showModuleSetup: StateFlow<Boolean> = _showModuleSetup.asStateFlow()

    private val _enabledModules = MutableStateFlow(moduleManagerRepository.loadEnabledModules())
    val enabledModules: StateFlow<Set<RakaModule>> = _enabledModules.asStateFlow()

    fun openModuleSetup() {
        _showModuleSetup.value = true
    }

    fun closeModuleSetup() {
        if (_hasCompletedModuleSetup.value) {
            _showModuleSetup.value = false
        }
    }

    fun applyEnabledModules(selection: Set<RakaModule>) {
        val saved = moduleManagerRepository.saveEnabledModules(selection, markSetupCompleted = true)
        _enabledModules.value = saved
        _hasCompletedModuleSetup.value = true
        _showModuleSetup.value = false
    }

    // Voice & Persistent Preferences
    fun shouldPlayFirstLaunchIntro(): Boolean = !rootRepository.hasPlayedFirstLaunchIntro()

    fun markFirstLaunchIntroPlayed() {
        rootRepository.markFirstLaunchIntroPlayed()
    }

    private val _biometricLockEnabled = MutableStateFlow(rootRepository.isBiometricLockEnabled())
    val biometricLockEnabled: StateFlow<Boolean> = _biometricLockEnabled.asStateFlow()

    fun setBiometricLockEnabled(enabled: Boolean) {
        rootRepository.setBiometricLockEnabled(enabled)
        _biometricLockEnabled.value = enabled
    }

    private val _rootNewlyGrantedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val rootNewlyGrantedEvent: SharedFlow<Unit> = _rootNewlyGrantedEvent.asSharedFlow()

    private val _showSuperuserBanner = MutableStateFlow(false)
    val showSuperuserBanner: StateFlow<Boolean> = _showSuperuserBanner.asStateFlow()

    fun dismissSuperuserBanner() {
        _showSuperuserBanner.value = false
    }

    // Theme & UI Customizer
    val themeSettings: StateFlow<ThemeSettings> = themeRepository.themeSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeSettings(),
        )

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { themeRepository.setThemeMode(mode) }
    }

    fun setAccentColor(accent: AppAccentColor) {
        viewModelScope.launch { themeRepository.setAccentColor(accent) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { themeRepository.setUseDynamicColor(enabled) }
    }

    // Tab 1: Dashboard (Root, Hardware & Troubleshooter)
    private val _uiState = MutableStateFlow<RootCheckUiState?>(null)
    val uiState: StateFlow<RootCheckUiState?> = _uiState.asStateFlow()

    private val _troubleshooterQuery = MutableStateFlow("")
    val troubleshooterQuery: StateFlow<String> = _troubleshooterQuery.asStateFlow()

    val filteredTroubleshooterItems: StateFlow<List<TroubleshooterItem>> = _troubleshooterQuery
        .map { query ->
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                RoadmapAndTroubleshooterData.troubleshooterEntries
            } else {
                RoadmapAndTroubleshooterData.troubleshooterEntries.filter { item ->
                    item.title.lowercase().contains(q) ||
                        item.errorCode.lowercase().contains(q) ||
                        item.cause.lowercase().contains(q) ||
                        item.solution.lowercase().contains(q) ||
                        item.keywords.any { it.lowercase().contains(q) }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = RoadmapAndTroubleshooterData.troubleshooterEntries,
        )

    // Tab 4: Universal Downloader (Video + Direct Files)
    private val _mediaUrl = MutableStateFlow("")
    val mediaUrl: StateFlow<String> = _mediaUrl.asStateFlow()

    private val _selectedMediaFormat = MutableStateFlow(MediaFormat.MP4_1080P)
    val selectedMediaFormat: StateFlow<MediaFormat> = _selectedMediaFormat.asStateFlow()

    private val _downloadTargetMode = MutableStateFlow(DownloadTargetMode.AUTO)
    val downloadTargetMode: StateFlow<DownloadTargetMode> = _downloadTargetMode.asStateFlow()

    private val _mediaState = MutableStateFlow<MediaDownloadUiState>(MediaDownloadUiState.Idle)
    val mediaState: StateFlow<MediaDownloadUiState> = _mediaState.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private var activeDownloadJob: Job? = null
    private var activeProcessId: String? = null
    private var activeSystemDownloadId: Long? = null
    private var cachedPreviewInfo: MediaInfoPreview? = null

    // Roadmap & Focus Shield
    private val _completedRoadmapIds = MutableStateFlow(roadmapPrefsRepository.getCompletedStepIds())
    val completedRoadmapIds: StateFlow<Set<String>> = _completedRoadmapIds.asStateFlow()

    private val _focusShieldState = MutableStateFlow(focusShieldRepository.loadState())
    val focusShieldState: StateFlow<FocusShieldState> = _focusShieldState.asStateFlow()

    private val _focusDomainInput = MutableStateFlow("")
    val focusDomainInput: StateFlow<String> = _focusDomainInput.asStateFlow()

    private val _focusDomainCheckResult = MutableStateFlow<FocusDomainCheckResult?>(null)
    val focusDomainCheckResult: StateFlow<FocusDomainCheckResult?> = _focusDomainCheckResult.asStateFlow()

    // Power Tools (Remote Boot Dumper, Battery, APK Extractor)
    private val _romZipUrl = MutableStateFlow("")
    val romZipUrl: StateFlow<String> = _romZipUrl.asStateFlow()

    private val _remoteDumperState = MutableStateFlow<RemoteDumperUiState>(RemoteDumperUiState.Idle)
    val remoteDumperState: StateFlow<RemoteDumperUiState> = _remoteDumperState.asStateFlow()

    val batteryTelemetry: StateFlow<BatteryTelemetry?> = powerToolsRepository.observeBatteryTelemetry()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val _allInstalledApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = _allInstalledApps.asStateFlow()

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    private val _includeSystemApps = MutableStateFlow(false)
    val includeSystemApps: StateFlow<Boolean> = _includeSystemApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _extractingPackages = MutableStateFlow<Set<String>>(emptySet())
    val extractingPackages: StateFlow<Set<String>> = _extractingPackages.asStateFlow()

    private val _extractedAppPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val extractedAppPaths: StateFlow<Map<String, String>> = _extractedAppPaths.asStateFlow()

    val filteredInstalledApps: StateFlow<List<InstalledAppInfo>> = combine(
        _allInstalledApps,
        _appSearchQuery,
    ) { apps, query ->
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.appName.lowercase().contains(trimmed) ||
                    it.packageName.lowercase().contains(trimmed)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    // Guides
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _expandedGuideIds = MutableStateFlow(setOf("official_github_links"))
    val expandedGuideIds: StateFlow<Set<String>> = _expandedGuideIds.asStateFlow()

    val filteredGuides: StateFlow<List<RootGuide>> = _searchQuery
        .map { query ->
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                GuidesRepository.allGuides
            } else {
                val tokens = trimmed.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
                GuidesRepository.allGuides.filter { guide ->
                    val haystack = buildString {
                        append(guide.title).append(' ')
                        append(guide.category).append(' ')
                        append(guide.summary).append(' ')
                        append(guide.tags.joinToString(" ")).append(' ')
                        guide.sections.forEach { section ->
                            append(section.heading).append(' ')
                            append(section.points.joinToString(" ")).append(' ')
                        }
                        guide.commands.forEach { cmd ->
                            append(cmd.label).append(' ').append(cmd.command).append(' ')
                        }
                        guide.links.forEach { link ->
                            append(link.title).append(' ').append(link.subtitle).append(' ')
                        }
                    }.lowercase()
                    tokens.all { token -> haystack.contains(token) }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GuidesRepository.allGuides,
        )

    // OTG Flasher & Remote Controller
    private val _otgDevices = MutableStateFlow<List<OtgTargetDevice>>(emptyList())
    val otgDevices: StateFlow<List<OtgTargetDevice>> = _otgDevices.asStateFlow()

    private val _selectedOtgDeviceId = MutableStateFlow<Int?>(null)
    val selectedOtgDevice: StateFlow<OtgTargetDevice?> = combine(
        _otgDevices,
        _selectedOtgDeviceId,
    ) { devices, selectedId ->
        devices.firstOrNull { it.deviceId == selectedId } ?: devices.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    private val _otgBootloaderStatus = MutableStateFlow(BootloaderUnlockStatus.UNKNOWN)
    val otgBootloaderStatus: StateFlow<BootloaderUnlockStatus> = _otgBootloaderStatus.asStateFlow()

    private val _otgBootloaderRawOutput = MutableStateFlow("")
    val otgBootloaderRawOutput: StateFlow<String> = _otgBootloaderRawOutput.asStateFlow()

    private val _isQueryingOtgBootloader = MutableStateFlow(false)
    val isQueryingOtgBootloader: StateFlow<Boolean> = _isQueryingOtgBootloader.asStateFlow()

    private val _otgRemoteTorchOn = MutableStateFlow(false)
    val otgRemoteTorchOn: StateFlow<Boolean> = _otgRemoteTorchOn.asStateFlow()

    private val _selectedOtgImage = MutableStateFlow<OtgControllerRepository.SelectedImageInfo?>(null)
    val selectedOtgImage: StateFlow<OtgControllerRepository.SelectedImageInfo?> = _selectedOtgImage.asStateFlow()

    private val _selectedOtgPartition = MutableStateFlow(OtgFlashPartition.BOOT)
    val selectedOtgPartition: StateFlow<OtgFlashPartition> = _selectedOtgPartition.asStateFlow()

    private val _otgFlashState = MutableStateFlow<OtgFlashUiState>(OtgFlashUiState.Idle)
    val otgFlashState: StateFlow<OtgFlashUiState> = _otgFlashState.asStateFlow()

    private val _otgLogs = MutableStateFlow<List<String>>(emptyList())
    val otgLogs: StateFlow<List<String>> = _otgLogs.asStateFlow()

    // Net & Hardware Lab (Wi-Fi Security & WPS Audit, Nmap LAN, Hybrid USB + BT HID, BLE Proximity)
    private val _networkSummary = MutableStateFlow<LocalNetworkSummary?>(null)
    val networkSummary: StateFlow<LocalNetworkSummary?> = _networkSummary.asStateFlow()

    private val _wifiAuditResults = MutableStateFlow<List<WifiSecurityAuditItem>>(emptyList())
    val wifiAuditResults: StateFlow<List<WifiSecurityAuditItem>> = _wifiAuditResults.asStateFlow()

    private val _isScanningWifiSecurity = MutableStateFlow(false)
    val isScanningWifiSecurity: StateFlow<Boolean> = _isScanningWifiSecurity.asStateFlow()

    private val _subnetHosts = MutableStateFlow<List<NetworkHostInfo>>(emptyList())
    val subnetHosts: StateFlow<List<NetworkHostInfo>> = _subnetHosts.asStateFlow()

    private val _isScanningSubnet = MutableStateFlow(false)
    val isScanningSubnet: StateFlow<Boolean> = _isScanningSubnet.asStateFlow()

    private val _subnetScanProgress = MutableStateFlow(0f)
    val subnetScanProgress: StateFlow<Float> = _subnetScanProgress.asStateFlow()

    private var subnetScanJob: Job? = null

    private val _hidStatus = MutableStateFlow<HidGadgetStatus?>(null)
    val hidStatus: StateFlow<HidGadgetStatus?> = _hidStatus.asStateFlow()

    private val _hidTransportMode = MutableStateFlow(HidTransportMode.AUTO)
    val hidTransportMode: StateFlow<HidTransportMode> = _hidTransportMode.asStateFlow()

    val btHidState: StateFlow<BluetoothHidUiState> = btHidManager.state

    private val _hidTextInput = MutableStateFlow("")
    val hidTextInput: StateFlow<String> = _hidTextInput.asStateFlow()

    private val _bleDevicesMap = MutableStateFlow<Map<String, BleProximityDevice>>(emptyMap())
    val bleDevices: StateFlow<List<BleProximityDevice>> = _bleDevicesMap
        .map { map -> map.values.sortedByDescending { it.rssiDbm } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private val _isScanningBle = MutableStateFlow(false)
    val isScanningBle: StateFlow<Boolean> = _isScanningBle.asStateFlow()

    private val _bleStatusMessage = MutableStateFlow<String?>(null)
    val bleStatusMessage: StateFlow<String?> = _bleStatusMessage.asStateFlow()

    private var bleScanJob: Job? = null

    // Mini Termux Shell
    private val _terminalInput = MutableStateFlow("")
    val terminalInput: StateFlow<String> = _terminalInput.asStateFlow()

    private val _terminalUseRoot = MutableStateFlow(false)
    val terminalUseRoot: StateFlow<Boolean> = _terminalUseRoot.asStateFlow()

    private val _terminalWorkingPath = MutableStateFlow(terminalRepository.currentPath())
    val terminalWorkingPath: StateFlow<String> = _terminalWorkingPath.asStateFlow()

    private val _isRunningTerminalCmd = MutableStateFlow(false)
    val isRunningTerminalCmd: StateFlow<Boolean> = _isRunningTerminalCmd.asStateFlow()

    private val _terminalEntries = MutableStateFlow<List<TerminalEntry>>(emptyList())
    val terminalEntries: StateFlow<List<TerminalEntry>> = _terminalEntries.asStateFlow()

    private var terminalSeqId = 0L

    // ML Kit QR Scanner
    private val _qrLatestScan = MutableStateFlow<ScannedQrPayload?>(null)
    val qrLatestScan: StateFlow<ScannedQrPayload?> = _qrLatestScan.asStateFlow()

    private val _qrScanHistory = MutableStateFlow<List<ScannedQrPayload>>(emptyList())
    val qrScanHistory: StateFlow<List<ScannedQrPayload>> = _qrScanHistory.asStateFlow()

    private val _isScanningQrFromImage = MutableStateFlow(false)
    val isScanningQrFromImage: StateFlow<Boolean> = _isScanningQrFromImage.asStateFlow()

    private var lastLiveQrValue: String? = null
    private var lastLiveQrTimestampMs: Long = 0L

    init {
        loadInitialOrPersistedDeviceState()
        refreshInstalledApps()
        refreshOtgDevices()
        refreshNetworkSummary()
        refreshHidGadgetStatus()
        btHidManager.refreshSnapshot()
        refreshFocusShieldState()
        syncBackgroundGuardAndNightShield()
    }

    override fun onCleared() {
        super.onCleared()
        btHidManager.release()
    }

    private fun loadInitialOrPersistedDeviceState() {
        viewModelScope.launch {
            val (telemetry, advice) = rootRepository.getInitialOrPersistedState()
            if (_uiState.value == null) {
                _uiState.value = RootCheckUiState.Ready(telemetry, advice)
            }
            // Automatic Dual-Engine detection on launch (su -c id)
            runCatching {
                rootRepository.quickDetectRootOnLaunch()
            }.onSuccess { outcome ->
                _uiState.value = RootCheckUiState.Ready(outcome.telemetry, outcome.advice)
                if (outcome.newlyGrantedRoot) {
                    _showSuperuserBanner.value = true
                    _rootNewlyGrantedEvent.tryEmit(Unit)
                }
            }
        }
    }

    private fun syncBackgroundGuardAndNightShield() {
        viewModelScope.launch {
            val state = focusShieldRepository.loadState()
            _focusShieldState.value = state
            if (state.nightShieldScheduleEnabled) {
                NightShieldScheduler.scheduleDailyAlarms(getApplication())
            }
            val shouldStart = state.isDeviceAdminActive ||
                state.challengeRemainingMs > 0L ||
                state.focusSessionEndMs > System.currentTimeMillis() ||
                state.socialLimiterEnabled ||
                state.isNightWindowActiveNow
            if (shouldStart) {
                FocusGuardService.start(getApplication())
            }
        }
    }

    fun checkRootAndDevice() {
        if (_uiState.value is RootCheckUiState.Checking) return

        val current = _uiState.value
        val prevTelemetry: DeviceTelemetry?
        val prevAdvice: CapabilityAdvice?
        when (current) {
            is RootCheckUiState.Ready -> {
                prevTelemetry = current.telemetry
                prevAdvice = current.advice
            }
            is RootCheckUiState.Error -> {
                prevTelemetry = current.fallbackTelemetry
                prevAdvice = current.fallbackAdvice
            }
            else -> {
                prevTelemetry = null
                prevAdvice = null
            }
        }

        _uiState.value = RootCheckUiState.Checking(prevTelemetry, prevAdvice)

        viewModelScope.launch {
            runCatching {
                rootRepository.inspectRootAndDevice()
            }.onSuccess { outcome ->
                _uiState.value = RootCheckUiState.Ready(outcome.telemetry, outcome.advice)
                if (outcome.newlyGrantedRoot) {
                    _showSuperuserBanner.value = true
                    _rootNewlyGrantedEvent.tryEmit(Unit)
                }
            }.onFailure { throwable ->
                val (fallbackTelemetry, fallbackAdvice) = rootRepository.getInitialOrPersistedState()
                _uiState.value = RootCheckUiState.Error(
                    message = throwable.localizedMessage ?: "Inspection interrupted cleanly",
                    fallbackTelemetry = fallbackTelemetry,
                    fallbackAdvice = fallbackAdvice,
                )
            }
        }
    }

    fun onTroubleshooterQueryChange(query: String) {
        _troubleshooterQuery.value = query
    }

    fun triggerPowerReboot(
        action: PowerAction,
        onResult: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val result = rootRepository.executePowerReboot(action)
            result.onSuccess {
                onResult("Executing ${action.title}…")
            }.onFailure { err ->
                onResult(err.localizedMessage ?: "Root access required for ${action.title}")
            }
        }
    }

    // Focus Shield Actions
    fun refreshFocusShieldState() {
        _focusShieldState.value = focusShieldRepository.loadState()
    }

    fun buildActivateDeviceAdminIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(
                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                focusShieldRepository.getAdminComponentName(),
            )
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Enables strict time-locked uninstall protection for RakaDroid Focus Shield & Detox Challenge.",
            )
        }
    }

    fun deactivateDeviceAdmin(onMessage: (String) -> Unit) {
        focusShieldRepository.deactivateDeviceAdminIfUnlocked()
            .onSuccess { msg ->
                refreshFocusShieldState()
                onMessage(msg)
            }
            .onFailure { err ->
                refreshFocusShieldState()
                onMessage(err.localizedMessage ?: "Cannot deactivate yet")
            }
    }

    fun startStrictChallenge(days: Int, onMessage: (String) -> Unit) {
        val current = _focusShieldState.value
        if (current.challengeRemainingMs > 0L) {
            onMessage("Strict Challenge Day ${current.challengeCurrentDay} of ${current.challengeDaysTarget} is already locked.")
            return
        }
        focusShieldRepository.startStrictChallenge(days)
        val isRooted = (_uiState.value as? RootCheckUiState.Ready)?.telemetry?.isRooted == true
        if (isRooted) {
            viewModelScope.launch {
                focusShieldRepository.applyFamilyDnsWithRoot()
                focusShieldRepository.applyHostsBlockerWithRoot(
                    enableAdultDomains = true,
                    enableShortFormDomains = true,
                )
                focusShieldRepository.setUninstallBlockedWithRoot(true)
                refreshFocusShieldState()
            }
        } else {
            refreshFocusShieldState()
        }
        onMessage("$days-Day Strict Detox Challenge locked! Day 1 of $days active.")
    }

    fun selectAllBig4Targets(onMessage: (String) -> Unit) {
        val updated = focusShieldRepository.selectAllBig4Targets()
        _focusShieldState.update { it.copy(blockedPackages = updated) }
        onMessage("Armed Instagram, Facebook, TikTok & YouTube in blocker")
    }

    fun forceStopSelectedRoot(onMessage: (String) -> Unit) {
        val packages = _focusShieldState.value.blockedPackages
        viewModelScope.launch {
            focusShieldRepository.forceStopPackagesWithRoot(packages)
                .onSuccess { onMessage(it) }
                .onFailure { onMessage(it.localizedMessage ?: "Root required for am force-stop") }
        }
    }

    fun toggleRootUninstallBlock(blocked: Boolean, onMessage: (String) -> Unit) {
        if (!blocked && focusShieldRepository.isStrictChallengeActive()) {
            onMessage("Strict Streak Active: Root Uninstall Lock cannot be released until streak ends.")
            return
        }
        viewModelScope.launch {
            focusShieldRepository.setUninstallBlockedWithRoot(blocked)
                .onSuccess { msg ->
                    refreshFocusShieldState()
                    onMessage(msg)
                }
                .onFailure { err ->
                    onMessage(err.localizedMessage ?: "Root required for pm set-uninstall-blocked")
                }
        }
    }

    fun completeStrictChallenge(onMessage: (String) -> Unit) {
        focusShieldRepository.completeChallengeIfUnlocked()
            .onSuccess { msg ->
                refreshFocusShieldState()
                onMessage(msg)
            }
            .onFailure { err ->
                onMessage(err.localizedMessage ?: "Strict Mode Active: Locked until streak ends.")
            }
    }

    fun toggleNightShieldSchedule(enabled: Boolean, onMessage: (String) -> Unit) {
        if (!focusShieldRepository.setNightShieldScheduleEnabled(enabled)) {
            refreshFocusShieldState()
            onMessage("Strict Streak Active: Night-Shield settings are locked until your streak ends.")
            return
        }
        if (enabled && NightShieldScheduler.isWithinNightWindowNow()) {
            val isRooted = (_uiState.value as? RootCheckUiState.Ready)?.telemetry?.isRooted == true
            if (isRooted) {
                viewModelScope.launch {
                    focusShieldRepository.applyFamilyDnsWithRoot()
                    focusShieldRepository.applyHostsBlockerWithRoot(
                        enableAdultDomains = true,
                        enableShortFormDomains = true,
                    )
                    refreshFocusShieldState()
                }
            }
        }
        refreshFocusShieldState()
        onMessage(
            if (enabled) {
                "Auto Night-Shield scheduled daily (11:00 PM – 6:00 AM)"
            } else {
                "Night-Shield schedule disabled"
            },
        )
    }

    fun applyFamilyDnsWithRoot(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            focusShieldRepository.applyFamilyDnsWithRoot()
                .onSuccess { msg ->
                    refreshFocusShieldState()
                    onMessage(msg)
                }
                .onFailure { err ->
                    onMessage(err.localizedMessage ?: "Root required for Private DNS injection")
                }
        }
    }

    fun toggleSocialLimiter(enabled: Boolean, onMessage: (String) -> Unit) {
        if (!focusShieldRepository.setSocialLimiterEnabled(enabled)) {
            refreshFocusShieldState()
            onMessage("Strict Streak Active: Social & Reels Guard is locked until your streak ends.")
            return
        }
        refreshFocusShieldState()
        onMessage(
            if (enabled) "5-Min Daily Social Media Limiter enabled" else "Social Media Limiter disabled",
        )
    }

    fun startBackgroundGuardService(onMessage: (String) -> Unit) {
        FocusGuardService.start(getApplication())
        refreshFocusShieldState()
        onMessage("RakaDroid FocusGuardService active in background")
    }

    fun toggleShortsBlocker(enabled: Boolean) {
        if (!focusShieldRepository.setShortsBlockerEnabled(enabled)) {
            refreshFocusShieldState()
            return
        }
        _focusShieldState.update { it.copy(shortsBlockerEnabled = enabled) }
    }

    fun toggleAdultBlocker(enabled: Boolean) {
        if (!focusShieldRepository.setAdultBlockerEnabled(enabled)) {
            refreshFocusShieldState()
            return
        }
        _focusShieldState.update { it.copy(adultBlockerEnabled = enabled) }
    }

    fun grantSocialPassAfterPushups(onMessage: (String) -> Unit) {
        focusShieldRepository.grantFiveMinuteSocialPass()
        val isRooted = (_uiState.value as? RootCheckUiState.Ready)?.telemetry?.isRooted == true
        val blockedSnapshot = _focusShieldState.value.blockedPackages
        refreshFocusShieldState()
        if (isRooted) {
            viewModelScope.launch {
                focusShieldRepository.unsuspendSocialAppsForPassWithRoot(blockedSnapshot)
                refreshFocusShieldState()
            }
        }
        onMessage("5 Pushups Verified! 5-Minute Social/Reels Pass granted (Admin & DNS remain LOCKED).")
    }

    fun applyRootHostsBlocker(onMessage: (String) -> Unit) {
        val state = _focusShieldState.value
        viewModelScope.launch {
            focusShieldRepository.applyHostsBlockerWithRoot(
                enableAdultDomains = state.adultBlockerEnabled,
                enableShortFormDomains = state.shortsBlockerEnabled,
            ).onSuccess { msg ->
                refreshFocusShieldState()
                onMessage(msg)
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Root hosts injection failed")
            }
        }
    }

    fun onFocusDomainInputChange(value: String) {
        _focusDomainInput.value = value
    }

    fun checkFocusDomain() {
        val input = _focusDomainInput.value
        if (input.isBlank()) return
        val state = _focusShieldState.value
        _focusDomainCheckResult.value = focusShieldRepository.checkUrlAgainstBlocklist(
            rawInput = input,
            adultFilterEnabled = state.adultBlockerEnabled,
            shortsFilterEnabled = state.shortsBlockerEnabled,
        )
    }

    fun startFocusSession(minutes: Int, onMessage: (String) -> Unit) {
        if (minutes <= 0 && focusShieldRepository.isStrictChallengeActive()) {
            onMessage("Strict Streak Active: Study Lock cannot be stopped early during challenge.")
            return
        }
        val endMs = focusShieldRepository.startFocusSession(minutes)
        val packages = _focusShieldState.value.blockedPackages
        val isRooted = (_uiState.value as? RootCheckUiState.Ready)?.telemetry?.isRooted == true

        _focusShieldState.update {
            it.copy(
                focusSessionEndMs = endMs,
                focusSessionDurationMin = minutes.coerceAtLeast(0),
            )
        }

        if (isRooted && packages.isNotEmpty()) {
            viewModelScope.launch {
                focusShieldRepository.suspendSelectedAppsWithRoot(packages, suspend = minutes > 0)
                    .onSuccess { msg ->
                        onMessage(
                            if (minutes > 0) {
                                "Study Timer ${minutes}m active • $msg"
                            } else {
                                "Study timer ended • $msg"
                            },
                        )
                    }
                    .onFailure {
                        onMessage(
                            if (minutes > 0) "Study Timer active for $minutes minutes." else "Study timer stopped.",
                        )
                    }
            }
        } else {
            onMessage(
                if (minutes > 0) {
                    "Study Timer active for $minutes min (Normal Engine overlay guard armed)."
                } else {
                    "Study timer stopped."
                },
            )
        }
    }

    fun toggleFocusBlockedPackage(packageName: String) {
        if (focusShieldRepository.isStrictChallengeActive()) {
            refreshFocusShieldState()
            return
        }
        val updated = focusShieldRepository.toggleBlockedPackage(packageName)
        _focusShieldState.update { it.copy(blockedPackages = updated) }
    }

    fun suspendSelectedAppsWithRoot(suspend: Boolean, onMessage: (String) -> Unit) {
        val packages = _focusShieldState.value.blockedPackages
        viewModelScope.launch {
            focusShieldRepository.suspendSelectedAppsWithRoot(packages, suspend)
                .onSuccess { onMessage(it) }
                .onFailure { onMessage(it.localizedMessage ?: "Root operation failed") }
        }
    }

    // Downloader Actions
    fun onMediaUrlChange(url: String) {
        _mediaUrl.value = url
    }

    fun onMediaFormatSelected(format: MediaFormat) {
        _selectedMediaFormat.value = format
    }

    fun onDownloadTargetModeSelected(mode: DownloadTargetMode) {
        _downloadTargetMode.value = mode
    }

    fun updateDownloaderEngine(onMessage: (String) -> Unit) {
        if (_isUpdatingEngine.value) return
        _isUpdatingEngine.value = true
        viewModelScope.launch {
            runCatching {
                mediaRepository.updateEngine()
            }.onSuccess { msg ->
                onMessage(msg)
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Engine update failed. Check internet connection.")
            }
            _isUpdatingEngine.value = false
        }
    }

    fun fetchMediaInfo() {
        val url = _mediaUrl.value.trim()
        if (url.isEmpty()) {
            _mediaState.value = MediaDownloadUiState.Error("Please enter or paste a valid URL.")
            return
        }
        if (_mediaState.value is MediaDownloadUiState.Downloading) return

        _mediaState.value = MediaDownloadUiState.FetchingInfo(url)
        viewModelScope.launch {
            runCatching {
                mediaRepository.fetchVideoInfo(url)
            }.onSuccess { preview ->
                cachedPreviewInfo = preview
                _mediaState.value = MediaDownloadUiState.InfoReady(preview)
            }.onFailure { error ->
                _mediaState.value = MediaDownloadUiState.Error(
                    message = error.localizedMessage ?: "Failed to fetch metadata. Switch to Direct File or Update Engine.",
                    lastInfo = cachedPreviewInfo,
                )
            }
        }
    }

    fun startMediaDownload() {
        val url = _mediaUrl.value.trim()
        if (url.isEmpty()) {
            _mediaState.value = MediaDownloadUiState.Error("Please enter or paste a valid URL.")
            return
        }
        if (_mediaState.value is MediaDownloadUiState.Downloading) return

        val mode = _downloadTargetMode.value
        val useDirectFile = when (mode) {
            DownloadTargetMode.DIRECT_FILE -> true
            DownloadTargetMode.VIDEO_YTDLP -> false
            DownloadTargetMode.AUTO -> mediaRepository.isDirectFileUrl(url)
        }

        val processId = "rakadroid_${UUID.randomUUID()}"
        activeProcessId = processId
        activeSystemDownloadId = null

        activeDownloadJob = viewModelScope.launch {
            try {
                if (useDirectFile) {
                    val (fileNameGuess, _) = mediaRepository.inferFileNameAndMime(url)
                    _mediaState.value = MediaDownloadUiState.Downloading(
                        info = null,
                        progressPercent = 0f,
                        etaSeconds = -1L,
                        statusLine = "Starting Android DownloadManager for $fileNameGuess…",
                        processId = processId,
                        isDirectFile = true,
                    )

                    val outcome = mediaRepository.downloadDirectFile(
                        url = url,
                        onStarted = { dlId, name ->
                            activeSystemDownloadId = dlId
                            _mediaState.update { cur ->
                                if (cur is MediaDownloadUiState.Downloading && cur.processId == processId) {
                                    cur.copy(
                                        systemDownloadId = dlId,
                                        statusLine = "Queued $name (#$dlId) • Tap card to view",
                                    )
                                } else {
                                    cur
                                }
                            }
                        },
                        onProgress = { pct, line ->
                            _mediaState.update { cur ->
                                if (cur is MediaDownloadUiState.Downloading && cur.processId == processId) {
                                    cur.copy(progressPercent = pct, statusLine = line)
                                } else {
                                    cur
                                }
                            }
                        },
                    )

                    _mediaState.value = MediaDownloadUiState.Completed(
                        info = null,
                        savedPath = outcome.savedPath,
                        fileName = outcome.fileName,
                        contentUri = outcome.contentUri,
                        mimeType = outcome.mimeType,
                        isDirectFile = true,
                    )
                } else {
                    val format = _selectedMediaFormat.value
                    var preview = cachedPreviewInfo?.takeIf { it.url == url }
                    if (preview == null) {
                        _mediaState.value = MediaDownloadUiState.FetchingInfo(url)
                        preview = runCatching { mediaRepository.fetchVideoInfo(url) }.getOrNull()
                        if (preview != null) {
                            cachedPreviewInfo = preview
                        }
                    }

                    _mediaState.value = MediaDownloadUiState.Downloading(
                        info = preview,
                        progressPercent = 0f,
                        etaSeconds = -1L,
                        statusLine = "Starting ${format.label} (8 fragments, 403-safe)…",
                        processId = processId,
                        isDirectFile = false,
                    )

                    val outcome = mediaRepository.downloadMedia(
                        url = url,
                        format = format,
                        processId = processId,
                    ) { progress, eta, line ->
                        _mediaState.update { current ->
                            if (current is MediaDownloadUiState.Downloading && current.processId == processId) {
                                current.copy(
                                    progressPercent = progress,
                                    etaSeconds = eta,
                                    statusLine = line.ifBlank { current.statusLine },
                                )
                            } else {
                                current
                            }
                        }
                    }

                    _mediaState.value = MediaDownloadUiState.Completed(
                        info = preview,
                        savedPath = outcome.savedPath,
                        fileName = outcome.fileName,
                        contentUri = outcome.contentUri,
                        mimeType = format.mimeType,
                        isDirectFile = false,
                    )
                }
            } catch (_: CancellationException) {
                _mediaState.value = if (cachedPreviewInfo != null) {
                    MediaDownloadUiState.InfoReady(cachedPreviewInfo!!)
                } else {
                    MediaDownloadUiState.Idle
                }
            } catch (throwable: Throwable) {
                _mediaState.value = MediaDownloadUiState.Error(
                    message = throwable.localizedMessage ?: "Download failed. Try Direct File mode or Update Engine.",
                    lastInfo = cachedPreviewInfo,
                )
            } finally {
                activeProcessId = null
                activeSystemDownloadId = null
                activeDownloadJob = null
            }
        }
    }

    fun cancelMediaDownload() {
        val pid = activeProcessId
        if (pid != null) {
            mediaRepository.cancelDownload(pid)
        }
        val sysId = activeSystemDownloadId
        if (sysId != null) {
            mediaRepository.cancelDirectDownload(sysId)
        }
        activeDownloadJob?.cancel()
        activeProcessId = null
        activeSystemDownloadId = null
        activeDownloadJob = null
        _mediaState.value = if (cachedPreviewInfo != null) {
            MediaDownloadUiState.InfoReady(cachedPreviewInfo!!)
        } else {
            MediaDownloadUiState.Idle
        }
    }

    // Roadmap Actions
    fun toggleRoadmapStep(stepId: String) {
        _completedRoadmapIds.update { current ->
            val next = if (stepId in current) current - stepId else current + stepId
            roadmapPrefsRepository.saveCompletedStepIds(next)
            next
        }
    }

    // Remote Boot Image Dumper Actions
    fun onRomZipUrlChange(url: String) {
        _romZipUrl.value = url
    }

    fun inspectRemoteRomZip() {
        val url = _romZipUrl.value.trim()
        if (url.isEmpty()) {
            _remoteDumperState.value = RemoteDumperUiState.Error("Enter a direct ROM .zip download URL.")
            return
        }
        _remoteDumperState.value = RemoteDumperUiState.Inspecting(url)
        viewModelScope.launch {
            runCatching {
                remoteDumperRepository.inspectRemoteRomZip(url)
            }.onSuccess { (totalSize, entries) ->
                _remoteDumperState.value = RemoteDumperUiState.EntriesReady(
                    url = url,
                    totalZipSizeBytes = totalSize,
                    entries = entries,
                )
            }.onFailure { err ->
                _remoteDumperState.value = RemoteDumperUiState.Error(
                    err.localizedMessage ?: "Failed to inspect remote ZIP via HTTP Range.",
                )
            }
        }
    }

    fun dumpRemoteBootEntry(
        entry: RemoteZipBootEntry,
        onResult: (String) -> Unit,
    ) {
        val current = _remoteDumperState.value
        val (url, totalSize, entries) = when (current) {
            is RemoteDumperUiState.EntriesReady -> Triple(current.url, current.totalZipSizeBytes, current.entries)
            is RemoteDumperUiState.Extracted -> Triple(current.url, current.totalZipSizeBytes, current.entries)
            else -> return
        }

        _remoteDumperState.value = RemoteDumperUiState.Extracting(
            url = url,
            totalZipSizeBytes = totalSize,
            entries = entries,
            activeEntryPath = entry.fullPath,
            progressFraction = 0f,
        )

        viewModelScope.launch {
            runCatching {
                remoteDumperRepository.dumpBootEntry(url, entry) { fraction ->
                    _remoteDumperState.update { state ->
                        if (state is RemoteDumperUiState.Extracting) {
                            state.copy(progressFraction = fraction)
                        } else {
                            state
                        }
                    }
                }
            }.onSuccess { savedPath ->
                _remoteDumperState.value = RemoteDumperUiState.Extracted(
                    url = url,
                    totalZipSizeBytes = totalSize,
                    entries = entries,
                    savedPath = savedPath,
                    fileName = entry.fileName,
                )
                onResult("Dumped ${entry.fileName} to $savedPath")
            }.onFailure { err ->
                _remoteDumperState.value = RemoteDumperUiState.Error(
                    err.localizedMessage ?: "Failed to extract ${entry.fileName}",
                )
            }
        }
    }

    // Power Tools (APK Extractor) Actions
    fun refreshInstalledApps() {
        if (_isLoadingApps.value) return
        _isLoadingApps.value = true
        viewModelScope.launch {
            runCatching {
                powerToolsRepository.loadInstalledUserApps(includeSystemApps = _includeSystemApps.value)
            }.onSuccess { apps ->
                _allInstalledApps.value = apps
            }
            _isLoadingApps.value = false
        }
    }

    fun onAppSearchQueryChange(query: String) {
        _appSearchQuery.value = query
    }

    fun toggleIncludeSystemApps() {
        _includeSystemApps.update { !it }
        refreshInstalledApps()
    }

    fun extractApk(
        app: InstalledAppInfo,
        onResult: (String) -> Unit,
    ) {
        if (app.packageName in _extractingPackages.value) return
        _extractingPackages.update { it + app.packageName }

        viewModelScope.launch {
            runCatching {
                powerToolsRepository.extractApk(app)
            }.onSuccess { savedPath ->
                _extractedAppPaths.update { it + (app.packageName to savedPath) }
                onResult("Saved to $savedPath")
            }.onFailure { err ->
                onResult(err.localizedMessage ?: "APK extraction failed")
            }
            _extractingPackages.update { it - app.packageName }
        }
    }

    // Guides Actions
    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        if (query.isNotBlank()) {
            val matchingIds = filteredGuides.value.map { it.id }.toSet()
            if (matchingIds.isNotEmpty()) {
                _expandedGuideIds.update { it + matchingIds }
            }
        }
    }

    fun toggleGuideExpanded(guideId: String) {
        _expandedGuideIds.update { current ->
            if (guideId in current) current - guideId else current + guideId
        }
    }

    // OTG Flasher & Remote Controller Actions
    private fun appendOtgLog(line: String) {
        _otgLogs.update { (it + line).takeLast(60) }
    }

    fun clearOtgLogs() {
        _otgLogs.value = emptyList()
    }

    fun refreshOtgDevices(autoQueryIfFastboot: Boolean = true) {
        val found = otgRepository.scanConnectedTargetDevices()
        _otgDevices.value = found
        val currentId = _selectedOtgDeviceId.value
        val active = found.firstOrNull { it.deviceId == currentId } ?: found.firstOrNull()
        _selectedOtgDeviceId.value = active?.deviceId

        if (active == null) {
            _otgBootloaderStatus.value = BootloaderUnlockStatus.UNKNOWN
            _otgBootloaderRawOutput.value = ""
            return
        }

        appendOtgLog("$ Detected ${active.displayName} [${active.mode.label}] perm=${active.hasUsbPermission}")
        if (autoQueryIfFastboot && active.hasUsbPermission && active.hasFastbootInterface) {
            queryOtgBootloaderStatus()
        } else if (active.hasUsbPermission && active.hasAdbInterface && !active.hasFastbootInterface) {
            _otgBootloaderStatus.value = BootloaderUnlockStatus.UNAVAILABLE_IN_ADB
            _otgBootloaderRawOutput.value = "ADB mode active. Use 'Reboot Bootloader' to check fastboot getvar unlocked."
        }
    }

    fun selectOtgDevice(deviceId: Int) {
        _selectedOtgDeviceId.value = deviceId
        _otgBootloaderStatus.value = BootloaderUnlockStatus.UNKNOWN
        _otgBootloaderRawOutput.value = ""
    }

    fun requestOtgUsbPermission(deviceId: Int, onMessage: (String) -> Unit) {
        val requested = otgRepository.requestUsbPermission(deviceId)
        if (requested) {
            appendOtgLog("$ Requested USB Host permission for device #$deviceId")
        } else {
            onMessage("Could not request USB Host permission.")
        }
    }

    fun onOtgUsbPermissionBroadcast(deviceId: Int, granted: Boolean) {
        if (granted) {
            appendOtgLog("OK USB Host permission granted (device #$deviceId)")
            refreshOtgDevices(autoQueryIfFastboot = true)
        } else {
            appendOtgLog("ERROR USB Host permission denied by user")
            refreshOtgDevices(autoQueryIfFastboot = false)
        }
    }

    fun queryOtgBootloaderStatus() {
        val target = selectedOtgDevice.value ?: return
        if (_isQueryingOtgBootloader.value) return
        _isQueryingOtgBootloader.value = true
        appendOtgLog("> fastboot getvar unlocked")

        viewModelScope.launch {
            val result = otgRepository.queryBootloaderUnlockStatus(target.deviceId)
            result.onSuccess { res ->
                _otgBootloaderStatus.value = res.status
                _otgBootloaderRawOutput.value = res.rawOutput
                appendOtgLog("< ${res.rawOutput}")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Query failed"
                _otgBootloaderRawOutput.value = msg
                appendOtgLog("ERROR $msg")
            }
            _isQueryingOtgBootloader.value = false
        }
    }

    fun executeOtgRemoteAction(
        action: OtgRemoteAction,
        onMessage: (String) -> Unit,
    ) {
        val target = selectedOtgDevice.value
        if (target == null) {
            onMessage("No secondary Android phone connected over USB OTG.")
            return
        }
        val nextTorchState = if (action == OtgRemoteAction.TOGGLE_FLASHLIGHT) {
            !_otgRemoteTorchOn.value
        } else {
            _otgRemoteTorchOn.value
        }

        val cmdPreview = when {
            action == OtgRemoteAction.TOGGLE_FLASHLIGHT ->
                "adb shell cmd torch ${if (nextTorchState) "1" else "0"}"
            target.hasFastbootInterface && !target.hasAdbInterface -> action.fastbootCommandLabel
            else -> action.adbCommandLabel
        }
        appendOtgLog("> $cmdPreview")

        viewModelScope.launch {
            val result = otgRepository.executeRemoteAction(
                deviceId = target.deviceId,
                action = action,
                torchEnable = nextTorchState,
            )
            result.onSuccess { summary ->
                if (action == OtgRemoteAction.TOGGLE_FLASHLIGHT) {
                    _otgRemoteTorchOn.value = nextTorchState
                }
                appendOtgLog("OK $summary")
                onMessage(summary)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "${action.title} failed"
                appendOtgLog("ERROR $msg")
                onMessage(msg)
            }
        }
    }

    fun onOtgImagePicked(uri: Uri) {
        val info = otgRepository.inspectSelectedImageUri(uri)
        _selectedOtgImage.value = info
        _selectedOtgPartition.value = info.suggestedPartition
        _otgFlashState.value = OtgFlashUiState.Idle
        appendOtgLog("$ Selected ${info.fileName} -> partition '${info.suggestedPartition.partitionName}'")
    }

    fun selectOtgPartition(partition: OtgFlashPartition) {
        _selectedOtgPartition.value = partition
    }

    fun flashSelectedOtgImage(onMessage: (String) -> Unit) {
        val target = selectedOtgDevice.value
        val image = _selectedOtgImage.value
        val partition = _selectedOtgPartition.value
        if (target == null || image == null) {
            onMessage("Select a connected Fastboot OTG device and a .img file first.")
            return
        }
        if (_otgFlashState.value is OtgFlashUiState.Busy) return

        appendOtgLog("> fastboot flash ${partition.partitionName} ${image.fileName}")
        _otgFlashState.value = OtgFlashUiState.Busy("Preparing USB OTG flash…", 0.02f)

        viewModelScope.launch {
            val result = otgRepository.flashImageSafely(
                deviceId = target.deviceId,
                imageUri = image.uri,
                fileName = image.fileName,
                partition = partition,
            ) { fraction, statusLine ->
                _otgFlashState.value = OtgFlashUiState.Busy(statusLine, fraction)
            }
            result.onSuccess { msg ->
                _otgFlashState.value = OtgFlashUiState.Success(msg)
                appendOtgLog("OK $msg")
                onMessage(msg)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Flash failed safely."
                _otgFlashState.value = OtgFlashUiState.Error(msg)
                appendOtgLog("ERROR $msg")
                onMessage(msg)
            }
        }
    }

    // Net & Hardware Lab Actions
    fun refreshNetworkSummary() {
        viewModelScope.launch {
            _networkSummary.value = netLabRepository.getLocalNetworkSummary()
            netLabRepository.scanNearbyWifiSecurity().onSuccess { list ->
                _wifiAuditResults.value = list
            }
        }
    }

    fun scanWifiSecurity(onMessage: (String) -> Unit) {
        if (_isScanningWifiSecurity.value) return
        _isScanningWifiSecurity.value = true
        viewModelScope.launch {
            netLabRepository.scanNearbyWifiSecurity()
                .onSuccess { list ->
                    _wifiAuditResults.value = list
                    val openOrRisky = list.count { it.riskLevel.severityRank <= 2 }
                    onMessage("Audited ${list.size} Wi-Fi AP(s) ($openOrRisky warning/critical)")
                }
                .onFailure { err ->
                    onMessage(err.localizedMessage ?: "Wi-Fi scan permission required")
                }
            _isScanningWifiSecurity.value = false
        }
    }

    fun startSubnetAudit(onMessage: (String) -> Unit) {
        if (_isScanningSubnet.value) return
        _isScanningSubnet.value = true
        _subnetScanProgress.value = 0f

        subnetScanJob = viewModelScope.launch {
            runCatching {
                val summary = netLabRepository.getLocalNetworkSummary()
                _networkSummary.value = summary
                netLabRepository.scanSubnetAndCameras(summary.subnetPrefix, summary.localIp) { fraction ->
                    _subnetScanProgress.value = fraction
                }
            }.onSuccess { hosts ->
                _subnetHosts.value = hosts
                val camCount = hosts.count { it.isCameraSuspect }
                onMessage("Found ${hosts.size} LAN host(s) ($camCount camera suspect)")
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Subnet audit failed")
            }
            _isScanningSubnet.value = false
        }
    }

    fun refreshHidGadgetStatus() {
        viewModelScope.launch {
            _hidStatus.value = netLabRepository.inspectHidGadgets()
            btHidManager.refreshSnapshot()
        }
    }

    fun selectHidTransportMode(mode: HidTransportMode) {
        _hidTransportMode.value = mode
    }

    fun mountUsbHidConfigFs(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            netLabRepository.mountUsbHidGadgetConfigFs()
                .onSuccess { msg ->
                    refreshHidGadgetStatus()
                    onMessage(msg)
                }
                .onFailure { err ->
                    onMessage(err.localizedMessage ?: "ConfigFS mount failed")
                }
        }
    }

    fun enableBluetoothHid(onMessage: (String) -> Unit) {
        btHidManager.initializeAndRegister()
            .onSuccess { onMessage(it) }
            .onFailure { onMessage(it.localizedMessage ?: "Bluetooth HID unavailable") }
    }

    fun connectBtHidHost(address: String, onMessage: (String) -> Unit) {
        btHidManager.connectToHost(address)
            .onSuccess { onMessage(it) }
            .onFailure { onMessage(it.localizedMessage ?: "Failed to connect BT host") }
    }

    fun disconnectBtHidHost() {
        btHidManager.disconnectHost()
    }

    private fun shouldUseUsbGadgetForKeyboard(): Boolean {
        return when (_hidTransportMode.value) {
            HidTransportMode.USB_GADGET -> true
            HidTransportMode.BLUETOOTH_HID -> false
            HidTransportMode.AUTO -> _hidStatus.value?.keyboardPresent == true
        }
    }

    private fun shouldUseUsbGadgetForMouse(): Boolean {
        return when (_hidTransportMode.value) {
            HidTransportMode.USB_GADGET -> true
            HidTransportMode.BLUETOOTH_HID -> false
            HidTransportMode.AUTO -> _hidStatus.value?.mousePresent == true
        }
    }

    fun onHidTextInputChange(value: String) {
        _hidTextInput.value = value
    }

    fun sendHidCtrlAltT(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            if (shouldUseUsbGadgetForKeyboard()) {
                netLabRepository.sendHidShortcut(modifier = 0x05, keyCode = 0x17)
                    .onSuccess { onMessage("Sent Ctrl+Alt+T via /dev/hidg0") }
                    .onFailure { onMessage(it.localizedMessage ?: "HID shortcut failed") }
            } else {
                btHidManager.sendKeyboardShortcut(modifier = 0x05, keyCode = 0x17)
                    .onSuccess { onMessage("Sent Ctrl+Alt+T via Bluetooth HID") }
                    .onFailure { onMessage(it.localizedMessage ?: "Bluetooth HID shortcut failed") }
            }
        }
    }

    fun sendHidWinR(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            if (shouldUseUsbGadgetForKeyboard()) {
                netLabRepository.sendHidShortcut(modifier = 0x08, keyCode = 0x15)
                    .onSuccess { onMessage("Sent Win+R via /dev/hidg0") }
                    .onFailure { onMessage(it.localizedMessage ?: "HID shortcut failed") }
            } else {
                btHidManager.sendKeyboardShortcut(modifier = 0x08, keyCode = 0x15)
                    .onSuccess { onMessage("Sent Win+R via Bluetooth HID") }
                    .onFailure { onMessage(it.localizedMessage ?: "Bluetooth HID shortcut failed") }
            }
        }
    }

    fun sendHidTextToPc(onMessage: (String) -> Unit) {
        val text = _hidTextInput.value
        if (text.isBlank()) return
        viewModelScope.launch {
            if (shouldUseUsbGadgetForKeyboard()) {
                netLabRepository.sendHidText(text, appendEnter = true)
                    .onSuccess { count ->
                        _hidTextInput.value = ""
                        onMessage("Typed $count keystroke(s) + Enter via /dev/hidg0")
                    }
                    .onFailure { onMessage(it.localizedMessage ?: "HID text send failed") }
            } else {
                btHidManager.sendText(text, appendEnter = true)
                    .onSuccess { count ->
                        _hidTextInput.value = ""
                        onMessage("Typed $count keystroke(s) + Enter via Bluetooth HID")
                    }
                    .onFailure { onMessage(it.localizedMessage ?: "Bluetooth HID text send failed") }
            }
        }
    }

    fun sendHidMouseMove(dx: Int, dy: Int) {
        viewModelScope.launch {
            if (shouldUseUsbGadgetForMouse()) {
                netLabRepository.sendHidMouseDelta(dx, dy)
            } else {
                btHidManager.sendMouseMove(dx, dy)
            }
        }
    }

    fun sendHidMouseClick(rightClick: Boolean, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            if (shouldUseUsbGadgetForMouse()) {
                netLabRepository.sendHidMouseClick(rightClick)
                    .onFailure { onMessage(it.localizedMessage ?: "Mouse HID click failed") }
            } else {
                btHidManager.sendMouseClick(rightClick)
                    .onFailure { onMessage(it.localizedMessage ?: "Bluetooth HID click failed") }
            }
        }
    }

    fun toggleBleScan() {
        if (_isScanningBle.value) {
            bleScanJob?.cancel()
            bleScanJob = null
            _isScanningBle.value = false
            _bleStatusMessage.value = "BLE scan paused (${_bleDevicesMap.value.size} devices cached)."
            return
        }

        _bleDevicesMap.value = emptyMap()
        _bleStatusMessage.value = "Scanning nearby Bluetooth Low Energy devices…"
        _isScanningBle.value = true

        bleScanJob = viewModelScope.launch {
            netLabRepository.observeBleScan().collect { event ->
                when (event) {
                    is NetHardwareLabRepository.BleScanEvent.DeviceFound -> {
                        _bleDevicesMap.update { current ->
                            current + (event.device.macAddress to event.device)
                        }
                    }
                    is NetHardwareLabRepository.BleScanEvent.Error -> {
                        _bleStatusMessage.value = event.message
                        _isScanningBle.value = false
                        bleScanJob?.cancel()
                    }
                }
            }
        }
    }

    // Mini Termux Shell Actions
    fun onTerminalInputChange(value: String) {
        _terminalInput.value = value
    }

    fun onToggleTerminalRoot(enabled: Boolean) {
        _terminalUseRoot.value = enabled
    }

    fun clearTerminalEntries() {
        _terminalEntries.value = emptyList()
    }

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty() || _isRunningTerminalCmd.value) return
        _terminalInput.value = ""
        if (cmd.equals("clear", ignoreCase = true)) {
            clearTerminalEntries()
            return
        }

        _isRunningTerminalCmd.value = true
        val useRoot = _terminalUseRoot.value

        viewModelScope.launch {
            val (exitCode, output) = terminalRepository.executeCommand(cmd, useRoot = useRoot)
            _terminalWorkingPath.value = terminalRepository.currentPath()
            terminalSeqId++
            _terminalEntries.update { current ->
                (current + TerminalEntry(
                    id = terminalSeqId,
                    command = cmd,
                    isRoot = useRoot,
                    output = output,
                    exitCode = exitCode,
                )).takeLast(80)
            }
            _isRunningTerminalCmd.value = false
        }
    }

    // ML Kit QR Scanner Actions
    fun getQrScannerOptions(): BarcodeScannerOptions = qrScannerRepository.createScannerOptions()

    fun onLiveBarcodeDetected(barcode: Barcode): Boolean {
        val parsed = qrScannerRepository.parseBarcode(barcode) ?: return false
        val now = System.currentTimeMillis()
        if (parsed.rawValue == lastLiveQrValue && (now - lastLiveQrTimestampMs) < 2_500L) {
            return false
        }
        lastLiveQrValue = parsed.rawValue
        lastLiveQrTimestampMs = now
        recordQrScan(parsed)
        return true
    }

    fun scanQrFromGalleryUri(uri: Uri, onMessage: (String) -> Unit) {
        if (_isScanningQrFromImage.value) return
        _isScanningQrFromImage.value = true
        viewModelScope.launch {
            qrScannerRepository.scanBarcodesFromImageUri(uri)
                .onSuccess { results ->
                    if (results.isEmpty()) {
                        onMessage("No QR or 2D configuration code found in the selected image.")
                    } else {
                        results.reversed().forEach { recordQrScan(it) }
                        onMessage("Decoded ${results.size} QR code(s) via ML Kit.")
                    }
                }
                .onFailure { err ->
                    onMessage(err.localizedMessage ?: "Failed to decode image with ML Kit.")
                }
            _isScanningQrFromImage.value = false
        }
    }

    fun selectQrHistoryItem(item: ScannedQrPayload) {
        _qrLatestScan.value = item
    }

    fun resetQrCooldown() {
        lastLiveQrValue = null
        lastLiveQrTimestampMs = 0L
    }

    fun clearQrHistory() {
        _qrLatestScan.value = null
        _qrScanHistory.value = emptyList()
        resetQrCooldown()
    }

    private fun recordQrScan(payload: ScannedQrPayload) {
        _qrLatestScan.value = payload
        _qrScanHistory.update { existing ->
            val filtered = existing.filterNot { it.rawValue == payload.rawValue }
            (listOf(payload) + filtered).take(25)
        }
    }
}
