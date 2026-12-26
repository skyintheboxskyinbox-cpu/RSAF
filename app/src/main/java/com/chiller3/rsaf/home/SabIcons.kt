/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive outline icons drawn on Canvas (Material-Symbols-like strokes,
 * no emoji, no extra dependency). Based on RSAF (GPL-3.0).
 */
package com.chiller3.rsaf.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class SabIcon {
    Home, Folder, People, Search, Bell, Cloud, CloudUpload, Upload, Refresh,
    AddPerson, Mic, Image, Play, Doc, Rocket, Check, CheckCircle, Layers,
    ChevronRight, MoreVert, Close, Pause, Trash, Shield, Clock, Warning,
    Lock, Share, Download, Edit, Back, Calendar, Plus, Restore, FolderOpen,
}

private class Pen(private val scope: DrawScope, val color: Color, val filled: Boolean) {
    private val s = scope.size.minDimension / 24f
    private val w = 1.9f * s
    private fun o(x: Float, y: Float) = Offset(x * s, y * s)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        scope.drawLine(color, o(x1, y1), o(x2, y2), w, StrokeCap.Round)

    fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) {
        if (fill || filled) scope.drawCircle(color, r * s, o(cx, cy))
        else scope.drawCircle(color, r * s, o(cx, cy), style = Stroke(w))
    }

    fun dot(cx: Float, cy: Float, r: Float = 1.3f) = scope.drawCircle(color, r * s, o(cx, cy))

    fun rect(x: Float, y: Float, width: Float, height: Float, radius: Float = 2f, fill: Boolean = false) {
        if (fill || filled) {
            scope.drawRoundRect(color, o(x, y), Size(width * s, height * s), CornerRadius(radius * s))
        } else {
            scope.drawRoundRect(
                color, o(x, y), Size(width * s, height * s),
                CornerRadius(radius * s), style = Stroke(w),
            )
        }
    }

    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
        scope.drawArc(
            color, start, sweep, false, o(cx - r, cy - r), Size(2 * r * s, 2 * r * s),
            style = Stroke(w, cap = StrokeCap.Round),
        )

    fun path(close: Boolean = false, fill: Boolean = false, vararg pts: Pair<Float, Float>) {
        val p = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x * s, y * s) else p.lineTo(x * s, y * s) }
        if (close) p.close()
        if (fill || filled) scope.drawPath(p, color)
        else scope.drawPath(p, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun cloud(cx: Float = 12f, cy: Float = 13f, scale: Float = 1f) {
        // Cloud outline from two arcs + base line, centred near (cx, cy).
        arc(cx - 3.4f * scale, cy + 0.6f * scale, 3.4f * scale, 90f, 180f)
        arc(cx + 0.4f * scale, cy - 2.2f * scale, 4.2f * scale, 180f, 170f)
        arc(cx + 4.2f * scale, cy + 0.8f * scale, 2.9f * scale, 270f, 180f)
        line(cx - 3.4f * scale, cy + 4f * scale, cx + 4.2f * scale, cy + 3.7f * scale)
    }
}

