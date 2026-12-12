package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.ui.components.BScannerLogoMark
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.FrostedGlassCard
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.GlassSurfaceSoft
import com.example.ui.theme.MutedSageBadge
import com.example.ui.theme.TextOnBackdropPrimary
import com.example.ui.theme.TextOnBackdropSecondary
import com.example.ui.theme.TextOnGlassPrimary
import com.example.ui.theme.TextOnGlassSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    documents: List<DocumentEntity>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenCameraScan: () -> Unit,
    onImportPhotos: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    contentPadding: PaddingValues = PaddingValues(bottom = 110.dp)
) {
    val todayText = remember {
        SimpleDateFormat("'Today is' dd MMMM yyyy", Locale.getDefault()).format(Date())
    }
    val totalPages = remember(documents) { documents.sumOf { it.pageCount } }
    val latestDoc = documents.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = contentPadding.calculateBottomPadding() + 96.dp)
    ) {
        // Top Header Bar matching Screen 1
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BScannerLogoMark(
                modifier = Modifier
                    .testTag("home_logo")
                    .padding(start = 2.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FrostedCircleIconButton(
                    icon = Icons.Rounded.CameraAlt,
                    contentDescriptionText = stringResource(R.string.cd_camera_scan),
                    onClick = onOpenCameraScan,
                    modifier = Modifier.testTag("top_scan_button")
                )
                FrostedCircleIconButton(
                    icon = Icons.Outlined.PhotoLibrary,
                    contentDescriptionText = stringResource(R.string.cd_import_photo),
                    onClick = onImportPhotos,
                    modifier = Modifier.testTag("top_import_button")
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(DeepEvergreen)
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = onOpenSettings)
                        .testTag("top_profile_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Workspace settings",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Hero Greeting matching Screen 1 typography weight contrast
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Light)) {
                    append("Welcome to ")
                }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append("BScanner!")
                }
                withStyle(SpanStyle(fontWeight = FontWeight.Normal)) {
                    append(" ready to scan & enhance docs?")
                }
            },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 25.sp,
                lineHeight = 31.sp,
                color = TextOnBackdropPrimary
            )
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = todayText,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = TextOnBackdropSecondary.copy(alpha = 0.85f)
            )
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Frosted Pill Search Bar matching Screen 1
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(GlassSurfaceSoft.copy(alpha = 0.56f))
                .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.cd_search_docs),
                    tint = DeepEvergreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search...",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = DeepEvergreen.copy(alpha = 0.55f)
                        )
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = DeepEvergreen),
                    cursorBrush = SolidColor(DeepEvergreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onSearchQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = DeepEvergreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Section 1 Header ("Quick scan" / "View more" matching "Today's stats")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Quick scan",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnBackdropPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = "View more",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextOnBackdropSecondary.copy(alpha = 0.88f)
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenTools)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Horizontal Frosted Action / Metric Cards matching Screen 1's ring-indicator cards
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickRingStatCard(
                title = "Camera Scan",
                valueText = "Auto Crop",
                badgeText = "Scan",
                ringColor = AmberAccent,
                ringProgress = 0.82f,
                icon = Icons.Rounded.DocumentScanner,
                onClick = onOpenCameraScan,
                modifier = Modifier.testTag("card_camera_scan")
            )
            QuickRingStatCard(
                title = "Import Image",
                valueText = "Auto Fix",
                badgeText = "Magic",
                ringColor = AmberAccent,
                ringProgress = 0.72f,
                icon = Icons.Rounded.PhotoLibrary,
                onClick = onImportPhotos,
                modifier = Modifier.testTag("card_import_image")
            )
            QuickRingStatCard(
                title = "Saved PDFs",
                valueText = "${documents.size} docs",
                badgeText = "$totalPages pg",
                ringColor = EmeraldAccent,
                ringProgress = if (documents.isEmpty()) 0.25f else 0.9f,
                icon = Icons.Rounded.PictureAsPdf,
                onClick = onOpenFiles,
                modifier = Modifier.testTag("card_saved_pdfs")
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Section 2 Header ("Recent document" / "View more" matching "Today's workout")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (searchQuery.isNotBlank()) "Matching files" else "Recent document",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnBackdropPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = "View more",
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

        // Featured Large Frosted Card matching Screen 1's bottom showcase card
        if (latestDoc != null) {
            FeaturedRecentDocumentCard(
                document = latestDoc,
                onOpenDocument = { onOpenDocument(latestDoc) }
            )
            if (documents.size > 1) {
                Spacer(modifier = Modifier.height(12.dp))
                documents.drop(1).take(3).forEach { doc ->
                    CompactRecentRow(
                        document = doc,
                        onClick = { onOpenDocument(doc) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        } else {
            EmptyFeaturedScanCard(
                onCameraScan = onOpenCameraScan,
                onImportPhotos = onImportPhotos
            )
        }
    }
}

@Composable
private fun QuickRingStatCard(
    title: String,
    valueText: String,
    badgeText: String,
    ringColor: Color,
    ringProgress: Float,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedGlassCard(
        modifier = modifier.width(156.dp),
        cornerRadius = 24.dp,
        alpha = 0.68f,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextOnGlassSecondary,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnGlassPrimary,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MutedSageBadge)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }

                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 4.5.dp.toPx()
                        drawArc(
                            color = Color.White.copy(alpha = 0.55f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * ringProgress,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ringColor.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedRecentDocumentCard(
    document: DocumentEntity,
    onOpenDocument: () -> Unit
) {
    val sizeKb = (document.fileSizeBytes / 1024L).coerceAtLeast(1L)
    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("featured_recent_doc_card"),
        cornerRadius = 26.dp,
        alpha = 0.74f,
        onClick = onOpenDocument
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = TextOnGlassPrimary,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${document.pageCount} page${if (document.pageCount == 1) "" else "s"} · ${document.filterUsed}",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextOnGlassSecondary
                    )
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallGlassChip(text = "PDF")
                    SmallGlassChip(text = "${sizeKb} KB")
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 122.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.7f))
                    .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(18.dp))
            ) {
                val thumbFile = File(document.thumbnailPath)
                if (thumbFile.exists()) {
                    Image(
                        painter = rememberAsyncImagePainter(thumbFile),
                        contentDescription = document.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = DeepEvergreen.copy(alpha = 0.45f),
                        modifier = Modifier
                            .size(40.dp)
                            .align(Alignment.Center)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(DeepEvergreen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Open PDF",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyFeaturedScanCard(
    onCameraScan: () -> Unit,
    onImportPhotos: () -> Unit
) {
    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_featured_scan_card"),
        cornerRadius = 26.dp,
        alpha = 0.74f,
        onClick = onImportPhotos
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-Straighten & Sharpen",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = TextOnGlassPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Snap or import angled pages to crop, whiten paper & boost text clarity",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextOnGlassSecondary
                    )
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(DeepEvergreen)
                            .clickable(onClick = onCameraScan)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("empty_scan_cta")
                    ) {
                        Text(
                            text = "Scan Now",
                            style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.85f))
                            .clickable(onClick = onImportPhotos)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("empty_import_cta")
                    ) {
                        Text(
                            text = "Import",
                            style = MaterialTheme.typography.labelLarge.copy(color = DeepEvergreen)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(DeepEvergreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = AmberAccent,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactRecentRow(
    document: DocumentEntity,
    onClick: () -> Unit
) {
    FrostedGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        alpha = 0.64f,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureAsPdf,
                    contentDescription = null,
                    tint = DeepEvergreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextOnGlassPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${document.pageCount} pages · ${document.filterUsed}",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextOnGlassSecondary)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Open document",
                tint = DeepEvergreen,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SmallGlassChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                color = DeepEvergreen,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}
