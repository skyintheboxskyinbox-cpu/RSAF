/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive shared glass UI components matching the GPT UI pack.
 * Glass = translucent veil + 1px rim + soft shadow + top highlight.
 * (Kyant0/Haze need verification-metadata regeneration with a local JDK;
 *  see DAY1_STATUS.md. This fallback keeps the exact look on flat bg.)
 */
package com.chiller3.rsaf.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.ui.theme.LocalSabPalette
import com.chiller3.rsaf.ui.theme.SabPalette

@Composable
fun sabPalette(): SabPalette = LocalSabPalette.current

/** Press-scale .96 with spring, no ripple (glass look). */
@Composable
fun Modifier.pressScale(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "press",
    )
    return this.scale(scale).clickable(
        interactionSource = interaction, indication = null, onClick = onClick,
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 26.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val p = sabPalette()
    val shape = RoundedCornerShape(radius)
    var m = modifier
        .shadow(if (p.dark) 14.dp else 10.dp, shape, clip = false)
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    p.glassStrong,
                    p.glass,
                ),
            ),
        )
        .border(1.dp, p.rim, shape)
    if (onClick != null) m = m.pressScale(onClick)
    Box(m) {
        // Top glass highlight veil.
        Box(
            Modifier.fillMaxWidth().height(46.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = if (p.dark) 0.10f else 0.55f), Color.Transparent),
                    ),
                ),
        )
        content()
    }
}

@Composable
fun GradientButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: SabIcon? = null,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    val p = sabPalette()
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .shadow(16.dp, shape, clip = false)
            .clip(shape)
            .background(p.gradient)
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .pressScale(onClick)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                SabIconView(icon, Color.White, size = 20.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                Text(trailing, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            }
        }
    }
}

/** Heading with second part in purple-pink gradient, like the images. */
@Composable
fun GradientHeading(first: String, second: String, fontSize: Int = 38) {
    val p = sabPalette()
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = p.text)) { append(first) }
            withStyle(SpanStyle(brush = p.headingGradient)) { append(second) }
        },
        fontSize = fontSize.sp,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = (fontSize + 4).sp,
    )
}

@Composable
fun TopBar(
    onSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean = false,
) {
    val p = sabPalette()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SabLogo(size = 42.dp)
        Spacer(Modifier.width(10.dp))
        Text("SabDrive", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.weight(1f))
        GlassCircle(SabIcon.Search, p.text, onSearch)
        Spacer(Modifier.width(10.dp))
        Box {
            GlassCircle(SabIcon.Bell, p.text, onBell)
            if (bellDot) {
                Box(
                    Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF8A3D))
                        .align(Alignment.TopEnd),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // Sunset avatar; tap toggles dark/light (persisted).
        Box(
            Modifier.size(44.dp).shadow(8.dp, CircleShape, clip = false).clip(CircleShape)
                .border(1.dp, p.rim, CircleShape)
                .pressScale(onAvatar),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF7A5CFF), Color(0xFFF07BD8), Color(0xFFFFB84D)),
                    ),
                )
                drawCircle(Color(0xFFFFE3A3), size.minDimension * 0.16f,
                    Offset(size.width * 0.5f, size.height * 0.62f))
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, size.height)
                    lineTo(size.width * 0.38f, size.height * 0.55f)
                    lineTo(size.width * 0.62f, size.height * 0.78f)
                    lineTo(size.width * 0.8f, size.height * 0.6f)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(path, Color(0xFF2A2350))
            }
        }
    }
}

@Composable
fun GlassCircle(icon: SabIcon, tint: Color, onClick: () -> Unit, size: Dp = 44.dp) {
    val p = sabPalette()
    Box(
        Modifier.size(size).shadow(8.dp, CircleShape, clip = false).clip(CircleShape)
            .background(p.glass).border(1.dp, p.rim, CircleShape)
            .pressScale(onClick),
        contentAlignment = Alignment.Center,
    ) {
        SabIconView(icon, tint, size = 21.dp)
    }
}

/** Ambient background: token bg + soft purple/blue glows + faint orbit arc. */
@Composable
fun SabBackground(content: @Composable () -> Unit) {
    val p = sabPalette()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF7A5CFF).copy(alpha = if (p.dark) 0.28f else 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.05f),
                    radius = size.width * 0.85f,
                ),
                radius = size.width * 0.85f,
                center = Offset(size.width * 0.92f, size.height * 0.05f),
            )
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF3E8BFF).copy(alpha = if (p.dark) 0.18f else 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.05f, size.height * 0.45f),
                    radius = size.width * 0.7f,
                ),
                radius = size.width * 0.7f,
                center = Offset(size.width * 0.05f, size.height * 0.45f),
            )
            // Faint orbit ring top-right, as in the images.
            drawArc(
                color = p.accent.copy(alpha = 0.22f),
                startAngle = 100f, sweepAngle = 190f, useCenter = false,
                topLeft = Offset(size.width * 0.28f, -size.width * 0.55f),
                size = androidx.compose.ui.geometry.Size(size.width * 1.05f, size.width * 1.05f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f),
            )
        }
        content()
    }
}

/** Floating glass dock; selected = purple gradient pill (spring scale). */
@Composable
fun SabDock(tab: Int, onTab: (Int) -> Unit) {
    val p = sabPalette()
    val items = listOf(
        SabIcon.Home to "Home",
        SabIcon.Folder to "Files",
        SabIcon.People to "Accounts",
    )
    val shape = RoundedCornerShape(34.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp)
            .shadow(20.dp, shape, clip = false)
            .clip(shape)
            .background(p.glassStrong)
            .border(1.dp, p.rim, shape)
            .padding(7.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, (icon, label) ->
            val selected = tab == i
            val scale by animateFloatAsState(
                if (selected) 1f else 0.96f,
                spring(dampingRatio = 0.65f, stiffness = 350f),
                label = "dock$i",
            )
            val pill = RoundedCornerShape(27.dp)
            Column(
                Modifier.weight(1f).scale(scale).clip(pill)
                    .then(if (selected) Modifier.background(p.gradient) else Modifier)
                    .pressScale { onTab(i) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SabIconView(icon, if (selected) Color.White else p.sub, size = 24.dp)
                Spacer(Modifier.height(2.dp))
                Text(
                    label,
                    color = if (selected) Color.White else p.sub,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun SearchPill(placeholder: String, onClick: () -> Unit) {
    val p = sabPalette()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth().shadow(10.dp, shape, clip = false).clip(shape)
            .background(p.glass).border(1.dp, p.rim, shape)
            .pressScale(onClick)
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SabIconView(SabIcon.Search, p.sub, size = 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(placeholder, color = p.sub, fontSize = 14.5.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(p.accent.copy(alpha = if (p.dark) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            SabIconView(SabIcon.Mic, p.accent, size = 19.dp)
        }
    }
}

@Composable
fun GradientBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val p = sabPalette()
    val animated by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        spring(dampingRatio = 0.9f, stiffness = 120f),
        label = "bar",
    )
    Box(
        modifier.height(height).clip(RoundedCornerShape(50)).background(p.track),
    ) {
        if (animated > 0.001f) {
            Box(
                Modifier.fillMaxWidth(animated).height(height)
                    .clip(RoundedCornerShape(50)).background(p.gradientSoft),
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    val p = sabPalette()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing, color = p.sub, fontSize = 13.sp,
                modifier = if (onTrailing != null) Modifier.pressScale(onTrailing) else Modifier,
            )
        }
    }
}
