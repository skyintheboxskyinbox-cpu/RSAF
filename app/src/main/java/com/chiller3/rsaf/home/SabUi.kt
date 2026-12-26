/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive shared glass UI components matching the GPT UI pack.
 * Glass = translucent veil + specular gradient rim + inner top highlight
 * + soft shadow. (Kyant0/Haze need verification-metadata regeneration with
 * a local JDK; see DAY1_STATUS.md. This fallback keeps the look on flat bg.)
 *
 * Open-UI patterns adapted (copy-own, not a dependency) from DroidKit
 * (thisuxhq/droidkit, Apache License 2.0), vetted 26 Dec 2026:
 *  - foundation/Motion.kt: press-scale 0.97 + rememberReducedMotion()
 *    (animator-scale check so motion respects accessibility settings).
 *  - components/card/AppCard.kt: whole-card clickable, merged semantics
 *    so TalkBack reads the card as one item.
 *  - components/segmented-control: caller-owned selected index, tick
 *    haptic only when selection actually changes (dock pill).
 *  - patterns/empty-state/EmptyState.kt: icon + title + description,
 *    action is all-or-nothing (label + click together).
 * DroidKit visuals are plain Material; the glass look below is SabDrive's.
 * wandb/openui (web/LLM) and thesysdev/openui (runtime AI-streamed UI)
 * were evaluated and deliberately not added: SabDrive has no AI API and
 * static screens do not need a generative-UI runtime.
 */
package com.chiller3.rsaf.home

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.ui.theme.LocalSabPalette
import com.chiller3.rsaf.ui.theme.SabPalette
import kotlin.math.roundToInt

@Composable
fun sabPalette(): SabPalette = LocalSabPalette.current

/**
 * Adapted from DroidKit foundation/Motion.kt (Apache-2.0): true when the
 * user turned animations off; Compose does not read this on its own.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    if (LocalInspectionMode.current) return false
    val context = LocalContext.current
    return remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }
    }
}

/** Press-scale 0.97 with spring, no ripple (glass look). DroidKit pattern. */
@Composable
fun Modifier.pressScale(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val scale by animateFloatAsState(
        if (pressed && !reducedMotion) 0.96f else 1f,
        // MotionScheme.expressive fastSpatial token (0.6 / 800).
        spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "press",
    )
    return this.scale(scale).clickable(
        interactionSource = interaction, indication = null, onClick = onClick,
    )
}

