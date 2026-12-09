package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val REQUIRED_PUSHUPS = 5

private enum class PushupPhase {
    CALIBRATING,
    READY_UP,
    GOING_DOWN,
    COMPLETED,
}

private data class PoseOverlaySnapshot(
    val nose: PointF? = null,
    val leftShoulder: PointF? = null,
    val rightShoulder: PointF? = null,
    val targetLineY: Float? = null,
    val phase: PushupPhase = PushupPhase.CALIBRATING,
)

@Composable
fun PushupChallengeScreen(
    onSpeakFeedback: (String) -> Unit,
    onChallengeCompleted: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val statusColors = LocalStatusColors.current

    BackHandler {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onCancel()
    }

    val hasFrontCamera = remember(context) {
        runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT) ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        }.getOrDefault(false)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(hasFrontCamera, hasCameraPermission) {
        if (hasFrontCamera && !hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var repCount by remember { mutableIntStateOf(0) }
    var currentPhase by remember { mutableStateOf(PushupPhase.CALIBRATING) }
    var statusGuidance by remember {
        mutableStateOf("Place phone on floor & align face/shoulders in front camera")
    }
    var cameraBindError by remember { mutableStateOf<String?>(null) }

    val counterScale by animateFloatAsState(
        targetValue = if (currentPhase == PushupPhase.GOING_DOWN) 1.08f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pushup_counter_scale",
    )

    LaunchedEffect(repCount) {
        if (repCount >= REQUIRED_PUSHUPS) {
            currentPhase = PushupPhase.COMPLETED
            statusGuidance = "5 / 5 Pushups Verified! Unlocking 5-Minute Social Pass…"
            onSpeakFeedback("5! 5-Minute Social Pass unlocked. Stay focused.")
            delay(850L)
            onChallengeCompleted()
        }
    }

    Surface(
        color = Color(0xFF000000),
        modifier = modifier
            .fillMaxSize()
            .testTag("pushup_challenge_screen"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Top Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancel()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pushup_cancel_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Cancel pushup challenge",
                            tint = Color.White,
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "AI Camera Pushup Challenge",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "ML Kit Pose Detection • Front Camera",
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }

                    Surface(
                        color = statusColors.warning.copy(alpha = 0.16f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.7f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = statusColors.warning,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "ADMIN LOCKED",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusColors.warning,
                            )
                        }
                    }
                }

                // Rep Progress Card
                GlassSurfaceCard(
                    shape = RoundedCornerShape(20.dp),
                    accentBorder = when (currentPhase) {
                        PushupPhase.COMPLETED -> statusColors.rooted
                        PushupPhase.GOING_DOWN -> statusColors.warning
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.animateContentSize(spring()),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = statusColors.rooted.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (repCount >= REQUIRED_PUSHUPS) {
                                                Icons.Filled.CheckCircle
                                            } else {
                                                Icons.Filled.FitnessCenter
                                            },
                                            contentDescription = null,
                                            tint = statusColors.rooted,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "5 Pushups = 5-Min Social Pass",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = statusGuidance,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFB0BEC5),
                                    )
                                }
                            }

                            Surface(
                                color = statusColors.rooted.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.5.dp, statusColors.rooted),
                                modifier = Modifier
                                    .scale(counterScale)
                                    .testTag("pushup_rep_counter"),
                            ) {
                                Text(
                                    text = "$repCount / $REQUIRED_PUSHUPS",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (repCount.toFloat() / REQUIRED_PUSHUPS.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            color = statusColors.rooted,
                            trackColor = Color(0xFF1F242D),
                        )
                    }
                }

                // CameraX Front Camera + ML Kit Pose Detection Viewport
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF101318)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        !hasFrontCamera -> {
                            PushupCameraUnavailableCard(
                                title = "Front Camera Not Detected",
                                detail = "This device or emulator does not report a camera sensor for live ML Kit Pose Detection.",
                                showGrantButton = false,
                                onGrantPermission = {},
                                onCancel = onCancel,
                            )
                        }

                        !hasCameraPermission -> {
                            PushupCameraUnavailableCard(
                                title = "Camera Permission Needed",
                                detail = "Grant Camera permission so RakaDroid's on-device ML Kit Pose Detector can verify your 5 pushups.",
                                showGrantButton = true,
                                onGrantPermission = {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                onCancel = onCancel,
                            )
                        }

                        cameraBindError != null -> {
                            PushupCameraUnavailableCard(
                                title = "Camera Initialization Issue",
                                detail = cameraBindError.orEmpty(),
                                showGrantButton = false,
                                onGrantPermission = {},
                                onCancel = onCancel,
                            )
                        }

                        else -> {
                            LivePushupPoseViewport(
                                currentRepCount = repCount,
                                onRepIncremented = { newCount ->
                                    if (newCount <= REQUIRED_PUSHUPS) {
                                        repCount = newCount
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (newCount < REQUIRED_PUSHUPS) {
                                            onSpeakFeedback("$newCount")
                                        }
                                    }
                                },
                                onPhaseUpdated = { phase, guidance ->
                                    if (currentPhase != PushupPhase.COMPLETED) {
                                        if (currentPhase != phase && phase == PushupPhase.GOING_DOWN) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        currentPhase = phase
                                        statusGuidance = guidance
                                    }
                                },
                                onCameraError = { err ->
                                    cameraBindError = err
                                },
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel & Keep Shields Locked", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun LivePushupPoseViewport(
    currentRepCount: Int,
    onRepIncremented: (Int) -> Unit,
    onPhaseUpdated: (PushupPhase, String) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val statusColors = LocalStatusColors.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var overlaySnapshot by remember { mutableStateOf(PoseOverlaySnapshot()) }

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        }
    }

    val trackerState = remember {
        object {
            var phase: PushupPhase = PushupPhase.CALIBRATING
            var calibrationSamples: Int = 0
            var smoothedY: Float = 0f
            var topPlankY: Float = 0f
            var repCount: Int = currentRepCount
            var lastRepAtMs: Long = 0L
        }
    }

    DisposableEffect(lifecycleOwner, cameraController) {
        val options = PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
        val poseDetector = PoseDetection.getClient(options)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val analyzer = MlKitAnalyzer(
            listOf(poseDetector),
            CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
            mainExecutor,
        ) { result ->
            val pose: Pose = result?.getValue(poseDetector) ?: return@MlKitAnalyzer
            val w = viewSize.width.toFloat().coerceAtLeast(1f)
            val h = viewSize.height.toFloat().coerceAtLeast(1f)

            val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)
                ?.takeIf { it.inFrameLikelihood >= 0.45f }
            val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)
                ?.takeIf { it.inFrameLikelihood >= 0.45f }
            val nose = pose.getPoseLandmark(PoseLandmark.NOSE)
                ?.takeIf { it.inFrameLikelihood >= 0.45f }

            val hasReliableUpperBody = (leftShoulder != null && rightShoulder != null) ||
                (nose != null && (leftShoulder != null || rightShoulder != null))

            if (!hasReliableUpperBody) {
                overlaySnapshot = overlaySnapshot.copy(
                    nose = nose?.position,
                    leftShoulder = leftShoulder?.position,
                    rightShoulder = rightShoulder?.position,
                )
                if (trackerState.phase != PushupPhase.COMPLETED) {
                    onPhaseUpdated(
                        trackerState.phase,
                        "Position your face & both shoulders inside the front camera frame",
                    )
                }
                return@MlKitAnalyzer
            }

            if (trackerState.repCount >= REQUIRED_PUSHUPS) {
                trackerState.phase = PushupPhase.COMPLETED
                overlaySnapshot = PoseOverlaySnapshot(
                    nose = nose?.position,
                    leftShoulder = leftShoulder?.position,
                    rightShoulder = rightShoulder?.position,
                    targetLineY = null,
                    phase = PushupPhase.COMPLETED,
                )
                return@MlKitAnalyzer
            }

            val shoulderY = when {
                leftShoulder != null && rightShoulder != null ->
                    (leftShoulder.position.y + rightShoulder.position.y) / 2f
                leftShoulder != null -> leftShoulder.position.y
                rightShoulder != null -> rightShoulder.position.y
                else -> nose!!.position.y
            }

            val anchorY = if (nose != null) {
                (0.7f * shoulderY) + (0.3f * nose.position.y)
            } else {
                shoulderY
            }

            val shoulderSpan = if (leftShoulder != null && rightShoulder != null) {
                hypot(
                    (leftShoulder.position.x - rightShoulder.position.x).toDouble(),
                    (leftShoulder.position.y - rightShoulder.position.y).toDouble(),
                ).toFloat()
            } else {
                w * 0.25f
            }

            trackerState.smoothedY = if (trackerState.calibrationSamples == 0) {
                anchorY
            } else {
                0.38f * anchorY + 0.62f * trackerState.smoothedY
            }

            val dropThreshold = max(h * 0.085f, shoulderSpan * 0.24f)
                .coerceIn(36f, h * 0.35f)

            when (trackerState.phase) {
                PushupPhase.CALIBRATING -> {
                    trackerState.calibrationSamples++
                    trackerState.topPlankY = if (trackerState.calibrationSamples == 1) {
                        trackerState.smoothedY
                    } else {
                        min(trackerState.topPlankY, trackerState.smoothedY) * 0.4f +
                            trackerState.smoothedY * 0.6f
                    }
                    if (trackerState.calibrationSamples >= 4) {
                        trackerState.phase = PushupPhase.READY_UP
                        onPhaseUpdated(
                            PushupPhase.READY_UP,
                            "Plank locked! Lower chest down toward the target line",
                        )
                    } else {
                        onPhaseUpdated(
                            PushupPhase.CALIBRATING,
                            "Calibrating upper-body plank position…",
                        )
                    }
                }

                PushupPhase.READY_UP -> {
                    // Gently adapt baseline to highest plank shoulder height
                    trackerState.topPlankY = (min(trackerState.topPlankY, trackerState.smoothedY) * 0.15f) +
                        (trackerState.topPlankY * 0.85f)

                    if (trackerState.smoothedY >= trackerState.topPlankY + dropThreshold) {
                        trackerState.phase = PushupPhase.GOING_DOWN
                        onPhaseUpdated(
                            PushupPhase.GOING_DOWN,
                            "Depth reached! Now push back up!",
                        )
                    }
                }

                PushupPhase.GOING_DOWN -> {
                    if (trackerState.smoothedY <= trackerState.topPlankY + (dropThreshold * 0.42f)) {
                        val now = System.currentTimeMillis()
                        if (now - trackerState.lastRepAtMs >= 650L) {
                            trackerState.lastRepAtMs = now
                            trackerState.repCount += 1
                            onRepIncremented(trackerState.repCount)

                            if (trackerState.repCount >= REQUIRED_PUSHUPS) {
                                trackerState.phase = PushupPhase.COMPLETED
                                onPhaseUpdated(
                                    PushupPhase.COMPLETED,
                                    "5 / 5 Pushups Complete! Unlocking Social Pass…",
                                )
                            } else {
                                trackerState.phase = PushupPhase.READY_UP
                                onPhaseUpdated(
                                    PushupPhase.READY_UP,
                                    "Rep ${trackerState.repCount}/$REQUIRED_PUSHUPS counted! Go down for next rep",
                                )
                            }
                        }
                    }
                }

                PushupPhase.COMPLETED -> Unit
            }

            overlaySnapshot = PoseOverlaySnapshot(
                nose = nose?.position,
                leftShoulder = leftShoulder?.position,
                rightShoulder = rightShoulder?.position,
                targetLineY = (trackerState.topPlankY + dropThreshold).coerceIn(24f, h - 24f),
                phase = trackerState.phase,
            )
        }

        runCatching {
            cameraController.setImageAnalysisAnalyzer(mainExecutor, analyzer)
            cameraController.bindToLifecycle(lifecycleOwner)
        }.onFailure { err ->
            onCameraError(err.localizedMessage ?: "Unable to start Front CameraX + ML Kit Pose Detection.")
        }

        onDispose {
            runCatching { cameraController.clearImageAnalysisAnalyzer() }
            runCatching { cameraController.unbind() }
            runCatching { poseDetector.close() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it },
    ) {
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

        Canvas(modifier = Modifier.fillMaxSize()) {
            val lineColor = when (overlaySnapshot.phase) {
                PushupPhase.GOING_DOWN, PushupPhase.COMPLETED -> statusColors.rooted
                else -> statusColors.warning
            }

            overlaySnapshot.targetLineY?.let { y ->
                drawLine(
                    color = lineColor.copy(alpha = 0.85f),
                    start = Offset(24f, y),
                    end = Offset(size.width - 24f, y),
                    strokeWidth = 3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f),
                    cap = StrokeCap.Round,
                )
            }

            val ls = overlaySnapshot.leftShoulder
            val rs = overlaySnapshot.rightShoulder
            if (ls != null && rs != null) {
                drawLine(
                    color = lineColor,
                    start = Offset(ls.x, ls.y),
                    end = Offset(rs.x, rs.y),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            listOfNotNull(ls, rs).forEach { pt ->
                drawCircle(
                    color = primaryColor,
                    radius = 10.dp.toPx(),
                    center = Offset(pt.x, pt.y),
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = Offset(pt.x, pt.y),
                )
            }

            overlaySnapshot.nose?.let { n ->
                drawCircle(
                    color = statusColors.rooted,
                    radius = 8.dp.toPx(),
                    center = Offset(n.x, n.y),
                )
            }
        }

        // Phase Pill Overlay
        Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = CircleShape,
            border = BorderStroke(1.dp, statusColors.rooted.copy(alpha = 0.7f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        ) {
            Text(
                text = when (overlaySnapshot.phase) {
                    PushupPhase.CALIBRATING -> "CALIBRATING PLANK"
                    PushupPhase.READY_UP -> "PHASE: LOWER DOWN"
                    PushupPhase.GOING_DOWN -> "PHASE: PUSH UP!"
                    PushupPhase.COMPLETED -> "CHALLENGE VERIFIED"
                },
                style = MonoCodeTextStyle,
                color = when (overlaySnapshot.phase) {
                    PushupPhase.GOING_DOWN, PushupPhase.COMPLETED -> statusColors.rooted
                    else -> statusColors.warning
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PushupCameraUnavailableCard(
    title: String,
    detail: String,
    showGrantButton: Boolean,
    onGrantPermission: () -> Unit,
    onCancel: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.CameraFront,
            contentDescription = null,
            tint = statusColors.warning,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFB0BEC5),
            textAlign = TextAlign.Center,
        )
        if (showGrantButton) {
            Button(
                onClick = onGrantPermission,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraFront,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Enable Front Camera")
            }
        } else {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Go Back", color = Color.White)
            }
        }
    }
}
