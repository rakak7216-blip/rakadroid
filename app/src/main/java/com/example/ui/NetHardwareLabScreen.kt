package com.example.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiFind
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BleProximityDevice
import com.example.data.BluetoothHidUiState
import com.example.data.HidGadgetStatus
import com.example.data.HidTransportMode
import com.example.data.LocalNetworkSummary
import com.example.data.NetworkHostInfo
import com.example.data.WifiRiskLevel
import com.example.data.WifiSecurityAuditItem
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle
import kotlin.math.roundToInt

private enum class NetLabSubTab(val label: String) {
    WIFI_CAM("Wi-Fi & LAN"),
    USB_HID("HID Control"),
    BLE_SCAN("BLE Radar"),
}

@Composable
fun NetHardwareLabScreen(
    isRooted: Boolean,
    networkSummary: LocalNetworkSummary?,
    wifiAuditResults: List<WifiSecurityAuditItem>,
    isScanningWifiSecurity: Boolean,
    subnetHosts: List<NetworkHostInfo>,
    isScanningSubnet: Boolean,
    subnetScanProgress: Float,
    hidStatus: HidGadgetStatus?,
    hidTransportMode: HidTransportMode,
    btHidState: BluetoothHidUiState,
    hidTextInput: String,
    bleDevices: List<BleProximityDevice>,
    isScanningBle: Boolean,
    bleStatusMessage: String?,
    onRefreshNetworkSummary: () -> Unit,
    onScanWifiSecurity: () -> Unit,
    onStartSubnetScan: () -> Unit,
    onRefreshHidStatus: () -> Unit,
    onSelectHidTransportMode: (HidTransportMode) -> Unit,
    onMountUsbConfigFs: () -> Unit,
    onEnableBluetoothHid: () -> Unit,
    onConnectBtHost: (String) -> Unit,
    onDisconnectBtHost: () -> Unit,
    onHidShortcutCtrlAltT: () -> Unit,
    onHidShortcutWinR: () -> Unit,
    onHidTextChange: (String) -> Unit,
    onSendHidText: () -> Unit,
    onHidMouseMove: (Int, Int) -> Unit,
    onHidLeftClick: () -> Unit,
    onHidRightClick: () -> Unit,
    onToggleBleScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedSubTab by rememberSaveable { mutableStateOf(NetLabSubTab.WIFI_CAM) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NetLabSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = selectedSubTab == tab,
                    onClick = { selectedSubTab = tab },
                    label = {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.testTag("net_lab_tab_${tab.name.lowercase()}"),
                )
            }
        }

        when (selectedSubTab) {
            NetLabSubTab.WIFI_CAM -> WifiAndCameraAuditorTab(
                networkSummary = networkSummary,
                wifiAuditResults = wifiAuditResults,
                isScanningWifi = isScanningWifiSecurity,
                hosts = subnetHosts,
                isScanningSubnet = isScanningSubnet,
                progressFraction = subnetScanProgress,
                onRefreshSummary = onRefreshNetworkSummary,
                onScanWifiSecurity = onScanWifiSecurity,
                onStartSubnetScan = onStartSubnetScan,
            )
            NetLabSubTab.USB_HID -> HybridHidControllerTab(
                isRooted = isRooted,
                hidStatus = hidStatus,
                transportMode = hidTransportMode,
                btHidState = btHidState,
                textInput = hidTextInput,
                onRefreshStatus = onRefreshHidStatus,
                onSelectTransportMode = onSelectHidTransportMode,
                onMountConfigFs = onMountUsbConfigFs,
                onEnableBluetoothHid = onEnableBluetoothHid,
                onConnectBtHost = onConnectBtHost,
                onDisconnectBtHost = onDisconnectBtHost,
                onCtrlAltT = onHidShortcutCtrlAltT,
                onWinR = onHidShortcutWinR,
                onTextChange = onHidTextChange,
                onSendText = onSendHidText,
                onMouseMove = onHidMouseMove,
                onLeftClick = onHidLeftClick,
                onRightClick = onHidRightClick,
            )
            NetLabSubTab.BLE_SCAN -> BluetoothProximityTab(
                devices = bleDevices,
                isScanning = isScanningBle,
                statusMessage = bleStatusMessage,
                onToggleScan = onToggleBleScan,
            )
        }
    }
}

private enum class WifiScannerSubTab(val label: String) {
    WIFI_CAM("Wi-Fi & LAN"),
    BLE_SCAN("BLE Radar"),
    QR_SCAN("QR Scanner"),
}

