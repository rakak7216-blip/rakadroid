package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.QrPayloadCategory
import com.example.data.ScannedQrPayload
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QrScannerScreen(
    scannerOptions: BarcodeScannerOptions,
    latestScan: ScannedQrPayload?,
    scanHistory: List<ScannedQrPayload>,
    isScanningFromImage: Boolean,
    onLiveBarcodeDetected: (Barcode) -> Boolean,
    onScanFromImageUri: (Uri) -> Unit,
    onSelectHistoryItem: (ScannedQrPayload) -> Unit,
    onClearHistory: () -> Unit,
    onResetCooldown: () -> Unit,
    onSendUrlToDownloader: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current

    val hasCameraHardware = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var isTorchEnabled by rememberSaveable { mutableStateOf(false) }
    var isScanPaused by rememberSaveable { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            onShowMessage("Camera permission denied. You can still scan QR screenshots via Image Picker.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onScanFromImageUri(uri)
        }
    }

    fun copyToClipboard(label: String, text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        clipboardManager.setText(AnnotatedString(text))
        onShowMessage("$label copied to clipboard")
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "qr_header_viewfinder") {
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("qr_scanner_card"),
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
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.QrCodeScanner,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.qr_scanner_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.qr_scanner_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (hasCameraPermission && hasCameraHardware) {
                            LiveMlKitQrCameraPreview(
                                scannerOptions = scannerOptions,
                                isTorchEnabled = isTorchEnabled,
                                isScanPaused = isScanPaused,
                                onLiveBarcodeDetected = { barcode ->
                                    val isNew = onLiveBarcodeDetected(barcode)
                                    if (isNew) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onToggleTorch = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTorchEnabled = !isTorchEnabled
                                },
                                onTogglePause = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isScanPaused = !isScanPaused
                                    if (!isScanPaused) onResetCooldown()
                                },
                            )
                        } else {
                            Surface(
                                color = statusColors.codeBackground,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CameraAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Text(
                                        text = if (hasCameraHardware) {
                                            stringResource(R.string.qr_camera_permission_title)
                                        } else {
                                            "No Camera Hardware Detected"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (hasCameraHardware) {
                                            stringResource(R.string.qr_camera_permission_desc)
                                        } else {
                                            "Use the zero-permission Image Picker below to decode QR codes from screenshots."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (hasCameraHardware) {
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("grant_camera_permission_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CameraAlt,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Enable Live Camera Scanner")
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !isScanningFromImage,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scan_qr_from_image_button"),
                        ) {
                            if (isScanningFromImage) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Decoding Image with ML Kit…")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.ImageSearch,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.qr_scan_image_gallery))
                            }
                        }
                    }
                }
            }

            if (latestScan != null) {
                item(key = "qr_latest_result_${latestScan.id}") {
                    LatestQrPayloadCard(
                        payload = latestScan,
                        onCopy = ::copyToClipboard,
                        onSendUrlToDownloader = onSendUrlToDownloader,
                        onOpenUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }.onFailure {
                                onShowMessage("No app installed to open $url")
                            }
                        },
                    )
                }
            }

            if (scanHistory.isNotEmpty()) {
                item(key = "qr_history_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent Scans (${scanHistory.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClearHistory()
                            },
                            modifier = Modifier.testTag("clear_qr_history_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear")
                        }
                    }
                }

                items(items = scanHistory, key = { it.id }) { item ->
                    QrHistoryRowCard(
                        item = item,
                        isSelected = latestScan?.id == item.id,
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectHistoryItem(item)
                        },
                        onCopy = {
                            copyToClipboard(item.category.label, item.rawValue)
                        },
                    )
                }
            }

            item(key = "qr_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun LiveMlKitQrCameraPreview(
    scannerOptions: BarcodeScannerOptions,
    isTorchEnabled: Boolean,
    isScanPaused: Boolean,
    onLiveBarcodeDetected: (Barcode) -> Unit,
    onToggleTorch: () -> Unit,
    onTogglePause: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val statusColors = LocalStatusColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        }
    }
    var detectedBoundingBox by remember { mutableStateOf<Rect?>(null) }
    var cameraBindError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isTorchEnabled, cameraController) {
        runCatching { cameraController.enableTorch(isTorchEnabled) }
    }

    DisposableEffect(lifecycleOwner, cameraController, scannerOptions, isScanPaused) {
        val barcodeScanner = BarcodeScanning.getClient(scannerOptions)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val analyzer = MlKitAnalyzer(
            listOf(barcodeScanner),
            CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
            mainExecutor,
        ) { result ->
            val barcodes = result?.getValue(barcodeScanner)
            val first = barcodes?.firstOrNull()
            if (first != null && !isScanPaused) {
                detectedBoundingBox = first.boundingBox
                onLiveBarcodeDetected(first)
            } else if (first == null) {
                detectedBoundingBox = null
            }
        }

        runCatching {
            cameraController.setImageAnalysisAnalyzer(mainExecutor, analyzer)
            cameraController.bindToLifecycle(lifecycleOwner)
            cameraBindError = null
        }.onFailure { err ->
            cameraBindError = err.localizedMessage ?: "Unable to start CameraX preview."
        }

        onDispose {
            runCatching { cameraController.clearImageAnalysisAnalyzer() }
            runCatching { cameraController.unbind() }
            runCatching { barcodeScanner.close() }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "qr_laser_sweep")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "laser_y",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .testTag("qr_camera_preview_box"),
        ) {
            if (cameraBindError == null) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            controller = cameraController
                        }
                    },
                    update = { previewView ->
                        if (previewView.controller !== cameraController) {
                            previewView.controller = cameraController
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cameraBindError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.warning,
                    )
                }
            }

            // Viewfinder reticle + detected barcode bounding box overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frameSide = minOf(size.width, size.height) * 0.64f
                val left = (size.width - frameSide) / 2f
                val top = (size.height - frameSide) / 2f
                val right = left + frameSide
                val bottom = top + frameSide
                val cornerLen = frameSide * 0.16f
                val strokeWidth = 4.dp.toPx()

                val cornerPath = Path().apply {
                    // Top-left
                    moveTo(left, top + cornerLen)
                    lineTo(left, top)
                    lineTo(left + cornerLen, top)
                    // Top-right
                    moveTo(right - cornerLen, top)
                    lineTo(right, top)
                    lineTo(right, top + cornerLen)
                    // Bottom-right
                    moveTo(right, bottom - cornerLen)
                    lineTo(right, bottom)
                    lineTo(right - cornerLen, bottom)
                    // Bottom-left
                    moveTo(left + cornerLen, bottom)
                    lineTo(left, bottom)
                    lineTo(left, bottom - cornerLen)
                }
                drawPath(
                    path = cornerPath,
                    color = primaryColor,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )

                if (!isScanPaused) {
                    val scanY = size.height * laserProgress
                    drawLine(
                        color = secondaryColor.copy(alpha = 0.85f),
                        start = Offset(left + 12f, scanY),
                        end = Offset(right - 12f, scanY),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                val box = detectedBoundingBox
                if (box != null && !box.isEmpty) {
                    drawRoundRect(
                        color = statusColors.rooted,
                        topLeft = Offset(box.left.toFloat(), box.top.toFloat()),
                        size = Size(box.width().toFloat(), box.height().toFloat()),
                        cornerRadius = CornerRadius(12f, 12f),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }

            // Top-right status pill & bottom quick camera controls
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                Text(
                    text = if (isScanPaused) "PAUSED" else "ML KIT LIVE",
                    style = MonoCodeTextStyle,
                    color = if (isScanPaused) statusColors.warning else statusColors.rooted,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = CircleShape,
                ) {
                    IconButton(
                        onClick = onToggleTorch,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_torch_toggle_button"),
                    ) {
                        Icon(
                            imageVector = if (isTorchEnabled) {
                                Icons.Filled.FlashlightOn
                            } else {
                                Icons.Filled.FlashlightOff
                            },
                            contentDescription = if (isTorchEnabled) "Turn off flashlight" else "Turn on flashlight",
                            tint = if (isTorchEnabled) statusColors.warning else Color.White,
                        )
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = CircleShape,
                ) {
                    IconButton(
                        onClick = onTogglePause,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_pause_toggle_button"),
                    ) {
                        Icon(
                            imageVector = if (isScanPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (isScanPaused) "Resume scanning" else "Pause scanning",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LatestQrPayloadCard(
    payload: ScannedQrPayload,
    onCopy: (label: String, value: String) -> Unit,
    onSendUrlToDownloader: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val categoryAccent = when (payload.category) {
        QrPayloadCategory.CONFIG_URL -> MaterialTheme.colorScheme.primary
        QrPayloadCategory.WIFI_CONFIG -> statusColors.rooted
        QrPayloadCategory.DIAGNOSTIC_TELEMETRY -> MaterialTheme.colorScheme.secondary
        QrPayloadCategory.PLAIN_TEXT -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val categoryIcon = when (payload.category) {
        QrPayloadCategory.CONFIG_URL -> Icons.Filled.Link
        QrPayloadCategory.WIFI_CONFIG -> Icons.Filled.Wifi
        QrPayloadCategory.DIAGNOSTIC_TELEMETRY -> Icons.Filled.Terminal
        QrPayloadCategory.PLAIN_TEXT -> Icons.Filled.QrCodeScanner
    }

    GlassSurfaceCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = categoryAccent,
        modifier = Modifier
            .animateContentSize(spring())
            .testTag("qr_latest_result_card"),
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
                    color = categoryAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            tint = categoryAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.category.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${payload.formatLabel} • Scanned at ${payload.scannedAtTimeLabel}",
                        style = MonoCodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { onCopy(payload.category.label, payload.rawValue) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("qr_copy_raw_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (payload.parsedFields.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    payload.parsedFields.forEach { field ->
                        Surface(
                            color = statusColors.codeBackground,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = field.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = field.value,
                                        style = MonoCodeTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                IconButton(
                                    onClick = { onCopy(field.label, field.value) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy ${field.label}",
                                        tint = categoryAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = statusColors.codeBackground,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, categoryAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = payload.formattedDetail,
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                )
            }

            AnimatedVisibility(visible = payload.actionUrl != null || payload.formattedDetail != payload.rawValue) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (payload.formattedDetail != payload.rawValue) {
                        OutlinedButton(
                            onClick = { onCopy("Formatted Payload", payload.formattedDetail) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Formatted")
                        }
                    }
                    val url = payload.actionUrl
                    if (!url.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { onSendUrlToDownloader(url) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("qr_send_to_downloader_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send to Downloader")
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl(url) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("qr_open_url_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open URL")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrHistoryRowCard(
    item: ScannedQrPayload,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onCopy: () -> Unit,
) {
    GlassSurfaceCard(
        shape = RoundedCornerShape(16.dp),
        accentBorder = if (isSelected) MaterialTheme.colorScheme.primary else null,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect)
            .testTag("qr_history_row_${item.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${item.category.label} • ${item.scannedAtTimeLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = item.displayValue,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.rawValue,
                    style = MonoCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy ${item.displayValue}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
