package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepEvergreen
import com.example.ui.theme.GlassBorderLight
import com.example.ui.theme.GlassSurfaceLight
import com.example.ui.theme.SageBackdropCorner
import com.example.ui.theme.SageBackdropDeep
import com.example.ui.theme.SageBackdropMid
import com.example.ui.theme.SageBackdropTop

@Composable
fun SageAtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Base vertical/diagonal luminous sage gradient
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        SageBackdropTop,
                        Color(0xFF7D9792),
                        SageBackdropDeep,
                        SageBackdropCorner
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            )
            // Soft luminous radial mist highlight around upper-center/right just like screenshot
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SageBackdropMid.copy(alpha = 0.88f),
                        SageBackdropMid.copy(alpha = 0.42f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.72f, size.height * 0.36f),
                    radius = size.maxDimension * 0.62f
                )
            )
            // Soft secondary lower-left atmospheric glow behind cards
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFC1D0CB).copy(alpha = 0.48f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.22f, size.height * 0.72f),
                    radius = size.maxDimension * 0.50f
                )
            )
        }
        content()
    }
}

@Composable
fun FrostedGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    alpha: Float = 0.70f,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    GlassSurfaceLight.copy(alpha = (alpha + 0.08f).coerceAtMost(0.92f)),
                    GlassSurfaceLight.copy(alpha = alpha)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    GlassBorderLight.copy(alpha = 0.75f),
                    GlassBorderLight.copy(alpha = 0.28f)
                )
            ),
            shape = shape
        )
        .let { m ->
            if (onClick != null) m.clickable(onClick = onClick) else m
        }

    Box(modifier = baseModifier, content = content)
}

@Composable
fun FrostedCircleIconButton(
    icon: ImageVector,
    contentDescriptionText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = Color.White,
    containerAlpha: Float = 0.22f
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = containerAlpha))
            .border(1.dp, Color.White.copy(alpha = 0.42f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescriptionText,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
fun BScannerLogoMark(
    modifier: Modifier = Modifier,
    dotColor: Color = Color.White
) {
    // Geometric diamond dot-cluster mark inspired by the reference top-left emblem
    Canvas(modifier = modifier.size(34.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val step = size.minDimension * 0.22f
        val dots = listOf(
            Offset(cx, cy - step * 1.4f) to 2.2.dp.toPx(),
            Offset(cx - step * 0.8f, cy - step * 0.7f) to 2.6.dp.toPx(),
            Offset(cx + step * 0.8f, cy - step * 0.7f) to 2.6.dp.toPx(),
            Offset(cx - step * 1.5f, cy) to 2.0.dp.toPx(),
            Offset(cx, cy) to 3.4.dp.toPx(),
            Offset(cx + step * 1.5f, cy) to 2.0.dp.toPx(),
            Offset(cx - step * 0.8f, cy + step * 0.7f) to 2.6.dp.toPx(),
            Offset(cx + step * 0.8f, cy + step * 0.7f) to 2.6.dp.toPx(),
            Offset(cx, cy + step * 1.4f) to 2.2.dp.toPx()
        )
        dots.forEach { (pos, radius) ->
            drawCircle(color = dotColor, radius = radius, center = pos)
        }
    }
}

enum class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    FILES("files", "Files", Icons.Rounded.Description, Icons.Outlined.Description, "nav_files"),
    TOOLS("tools", "Tools", Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_tools"),
    SETTINGS("settings", "Profile", Icons.Rounded.Person, Icons.Outlined.Person, "nav_settings")
}

@Composable
fun FloatingPillBottomNavBar(
    currentRoute: String,
    onNavigate: (BottomNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(36.dp),
                    ambientColor = DeepEvergreen.copy(alpha = 0.35f),
                    spotColor = DeepEvergreen.copy(alpha = 0.35f)
                ),
            shape = RoundedCornerShape(36.dp),
            color = DeepEvergreen,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .testTag(tab.testTag)
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (selected) Color.White else Color(0xFFF3F6F5))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onNavigate(tab) }
                            )
                            .padding(
                                horizontal = if (selected) 18.dp else 13.dp,
                                vertical = 10.dp
                            )
                            .semantics { contentDescription = tab.label },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = null,
                            tint = DeepEvergreen,
                            modifier = Modifier.size(21.dp)
                        )
                        if (selected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepEvergreen
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = if (checked) DeepEvergreen else Color(0xFF9EB0AC)
    Box(
        modifier = modifier
            .width(50.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(trackColor)
            .clickable { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}
