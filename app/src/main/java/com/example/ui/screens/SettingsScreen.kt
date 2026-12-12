package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Deblur
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.data.model.EnhanceFilter
import com.example.data.model.ScannerSettingsState
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.FrostedGlassCard
import com.example.ui.components.GlassToggleSwitch
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.TextOnBackdropPrimary
import com.example.ui.theme.TextOnGlassPrimary
import com.example.ui.theme.TextOnGlassSecondary

@Composable
fun SettingsScreen(
    settings: ScannerSettingsState,
    documents: List<DocumentEntity>,
    onBack: () -> Unit,
    onToggleAutoCrop: (Boolean) -> Unit,
    onToggleAutoEnhance: (Boolean) -> Unit,
    onToggleAutoSharpen: (Boolean) -> Unit,
    onSelectDefaultFilter: (EnhanceFilter) -> Unit,
    onToggleHighQualityPdf: (Boolean) -> Unit
) {
    var showFilterDialog by remember { mutableStateOf(false) }
    val totalPages = remember(documents) { documents.sumOf { it.pageCount } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 112.dp)
    ) {
        // Top Bar matching Screen 3 ("Profile" -> "Workspace")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FrostedCircleIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescriptionText = stringResource(R.string.cd_back),
                onClick = onBack,
                modifier = Modifier.testTag("settings_back_button")
            )
            Text(
                text = "Workspace",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextOnBackdropPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            FrostedCircleIconButton(
                icon = Icons.Rounded.Tune,
                contentDescriptionText = "Filter preferences",
                onClick = { showFilterDialog = true },
                modifier = Modifier.testTag("settings_tune_button")
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Workspace Summary Card matching Screen 3's Profile Card + 3 Metric Tiles
        FrostedGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            alpha = 0.66f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(DeepEvergreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = AmberAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "BScanner Studio",
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = TextOnGlassPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = "OpenCV Auto-Straighten & Sharpen",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextOnGlassSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WorkspaceStatTile(
                        label = "Pages",
                        value = "$totalPages",
                        unit = "pg",
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceStatTile(
                        label = "PDFs",
                        value = "${documents.size}",
                        unit = "docs",
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceStatTile(
                        label = "Preset",
                        value = settings.defaultFilter.badge,
                        unit = "mode",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Group 1 matching Screen 3 "Account settings"
        Text(
            text = "Scan & enhancement",
            style = MaterialTheme.typography.titleMedium.copy(
                color = TextOnBackdropPrimary,
                fontWeight = FontWeight.SemiBold
            )
        )
        Spacer(modifier = Modifier.height(10.dp))

        SettingsSwitchPillRow(
            icon = Icons.Rounded.Crop,
            title = "Auto Straighten & Crop",
            checked = settings.autoCropStraighten,
            onCheckedChange = onToggleAutoCrop,
            modifier = Modifier.testTag("toggle_auto_crop")
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsSwitchPillRow(
            icon = Icons.Rounded.AutoAwesome,
            title = "Auto Text Clarity",
            checked = settings.autoEnhanceClarity,
            onCheckedChange = onToggleAutoEnhance,
            modifier = Modifier.testTag("toggle_auto_enhance")
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsSwitchPillRow(
            icon = Icons.Rounded.Deblur,
            title = "Auto Document Sharpen",
            checked = settings.autoSharpenText,
            onCheckedChange = onToggleAutoSharpen,
            modifier = Modifier.testTag("toggle_auto_sharpen")
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Group 2 matching Screen 3 "Preferences"
        Text(
            text = "Preferences",
            style = MaterialTheme.typography.titleMedium.copy(
                color = TextOnBackdropPrimary,
                fontWeight = FontWeight.SemiBold
            )
        )
        Spacer(modifier = Modifier.height(10.dp))

        SettingsActionPillRow(
            icon = Icons.Rounded.FilterBAndW,
            title = "Default Filter (${settings.defaultFilter.label})",
            onClick = { showFilterDialog = true },
            modifier = Modifier.testTag("row_default_filter")
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsSwitchPillRow(
            icon = Icons.Rounded.HighQuality,
            title = "High-DPI PDF Output",
            checked = settings.highQualityPdf,
            onCheckedChange = onToggleHighQualityPdf,
            modifier = Modifier.testTag("toggle_high_quality_pdf")
        )
    }

    if (showFilterDialog) {
        AlertDialog(
            onDismissRequest = { showFilterDialog = false },
            title = { Text("Default Enhancement Filter") },
            text = {
                Column {
                    EnhanceFilter.entries.forEach { filter ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectDefaultFilter(filter)
                                    showFilterDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.defaultFilter == filter,
                                onClick = {
                                    onSelectDefaultFilter(filter)
                                    showFilterDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFilterDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun WorkspaceStatTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.62f))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(color = TextOnGlassSecondary)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(
                        color = TextOnGlassPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextOnGlassSecondary),
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsActionPillRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        alpha = 0.68f,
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
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = DeepEvergreen,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(color = TextOnGlassPrimary),
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = DeepEvergreen
            )
        }
    }
}

@Composable
private fun SettingsSwitchPillRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        alpha = 0.68f,
        onClick = { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = DeepEvergreen,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(color = TextOnGlassPrimary),
                modifier = Modifier.weight(1f)
            )
            GlassToggleSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}
