package com.example.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.LuhnValidator
import com.example.domain.ScannedCardDraft
import com.example.scanner.CardOcrParser
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.JetBrainsMonoFamily
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

private enum class ScanSide { FRONT, BACK }

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardScannerScreen(
    onClose: () -> Unit,
    onManualEntry: () -> Unit,
    onScanComplete: (ScannedCardDraft) -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var scanSide by remember { mutableStateOf(ScanSide.FRONT) }
    var draft by remember { mutableStateOf(ScannedCardDraft()) }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    BackHandler {
        if (scanSide == ScanSide.BACK) {
            scanSide = ScanSide.FRONT
        } else {
            onClose()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        boundCamera?.cameraControl?.enableTorch(torchEnabled)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070A10))
    ) {
        if (!hasCameraPermission) {
            CameraPermissionRequestContent(
                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                onManualEntry = onManualEntry,
                onClose = onClose
            )
        } else {
            OfflineCameraPreview(
                scanSide = scanSide,
                onCameraReady = { boundCamera = it },
                onLinesRecognized = { lines ->
                    draft = when (scanSide) {
                        ScanSide.FRONT -> CardOcrParser.mergeFrontText(draft, lines)
                        ScanSide.BACK -> CardOcrParser.mergeBackText(draft, lines)
                    }
                }
            )

            // Card-shaped cutout frame & animated laser line
            CardScanOverlay(
                scanSide = scanSide,
                hasValidNumber = draft.luhnValid,
                hasCvv = draft.cvv.length in 3..4
            )

            // Top bar controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("scanner_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close_scanner),
                        tint = Color.White
                    )
                }

                // Offline + Step Pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        GoldAccent.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (scanSide == ScanSide.FRONT) {
                                Icons.Default.CreditCard
                            } else {
                                Icons.Default.FlipCameraAndroid
                            },
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (scanSide == ScanSide.FRONT) {
                                stringResource(R.string.scanner_front_title)
                            } else {
                                stringResource(R.string.scanner_back_title)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                IconButton(
                    onClick = { torchEnabled = !torchEnabled },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (torchEnabled) GoldAccent.copy(alpha = 0.9f)
                            else Color.Black.copy(alpha = 0.55f)
                        )
                        .testTag("scanner_flash_button")
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = stringResource(R.string.action_toggle_flash),
                        tint = if (torchEnabled) Color.Black else Color.White
                    )
                }
            }

            // Bottom live OCR tray & action controls
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xE6080C14),
                                Color(0xFF080C14)
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedContent(targetState = scanSide, label = "scanner_hint") { side ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (side == ScanSide.FRONT) {
                                stringResource(R.string.scanner_front_hint)
                            } else {
                                stringResource(R.string.scanner_back_hint)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "On-device ML Kit OCR · Zero images saved to disk",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldAccent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Live detected field badges
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetectedFieldChip(
                        label = "Type",
                        value = draft.cardType.displayName
                    )
                    DetectedFieldChip(
                        label = "Bank",
                        value = draft.bankName.ifBlank { null }
                    )
                    DetectedFieldChip(
                        label = "Holder",
                        value = draft.cardholderName.ifBlank { null }
                    )
                    DetectedFieldChip(
                        label = if (draft.luhnValid) "Number · Luhn ✓" else "Number",
                        value = if (draft.cardNumber.length >= 4) {
                            LuhnValidator.formatMasked(draft.cardNumber, draft.network)
                        } else {
                            null
                        },
                        isMono = true
                    )
                    DetectedFieldChip(
                        label = "Expiry",
                        value = if (draft.expiryMonth.isNotBlank() && draft.expiryYear.isNotBlank()) {
                            "${draft.expiryMonth}/${draft.expiryYear}"
                        } else {
                            null
                        },
                        isMono = true
                    )
                    DetectedFieldChip(
                        label = "CVV",
                        value = if (draft.cvv.isNotBlank()) "•".repeat(draft.cvv.length) else null,
                        isMono = true
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                if (scanSide == ScanSide.FRONT) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onManualEntry,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("scanner_manual_button"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color.White
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                Color.White.copy(alpha = 0.28f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_manual_entry))
                        }

                        Button(
                            onClick = { scanSide = ScanSide.BACK },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(52.dp)
                                .testTag("scanner_next_back_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = Color(0xFF0A0F1A)
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.action_continue_back),
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { scanSide = ScanSide.FRONT },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("scanner_retake_front_button"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color.White
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                Color.White.copy(alpha = 0.28f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_retake_front))
                        }

                        Button(
                            onClick = { onScanComplete(draft) },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(52.dp)
                                .testTag("scanner_review_save_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldAccent,
                                contentColor = Color(0xFF041C19)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_review_card),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetectedFieldChip(
    label: String,
    value: String?,
    isMono: Boolean = false
) {
    val detected = !value.isNullOrBlank()
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (detected) EmeraldAccent.copy(alpha = 0.16f)
                else Color.White.copy(alpha = 0.08f)
            )
            .border(
                width = 1.dp,
                color = if (detected) EmeraldAccent.copy(alpha = 0.6f)
                else Color.White.copy(alpha = 0.15f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (detected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = EmeraldAccent,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = if (detected) "$label: $value" else label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = if (detected && isMono) JetBrainsMonoFamily else MaterialTheme.typography.labelSmall.fontFamily
            ),
            color = if (detected) Color.White else Color.White.copy(alpha = 0.55f),
            maxLines = 1
        )
    }
}

@Composable
private fun CardScanOverlay(
    scanSide: ScanSide,
    hasValidNumber: Boolean,
    hasCvv: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan_beam")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.94f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam_y"
    )

    val frameAccent = when {
        scanSide == ScanSide.FRONT && hasValidNumber -> EmeraldAccent
        scanSide == ScanSide.BACK && hasCvv -> EmeraldAccent
        else -> GoldAccent
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cardWidth = size.width * 0.88f
        val cardHeight = cardWidth / 1.586f
        val left = (size.width - cardWidth) / 2f
        val top = (size.height * 0.42f) - (cardHeight / 2f)
        val cornerRadius = 20.dp.toPx()

        val cardRect = Rect(left, top, left + cardWidth, top + cardHeight)
        val cutoutPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = cardRect,
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius)
                )
            )
        }

        // Dimmed backdrop outside card cutout
        clipPath(cutoutPath, clipOp = ClipOp.Difference) {
            drawRect(color = Color.Black.copy(alpha = 0.64f))
        }

        // Subtle card frame border
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(cardWidth, cardHeight),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Glowing corner brackets
        val bracketLen = 28.dp.toPx()
        val strokeWidth = 4.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

        // Top-Left
        drawLine(frameAccent, Offset(left, top + bracketLen), Offset(left, top + cornerRadius), strokeWidth, StrokeCap.Round)
        drawLine(frameAccent, Offset(left + cornerRadius, top), Offset(left + bracketLen, top), strokeWidth, StrokeCap.Round)
        // Top-Right
        drawLine(frameAccent, Offset(left + cardWidth, top + bracketLen), Offset(left + cardWidth, top + cornerRadius), strokeWidth, StrokeCap.Round)
        drawLine(frameAccent, Offset(left + cardWidth - cornerRadius, top), Offset(left + cardWidth - bracketLen, top), strokeWidth, StrokeCap.Round)
        // Bottom-Left
        drawLine(frameAccent, Offset(left, top + cardHeight - bracketLen), Offset(left, top + cardHeight - cornerRadius), strokeWidth, StrokeCap.Round)
        drawLine(frameAccent, Offset(left + cornerRadius, top + cardHeight), Offset(left + bracketLen, top + cardHeight), strokeWidth, StrokeCap.Round)
        // Bottom-Right
        drawLine(frameAccent, Offset(left + cardWidth, top + cardHeight - bracketLen), Offset(left + cardWidth, top + cardHeight - cornerRadius), strokeWidth, StrokeCap.Round)
        drawLine(frameAccent, Offset(left + cardWidth - cornerRadius, top + cardHeight), Offset(left + cardWidth - bracketLen, top + cardHeight), strokeWidth, StrokeCap.Round)

        // Guide cue inside card: magnetic stripe & CVV box on BACK, chip outline on FRONT
        if (scanSide == ScanSide.FRONT) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(left + cardWidth * 0.08f, top + cardHeight * 0.34f),
                size = androidx.compose.ui.geometry.Size(cardWidth * 0.14f, cardHeight * 0.18f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = stroke
            )
        } else {
            // Magnetic stripe band
            drawRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(left + 4.dp.toPx(), top + cardHeight * 0.14f),
                size = androidx.compose.ui.geometry.Size(cardWidth - 8.dp.toPx(), cardHeight * 0.18f)
            )
            // Signature/CVV highlight strip
            drawRoundRect(
                color = GoldAccent.copy(alpha = 0.45f),
                topLeft = Offset(left + cardWidth * 0.62f, top + cardHeight * 0.43f),
                size = androidx.compose.ui.geometry.Size(cardWidth * 0.28f, cardHeight * 0.16f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Animated horizontal laser beam
        val beamY = top + (cardHeight * beamProgress)
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    frameAccent.copy(alpha = 0.85f),
                    Color.Transparent
                ),
                startX = left,
                endX = left + cardWidth
            ),
            start = Offset(left + 12.dp.toPx(), beamY),
            end = Offset(left + cardWidth - 12.dp.toPx(), beamY),
            strokeWidth = 2.5.dp.toPx()
        )
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun OfflineCameraPreview(
    scanSide: ScanSide,
    onCameraReady: (Camera) -> Unit,
    onLinesRecognized: (List<String>) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val lastAnalyzedMillis = remember { AtomicLong(0L) }
    val latestCallback = remember { mutableStateOf(onLinesRecognized) }
    latestCallback.value = onLinesRecognized

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var cameraProvider: ProcessCameraProvider? = null

        cameraProviderFuture.addListener({
            try {
                cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    val now = System.currentTimeMillis()
                    if (now - lastAnalyzedMillis.get() < 320L) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    lastAnalyzedMillis.set(now)

                    val mediaImage = imageProxy.image
                    if (mediaImage == null) {
                        imageProxy.close()
                        return@setAnalyzer
                    }

                    // Process strictly in RAM; never write any bitmap or image file to disk
                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees
                    )
                    textRecognizer.process(inputImage)
                        .addOnSuccessListener { visionText ->
                            val lines = visionText.textBlocks
                                .flatMap { block -> block.lines }
                                .map { line -> line.text }
                            if (lines.isNotEmpty()) {
                                mainExecutor.execute {
                                    latestCallback.value(lines)
                                }
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                }

                cameraProvider?.unbindAll()
                val camera = cameraProvider?.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
                if (camera != null) {
                    onCameraReady(camera)
                }
            } catch (_: Exception) {
                // Camera unavailable on device/emulator; user can still use manual entry
            }
        }, mainExecutor)

        onDispose {
            try {
                cameraProvider?.unbindAll()
            } catch (_: Exception) {
            }
            textRecognizer.close()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun CameraPermissionRequestContent(
    onRequestPermission: () -> Unit,
    onManualEntry: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = GoldAccent.copy(alpha = 0.14f),
            modifier = Modifier.size(84.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = GoldAccent,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.scanner_camera_permission_title),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.scanner_camera_permission_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.74f),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(28.dp))
        Button(
            onClick = onRequestPermission,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("grant_camera_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = GoldAccent,
                contentColor = Color(0xFF0A0F1A)
            )
        ) {
            Text(
                text = stringResource(R.string.action_grant_camera),
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onManualEntry,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("permission_manual_entry_button"),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text(text = stringResource(R.string.action_manual_entry))
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("permission_close_button"),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.7f)),
            border = null
        ) {
            Text(text = stringResource(R.string.action_cancel))
        }
    }
}
