package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.BatteryTelemetry
import com.example.data.InstalledAppInfo
import com.example.data.RemoteDumperUiState
import com.example.data.RemoteZipBootEntry
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle

@Composable
fun PowerToolsScreen(
    biometricLockEnabled: Boolean,
    onToggleBiometricLock: (Boolean) -> Unit,
    romZipUrl: String,
    remoteDumperState: RemoteDumperUiState,
    onRomZipUrlChange: (String) -> Unit,
    onInspectRemoteZip: () -> Unit,
    onDumpRemoteEntry: (RemoteZipBootEntry) -> Unit,
    batteryTelemetry: BatteryTelemetry?,
    apps: List<InstalledAppInfo>,
    appSearchQuery: String,
    includeSystemApps: Boolean,
    isLoadingApps: Boolean,
    extractingPackages: Set<String>,
    extractedAppPaths: Map<String, String>,
    onAppSearchQueryChange: (String) -> Unit,
    onToggleSystemApps: () -> Unit,
    onRefreshApps: () -> Unit,
    onExtractApk: (InstalledAppInfo) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var pendingLegacyApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val app = pendingLegacyApp
        pendingLegacyApp = null
        if (app != null) {
            if (!granted) {
                onShowMessage("Storage permission denied; falling back to app Downloads folder.")
            }
            onExtractApk(app)
        }
    }

    fun requestExtract(app: InstalledAppInfo) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                onExtractApk(app)
            } else {
                pendingLegacyApp = app
                legacyPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        } else {
            onExtractApk(app)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "biometric_lock_card") {
                BiometricLockSettingCard(
                    enabled = biometricLockEnabled,
                    onToggle = { next ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val canAuth = BiometricManager.from(context).canAuthenticate(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                        )
                        if (next && canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                            onShowMessage("Set up Fingerprint, Face, or Screen Lock in Android Settings first.")
                        } else {
                            onToggleBiometricLock(next)
                            onShowMessage(
                                if (next) "Biometric App Lock enabled for next launch" else "Biometric App Lock disabled",
                            )
                        }
                    },
                )
            }

            item(key = "remote_boot_dumper") {
                RemoteBootImageDumperCard(
                    url = romZipUrl,
                    state = remoteDumperState,
                    onUrlChange = onRomZipUrlChange,
                    onInspect = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onInspectRemoteZip()
                    },
                    onDumpEntry = { entry ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDumpRemoteEntry(entry)
                    },
                    onShowMessage = onShowMessage,
                )
            }

            item(key = "battery_monitor") {
                BatteryMonitorCard(telemetry = batteryTelemetry)
            }

            item(key = "apk_extractor_header") {
                ApkExtractorHeader(
                    appCount = apps.size,
                    searchQuery = appSearchQuery,
                    includeSystemApps = includeSystemApps,
                    isLoading = isLoadingApps,
                    onSearchQueryChange = onAppSearchQueryChange,
                    onToggleSystemApps = onToggleSystemApps,
                    onRefresh = onRefreshApps,
                )
            }

            if (isLoadingApps && apps.isEmpty()) {
                item(key = "loading_apps") {
                    GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Scanning installed packages…",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            } else if (apps.isEmpty()) {
                item(key = "empty_apps") {
                    GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Android,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = "No matching apps found",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Adjust your search filter or toggle System Apps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = apps, key = { it.packageName }) { app ->
                    ApkExtractorAppRow(
                        app = app,
                        isExtracting = app.packageName in extractingPackages,
                        extractedPath = extractedAppPaths[app.packageName],
                        onExtractClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            requestExtract(app)
                        },
                    )
                }
            }

            item(key = "power_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun BiometricLockSettingCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = if (enabled) MaterialTheme.colorScheme.primary else null,
        modifier = Modifier.testTag("biometric_lock_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.power_biometric_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Require Fingerprint / Face / PIN via BiometricPrompt on launch",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("biometric_lock_switch"),
            )
        }
    }
}