@Composable
fun WifiLanScannerScreen(
    networkSummary: LocalNetworkSummary?,
    wifiAuditResults: List<WifiSecurityAuditItem>,
    isScanningWifiSecurity: Boolean,
    subnetHosts: List<NetworkHostInfo>,
    isScanningSubnet: Boolean,
    subnetScanProgress: Float,
    bleDevices: List<BleProximityDevice>,
    isScanningBle: Boolean,
    bleStatusMessage: String?,
    onRefreshNetworkSummary: () -> Unit,
    onScanWifiSecurity: () -> Unit,
    onStartSubnetScan: () -> Unit,
    onToggleBleScan: () -> Unit,
    qrScannerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedSubTab by rememberSaveable { mutableStateOf(WifiScannerSubTab.WIFI_CAM) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WifiScannerSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = selectedSubTab == tab,
                    onClick = { selectedSubTab = tab },
                    label = {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.testTag("wifi_scanner_tab_${tab.name.lowercase()}"),
                )
            }
        }

        when (selectedSubTab) {
            WifiScannerSubTab.WIFI_CAM -> WifiAndCameraAuditorTab(
                networkSummary = networkSummary,
                wifiAuditResults = wifiAuditResults,
                isScanningWifi = isScanningWifiSecurity,
                hosts = subnetHosts,
                isScanningSubnet = isScanningSubnet,
                progressFraction = subnetScanProgress,
                onRefreshSummary = onRefreshNetworkSummary,
                onScanWifiSecurity = onScanWifiSecurity,
                onStartSubnetScan = onStartSubnetScan,
            )
            WifiScannerSubTab.BLE_SCAN -> BluetoothProximityTab(
                devices = bleDevices,
                isScanning = isScanningBle,
                statusMessage = bleStatusMessage,
                onToggleScan = onToggleBleScan,
            )
            WifiScannerSubTab.QR_SCAN -> qrScannerContent()
        }
    }
}

