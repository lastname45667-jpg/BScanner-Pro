package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.FrostedGlassCard
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.TextOnBackdropPrimary
import com.example.ui.theme.TextOnBackdropSecondary
import com.example.ui.theme.TextOnGlassPrimary
import com.example.ui.theme.TextOnGlassSecondary
import java.util.Calendar

@Composable
fun ToolsScreen(
    documents: List<DocumentEntity>,
    onBack: () -> Unit,
    onOpenCameraScan: () -> Unit,
    onImportPhotos: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var selectedCategory by remember { mutableIntStateOf(0) }
    val categories = listOf(
        "Scan" to Icons.Rounded.CameraAlt,
        "Enhance" to Icons.Rounded.AutoFixHigh,
        "Files" to Icons.Rounded.PictureAsPdf
    )

    val totalPages = remember(documents) { documents.sumOf { it.pageCount } }
    val weeklyCounts = remember(documents) { computeWeekdayDistribution(documents) }
    val maxBar = (weeklyCounts.maxOrNull() ?: 1).coerceAtLeast(1)
    val peakIndex = weeklyCounts.indices.maxByOrNull { weeklyCounts[it] } ?: 4
    val dayLabels = listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 112.dp)
    ) {
        // Top Bar matching Screen 2 ("Statistic" -> "Tools")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FrostedCircleIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescriptionText = stringResource(R.string.cd_back),
                onClick = onBack,
                modifier = Modifier.testTag("tools_back_button")
            )
            Text(
                text = "Tools",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnBackdropPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            FrostedCircleIconButton(
                icon = Icons.Rounded.MoreHoriz,
                contentDescriptionText = stringResource(R.string.cd_more_options),
                onClick = onOpenSettings,
                modifier = Modifier.testTag("tools_more_button")
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Pill Filter Row matching Screen 2
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            categories.forEachIndexed { idx, (label, icon) ->
                val active = selectedCategory == idx
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (active) Color.White else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .clickable { selectedCategory = idx }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (active) DeepEvergreen else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = if (active) DeepEvergreen else Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Large Frosted Chart Card matching Screen 2's bar graph hero card
        FrostedGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            alpha = 0.68f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$totalPages",
                            style = MaterialTheme.typography.displaySmall.copy(
                                color = TextOnGlassPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "pages scanned",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextOnGlassSecondary
                            ),
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.85f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "This Week",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = DeepEvergreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // 7 Rounded Capsule Bars matching Screen 2
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    dayLabels.forEachIndexed { idx, day ->
                        val count = weeklyCounts[idx]
                        val fraction = (0.34f + (count.toFloat() / maxBar.toFloat()) * 0.62f)
                            .coerceIn(0.32f, 1.0f)
                        val isPeak = idx == peakIndex
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .width(30.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(fraction)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isPeak) {
                                                Brush.verticalGradient(
                                                    listOf(DeepEvergreen, Color(0xFF17453F))
                                                )
                                            } else {
                                                Brush.verticalGradient(
                                                    listOf(
                                                        Color.White.copy(alpha = 0.88f),
                                                        Color(0xFFB4C5C0).copy(alpha = 0.65f)
                                                    )
                                                )
                                            }
                                        )
                                ) {
                                    Text(
                                        text = day,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (isPeak) Color.White else DeepEvergreen
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Section Header matching Screen 2 ("Recent workout" -> "Scanner tools")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Scanner tools",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnBackdropPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = "See all",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextOnBackdropSecondary.copy(alpha = 0.88f)
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenFiles)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2x2 Bento Grid matching Screen 2
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left tall-feel wave card (matching Heart Rate card in Screen 2)
            FrostedGlassCard(
                modifier = Modifier
                    .weight(1f)
                    .height(174.dp)
                    .testTag("tool_auto_enhance_card"),
                cornerRadius = 24.dp,
                alpha = 0.72f,
                onClick = onImportPhotos
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = DeepEvergreen,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Smooth wave graphic matching Screen 2's bottom-left card
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val wave = Path().apply {
                            moveTo(0f, h * 0.78f)
                            cubicTo(w * 0.18f, h * 0.45f, w * 0.25f, h * 0.85f, w * 0.42f, h * 0.50f)
                            cubicTo(w * 0.54f, h * 0.12f, w * 0.62f, h * 0.75f, w * 0.78f, h * 0.42f)
                            cubicTo(w * 0.88f, h * 0.24f, w * 0.94f, h * 0.58f, w, h * 0.45f)
                        }
                        val fillWave = Path().apply {
                            addPath(wave)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(
                            path = fillWave,
                            brush = Brush.verticalGradient(
                                listOf(DeepEvergreen.copy(alpha = 0.42f), Color.Transparent)
                            )
                        )
                        drawPath(
                            path = wave,
                            color = DeepEvergreen,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawCircle(
                            color = DeepEvergreen,
                            radius = 4.5.dp.toPx(),
                            center = Offset(w * 0.54f, h * 0.28f)
                        )
                    }

                    Column {
                        Text(
                            text = "Auto Enhance",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextOnGlassSecondary)
                        )
                        Text(
                            text = "Magic Color",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextOnGlassPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }

            // Right stacked card + bottom cards
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoMetricToolCard(
                    icon = Icons.Rounded.CameraAlt,
                    iconTint = AmberAccent,
                    label = "Camera Scan",
                    value = "Smart Crop",
                    onClick = onOpenCameraScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(174.dp)
                        .testTag("tool_camera_scan_card")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BentoMetricToolCard(
                icon = Icons.Rounded.PhotoLibrary,
                iconTint = EmeraldAccent,
                label = "Import Photo",
                value = "Deskew + Fix",
                onClick = onImportPhotos,
                modifier = Modifier
                    .weight(1f)
                    .height(142.dp)
                    .testTag("tool_import_photo_card")
            )
            BentoMetricToolCard(
                icon = Icons.Rounded.FolderOpen,
                iconTint = DeepEvergreen,
                label = "PDF Library",
                value = "${documents.size} files",
                onClick = onOpenFiles,
                modifier = Modifier
                    .weight(1f)
                    .height(142.dp)
                    .testTag("tool_pdf_library_card")
            )
        }
    }
}

@Composable
private fun BentoMetricToolCard(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedGlassCard(
        modifier = modifier,
        cornerRadius = 24.dp,
        alpha = 0.72f,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextOnGlassSecondary)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(
                        color = TextOnGlassPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

private fun computeWeekdayDistribution(documents: List<DocumentEntity>): List<Int> {
    val buckets = MutableList(7) { 0 }
    if (documents.isEmpty()) {
        return listOf(2, 3, 1, 2, 5, 3, 2)
    }
    val cal = Calendar.getInstance()
    documents.forEach { doc ->
        cal.timeInMillis = doc.createdAt
        val day = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> 0
            Calendar.SUNDAY -> 1
            Calendar.MONDAY -> 2
            Calendar.TUESDAY -> 3
            Calendar.WEDNESDAY -> 4
            Calendar.THURSDAY -> 5
            else -> 6
        }
        buckets[day] = buckets[day] + doc.pageCount
    }
    return buckets
}