@Composable
private fun RemoteBootImageDumperCard(
    url: String,
    state: RemoteDumperUiState,
    onUrlChange: (String) -> Unit,
    onInspect: () -> Unit,
    onDumpEntry: (RemoteZipBootEntry) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current
    val isBusy = state is RemoteDumperUiState.Inspecting || state is RemoteDumperUiState.Extracting

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.testTag("remote_boot_dumper_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.FolderZip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.power_dumper_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "HTTP Range ZIP Central Directory parser — dumps only boot.img / init_boot.img",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                placeholder = {
                    Text(
                        text = "Paste direct ROM .zip URL…",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    if (url.isNotEmpty()) {
                        IconButton(onClick = { onUrlChange("") }, enabled = !isBusy) {
                            Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear URL")
                        }
                    }
                },
                singleLine = true,
                enabled = !isBusy,
                shape = RoundedCornerShape(16.dp),
                colors = highContrastTextFieldColors(focusedBorder = MaterialTheme.colorScheme.secondary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("remote_zip_url_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val clip = clipboardManager.getText()?.text?.trim().orEmpty()
                        if (clip.isNotEmpty()) {
                            onUrlChange(clip)
                            onShowMessage("ROM ZIP URL pasted")
                        } else {
                            onShowMessage("Clipboard is empty")
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Paste")
                }

                Button(
                    onClick = onInspect,
                    enabled = !isBusy && url.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("inspect_remote_zip_button"),
                ) {
                    if (state is RemoteDumperUiState.Inspecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Inspecting…")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Inspect Remote ZIP")
                    }
                }
            }

            when (state) {
                is RemoteDumperUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                is RemoteDumperUiState.EntriesReady -> {
                    RemoteZipEntriesList(
                        totalZipSizeBytes = state.totalZipSizeBytes,
                        entries = state.entries,
                        activeEntryPath = null,
                        progressFraction = 0f,
                        onDump = onDumpEntry,
                    )
                }

                is RemoteDumperUiState.Extracting -> {
                    RemoteZipEntriesList(
                        totalZipSizeBytes = state.totalZipSizeBytes,
                        entries = state.entries,
                        activeEntryPath = state.activeEntryPath,
                        progressFraction = state.progressFraction,
                        onDump = onDumpEntry,
                    )
                }

                is RemoteDumperUiState.Extracted -> {
                    RemoteZipEntriesList(
                        totalZipSizeBytes = state.totalZipSizeBytes,
                        entries = state.entries,
                        activeEntryPath = null,
                        progressFraction = 1f,
                        onDump = onDumpEntry,
                    )
                    Surface(
                        color = statusColors.rooted.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, statusColors.rooted.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Saved ${state.fileName} -> ${state.savedPath}",
                            style = MonoCodeTextStyle,
                            color = statusColors.rooted,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun RemoteZipEntriesList(
    totalZipSizeBytes: Long,
    entries: List<RemoteZipBootEntry>,
    activeEntryPath: String?,
    progressFraction: Float,
    onDump: (RemoteZipBootEntry) -> Unit,
) {
    val totalMb = String.format("%.1f MB", totalZipSizeBytes / (1024f * 1024f))
    val statusColors = LocalStatusColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Remote ZIP size: $totalMb • Found ${entries.size} boot-related image(s)",
            style = MonoCodeTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (entries.isEmpty()) {
            Text(
                text = "No boot.img, init_boot.img, vendor_boot.img, or payload.bin found in Central Directory.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            entries.forEach { entry ->
                val sizeMb = String.format("%.1f MB", entry.uncompressedSize / (1024f * 1024f))
                val isExtractingThis = activeEntryPath == entry.fullPath
                val animatedProgress by animateFloatAsState(
                    targetValue = if (isExtractingThis) progressFraction else 0f,
                    animationSpec = spring(),
                    label = "remote_dump_progress",
                )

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
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${entry.fullPath} • $sizeMb",
                                    style = MonoCodeTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Button(
                                onClick = { onDump(entry) },
                                enabled = activeEntryPath == null && entry.isExtractableImage,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = if (entry.isExtractableImage) "Dump Image" else "OTA Payload",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }

                        if (isExtractingThis) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryMonitorCard(
    telemetry: BatteryTelemetry?,
) {
    val statusColors = LocalStatusColors.current
    val tempC = telemetry?.temperatureCelsius ?: 0f
    val tempAccent = when {
        tempC >= 42f -> statusColors.warning
        tempC >= 37f -> statusColors.unrooted
        else -> statusColors.rooted
    }
    val chargingAccent = if (telemetry?.isCharging == true) {
        statusColors.rooted
    } else {
        MaterialTheme.colorScheme.secondary
    }

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = chargingAccent,
        modifier = Modifier.testTag("battery_monitor_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        color = chargingAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (telemetry?.isCharging == true) {
                                    Icons.Filled.BatteryChargingFull
                                } else {
                                    Icons.Filled.BatteryStd
                                },
                                contentDescription = null,
                                tint = chargingAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.power_battery_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (telemetry != null) {
                                "${telemetry.levelPercent}% • ${telemetry.technology} • Health: ${telemetry.healthLabel}"
                            } else {
                                "Reading BatteryManager telemetry…"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (telemetry != null) {
                    Surface(
                        color = chargingAccent.copy(alpha = 0.16f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, chargingAccent.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = "${telemetry.levelPercent}%",
                            style = MonoCodeTextStyle,
                            color = chargingAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BatteryMetricPill(
                    label = "Temperature",
                    value = if (telemetry != null) {
                        String.format("%.1f °C", telemetry.temperatureCelsius)
                    } else {
                        "--"
                    },
                    subValue = if (telemetry != null) {
                        String.format("%.1f °F", telemetry.temperatureFahrenheit)
                    } else {
                        ""
                    },
                    icon = Icons.Filled.Thermostat,
                    accent = tempAccent,
                    modifier = Modifier.weight(1f),
                )

                BatteryMetricPill(
                    label = "Voltage",
                    value = if (telemetry != null) "${telemetry.voltageMv} mV" else "--",
                    subValue = if (telemetry != null) {
                        String.format("%.3f V", telemetry.voltageVolts)
                    } else {
                        ""
                    },
                    icon = Icons.Filled.Bolt,
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BatteryMetricPill(
                    label = "Charging Status",
                    value = telemetry?.chargingStatus ?: "--",
                    subValue = telemetry?.plugSource ?: "",
                    icon = Icons.Filled.BatteryChargingFull,
                    accent = chargingAccent,
                    modifier = Modifier.weight(1f),
                )

                BatteryMetricPill(
                    label = "Current Draw",
                    value = telemetry?.currentMa?.let { "${it} mA" } ?: "N/A",
                    subValue = if (telemetry?.isCharging == true) "Charging flow" else "Live sensor",
                    icon = Icons.Filled.Bolt,
                    accent = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BatteryMetricPill(
    label: String,
    value: String,
    subValue: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current

    Surface(
        color = statusColors.codeBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subValue.isNotBlank()) {
                Text(
                    text = subValue,
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ApkExtractorHeader(
    appCount: Int,
    searchQuery: String,
    includeSystemApps: Boolean,
    isLoading: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onToggleSystemApps: () -> Unit,
    onRefresh: () -> Unit,
) {
    val statusColors = LocalStatusColors.current

    GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.power_apk_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Saves to /sdcard/Download/RootWiki_APKs/ ($appCount apps)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("refresh_apps_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh app list",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Filter installed apps by name or package…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = highContrastTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_search_input"),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !includeSystemApps,
                    onClick = { if (includeSystemApps) onToggleSystemApps() },
                    label = { Text("User Apps") },
                )
                FilterChip(
                    selected = includeSystemApps,
                    onClick = { if (!includeSystemApps) onToggleSystemApps() },
                    label = { Text("Include System") },
                )
            }
        }
    }
}

@Composable
private fun ApkExtractorAppRow(
    app: InstalledAppInfo,
    isExtracting: Boolean,
    extractedPath: String?,
    onExtractClick: () -> Unit,
) {
    val statusColors = LocalStatusColors.current

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = if (extractedPath != null) statusColors.rooted else null,
        modifier = Modifier.testTag("apk_row_${app.packageName}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = app.appName,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Android,
                                contentDescription = app.appName,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.packageName,
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "v${app.versionName} • ${app.apkSizeMb}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Button(
                    onClick = onExtractClick,
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (extractedPath != null) {
                            statusColors.rooted.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (extractedPath != null) {
                            statusColors.rooted
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                    ),
                    modifier = Modifier.testTag("extract_apk_${app.packageName}"),
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (extractedPath != null) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.Download
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (extractedPath != null) "Extracted" else stringResource(R.string.btn_extract_apk),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (extractedPath != null) {
                Text(
                    text = extractedPath,
                    style = MonoCodeTextStyle,
                    color = statusColors.rooted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