@Composable
fun PcRemoteHidScreen(
    isRooted: Boolean,
    hidStatus: HidGadgetStatus?,
    hidTransportMode: HidTransportMode,
    btHidState: BluetoothHidUiState,
    hidTextInput: String,
    onRefreshHidStatus: () -> Unit,
    onSelectHidTransportMode: (HidTransportMode) -> Unit,
    onMountUsbConfigFs: () -> Unit,
    onEnableBluetoothHid: () -> Unit,
    onConnectBtHost: (String) -> Unit,
    onDisconnectBtHost: () -> Unit,
    onHidShortcutCtrlAltT: () -> Unit,
    onHidShortcutWinR: () -> Unit,
    onHidTextChange: (String) -> Unit,
    onSendHidText: () -> Unit,
    onHidMouseMove: (Int, Int) -> Unit,
    onHidLeftClick: () -> Unit,
    onHidRightClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        HybridHidControllerTab(
            isRooted = isRooted,
            hidStatus = hidStatus,
            transportMode = hidTransportMode,
            btHidState = btHidState,
            textInput = hidTextInput,
            onRefreshStatus = onRefreshHidStatus,
            onSelectTransportMode = onSelectHidTransportMode,
            onMountConfigFs = onMountUsbConfigFs,
            onEnableBluetoothHid = onEnableBluetoothHid,
            onConnectBtHost = onConnectBtHost,
            onDisconnectBtHost = onDisconnectBtHost,
            onCtrlAltT = onHidShortcutCtrlAltT,
            onWinR = onHidShortcutWinR,
            onTextChange = onHidTextChange,
            onSendText = onSendHidText,
            onMouseMove = onHidMouseMove,
            onLeftClick = onHidLeftClick,
            onRightClick = onHidRightClick,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WifiAndCameraAuditorTab(
    networkSummary: LocalNetworkSummary?,
    wifiAuditResults: List<WifiSecurityAuditItem>,
    isScanningWifi: Boolean,
    hosts: List<NetworkHostInfo>,
    isScanningSubnet: Boolean,
    progressFraction: Float,
    onRefreshSummary: () -> Unit,
    onScanWifiSecurity: () -> Unit,
    onStartSubnetScan: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        animationSpec = spring(),
        label = "subnet_scan_progress",
    )

    val criticalCount = wifiAuditResults.count { it.riskLevel == WifiRiskLevel.CRITICAL_OPEN }
    val highCount = wifiAuditResults.count { it.riskLevel == WifiRiskLevel.HIGH_WEP_TKIP }
    val wpsCount = wifiAuditResults.count { it.riskLevel == WifiRiskLevel.WARNING_WPS }

    LazyColumn(
        modifier = Modifier
            .widthIn(max = 900.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (criticalCount > 0 || highCount > 0 || wpsCount > 0) {
            item(key = "wifi_security_alert_banner") {
                val bannerColor = if (criticalCount > 0 || highCount > 0) {
                    statusColors.warning
                } else {
                    statusColors.unrooted
                }
                Surface(
                    color = bannerColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.5.dp, bannerColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(12.dp, RoundedCornerShape(20.dp), ambientColor = bannerColor, spotColor = bannerColor)
                        .testTag("wifi_security_alert_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Wi-Fi Security Alert",
                            tint = bannerColor,
                            modifier = Modifier.size(26.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "WI-FI SECURITY ALERT",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor,
                            )
                            Text(
                                text = "$criticalCount Open Unencrypted • $highCount WEP/TKIP • $wpsCount WPS-Enabled nearby",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        item(key = "wifi_security_scanner_card") {
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.testTag("wifi_wps_audit_card"),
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
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Nearby Wi-Fi Security & WPS Audit",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Audits Open, WEP/TKIP, WPS & WPA2/WPA3 networks (No Root Required)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onScanWifiSecurity()
                        },
                        enabled = !isScanningWifi,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_wifi_security_button"),
                    ) {
                        if (isScanningWifi) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Auditing Nearby Wi-Fi…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.WifiFind,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scan Nearby Wi-Fi Security (${wifiAuditResults.size})")
                        }
                    }
                }
            }
        }

        if (wifiAuditResults.isNotEmpty()) {
            items(items = wifiAuditResults, key = { "wifi_${it.bssid}_${it.ssid}" }) { ap ->
                val accent = when (ap.riskLevel) {
                    WifiRiskLevel.CRITICAL_OPEN -> statusColors.warning
                    WifiRiskLevel.HIGH_WEP_TKIP -> statusColors.warning
                    WifiRiskLevel.WARNING_WPS -> statusColors.unrooted
                    WifiRiskLevel.SECURE -> statusColors.rooted
                }
                val cardModifier = if (ap.riskLevel == WifiRiskLevel.CRITICAL_OPEN) {
                    Modifier.shadow(12.dp, RoundedCornerShape(18.dp), ambientColor = accent, spotColor = accent)
                } else {
                    Modifier
                }

                GlassSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    accentBorder = accent,
                    modifier = cardModifier,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ap.ssid,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = accent.copy(alpha = 0.20f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, accent),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (ap.riskLevel == WifiRiskLevel.SECURE) {
                                            Icons.Filled.GppGood
                                        } else {
                                            Icons.Filled.Warning
                                        },
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = ap.riskBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                }
                            }
                        }

                        Text(
                            text = "${ap.bssid} • ${ap.rssiDbm} dBm • ${ap.frequencyMhz} MHz",
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = ap.capabilities,
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "wifi_auditor_header") {
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("wifi_auditor_card"),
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
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Router,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Nmap-Style LAN & Camera Auditor",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Scans 1–254 + /proc/net/arp for latency, services & IP cameras (554/8000)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = onRefreshSummary) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh local network",
                                tint = MaterialTheme.colorScheme.primary,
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
                                text = "Network: ${networkSummary?.ssidLabel ?: "Detecting…"}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Local IP: ${networkSummary?.localIp ?: "--"} • Range: ${networkSummary?.subnetPrefix ?: "192.168.1"}.1–254",
                                style = MonoCodeTextStyle,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Ports: 21 FTP, 22 SSH, 23 Telnet, 53 DNS, 80 HTTP, 443 HTTPS, 554 RTSP, 8000 IP Cam, 8080 HTTP-Alt",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartSubnetScan()
                        },
                        enabled = !isScanningSubnet,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("start_wifi_audit_button"),
                    ) {
                        if (isScanningSubnet) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Scanning Subnet (${(progressFraction * 100).roundToInt()}%)…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Run Nmap-Style LAN & Camera Scan")
                        }
                    }

                    if (isScanningSubnet) {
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

        if (hosts.isEmpty()) {
            item(key = "wifi_empty_state") {
                GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Router,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "Tap 'Run Nmap-Style LAN & Camera Scan' to discover hosts & open ports",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(items = hosts, key = { it.ipAddress }) { host ->
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = if (host.isCameraSuspect) statusColors.unrooted else null,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = host.ipAddress,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (host.latencyMs != null) {
                                        Surface(
                                            color = statusColors.rooted.copy(alpha = 0.16f),
                                            shape = CircleShape,
                                        ) {
                                            Text(
                                                text = "${host.latencyMs} ms",
                                                style = MonoCodeTextStyle,
                                                color = statusColors.rooted,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "MAC: ${host.macAddress} • ${host.sourceLabel}",
                                    style = MonoCodeTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (host.isCameraSuspect) {
                                Surface(
                                    color = statusColors.unrooted.copy(alpha = 0.18f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, statusColors.unrooted),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Videocam,
                                            contentDescription = "CC / IP Camera",
                                            tint = statusColors.unrooted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "CC / IP Camera",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = statusColors.unrooted,
                                        )
                                    }
                                }
                            }
                        }

                        if (host.openPortInfos.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                host.openPortInfos.forEach { info ->
                                    val isCamPort = info.port == 554 || info.port == 8000
                                    Surface(
                                        color = if (isCamPort) {
                                            statusColors.unrooted.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                        },
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = ":${info.port} ${info.serviceName}",
                                            style = MonoCodeTextStyle,
                                            color = if (isCamPort) {
                                                statusColors.unrooted
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "No audited TCP ports (21,22,23,53,80,443,554,8000,8080) open",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HybridHidControllerTab(
    isRooted: Boolean,
    hidStatus: HidGadgetStatus?,
    transportMode: HidTransportMode,
    btHidState: BluetoothHidUiState,
    textInput: String,
    onRefreshStatus: () -> Unit,
    onSelectTransportMode: (HidTransportMode) -> Unit,
    onMountConfigFs: () -> Unit,
    onEnableBluetoothHid: () -> Unit,
    onConnectBtHost: (String) -> Unit,
    onDisconnectBtHost: () -> Unit,
    onCtrlAltT: () -> Unit,
    onWinR: () -> Unit,
    onTextChange: (String) -> Unit,
    onSendText: () -> Unit,
    onMouseMove: (Int, Int) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current
    var accumX by remember { mutableFloatStateOf(0f) }
    var accumY by remember { mutableFloatStateOf(0f) }

    val usbReady = hidStatus?.keyboardPresent == true || hidStatus?.mousePresent == true
    val activeTransportLabel = when (transportMode) {
        HidTransportMode.USB_GADGET -> "USB Gadget (/dev/hidg*)"
        HidTransportMode.BLUETOOTH_HID -> "Bluetooth HID (No Root)"
        HidTransportMode.AUTO -> if (usbReady) "USB Gadget (/dev/hidg*)" else "Bluetooth HID Fallback"
    }

    LazyColumn(
        modifier = Modifier
            .widthIn(max = 900.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hid_transport_selector_card") {
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = MaterialTheme.colorScheme.primary,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Hybrid PC Keyboard & Mouse",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Active Route: $activeTransportLabel",
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HidTransportMode.entries.forEach { mode ->
                            FilterChip(
                                selected = transportMode == mode,
                                onClick = { onSelectTransportMode(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "bt_hid_fallback_card") {
            val btConnected = btHidState.connectedHostName != null
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = if (btConnected) statusColors.rooted else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.testTag("bt_hid_status_card"),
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
                            color = (if (btConnected) statusColors.rooted else MaterialTheme.colorScheme.secondary)
                                .copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.BluetoothConnected,
                                    contentDescription = null,
                                    tint = if (btConnected) statusColors.rooted else MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bluetooth HID Fallback (No Root)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = btHidState.statusDetail,
                                style = MonoCodeTextStyle,
                                color = if (btConnected) statusColors.rooted else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                onEnableBluetoothHid()
                            },
                            enabled = btHidState.isSupported,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("enable_bt_hid_button"),
                        ) {
                            Text(if (btHidState.isAppRegistered) "BT HID Ready" else "Enable BT HID")
                        }

                        if (btConnected) {
                            OutlinedButton(
                                onClick = onDisconnectBtHost,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Disconnect PC")
                            }
                        }
                    }

                    if (btHidState.pairedHosts.isNotEmpty() && btHidState.isAppRegistered) {
                        Text(
                            text = "Paired Bluetooth PCs / Hosts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            btHidState.pairedHosts.take(5).forEach { host ->
                                val isThisHost = btHidState.connectedHostAddress == host.address
                                Surface(
                                    color = statusColors.codeBackground,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isThisHost) statusColors.rooted else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = host.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = host.address,
                                                style = MonoCodeTextStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { onConnectBtHost(host.address) },
                                            enabled = !isThisHost,
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(if (isThisHost) "Connected" else "Connect")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "hid_status_card") {
            val bothReady = hidStatus?.keyboardPresent == true && hidStatus.mousePresent
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = if (bothReady) statusColors.rooted else null,
                modifier = Modifier.testTag("usb_hid_status_card"),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Usb,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Wired USB HID Gadget",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    RootRequiredBadge(isRooted = isRooted)
                                }
                                Text(
                                    text = "/dev/hidg0 & /dev/hidg1",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = onRefreshStatus) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Check HID gadget nodes",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Text(
                        text = hidStatus?.detail ?: "Checking /dev/hidg0 & /dev/hidg1…",
                        style = MonoCodeTextStyle,
                        color = if (bothReady) statusColors.rooted else MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onMountConfigFs()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Auto-Mount ConfigFS USB HID (Root su)")
                    }
                }
            }
        }

        item(key = "hid_keyboard_card") {
            GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Keyboard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Keyboard Shortcuts & Text Sender",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCtrlAltT()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hid_ctrl_alt_t"),
                        ) {
                            Text("Ctrl + Alt + T")
                        }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onWinR()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hid_win_r"),
                        ) {
                            Text("Win + R")
                        }
                    }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = onTextChange,
                        placeholder = { Text("Type text or command to send to PC…") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = highContrastTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSendText()
                        },
                        enabled = textInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hid_send_text_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Send Text + Enter ($activeTransportLabel)")
                    }
                }
            }
        }

        item(key = "hid_mouse_card") {
            GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mouse,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "Touchpad Mouse ($activeTransportLabel)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Surface(
                        color = statusColors.codeBackground,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = {
                                        accumX = 0f
                                        accumY = 0f
                                    },
                                ) { change, dragAmount ->
                                    change.consume()
                                    accumX += dragAmount.x * 0.7f
                                    accumY += dragAmount.y * 0.7f
                                    val dx = accumX.toInt()
                                    val dy = accumY.toInt()
                                    if (kotlin.math.abs(dx) >= 4 || kotlin.math.abs(dy) >= 4) {
                                        accumX -= dx
                                        accumY -= dy
                                        onMouseMove(dx, dy)
                                    }
                                }
                            }
                            .testTag("hid_touchpad_area"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.TouchApp,
                                    contentDescription = "HID Touchpad",
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = "Drag finger here to move PC cursor",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLeftClick()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hid_left_click"),
                        ) {
                            Text("Left Click")
                        }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRightClick()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hid_right_click"),
                        ) {
                            Text("Right Click")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothProximityTab(
    devices: List<BleProximityDevice>,
    isScanning: Boolean,
    statusMessage: String?,
    onToggleScan: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current

    LazyColumn(
        modifier = Modifier
            .widthIn(max = 900.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "ble_scanner_header") {
            GlassSurfaceCard(
                shape = RoundedCornerShape(20.dp),
                accentBorder = if (isScanning) statusColors.rooted else MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("ble_scanner_card"),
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
                                    imageVector = Icons.Filled.BluetoothSearching,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Bluetooth Proximity Scanner",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Real-time BLE RSSI (dBm) & distance telemetry (No Root Required)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (!statusMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleScan()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isScanning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ble_scan_toggle_button"),
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onError,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Stop BLE Scan (${devices.size} found)")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.BluetoothSearching,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start BLE Proximity Scan")
                        }
                    }
                }
            }
        }

        if (devices.isEmpty()) {
            item(key = "ble_empty") {
                GlassSurfaceCard(shape = RoundedCornerShape(20.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BluetoothSearching,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = if (isScanning) "Listening for nearby BLE beacons…" else "No BLE devices scanned yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(items = devices, key = { it.macAddress }) { dev ->
                val accent = when {
                    dev.rssiDbm >= -60 -> statusColors.rooted
                    dev.rssiDbm >= -78 -> statusColors.info
                    else -> statusColors.warning
                }
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = accent.copy(alpha = 0.6f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = dev.macAddress,
                                style = MonoCodeTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Surface(
                            color = accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text(
                                    text = "${dev.rssiDbm} dBm",
                                    style = MonoCodeTextStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                                Text(
                                    text = String.format("~%.1f m", dev.estimatedMeters),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
