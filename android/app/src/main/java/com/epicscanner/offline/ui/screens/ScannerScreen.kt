package com.epicscanner.offline.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.epicscanner.offline.domain.ocr.CameraOcrAnalyzer
import com.epicscanner.offline.domain.ocr.NormalizedRect
import com.epicscanner.offline.domain.ocr.OcrFrameAnalysis
import com.epicscanner.offline.ui.theme.EpicColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun ScannerScreen(
    statusMessage: String,
    isTorchEnabled: Boolean,
    onTorchToggle: (Boolean) -> Unit,
    onLiveOcrUpdate: (OcrFrameAnalysis) -> Unit,
    onCaptureStarted: () -> Unit,
    onManualCaptureResult: (OcrFrameAnalysis) -> Unit,
    onManualEntryClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionFallback(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            onManualEntryClick = onManualEntryClick,
            onBackClick = onBackClick,
        )
        return
    }

    LiveCameraScannerContent(
        statusMessage = statusMessage,
        isTorchEnabled = isTorchEnabled,
        onTorchToggle = onTorchToggle,
        onLiveOcrUpdate = onLiveOcrUpdate,
        onCaptureStarted = onCaptureStarted,
        onManualCaptureResult = onManualCaptureResult,
        onManualEntryClick = onManualEntryClick,
        onBackClick = onBackClick,
    )
}

@Composable
private fun LiveCameraScannerContent(
    statusMessage: String,
    isTorchEnabled: Boolean,
    onTorchToggle: (Boolean) -> Unit,
    onLiveOcrUpdate: (OcrFrameAnalysis) -> Unit,
    onCaptureStarted: () -> Unit,
    onManualCaptureResult: (OcrFrameAnalysis) -> Unit,
    onManualEntryClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val ocrAnalyzer = remember {
        CameraOcrAnalyzer(onLiveAnalysis = onLiveOcrUpdate)
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var captureInProgress by remember { mutableStateOf(false) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(isTorchEnabled, camera) {
        if (hasFlashUnit) {
            camera?.cameraControl?.enableTorch(isTorchEnabled)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener(
            {
                try {
                    val provider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(cameraExecutor, ocrAnalyzer) }

                    provider.unbindAll()
                    val boundCamera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        capture,
                        analysis,
                    )
                    camera = boundCamera
                    imageCapture = capture
                    hasFlashUnit = boundCamera.cameraInfo.hasFlashUnit()
                    cameraError = null
                } catch (t: Throwable) {
                    cameraError = t.message ?: "Unable to start camera preview."
                }
            },
            mainExecutor,
        )

        onDispose {
            try {
                cameraProviderFuture.get().unbindAll()
            } catch (_: Throwable) {
            }
            ocrAnalyzer.close()
            cameraExecutor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        // Rectangular EPIC Scanning Guide Overlay (no QR target)
        ScannerGuideOverlay(
            guideRect = NormalizedRect.DEFAULT_SCAN_GUIDE,
            modifier = Modifier.fillMaxSize(),
        )

        // Top controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("scanner_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.72f),
            ) {
                Text(
                    text = "OCR Only • QR Ignored",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isTorchEnabled) EpicColors.VerifyAmberBg else Color.Black.copy(alpha = 0.65f),
            ) {
                IconButton(
                    onClick = { if (hasFlashUnit) onTorchToggle(!isTorchEnabled) },
                    enabled = hasFlashUnit,
                    modifier = Modifier.testTag("scanner_flash_toggle"),
                ) {
                    Icon(
                        imageVector = if (isTorchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = if (isTorchEnabled) "Turn Flashlight Off" else "Turn Flashlight On",
                        tint = if (hasFlashUnit) Color.White else Color.Gray,
                    )
                }
            }
        }

        // Guidance headline above rectangular frame
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(bottom = 260.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.75f),
            ) {
                Text(
                    text = "Position printed EPIC number inside the box",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        // Bottom status + Capture / Retake / Manual controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.80f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = cameraError ?: statusMessage,
                    color = if (cameraError != null) Color(0xFFFCA5A5) else Color(0xFFA7F3D0),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("scanner_status"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { ocrAnalyzer.resetStability() },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("scanner_retake"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.65f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Retake", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val cap = imageCapture
                        if (cap != null && !captureInProgress) {
                            captureInProgress = true
                            ocrAnalyzer.setPaused(true)
                            onCaptureStarted()
                            cap.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val bitmap = image.toBitmap()
                                        image.close()
                                        coroutineScope.launch {
                                            val result = withContext(Dispatchers.Default) {
                                                ocrAnalyzer.recognizeCapturedBitmap(bitmap)
                                            }
                                            bitmap.recycle()
                                            captureInProgress = false
                                            onManualCaptureResult(result)
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        captureInProgress = false
                                        ocrAnalyzer.setPaused(false)
                                        onManualCaptureResult(
                                            OcrFrameAnalysis.UncertainNeedsVerification(
                                                primaryCandidate = null,
                                                alternativeCandidates = emptyList(),
                                                reason = "Camera capture failed. Please retake or enter EPIC manually.",
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                    },
                    enabled = imageCapture != null && !captureInProgress,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(54.dp)
                        .testTag("scanner_capture"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.Camera, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Capture EPIC", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onManualEntryClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("scanner_manual_entry"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White.copy(alpha = 0.94f),
                    contentColor = EpicColors.NavyPrimary,
                ),
            ) {
                Icon(Icons.Filled.Keyboard, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Enter EPIC Manually", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ScannerGuideOverlay(
    guideRect: NormalizedRect,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        drawRect(color = Color.Black.copy(alpha = 0.56f))

        val left = size.width * guideRect.left
        val top = size.height * guideRect.top
        val width = size.width * (guideRect.right - guideRect.left)
        val height = size.height * (guideRect.bottom - guideRect.top)
        val cornerRadius = 18.dp.toPx()

        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(width, height),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            blendMode = BlendMode.Clear,
        )

        drawRoundRect(
            color = Color(0xFF34D399),
            topLeft = Offset(left, top),
            size = Size(width, height),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 3.5.dp.toPx()),
        )
    }
}

@Composable
private fun CameraPermissionFallback(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onManualEntryClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EpicColors.SurfaceBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = EpicColors.NavyPrimary,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Camera Permission Needed",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "EPIC Scanner needs offline camera access solely to read the printed Voter EPIC number from physical cards. No photos are uploaded anywhere.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = EpicColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Grant Camera Permission")
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Open App Settings")
                }
                OutlinedButton(
                    onClick = onManualEntryClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Use Manual EPIC Search Instead")
                }
                OutlinedButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Back to Home")
                }
            }
        }
    }
}
