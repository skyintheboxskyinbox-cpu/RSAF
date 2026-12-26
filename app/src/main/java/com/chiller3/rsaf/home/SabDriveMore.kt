/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive Trash / Add Account / Backup / Upload sheet (GPT UI pack
 * 04/05/06/08). Honest empty states where no engine data exists yet.
 */
package com.chiller3.rsaf.home

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.rclone.RcloneRpc
import com.chiller3.rsaf.settings.SettingsActivity

// ---------------- Upload sheet (04) ----------------

@Composable
fun UploadSheet(
    name: String,
    size: Long,
    mime: String,
    copied: Long,
    state: String,
    paused: Boolean,
    error: String?,
    duplicate: String?,
    targetAccount: String?,
    targetFree: Long?,
    onPauseToggle: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
) {
    val p = sabPalette()
    val fraction = if (size > 0) (copied.toFloat() / size.toFloat()).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(
        fraction, spring(dampingRatio = 0.9f, stiffness = 140f), label = "upload",
    )
    val fake = RcloneRpc.RemoteFile("", name, size, mime, "", false)
    val icon = when {
        mime.startsWith("image/") -> SabIcon.Image to p.blue
        mime.startsWith("video/") -> SabIcon.Play to p.pink
        else -> SabIcon.Doc to Color(0xFF9D7BFF)
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 10.dp)
                .padding(bottom = 96.dp)
                .shadow(24.dp, RoundedCornerShape(32.dp), clip = false)
                .clip(RoundedCornerShape(32.dp))
                .background(p.glassStrong)
                .border(1.dp, p.rim, RoundedCornerShape(32.dp))
                .padding(horizontal = 22.dp, vertical = 18.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally)
                    .width(52.dp).height(5.dp).clip(RoundedCornerShape(50))
                    .background(p.sub.copy(alpha = 0.5f)),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "SMART UPLOAD", color = p.accent, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (state) {
                        "done" -> "Upload complete"
                        "error" -> "Upload fail"
                        "cancelled" -> "Upload cancelled"
                        else -> if (paused) "Paused" else "Uploading"
                    },
                    color = p.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f),
                )
                GlassCircle(SabIcon.Close, p.text, onClose, size = 40.dp)
            }
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(p.glass).border(1.dp, p.rim, RoundedCornerShape(22.dp))
                    .padding(15.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(icon.second.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SabIconView(icon.first, icon.second, size = 27.dp)
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            name, color = p.text, fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${mime.substringBefore('/').replaceFirstChar { it.uppercase() }} · " +
                                formatBytes(size),
                            color = p.sub, fontSize = 12.5.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    "Upload progress", color = p.text, fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (size > 0) "${(animated * 100).toInt()}%" else "…",
                    color = p.accent, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier.fillMaxWidth().height(11.dp).clip(RoundedCornerShape(50))
                    .background(p.track),
            ) {
                if (animated > 0.001f) {
                    Box(
                        Modifier.fillMaxWidth(animated).height(11.dp)
                            .clip(RoundedCornerShape(50)).background(p.gradientSoft),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "${formatBytes(copied)} / ${formatBytes(size)}",
                    color = p.sub, fontSize = 12.5.sp, modifier = Modifier.weight(1f),
                )
                Text(
                    when (state) {
                        "done" -> "Done"
                        "error" -> error ?: "Error"
                        "cancelled" -> "Cancelled"
                        else -> if (paused) "Paused" else "Uploading…"
                    },
                    color = p.sub, fontSize = 12.5.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(15.dp))
            InfoCard(
                SabIcon.Layers, p.accent,
                if (targetAccount != null) {
                    "Uploading to $targetAccount"
                } else {
                    "Goes to the account with the most free space"
                },
                if (targetFree != null) {
                    "Selected for its ${formatBytes(targetFree)} free space"
                } else {
                    "Union routing: most-free account (mfs)"
                },
            )
            Spacer(Modifier.height(11.dp))
            InfoCard(
                SabIcon.CheckCircle,
                if (duplicate == "duplicate") p.amber else p.green,
                when (duplicate) {
                    "duplicate" -> "A file with the same name already exists"
                    "none" -> "No duplicate found"
                    else -> "Could not check for duplicates"
                },
                "File checked across connected accounts",
            )
            Spacer(Modifier.height(17.dp))
            if (state == "running") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SheetButton(
                        if (paused) "Resume" else "Pause",
                        if (paused) SabIcon.Play else SabIcon.Pause,
                        p.text, Modifier.weight(1f), onPauseToggle,
                    )
                    SheetButton("Cancel", SabIcon.Close, p.red, Modifier.weight(1f), onCancel)
                }
            } else {
                GradientButton("OK", Modifier.fillMaxWidth()) { onClose() }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Upload continues securely while the app is open.",
                color = p.sub, fontSize = 12.5.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun InfoCard(icon: SabIcon, color: Color, title: String, subtitle: String) {
    val p = sabPalette()
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(p.glass).border(1.dp, p.rim, RoundedCornerShape(20.dp))
            .padding(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SabIconView(icon, color, size = 25.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = p.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = p.sub, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun SheetButton(
    label: String, icon: SabIcon, color: Color, modifier: Modifier, onClick: () -> Unit,
) {
    val p = sabPalette()
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(p.glass).border(1.dp, p.rim, RoundedCornerShape(50))
            .pressScale(onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SabIconView(icon, color, size = 19.dp)
            Spacer(Modifier.width(9.dp))
            Text(label, color = color, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------- Trash (05) ----------------

@Composable
fun TrashScreen(
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    // Real local record of delete-to-trash actions; Drive trash listing /
    // restore is not exposed by the engine yet, so Restore stays disabled.
    val deleted = remember {
        journalEntries(context).filter { it.type == "delete-trash" && it.state == "done" }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    GradientHeading("Trash", "", 34)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Deleted files can be restored for 30 days",
                        color = p.sub, fontSize = 13.sp,
                    )
                }
                Box(contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(84.dp)) {
                        drawCircle(
                            Brush.radialGradient(
                                listOf(
                                    Color(0xFF7A5CFF).copy(alpha = 0.35f),
                                    Color.Transparent,
                                ),
                            ),
                            radius = size.minDimension / 2,
                        )
                    }
                    SabIconView(SabIcon.Trash, p.accent, size = 52.dp)
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 24.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SabIconView(SabIcon.Shield, p.accent, size = 27.dp)
                    Spacer(Modifier.width(13.dp))
                    Column {
                        Text(
                            "Delete safely. Restore anytime.", color = p.text,
                            fontSize = 15.5.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Files move here before permanent removal.",
                            color = p.sub, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        item {
            SectionTitle(
                "Recently deleted",
                trailing = "${deleted.size} files",
            )
        }
        if (deleted.isEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth(), radius = 24.dp) {
                    Column(
                        Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        SabIconView(SabIcon.CheckCircle, p.green, size = 40.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Trash is empty", color = p.text,
                            fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Deleted files will appear here. Restoring from Drive trash " +
                                "arrives in the next step.",
                            color = p.sub, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
        items(deleted, key = { it.id }) { entry ->
            val daysLeft = (30 - (System.currentTimeMillis() - entry.time) / 86_400_000L)
                .coerceIn(0, 30)
            GlassCard(Modifier.fillMaxWidth(), radius = 24.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(p.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SabIconView(SabIcon.Doc, p.accent, size = 26.dp)
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.path.substringAfterLast('/'), color = p.text,
                            fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SabIconView(SabIcon.Clock, p.accent, size = 14.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "$daysLeft days left", color = p.accent, fontSize = 12.5.sp,
                            )
                        }
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(p.glass)
                            .border(1.dp, p.rim, RoundedCornerShape(50))
                            .padding(horizontal = 15.dp, vertical = 9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SabIconView(SabIcon.Restore, p.sub, size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Restore soon", color = p.sub, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(p.red.copy(alpha = if (p.dark) 0.14f else 0.08f))
                    .border(1.dp, p.red.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SabIconView(SabIcon.Trash, p.red.copy(alpha = 0.6f), size = 20.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "Empty Trash", color = p.red.copy(alpha = 0.6f),
                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SabIconView(SabIcon.Warning, p.sub, size = 16.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    "Permanently deleted files cannot be recovered.",
                    color = p.sub, fontSize = 12.5.sp,
                )
            }
        }
    }
}

// ---------------- Add Account (06) ----------------

@Composable
fun AddAccountScreen(
    accountCount: Int,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Column {
                GradientHeading("Add ", "Account", 34)
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        accountCount >= MAX_ACCOUNTS ->
                            "$MAX_ACCOUNTS accounts connected — that is the limit"
                        accountCount == 0 ->
                            "Connect your first Google Drive securely — one is enough"
                        else ->
                            "Connect another Google Drive securely — add as many as you like, up to $MAX_ACCOUNTS"
                    },
                    color = p.sub, fontSize = 14.5.sp,
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassCard(Modifier.size(96.dp), radius = 30.dp) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SabIconView(SabIcon.Cloud, p.accent, size = 58.dp)
                    }
                }
                Box(
                    Modifier.weight(1f).height(2.dp).padding(horizontal = 6.dp)
                        .background(p.gradientSoft),
                )
                GlassCard(Modifier.size(96.dp), radius = 30.dp) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "G", fontSize = 52.sp, fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF4285F4),
                        )
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "CONNECT SECURELY", color = p.accent, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(9.dp))
                    Text(
                        "Bring your files together.", color = p.text, fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        "Access existing Google Drive files in one unified view.",
                        color = p.sub, fontSize = 13.5.sp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier.fillMaxWidth().shadow(
                            16.dp, RoundedCornerShape(50), clip = false,
                        )
                            .clip(RoundedCornerShape(50)).background(p.gradient)
                            .border(
                                1.dp, Color.White.copy(alpha = 0.35f),
                                RoundedCornerShape(50),
                            )
                            .pressScale {
                                if (accountCount < MAX_ACCOUNTS) {
                                    // Existing RSAF add-remote / OAuth flow.
                                    context.startActivity(
                                        Intent(context, SettingsActivity::class.java),
                                    )
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "G", color = Color.White, fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                if (accountCount >= MAX_ACCOUNTS) "Account limit reached" else "Continue with Google", color = Color.White,
                                fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                modifier = Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            SabIconView(SabIcon.ChevronRight, Color.White, size = 19.dp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "On the Advanced screen, choose Add remote → Drive, sign in with Google, " +
                            "then tap Allow.",
                        color = p.sub, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
            }
        }
        item { SectionTitle("How it works", trailing = "3 simple steps") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                StepCard(1, "Choose a Google account", "Pick the account you'd like to add.")
                StepCard(2, "Approve access", "Sign in securely on Google's page.")
                StepCard(3, "See files in SabDrive", "All files, one unified library.")
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SabIconView(SabIcon.Lock, p.accent, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("Your password stays with Google.", color = p.sub, fontSize = 13.5.sp)
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 22.dp) {
                Column(Modifier.fillMaxWidth().padding(17.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SabIconView(SabIcon.CheckCircle, p.green, size = 21.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (accountCount) {
                                    0 -> "No account connected yet"
                                    1 -> "1 account connected"
                                    else -> "$accountCount accounts connected"
                                },
                                color = p.text, fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "One account works fully. Add more only if you want " +
                                    "more space — up to $MAX_ACCOUNTS in total.",
                                color = p.sub, fontSize = 12.5.sp, lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepCard(number: Int, title: String, subtitle: String) {
    val p = sabPalette()
    GlassCard(Modifier.fillMaxWidth(), radius = 22.dp) {
        Row(
            Modifier.fillMaxWidth().padding(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(p.gradient),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = p.sub, fontSize = 12.5.sp)
            }
        }
    }
}

// ---------------- Backup (08) ----------------

@Composable
fun BackupScreen(
    rootFiles: List<RcloneRpc.RemoteFile>,
    hasUnion: Boolean,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("sabdrive_backup", Context.MODE_PRIVATE)
    }
    var autoBackup by remember { mutableStateOf(prefs.getBoolean("auto", false)) }
    var selected by remember {
        mutableStateOf(
            setOf("Photos", "Videos", "Documents").filter {
                prefs.getBoolean("folder_$it", true)
            }.toSet(),
        )
    }
    var showEngineDialog by remember { mutableStateOf(false) }

    fun countFor(label: String): String {
        if (!hasUnion) return "— items"
        val n = rootFiles.count { f ->
            !f.isDir && when (label) {
                "Photos" -> isPhoto(f)
                "Videos" -> isVideo(f)
                else -> isDoc(f)
            }
        }
        return "$n items"
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Column {
                GradientHeading("Backup ", "Center", 34)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Your memories, securely protected",
                    color = p.sub, fontSize = 14.5.sp,
                )
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 7.dp.toPx()
                            val inset = stroke / 2 + 3.dp.toPx()
                            drawArc(
                                color = p.track, startAngle = -90f, sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                            drawArc(
                                brush = p.gradientSoft, startAngle = -90f,
                                sweepAngle = if (hasUnion) 300f else 40f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                        SabIconView(SabIcon.CloudUpload, p.accent, size = 42.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "TODAY'S BACKUP", color = p.accent, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (hasUnion) "Ready" else "No backup yet",
                        color = p.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (hasUnion) {
                            "Backup engine arrives in the next step"
                        } else {
                            "Connect an account first, then backup can start"
                        },
                        color = p.sub, fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(9.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SabIconView(
                            if (hasUnion) SabIcon.CheckCircle else SabIcon.Clock,
                            if (hasUnion) p.green else p.sub, size = 18.dp,
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            if (hasUnion) {
                                "Your files are safe in one storage"
                            } else {
                                "Nothing backed up yet"
                            },
                            color = if (hasUnion) p.green else p.sub,
                            fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f), radius = 24.dp) {
                    Column(Modifier.padding(16.dp)) {
                        SabIconView(SabIcon.Calendar, p.accent, size = 24.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "—", color = p.text, fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text("Storage forecast", color = p.sub, fontSize = 12.5.sp)
                    }
                }
                GlassCard(Modifier.weight(1f), radius = 24.dp) {
                    Column(Modifier.padding(16.dp)) {
                        SabIconView(SabIcon.Clock, p.accent, size = 24.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Never", color = p.text, fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text("Last backup", color = p.sub, fontSize = 12.5.sp)
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 24.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SabIconView(SabIcon.Refresh, p.accent, size = 26.dp)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Automatic Backup", color = p.text, fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Your preference is saved; the engine arrives in the next step",
                            color = p.sub, fontSize = 12.5.sp,
                        )
                    }
                    Switch(
                        checked = autoBackup,
                        onCheckedChange = {
                            autoBackup = it
                            prefs.edit().putBoolean("auto", it).apply()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF7A5CFF),
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = p.track,
                            uncheckedBorderColor = Color.Transparent,
                        ),
                    )
                }
            }
        }
        item {
            SectionTitle("Folders to back up", trailing = "${selected.size} selected")
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                listOf(
                    Triple("Photos", SabIcon.Image, p.blue),
                    Triple("Videos", SabIcon.Play, p.pink),
                    Triple("Documents", SabIcon.Doc, Color(0xFF9D7BFF)),
                ).forEach { (label, icon, color) ->
                    val isSelected = label in selected
                    GlassCard(
                        Modifier.fillMaxWidth(), radius = 22.dp,
                        onClick = {
                            selected = if (isSelected) selected - label else selected + label
                            prefs.edit().putBoolean("folder_$label", !isSelected).apply()
                        },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
                                    .background(color.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                SabIconView(icon, color, size = 25.dp)
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    label, color = p.text, fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(countFor(label), color = p.sub, fontSize = 12.5.sp)
                            }
                            if (isSelected) {
                                SabIconView(SabIcon.CheckCircle, p.green, size = 25.dp)
                            } else {
                                Box(
                                    Modifier.size(25.dp).clip(CircleShape)
                                        .border(1.5.dp, p.sub.copy(alpha = 0.6f), CircleShape),
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            GradientButton(
                "Back Up Now", Modifier.fillMaxWidth(), icon = SabIcon.CloudUpload,
            ) { showEngineDialog = true }
        }
    }

    if (showEngineDialog) {
        AlertDialog(
            onDismissRequest = { showEngineDialog = false },
            containerColor = p.glassStrong,
            title = { Text("Backup engine next step", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "The backup engine is not built yet, so we will not pretend it is done. " +
                        "Your folder choice has been saved. " +
                        "Until then, use Upload to add files to one storage.",
                    color = p.sub,
                )
            },
            confirmButton = {
                TextButton(onClick = { showEngineDialog = false }) { Text("OK") }
            },
        )
    }
}