@Composable
fun SabIconView(
    icon: SabIcon,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    filled: Boolean = false,
) {
    Canvas(modifier.size(size)) {
        val p = Pen(this, color, filled)
        when (icon) {
            SabIcon.Home -> {
                p.path(false, false, 4f to 11f, 12f to 4f, 20f to 11f)
                p.path(false, false, 6f to 9.5f, 6f to 20f, 18f to 20f, 18f to 9.5f)
            }
            SabIcon.Folder, SabIcon.FolderOpen -> {
                p.path(false, false, 3f to 7f, 3f to 18f, 21f to 18f, 21f to 9f, 11f to 9f, 9f to 7f, 3f to 7f)
            }
            SabIcon.People -> {
                p.circle(9f, 8.5f, 3.2f)
                p.arc(9f, 17.5f, 5f, 180f, 180f)
                p.arc(17.5f, 9f, 2.8f, 300f, 160f)
                p.arc(16.5f, 17.5f, 4.6f, 270f, 90f)
            }
            SabIcon.Search -> {
                p.circle(11f, 11f, 6.5f)
                p.line(16f, 16f, 20.5f, 20.5f)
            }
            SabIcon.Bell -> {
                p.path(false, false, 6f to 17f, 6f to 11f, 8f to 6f, 12f to 4.5f, 16f to 6f, 18f to 11f, 18f to 17f)
                p.line(4.5f, 17f, 19.5f, 17f)
                p.arc(12f, 18f, 2.4f, 20f, 140f)
            }
            SabIcon.Cloud -> p.cloud()
            SabIcon.CloudUpload -> {
                p.cloud(cy = 12f)
                p.line(12f, 19.5f, 12f, 12.5f)
                p.path(false, false, 9f to 15f, 12f to 12.2f, 15f to 15f)
            }
            SabIcon.Upload -> {
                p.line(12f, 15f, 12f, 4f)
                p.path(false, false, 7f to 8.5f, 12f to 3.5f, 17f to 8.5f)
                p.path(false, false, 4.5f to 15f, 4.5f to 20f, 19.5f to 20f, 19.5f to 15f)
            }
            SabIcon.Download -> {
                p.line(12f, 4f, 12f, 15f)
                p.path(false, false, 7f to 11f, 12f to 16f, 17f to 11f)
                p.line(4.5f, 20f, 19.5f, 20f)
            }
            SabIcon.Refresh -> {
                p.arc(12f, 12f, 7.5f, -40f, 250f)
                p.path(false, false, 19.5f to 4.5f, 19.8f to 9.5f, 15f to 8.8f)
                p.arc(12f, 12f, 7.5f, 140f, 250f)
                p.path(false, false, 4.5f to 19.5f, 4.2f to 14.5f, 9f to 15.2f)
            }
            SabIcon.AddPerson -> {
                p.circle(10f, 8.5f, 3.4f)
                p.arc(10f, 18f, 5.6f, 180f, 160f)
                p.line(18.5f, 8f, 18.5f, 14f)
                p.line(15.5f, 11f, 21.5f, 11f)
            }
            SabIcon.Mic -> {
                p.rect(9f, 3f, 6f, 11f, 3f)
                p.arc(12f, 11f, 6f, 0f, 180f)
                p.line(12f, 17f, 12f, 20.5f)
                p.line(8.5f, 20.5f, 15.5f, 20.5f)
            }
            SabIcon.Image -> {
                p.rect(3.5f, 5f, 17f, 14f, 2.5f)
                p.dot(8.5f, 9.5f, 1.4f)
                p.path(false, false, 4f to 17f, 9.5f to 12f, 13f to 15f, 16f to 12.5f, 20f to 16f)
            }
            SabIcon.Play -> {
                p.rect(3.5f, 5f, 17f, 14f, 3f)
                p.path(true, true, 10f to 9f, 10f to 15f, 15.5f to 12f)
            }
            SabIcon.Doc -> {
                p.path(false, false, 6f to 3.5f, 14f to 3.5f, 18f to 7.5f, 18f to 20.5f, 6f to 20.5f, 6f to 3.5f)
                p.path(false, false, 14f to 3.5f, 14f to 8f, 18f to 8f)
                p.line(9f, 12.5f, 15f, 12.5f)
                p.line(9f, 16f, 15f, 16f)
            }
            SabIcon.Rocket -> {
                p.path(false, false, 12f to 3f, 15.5f to 7f, 15f to 14f, 9f to 14f, 8.5f to 7f, 12f to 3f)
                p.circle(12f, 9.5f, 1.8f)
                p.path(false, false, 9f to 12f, 5.5f to 16f, 9f to 15.5f)
                p.path(false, false, 15f to 12f, 18.5f to 16f, 15f to 15.5f)
                p.path(false, false, 10f to 17f, 12f to 21f, 14f to 17f)
            }
            SabIcon.Check -> p.path(false, false, 5f to 12.5f, 10f to 17.5f, 19f to 6.5f)
            SabIcon.CheckCircle -> {
                p.circle(12f, 12f, 8.5f)
                p.path(false, false, 8.5f to 12.5f, 11f to 15f, 15.5f to 9.5f)
            }
            SabIcon.Layers -> {
                p.path(true, false, 12f to 3.5f, 21f to 8f, 12f to 12.5f, 3f to 8f)
                p.path(false, false, 4f to 12.5f, 12f to 16.5f, 20f to 12.5f)
                p.path(false, false, 4f to 16.5f, 12f to 20.5f, 20f to 16.5f)
            }
            SabIcon.ChevronRight -> p.path(false, false, 9f to 5f, 16f to 12f, 9f to 19f)
            SabIcon.MoreVert -> {
                p.dot(12f, 5.5f); p.dot(12f, 12f); p.dot(12f, 18.5f)
            }
            SabIcon.Close -> {
                p.line(6f, 6f, 18f, 18f); p.line(18f, 6f, 6f, 18f)
            }
            SabIcon.Pause -> {
                p.line(9f, 5f, 9f, 19f); p.line(15f, 5f, 15f, 19f)
            }
            SabIcon.Trash -> {
                p.line(4f, 7f, 20f, 7f)
                p.path(false, false, 6f to 7f, 7f to 20f, 17f to 20f, 18f to 7f)
                p.path(false, false, 9f to 7f, 9f to 4f, 15f to 4f, 15f to 7f)
                p.line(10f, 11f, 10f, 16.5f); p.line(14f, 11f, 14f, 16.5f)
            }
            SabIcon.Shield -> {
                p.path(true, false, 12f to 3f, 19f to 5.5f, 19f to 11f, 12f to 21f, 5f to 11f, 5f to 5.5f)
                p.path(false, false, 9f to 11.5f, 11.2f to 13.7f, 15f to 9.5f)
            }
            SabIcon.Clock -> {
                p.circle(12f, 12f, 8.5f)
                p.path(false, false, 12f to 7.5f, 12f to 12f, 15.5f to 14f)
            }
            SabIcon.Warning -> {
                p.path(true, false, 12f to 4f, 21f to 20f, 3f to 20f)
                p.line(12f, 10f, 12f, 14.5f); p.dot(12f, 17.2f, 1.1f)
            }
            SabIcon.Lock -> {
                p.rect(5.5f, 10.5f, 13f, 9.5f, 2f)
                p.arc(12f, 10.5f, 4.5f, 180f, 180f)
                p.dot(12f, 15.2f, 1.4f)
            }
            SabIcon.Share -> {
                p.circle(6f, 12f, 2.6f); p.circle(17.5f, 5.5f, 2.6f); p.circle(17.5f, 18.5f, 2.6f)
                p.line(8.4f, 10.8f, 15.2f, 6.7f); p.line(8.4f, 13.2f, 15.2f, 17.3f)
            }
            SabIcon.Edit -> {
                p.path(false, false, 5f to 19f, 5.8f to 15.2f, 16.5f to 4.5f, 19.5f to 7.5f, 8.8f to 18.2f, 5f to 19f)
                p.line(14.5f, 6.5f, 17.5f, 9.5f)
            }
            SabIcon.Back -> p.path(false, false, 15f to 5f, 8f to 12f, 15f to 19f)
            SabIcon.Calendar -> {
                p.rect(4f, 6f, 16f, 14.5f, 2.5f)
                p.line(4f, 10.5f, 20f, 10.5f)
                p.line(8f, 3.5f, 8f, 7.5f); p.line(16f, 3.5f, 16f, 7.5f)
            }
            SabIcon.Plus -> {
                p.line(12f, 5f, 12f, 19f); p.line(5f, 12f, 19f, 12f)
            }
            SabIcon.Restore -> {
                p.arc(12f, 12f, 7.5f, 120f, 280f)
                p.path(false, false, 4.5f to 5f, 4.8f to 10f, 9.5f to 9f)
            }
        }
    }
}

