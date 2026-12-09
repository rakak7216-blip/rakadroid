package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BootloaderUnlockStatus
import com.example.data.OtgConnectionMode
import com.example.data.OtgControllerRepository
import com.example.data.OtgFlashPartition
import com.example.data.OtgFlashUiState
import com.example.data.OtgRemoteAction
import com.example.data.OtgTargetDevice
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle

@Composable
fun OtgFlasherScreen(
    devices: List<OtgTargetDevice>,
    selectedDevice: OtgTargetDevice?,
    bootloaderStatus: BootloaderUnlockStatus,
    bootloaderRawOutput: String,
    isQueryingBootloader: Boolean,
    remoteTorchOn: Boolean,
    selectedImage: OtgControllerRepository.SelectedImageInfo?,
    selectedPartition: OtgFlashPartition,
    flashState: OtgFlashUiState,
    otgLogs: List<String>,
    onScanDevices: () -> Unit,
    onSelectDevice: (Int) -> Unit,
    onRequestPermission: (Int) -> Unit,
    onQueryBootloaderStatus: () -> Unit,
    onExecuteRemoteAction: (OtgRemoteAction) -> Unit,
    onImagePicked: (Uri) -> Unit,
    onSelectPartition: (OtgFlashPartition) -> Unit,
    onConfirmFlash: () -> Unit,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val statusColors = LocalStatusColors.current

    var showFlashConfirmDialog by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImagePicked(uri)
        }
    }

    if (showFlashConfirmDialog && selectedImage != null && selectedDevice != null) {
        AlertDialog(
            onDismissRequest = { showFlashConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = "Flash ${selectedPartition.partitionName} via USB OTG?")
            },
            text = {
                Text(
                    text = "Target: ${selectedDevice.displayName}\n" +
                        "Image: ${selectedImage.fileName}\n" +
                        "Command: fastboot flash ${selectedPartition.partitionName} ${selectedImage.fileName}\n\n" +
                        "Keep the USB OTG cable connected until flashing finishes.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showFlashConfirmDialog = false
                        onConfirmFlash()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Flash Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFlashConfirmDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    val isFlashing = flashState is OtgFlashUiState.Busy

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
            item(key = "otg_connection_card") {
                OtgConnectionHeroCard(
                    devices = devices,
                    selectedDevice = selectedDevice,
                    bootloaderStatus = bootloaderStatus,
                    bootloaderRawOutput = bootloaderRawOutput,
                    isQueryingBootloader = isQueryingBootloader,
                    onScanDevices = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScanDevices()
                    },
                    onSelectDevice = onSelectDevice,
                    onRequestPermission = { id ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRequestPermission(id)
                    },
                    onQueryBootloaderStatus = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onQueryBootloaderStatus()
                    },
                )
            }

            item(key = "otg_remote_actions_card") {
                OtgRemoteActionsCard(
                    selectedDevice = selectedDevice,
                    remoteTorchOn = remoteTorchOn,
                    isBusy = isFlashing,
                    onExecuteAction = { action ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onExecuteRemoteAction(action)
                    },
                )
            }

            item(key = "otg_boot_flasher_card") {
                OtgBootImageFlasherCard(
                    selectedDevice = selectedDevice,
                    selectedImage = selectedImage,
                    selectedPartition = selectedPartition,
                    flashState = flashState,
                    onPickImage = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        imagePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onSelectPartition = onSelectPartition,
                    onFlashClick = {
                        if (selectedDevice == null) {
                            onShowMessage("Connect a secondary Android phone via USB OTG first.")
                        } else if (!selectedDevice.hasUsbPermission) {
                            onRequestPermission(selectedDevice.deviceId)
                        } else if (selectedImage == null) {
                            onShowMessage("Select boot.img or init_boot.img first.")
                        } else {
                            showFlashConfirmDialog = true
                        }
                    },
                )
            }

            item(key = "otg_console_log_card") {
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("otg_console_card"),
                ) {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Terminal,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "USB Host Command Log",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        val full = otgLogs.joinToString("\n")
                                        if (full.isNotBlank()) {
                                            clipboardManager.setText(AnnotatedString(full))
                                            onShowMessage("OTG log copied")
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy OTG log",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(onClick = onClearLogs) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteSweep,
                                        contentDescription = "Clear OTG log",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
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
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (otgLogs.isEmpty()) {
                                    Text(
                                        text = "$ Ready. Connect a target Android device over USB-C OTG in ADB or Fastboot mode.",
                                        style = MonoCodeTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    otgLogs.takeLast(12).forEach { line ->
                                        Text(
                                            text = line,
                                            style = MonoCodeTextStyle,
                                            color = when {
                                                line.contains("ERROR", ignoreCase = true) ||
                                                    line.contains("FAIL", ignoreCase = true) -> statusColors.unrooted
                                                line.contains("OK", ignoreCase = true) ||
                                                    line.contains("Unlocked", ignoreCase = true) -> statusColors.rooted
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "otg_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun OtgConnectionHeroCard(
    devices: List<OtgTargetDevice>,
    selectedDevice: OtgTargetDevice?,
    bootloaderStatus: BootloaderUnlockStatus,
    bootloaderRawOutput: String,
    isQueryingBootloader: Boolean,
    onScanDevices: () -> Unit,
    onSelectDevice: (Int) -> Unit,
    onRequestPermission: (Int) -> Unit,
    onQueryBootloaderStatus: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val isConnected = selectedDevice != null
    val statusAccent = when {
        !isConnected -> MaterialTheme.colorScheme.onSurfaceVariant
        selectedDevice.hasUsbPermission -> statusColors.rooted
        else -> statusColors.warning
    }

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = if (isConnected) statusAccent else MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("otg_connection_card"),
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
                        color = statusAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isConnected) Icons.Filled.Usb else Icons.Filled.UsbOff,
                                contentDescription = "USB OTG Status",
                                tint = statusAccent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "OTG Flasher & Controller",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (isConnected) {
                                "${selectedDevice.displayName} (${selectedDevice.vendorIdHex}:${selectedDevice.productIdHex})"
                            } else {
                                "Bugjaeger-style USB Host ADB / Fastboot bridge"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = onScanDevices,
                    modifier = Modifier.testTag("otg_scan_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Scan USB OTG devices",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (devices.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    devices.forEach { dev ->
                        FilterChip(
                            selected = dev.deviceId == selectedDevice?.deviceId,
                            onClick = { onSelectDevice(dev.deviceId) },
                            label = { Text(dev.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            if (selectedDevice == null) {
                Surface(
                    color = statusColors.codeBackground,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "No Secondary Phone Detected via USB OTG",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Connect another Android phone using a USB-C to USB-C or OTG adapter in USB Debugging (ADB) or Bootloader (Fastboot) mode, then tap Refresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OtgInfoTile(
                        label = "Connection Mode",
                        value = selectedDevice.mode.label,
                        accent = if (selectedDevice.mode == OtgConnectionMode.FASTBOOT) {
                            statusColors.warning
                        } else {
                            statusColors.info
                        },
                        modifier = Modifier.weight(1f),
                    )

                    val lockAccent = when (bootloaderStatus) {
                        BootloaderUnlockStatus.UNLOCKED -> statusColors.rooted
                        BootloaderUnlockStatus.LOCKED -> statusColors.unrooted
                        else -> MaterialTheme.colorScheme.secondary
                    }
                    OtgInfoTile(
                        label = "Bootloader Status",
                        value = bootloaderStatus.label,
                        accent = lockAccent,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    text = "Serial: ${selectedDevice.serialNumber} • Path: ${selectedDevice.systemDeviceName}",
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (bootloaderRawOutput.isNotBlank()) {
                    Text(
                        text = bootloaderRawOutput,
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!selectedDevice.hasUsbPermission) {
                        Button(
                            onClick = { onRequestPermission(selectedDevice.deviceId) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("otg_grant_permission_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant USB Permission")
                        }
                    }

                    OutlinedButton(
                        onClick = onQueryBootloaderStatus,
                        enabled = selectedDevice.hasUsbPermission && !isQueryingBootloader,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("otg_check_unlock_button"),
                    ) {
                        if (isQueryingBootloader) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Checking…")
                        } else {
                            Icon(
                                imageVector = if (bootloaderStatus == BootloaderUnlockStatus.UNLOCKED) {
                                    Icons.Filled.LockOpen
                                } else {
                                    Icons.Filled.Lock
                                },
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Check Unlock (getvar)",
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

@Composable
private fun OtgInfoTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    Surface(
        color = statusColors.codeBackground,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OtgRemoteActionsCard(
    selectedDevice: OtgTargetDevice?,
    remoteTorchOn: Boolean,
    isBusy: Boolean,
    onExecuteAction: (OtgRemoteAction) -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val enabled = selectedDevice != null && selectedDevice.hasUsbPermission && !isBusy

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("otg_remote_actions_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                            imageVector = Icons.Filled.PowerSettingsNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Remote Device Actions",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "1-tap ADB / Fastboot commands sent over USB OTG",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OtgRemoteAction.entries.forEach { action ->
                    val commandLabel = when {
                        action == OtgRemoteAction.TOGGLE_FLASHLIGHT ->
                            "adb shell cmd torch ${if (remoteTorchOn) "0" else "1"}"
                        selectedDevice?.hasFastbootInterface == true && !selectedDevice.hasAdbInterface ->
                            action.fastbootCommandLabel
                        selectedDevice?.hasAdbInterface == true && !selectedDevice.hasFastbootInterface ->
                            action.adbCommandLabel
                        else -> "${action.adbCommandLabel} / ${action.fastbootCommandLabel}"
                    }

                    val actionTitle = if (action == OtgRemoteAction.TOGGLE_FLASHLIGHT) {
                        "${action.title} (${if (remoteTorchOn) "Turn OFF" else "Turn ON"})"
                    } else {
                        action.title
                    }

                    val accent = when (action) {
                        OtgRemoteAction.REBOOT_NORMAL -> MaterialTheme.colorScheme.primary
                        OtgRemoteAction.REBOOT_RECOVERY -> statusColors.unrooted
                        OtgRemoteAction.REBOOT_BOOTLOADER -> statusColors.warning
                        OtgRemoteAction.REBOOT_FASTBOOTD -> statusColors.info
                        OtgRemoteAction.TOGGLE_FLASHLIGHT -> MaterialTheme.colorScheme.secondary
                    }

                    val icon = when (action) {
                        OtgRemoteAction.REBOOT_NORMAL -> Icons.Filled.RestartAlt
                        OtgRemoteAction.REBOOT_RECOVERY -> Icons.Filled.BuildCircle
                        OtgRemoteAction.REBOOT_BOOTLOADER -> Icons.Filled.Terminal
                        OtgRemoteAction.REBOOT_FASTBOOTD -> Icons.Filled.DeveloperBoard
                        OtgRemoteAction.TOGGLE_FLASHLIGHT -> Icons.Filled.FlashlightOn
                    }

                    val rowEnabled = enabled && (
                        action != OtgRemoteAction.TOGGLE_FLASHLIGHT ||
                            selectedDevice?.hasAdbInterface == true
                        )

                    Surface(
                        color = statusColors.codeBackground.copy(alpha = if (rowEnabled) 1f else 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (rowEnabled) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = rowEnabled) { onExecuteAction(action) }
                            .testTag("otg_action_${action.name.lowercase()}"),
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
                                        contentDescription = actionTitle,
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
                                    text = actionTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = commandLabel,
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
private fun OtgBootImageFlasherCard(
    selectedDevice: OtgTargetDevice?,
    selectedImage: OtgControllerRepository.SelectedImageInfo?,
    selectedPartition: OtgFlashPartition,
    flashState: OtgFlashUiState,
    onPickImage: () -> Unit,
    onSelectPartition: (OtgFlashPartition) -> Unit,
    onFlashClick: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val isBusy = flashState is OtgFlashUiState.Busy
    val animatedProgress by animateFloatAsState(
        targetValue = (flashState as? OtgFlashUiState.Busy)?.progressFraction ?: 0f,
        animationSpec = spring(),
        label = "otg_flash_progress",
    )

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.testTag("otg_flasher_card"),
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
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.FlashOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Remote Boot Image Flasher",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Safely select & flash boot.img or init_boot.img over Fastboot OTG",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OtgFlashPartition.entries.forEach { part ->
                    FilterChip(
                        selected = selectedPartition == part,
                        onClick = { if (!isBusy) onSelectPartition(part) },
                        label = { Text(part.fileExample) },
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
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedImage?.let { info ->
                            val mb = if (info.sizeBytes > 0) {
                                String.format(" (%.1f MB)", info.sizeBytes / (1024f * 1024f))
                            } else {
                                ""
                            }
                            "Selected: ${info.fileName}$mb"
                        } ?: "No boot.img / init_boot.img selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Command: fastboot flash ${selectedPartition.partitionName} ${selectedImage?.fileName ?: selectedPartition.fileExample}",
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onPickImage,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("otg_pick_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick .img")
                }

                Button(
                    onClick = onFlashClick,
                    enabled = !isBusy && selectedImage != null && selectedDevice != null,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("otg_flash_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlashOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBusy) "Flashing…" else "Flash ${selectedPartition.partitionName}")
                }
            }

            when (flashState) {
                is OtgFlashUiState.Busy -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                        )
                        Text(
                            text = flashState.statusLine,
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                is OtgFlashUiState.Success -> {
                    Surface(
                        color = statusColors.rooted.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, statusColors.rooted.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = statusColors.rooted,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = flashState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColors.rooted,
                            )
                        }
                    }
                }
                is OtgFlashUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = flashState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}