/** Specular rim: bright top edge fading to a violet bottom edge. */
private fun specularRim(p: SabPalette): Brush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = if (p.dark) 0.55f else 0.95f),
        Color.White.copy(alpha = if (p.dark) 0.14f else 0.35f),
        p.accent.copy(alpha = if (p.dark) 0.30f else 0.22f),
        p.accent2.copy(alpha = if (p.dark) 0.38f else 0.28f),
    ),
)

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
        .shadow(
            if (p.dark) 18.dp else 7.dp, shape, clip = false,
            ambientColor = p.accent.copy(alpha = 0.35f),
            spotColor = p.accent.copy(alpha = 0.45f),
        )
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(p.glassStrong, p.glass),
            ),
        )
        .border(1.dp, specularRim(p), shape)
    // DroidKit AppCard pattern: clickable card merges semantics into one item.
    if (onClick != null) m = m.semantics(mergeDescendants = true) {}.pressScale(onClick)
    Box(m) {
        // Inner specular veil: strong at the very top, gone by 60dp.
        // matchParentSize: veils never drive the card's own size.
        Box(Modifier.matchParentSize()) {
        Box(
            Modifier.fillMaxWidth().height(60.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (p.dark) 0.16f else 0.30f),
                            Color.White.copy(alpha = if (p.dark) 0.04f else 0.08f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        // Left-edge glass reflection.
        Box(
            Modifier.width(26.dp).fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.White.copy(alpha = if (p.dark) 0.07f else 0.14f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        }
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
            .shadow(
                18.dp, shape, clip = false,
                ambientColor = p.accent.copy(alpha = 0.5f),
                spotColor = p.accent2.copy(alpha = 0.55f),
            )
            .clip(shape)
            .background(p.gradient)
            .border(1.dp, specularRim(p), shape)
            .pressScale(onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Top gloss so the pill reads as liquid glass, not flat paint.
        Box(
            Modifier.matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.05f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Row(
            Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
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
fun GradientHeading(first: String, second: String, fontSize: Int = 34) {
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
        SabLogo(size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Text("SabDrive", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.weight(1f))
        GlassCircle(SabIcon.Search, p.text, onSearch)
        Spacer(Modifier.width(8.dp))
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
            Modifier.size(42.dp).shadow(10.dp, CircleShape, clip = false).clip(CircleShape)
                .border(1.dp, specularRim(p), CircleShape)
                .pressScale(onAvatar),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF7A5CFF), Color(0xFFF07BD8), Color(0xFFFFB84D)),
                    ),
                )
                drawCircle(
                    Color(0xFFFFE3A3), size.minDimension * 0.16f,
                    Offset(size.width * 0.5f, size.height * 0.62f),
                )
                val path = Path().apply {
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
fun GlassCircle(icon: SabIcon, tint: Color, onClick: () -> Unit, size: Dp = 42.dp) {
    val p = sabPalette()
    Box(
        Modifier.size(size).shadow(10.dp, CircleShape, clip = false).clip(CircleShape)
            .background(
                Brush.verticalGradient(listOf(p.glassStrong, p.glass)),
            )
            .border(1.dp, specularRim(p), CircleShape)
            .pressScale(onClick),
        contentAlignment = Alignment.Center,
    ) {
        SabIconView(icon, tint, size = 21.dp)
    }
}

/**
 * Ambient background: token bg + hero mountain/sunset orb top-right
 * (drawn, no image asset) + aurora glow orbs + glass swoosh arc,
 * matching the GPT images. The orb sits behind the heading.
 */
@Composable
fun SabBackground(content: @Composable () -> Unit) {
    val p = sabPalette()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Aurora glow orbs.
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        Color(0xFF7A5CFF).copy(alpha = if (p.dark) 0.30f else 0.16f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.92f, h * 0.05f),
                    radius = w * 0.85f,
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.92f, h * 0.05f),
            )
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        Color(0xFF3E8BFF).copy(alpha = if (p.dark) 0.18f else 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.05f, h * 0.45f),
                    radius = w * 0.7f,
                ),
                radius = w * 0.7f,
                center = Offset(w * 0.05f, h * 0.45f),
            )
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        Color(0xFFF07BD8).copy(alpha = if (p.dark) 0.14f else 0.10f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.85f, h * 0.78f),
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.85f, h * 0.78f),
            )

            // ---- Hero orb: sunset over mountains, top-right. ----
            val cx = w * 0.90f
            val cy = h * 0.085f
            val r = w * 0.33f
            val orbAlpha = if (p.dark) 0.58f else 0.40f
            // Halo behind the orb.
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        Color(0xFFF07BD8).copy(alpha = if (p.dark) 0.28f else 0.18f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r * 1.45f,
                ),
                radius = r * 1.45f,
                center = Offset(cx, cy),
            )
            val orbPath = Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        Offset(cx - r, cy - r), Size(r * 2, r * 2),
                    ),
                )
            }
            clipPath(orbPath) {
                // Sky: deep blue -> violet -> pink -> warm horizon.
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF1B2A5E).copy(alpha = orbAlpha),
                            Color(0xFF5B4BC4).copy(alpha = orbAlpha),
                            Color(0xFFC65BD8).copy(alpha = orbAlpha),
                            Color(0xFFE88CA0).copy(alpha = orbAlpha),
                            Color(0xFFFFC9A3).copy(alpha = orbAlpha),
                        ),
                        startY = cy - r,
                        endY = cy + r * 0.55f,
                    ),
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2, r * 2),
                )
                // Sun + glow, low on the horizon like the images.
                val sun = Offset(cx + r * 0.10f, cy + r * 0.34f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            Color(0xFFFFE9B8).copy(alpha = 0.95f * orbAlpha),
                            Color(0xFFFFB84D).copy(alpha = 0.45f * orbAlpha),
                            Color.Transparent,
                        ),
                        center = sun,
                        radius = r * 0.62f,
                    ),
                    radius = r * 0.62f,
                    center = sun,
                )
                drawCircle(Color(0xFFFFF3D6).copy(alpha = orbAlpha), r * 0.075f, sun)
                // Far ridge (lighter, hazy).
                val far = Path().apply {
                    moveTo(cx - r, cy + r * 0.72f)
                    lineTo(cx - r * 0.55f, cy + r * 0.30f)
                    lineTo(cx - r * 0.22f, cy + r * 0.52f)
                    lineTo(cx + r * 0.10f, cy + r * 0.22f)
                    lineTo(cx + r * 0.42f, cy + r * 0.48f)
                    lineTo(cx + r * 0.72f, cy + r * 0.30f)
                    lineTo(cx + r, cy + r * 0.58f)
                    lineTo(cx + r, cy + r)
                    lineTo(cx - r, cy + r)
                    close()
                }
                drawPath(far, Color(0xFF4A3E8F).copy(alpha = 0.75f * orbAlpha))
                // Near ridge (dark silhouette, snow-kissed peak).
                val near = Path().apply {
                    moveTo(cx - r, cy + r)
                    lineTo(cx - r * 0.62f, cy + r * 0.58f)
                    lineTo(cx - r * 0.30f, cy + r * 0.80f)
                    lineTo(cx + r * 0.02f, cy + r * 0.42f)
                    lineTo(cx + r * 0.30f, cy + r * 0.74f)
                    lineTo(cx + r * 0.58f, cy + r * 0.52f)
                    lineTo(cx + r, cy + r * 0.86f)
                    lineTo(cx + r, cy + r)
                    close()
                }
                drawPath(near, Color(0xFF141B3D).copy(alpha = 0.92f * orbAlpha))
                // Cloud bands drifting across the lower sky.
                val cloud = Color.White.copy(alpha = 0.20f * orbAlpha)
                drawOval(
                    cloud,
                    topLeft = Offset(cx - r * 0.95f, cy + r * 0.52f),
                    size = Size(r * 1.15f, r * 0.20f),
                )
                drawOval(
                    cloud.copy(alpha = 0.14f * orbAlpha),
                    topLeft = Offset(cx - r * 0.25f, cy + r * 0.66f),
                    size = Size(r * 1.3f, r * 0.22f),
                )
                // Aurora arcs sweeping the upper sky.
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color.Transparent,
                            Color(0xFF6EE7C8).copy(alpha = 0.35f * orbAlpha),
                            Color(0xFF9D7BFF).copy(alpha = 0.30f * orbAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                    ),
                    startAngle = 150f, sweepAngle = 150f, useCenter = false,
                    topLeft = Offset(cx - r * 0.82f, cy - r * 0.82f),
                    size = Size(r * 1.64f, r * 1.64f),
                    style = Stroke(width = r * 0.10f, cap = StrokeCap.Round),
                )
            }
            // Glass rim around the orb.
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (p.dark) 0.50f else 0.65f),
                        Color.White.copy(alpha = 0.08f),
                        p.accent2.copy(alpha = 0.35f),
                    ),
                    startY = cy - r,
                    endY = cy + r,
                ),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 1.4f),
            )
            // Liquid swoosh curling under the orb, as in the images.
            val swoosh = Path().apply {
                moveTo(cx - r * 0.95f, cy + r * 0.55f)
                cubicTo(
                    cx - r * 0.2f, cy + r * 1.25f,
                    cx + r * 0.85f, cy + r * 1.05f,
                    cx + r * 1.02f, cy + r * 0.30f,
                )
            }
            drawPath(
                swoosh,
                Brush.horizontalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.05f),
                        Color.White.copy(alpha = if (p.dark) 0.38f else 0.55f),
                        p.accent2.copy(alpha = 0.30f),
                    ),
                ),
                style = Stroke(width = r * 0.055f, cap = StrokeCap.Round),
            )
            // Faint orbit ring, wider than the orb.
            drawArc(
                color = p.accent.copy(alpha = 0.20f),
                startAngle = 100f, sweepAngle = 190f, useCenter = false,
                topLeft = Offset(w * 0.28f, -w * 0.55f),
                size = Size(w * 1.05f, w * 1.05f),
                style = Stroke(width = 1.2f),
            )
        }
        content()
    }
}

