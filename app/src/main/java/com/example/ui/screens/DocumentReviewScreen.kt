package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.model.EnhanceFilter
import com.example.data.model.Point2D
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.ScannerOverlayTeal
import com.example.viewmodel.ScanSessionState
import java.io.File
import kotlin.math.hypot
import kotlin.math.min

import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.rounded.Deblur

@Composable
fun DocumentReviewScreen(
    session: ScanSessionState,
    onBack: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onApplyFilter: (EnhanceFilter) -> Unit,
    onToggleCompare: () -> Unit,
    onToggleSharpen: () -> Unit,
    onAutoDetectQuad: () -> List<Point2D>?,
    onRotatePage: () -> Unit,
    onToggleCropMode: (Boolean) -> Unit,
    onConfirmCropQuad: (List<Point2D>) -> Unit,
    onDeleteCurrentPage: () -> Unit,
    onRetakeOrAddCamera: () -> Unit,
    onSavePdf: (String, Boolean) -> Unit
) {
    val page = session.currentPage
    var showSaveDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1D1B))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar (matching Screen Recorder dark studio review header with BScanner teal tones)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("review_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.documentTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (page != null) {
                    Text(
                        text = if (session.isComparingOriginal) {
                            "Original photo"
                        } else {
                            "${page.filter.label} · Auto-straightened & sharpened"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = ScannerOverlayTeal
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(EmeraldAccent)
                    .clickable(enabled = page != null && !session.isProcessing && !session.isSavingPdf) {
                        showSaveDialog = true
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("review_save_pdf_button")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = stringResource(R.string.cd_save_pdf),
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save PDF",
                        style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
                    )
                }
            }
        }

        // Main Document Preview / Interactive Crop Quad Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (page == null) {
                Text(
                    text = "No pages in current scan",
                    style = MaterialTheme.typography.bodyLarge.copy(color = Color.White.copy(alpha = 0.7f))
                )
            } else if (session.isCropAdjustMode) {
                InteractiveCropQuadOverlay(
                    originalPath = page.originalPath,
                    initialQuad = page.quad,
                    onAutoDetect = onAutoDetectQuad,
                    onCancel = { onToggleCropMode(false) },
                    onConfirm = onConfirmCropQuad
                )
            } else {
                val displayPath = if (session.isComparingOriginal) page.originalPath else page.enhancedPath
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF152724)),
                    contentAlignment = Alignment.Center
                ) {
                    Crossfade(
                        targetState = displayPath,
                        label = "document_compare_crossfade"
                    ) { targetPath ->
                        val displayFile = File(targetPath)
                        if (displayFile.exists()) {
                            Image(
                                painter = rememberAsyncImagePainter(displayFile),
                                contentDescription = "Scanned document preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                            )
                        }
                    }

                    // Auto-processed badge at top-left
                    if (!session.isComparingOriginal && page.autoStraightened) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(DeepEvergreen.copy(alpha = 0.85f))
                                .border(1.dp, ScannerOverlayTeal.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = AmberAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Auto Straightened & Sharpened",
                                    style = MaterialTheme.typography.labelSmall.copy(color = Color.White)
                                )
                            }
                        }
                    }

                    if (session.isProcessing || session.isSavingPdf) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = ScannerOverlayTeal)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (session.isSavingPdf) "Generating PDF..." else "Straightening & enhancing...",
                                    style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Page Switcher + Compare Row (matching Screen Recorder 1/1 + Compare bar)
        if (page != null && !session.isCropAdjustMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onRetakeOrAddCamera)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("review_add_page_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AddAPhoto,
                            contentDescription = "Add page",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
                        )
                    }
                }

                // Page index indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { onSelectPage(session.currentPageIndex - 1) },
                        enabled = session.currentPageIndex > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Previous page",
                            tint = if (session.currentPageIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                        )
                    }
                    Text(
                        text = "${session.currentPageIndex + 1}/${session.pages.size}",
                        style = MaterialTheme.typography.labelLarge.copy(color = Color.White),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(
                        onClick = { onSelectPage(session.currentPageIndex + 1) },
                        enabled = session.currentPageIndex < session.pages.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Next page",
                            tint = if (session.currentPageIndex < session.pages.lastIndex) Color.White else Color.White.copy(alpha = 0.3f)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Sharpen Text Clarity quick toggle
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (page.autoSharpened) EmeraldAccent else Color.White.copy(alpha = 0.14f)
                            )
                            .clickable(enabled = !session.isProcessing, onClick = onToggleSharpen)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("review_sharpen_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Deblur,
                                contentDescription = "Toggle document sharpening",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Sharp",
                                style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
                            )
                        }
                    }

                    // Compare Original vs Enhanced Toggle
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (session.isComparingOriginal) AmberAccent else Color.White.copy(alpha = 0.14f)
                            )
                            .clickable(onClick = onToggleCompare)
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                            .testTag("review_compare_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Compare,
                                contentDescription = stringResource(R.string.cd_compare_original),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (session.isComparingOriginal) "Enhanced" else "Compare",
                                style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
                            )
                        }
                    }
                }
            }

            // Filter Thumbnail Carousel (matching Screen Recorder filter strip!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EnhanceFilter.entries.forEach { filter ->
                    val selected = page.filter == filter
                    val thumbBmp = session.filterThumbnails[filter]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) ScannerOverlayTeal else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(if (selected) DeepEvergreen else Color(0xFF1A2D2A))
                            .clickable(enabled = !session.isProcessing) { onApplyFilter(filter) }
                            .padding(4.dp)
                            .testTag("filter_${filter.name.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(62.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF233935)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbBmp != null) {
                                Image(
                                    bitmap = thumbBmp.asImageBitmap(),
                                    contentDescription = filter.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (selected) ScannerOverlayTeal else Color.White.copy(alpha = 0.85f),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom Action Bar matching Screen Recorder: Retake, Rotate, Crop, Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A1614))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReviewBottomAction(
                    icon = Icons.Rounded.AddAPhoto,
                    label = "Retake",
                    onClick = onRetakeOrAddCamera,
                    modifier = Modifier.testTag("review_retake_button")
                )
                ReviewBottomAction(
                    icon = Icons.AutoMirrored.Rounded.RotateRight,
                    label = "Rotate",
                    onClick = onRotatePage,
                    modifier = Modifier.testTag("review_rotate_button")
                )
                ReviewBottomAction(
                    icon = Icons.Rounded.Crop,
                    label = "Crop",
                    onClick = { onToggleCropMode(true) },
                    modifier = Modifier.testTag("review_crop_button")
                )
                ReviewBottomAction(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = CoralDanger,
                    onClick = onDeleteCurrentPage,
                    modifier = Modifier.testTag("review_delete_page_button")
                )
            }
        }
    }

    if (showSaveDialog) {
        var titleInput by remember(session.documentTitle) { mutableStateOf(session.documentTitle) }
        var saveToDownloads by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Scanned PDF") },
            text = {
                Column {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Document name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { saveToDownloads = !saveToDownloads }
                    ) {
                        Checkbox(
                            checked = saveToDownloads,
                            onCheckedChange = { saveToDownloads = it }
                        )
                        Text(
                            text = "Also save PDF copy to Downloads",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveDialog = false
                        onSavePdf(titleInput, saveToDownloads)
                    }
                ) {
                    Text("Save PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ReviewBottomAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = tint)
        )
    }
}

@Composable
private fun InteractiveCropQuadOverlay(
    originalPath: String,
    initialQuad: List<Point2D>,
    onAutoDetect: () -> List<Point2D>?,
    onCancel: () -> Unit,
    onConfirm: (List<Point2D>) -> Unit
) {
    val bmp = remember(originalPath) {
        BitmapFactory.decodeFile(originalPath)
    }
    val corners = remember(initialQuad) {
        mutableStateListOf<Point2D>().apply {
            if (initialQuad.size == 4) addAll(initialQuad)
            else addAll(
                listOf(
                    Point2D(0.05f, 0.05f),
                    Point2D(0.95f, 0.05f),
                    Point2D(0.95f, 0.95f),
                    Point2D(0.05f, 0.95f)
                )
            )
        }
    }
    var activeHandleIndex by remember { mutableIntStateOf(-1) }
    val density = LocalDensity.current

    Column(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                val containerW = with(density) { maxWidth.toPx() }
                val containerH = with(density) { maxHeight.toPx() }
                val scale = min(containerW / bmp.width.toFloat(), containerH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val offsetX = (containerW - drawW) / 2f
                val offsetY = (containerH - drawH) / 2f

                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Adjust document corners",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(drawW, drawH) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val touchRadius = 56.dp.toPx()
                                    var bestIdx = -1
                                    var bestDist = Float.MAX_VALUE
                                    corners.forEachIndexed { idx, p ->
                                        val px = offsetX + p.x * drawW
                                        val py = offsetY + p.y * drawH
                                        val d = hypot(px - startOffset.x, py - startOffset.y)
                                        if (d < touchRadius && d < bestDist) {
                                            bestDist = d
                                            bestIdx = idx
                                        }
                                    }
                                    activeHandleIndex = bestIdx
                                },
                                onDragEnd = { activeHandleIndex = -1 },
                                onDragCancel = { activeHandleIndex = -1 },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (activeHandleIndex in 0..3) {
                                        val cur = corners[activeHandleIndex]
                                        val nx = (cur.x + dragAmount.x / drawW).coerceIn(0f, 1f)
                                        val ny = (cur.y + dragAmount.y / drawH).coerceIn(0f, 1f)
                                        corners[activeHandleIndex] = Point2D(nx, ny)
                                    }
                                }
                            )
                        }
                ) {
                    val pts = corners.map {
                        Offset(offsetX + it.x * drawW, offsetY + it.y * drawH)
                    }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path, color = ScannerOverlayTeal.copy(alpha = 0.16f))
                    drawPath(path, color = ScannerOverlayTeal, style = Stroke(width = 2.8.dp.toPx()))
                    pts.forEachIndexed { idx, pt ->
                        val isActive = idx == activeHandleIndex
                        drawCircle(
                            color = if (isActive) AmberAccent else ScannerOverlayTeal,
                            radius = if (isActive) 15.dp.toPx() else 12.dp.toPx(),
                            center = pt
                        )
                        drawCircle(color = Color.White, radius = 6.dp.toPx(), center = pt)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = Color.White)
            }
            TextButton(
                onClick = {
                    val auto = onAutoDetect()
                    if (auto != null && auto.size == 4) {
                        corners.clear()
                        corners.addAll(auto)
                    }
                }
            ) {
                Text("Auto Detect", color = AmberAccent)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(ScannerOverlayTeal)
                    .clickable { onConfirm(corners.toList()) }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
                    .testTag("apply_crop_button")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = DeepEvergreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Apply",
                        style = MaterialTheme.typography.labelLarge.copy(color = DeepEvergreen)
                    )
                }
            }
        }
    }
}