/** Gradient cloud logo mark (blue -> purple -> pink), like the GPT images. */
@Composable
fun SabLogo(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun blob(cx: Float, cy: Float, r: Float, color: Color) =
            drawCircle(color, r * s, Offset(cx * s, cy * s))
        blob(8.5f, 15f, 5.2f, Color(0xFF3E8BFF))
        blob(12.5f, 10.5f, 5.6f, Color(0xFF7A5CFF))
        blob(16.5f, 15f, 4.6f, Color(0xFFC65DF0))
        drawRoundRect(
            Color(0xFF8B5CF6), Offset(4f * s, 13.5f * s),
            Size(16f * s, 6f * s), CornerRadius(3f * s),
        )
        blob(9f, 12f, 3.4f, Color(0xFF5EA0FF))
        blob(14.5f, 11f, 3.2f, Color(0xFFA86BFF))
    }
}

/** Small Google-Drive-like triangle mark (three coloured bars). */
@Composable
fun DriveMark(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun tri(color: Color, vararg pts: Pair<Float, Float>) {
            val p = Path()
            pts.forEachIndexed { i, (x, y) ->
                if (i == 0) p.moveTo(x * s, y * s) else p.lineTo(x * s, y * s)
            }
            p.close()
            drawPath(p, color)
        }
        tri(Color(0xFF34A853), 8.5f to 3f, 3f to 19f, 8f to 19f, 13.5f to 3f)
        tri(Color(0xFFFBBC04), 13.5f to 3f, 8f to 19f, 13f to 19f, 18.5f to 3f)
        tri(Color(0xFF4285F4), 3f to 19f, 21f to 19f, 18.5f to 13.5f, 5.5f to 13.5f)
    }
}