/**
 * Floating glass dock; the gradient pill morphs (spring offset) to the
 * selected tab. Caller owns the selected index; tick haptic fires only
 * on an actual change (DroidKit segmented-control pattern, Apache-2.0).
 */
@Composable
fun SabDock(tab: Int, onTab: (Int) -> Unit) {
    val p = sabPalette()
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val items = listOf(
        SabIcon.Home to "Home",
        SabIcon.Folder to "Files",
        SabIcon.People to "Accounts",
    )
    val shape = RoundedCornerShape(36.dp)
    val pillFraction by animateFloatAsState(
        tab.toFloat(),
        if (reducedMotion) {
            spring(dampingRatio = 1f, stiffness = 10000f)
        } else {
            spring(dampingRatio = 0.6f, stiffness = 800f)
        },
        label = "dock-pill",
    )
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .shadow(
                22.dp, shape, clip = false,
                ambientColor = p.accent.copy(alpha = 0.35f),
                spotColor = p.accent.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(p.glassStrong, p.glass)),
            )
            .border(1.dp, specularRim(p), shape)
            .padding(7.dp),
    ) {
        val cell = maxWidth / items.size
        // Morphing selected pill behind the labels.
        Box(
            Modifier.offset {
                IntOffset((cell.toPx() * pillFraction).roundToInt(), 0)
            }
                .width(cell).height(66.dp)
                .clip(RoundedCornerShape(29.dp))
                .background(p.gradient)
                .border(1.dp, specularRim(p), RoundedCornerShape(29.dp)),
        ) {
            Box(
                Modifier.matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.30f),
                                Color.White.copy(alpha = 0.04f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { i, (icon, label) ->
                val selected = tab == i
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(29.dp))
                        .pressScale {
                            if (i != tab) {
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.TextHandleMove,
                                )
                                onTab(i)
                            }
                        }
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SabIconView(icon, if (selected) Color.White else p.sub, size = 25.dp)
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
}

@Composable
fun SearchPill(placeholder: String, onClick: () -> Unit) {
    val p = sabPalette()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth()
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(p.glassStrong, p.glass)))
            .border(1.dp, specularRim(p), shape)
            .pressScale(onClick)
            .padding(start = 18.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SabIconView(SabIcon.Search, p.sub, size = 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            placeholder, color = p.sub, fontSize = 13.5.sp,
            modifier = Modifier.weight(1f), maxLines = 1,
        )
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            p.accent.copy(alpha = if (p.dark) 0.38f else 0.24f),
                            p.accent2.copy(alpha = if (p.dark) 0.30f else 0.18f),
                        ),
                    ),
                )
                .border(1.dp, specularRim(p), CircleShape),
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
        Text(
            title, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                trailing, color = p.sub, fontSize = 12.5.sp,
                modifier = if (onTrailing != null) Modifier.pressScale(onTrailing) else Modifier,
            )
        }
    }
}

