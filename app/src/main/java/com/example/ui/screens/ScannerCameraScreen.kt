package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.model.Point2D
import com.example.data.model.ScannedPage
import com.example.scanner.DocumentProcessor
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.FrostedGlassCard
import com.example.ui.components.SageAtmosphericBackground
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.ScannerOverlayTeal
import com.example.ui.theme.TextOnGlassPrimary
import com.example.ui.theme.TextOnGlassSecondary
import java.io.File
import java.util.concurrent.Executors

@Composable
fun ScannerCameraScreen(
    sessionPages: List<ScannedPage>,
    isProcessing: Boolean,
    onBack: () -> Unit,
    onPhotoCaptured: (File) -> Unit,
    onImportPhotos: () -> Unit,
    onOpenReview: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var flashEnabled by remember { mutableStateOf(false) }
    var detectedQuad by remember { mutableStateOf<List<Point2D>?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var lastAnalyzedMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    if (!hasCameraPermission) {
        SageAtmosphericBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(20.dp)
            ) {
                FrostedCircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescriptionText = stringResource(R.string.cd_back),
                    onClick = onBack
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    FrostedGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 26.dp,
                        alpha = 0.78f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(DeepEvergreen),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    tint = AmberAccent,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Camera permission needed",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    color = TextOnGlassPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Allow camera access to scan documents, or import angled photos directly from your gallery.",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextOnGlassSecondary
                                )
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(DeepEvergreen)
                                        .clickable { permissionLauncher.launch(Manifest.permission.CAMERA) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .testTag("grant_camera_button")
                                ) {
                                    Text(
                                        text = "Grant Camera",
                                        style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.White)
                                        .clickable(onClick = onImportPhotos)
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .testTag("permission_import_button")
                                ) {
                                    Text(
                                        text = "Import Photo",
                                        style = MaterialTheme.typography.labelLarge.copy(color = DeepEvergreen)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val previewView = remember {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }

        LaunchedEffect(flashEnabled) {
            imageCapture.flashMode = if (flashEnabled) {
                ImageCapture.FLASH_MODE_ON
            } else {
                ImageCapture.FLASH_MODE_OFF
            }
        }

        LaunchedEffect(lifecycleOwner) {
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analyzer = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(analysisExecutor) { proxy ->
                            val now = System.currentTimeMillis()
                            if (now - lastAnalyzedMs >= 260L) {
                                lastAnalyzedMs = now
                                val bmp = imageProxyToSmallBitmap(proxy)
                                if (bmp != null) {
                                    val quad = DocumentProcessor.detectDocumentQuadOpenCv(bmp)
                                    bmp.recycle()
                                    detectedQuad = quad
                                }
                            }
                            proxy.close()
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture,
                        analyzer
                    )
                }
            }, ContextCompat.getMainExecutor(context))
        }

        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Real-time document quad overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val quad = detectedQuad ?: return@Canvas
            if (quad.size != 4) return@Canvas
            val pts = quad.map { Offset(it.x * size.width, it.y * size.height) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(
                path = path,
                color = ScannerOverlayTeal.copy(alpha = 0.14f)
            )
            drawPath(
                path = path,
                color = ScannerOverlayTeal,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            pts.forEach { p ->
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = p)
                drawCircle(color = DeepEvergreen, radius = 3.5.dp.toPx(), center = p)
            }
        }

        // Top Bar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FrostedCircleIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescriptionText = stringResource(R.string.cd_back),
                onClick = onBack,
                containerAlpha = 0.28f
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(DeepEvergreen.copy(alpha = 0.78f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "Auto-Edge + Magic Scan",
                    style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
                )
            }

            FrostedCircleIconButton(
                icon = if (flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                contentDescriptionText = stringResource(R.string.cd_toggle_flash),
                onClick = { flashEnabled = !flashEnabled },
                containerAlpha = 0.28f
            )
        }

        // Bottom Camera Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(DeepEvergreen.copy(alpha = 0.86f))
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Import from gallery button (Android Photo Picker)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onImportPhotos)
                        .padding(8.dp)
                        .testTag("camera_import_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.cd_import_photo),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Import",
                        style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
                    )
                }

                // Shutter button
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing || isProcessing) AmberAccent else Color.White)
                        .clickable(enabled = !isCapturing && !isProcessing) {
                            isCapturing = true
                            val outFile = File(context.cacheDir, "cap_${System.currentTimeMillis()}.jpg")
                            val outputOpts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                            imageCapture.takePicture(
                                outputOpts,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCaptureExceptionCallback(
                                    onSuccess = {
                                        isCapturing = false
                                        onPhotoCaptured(outFile)
                                    },
                                    onFail = {
                                        isCapturing = false
                                    }
                                ) {}
                            )
                        }
                        .testTag("camera_shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing || isProcessing) {
                        CircularProgressIndicator(
                            color = DeepEvergreen,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Page stack / Next to Review
                if (sessionPages.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .clickable(onClick = onOpenReview)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("camera_review_pages_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val lastThumb = File(sessionPages.last().previewThumbPath)
                        if (lastThumb.exists()) {
                            Image(
                                painter = rememberAsyncImagePainter(lastThumb),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = "${sessionPages.size}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = DeepEvergreen,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Review scanned pages",
                            tint = DeepEvergreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(62.dp))
                }
            }
        }
    }
}

private open class ImageCaptureExceptionCallback(
    private val onSuccess: () -> Unit,
    private val onFail: () -> Unit
) : ImageCapture.OnImageSavedCallback {
    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) = onSuccess()
    override fun onError(exception: ImageCaptureException) = onFail()
}

private fun imageProxyToSmallBitmap(proxy: ImageProxy): Bitmap? {
    return runCatching {
        val bitmap = proxy.toBitmap()
        val rot = proxy.imageInfo.rotationDegrees
        val rotated = if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true).also {
                bitmap.recycle()
            }
        } else {
            bitmap
        }
        rotated
    }.getOrNull()
}