/**
 * Empty state, DroidKit pattern adapted (Apache-2.0): glass icon orb,
 * title + one supporting line, optional action (label + click together).
 */
@Composable
fun SabEmptyState(
    icon: SabIcon,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val p = sabPalette()
    GlassCard(modifier.fillMaxWidth(), radius = 28.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(68.dp).clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                p.accent.copy(alpha = if (p.dark) 0.34f else 0.20f),
                                p.accent2.copy(alpha = if (p.dark) 0.26f else 0.16f),
                            ),
                        ),
                    )
                    .border(1.dp, specularRim(p), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                SabIconView(icon, p.accent, size = 32.dp)
            }
            Column(
                Modifier.semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    title, color = p.text, fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                )
                Text(
                    description, color = p.sub, fontSize = 13.5.sp,
                    lineHeight = 19.sp, textAlign = TextAlign.Center,
                )
            }
            if (actionLabel != null && onAction != null) {
                GradientButton(actionLabel, onClick = onAction)
            }
        }
    }
}

/**
 * Staggered appear: fade + rise + slight scale, spring-settled.
 * [index] staggers list/grid items by 45ms each (capped), so screens
 * feel alive without hiding content for long. Reduced-motion = instant.
 */
@Composable
fun Modifier.appearIn(index: Int = 0): Modifier {
    val reducedMotion = rememberReducedMotion()
    var shown by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay((index.coerceAtMost(8) * 35).toLong())
            shown = true
        }
    }
    val progress by animateFloatAsState(
        if (shown) 1f else 0f,
        spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "appear",
    )
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 36f // ~12dp rise
        val scale = 0.96f + 0.04f * progress
        scaleX = scale
        scaleY = scale
    }
}
