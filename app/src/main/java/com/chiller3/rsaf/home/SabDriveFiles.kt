/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive Files + File Preview screens (GPT UI pack 02/07), real union data.
 */
package com.chiller3.rsaf.home

import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.BuildConfig
import com.chiller3.rsaf.rclone.RcloneRpc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FileFilter(val label: String) {
    All("All"), Photos("Photos"), Videos("Videos"), Docs("Docs"), Audio("Audio"), Large("Large"),
}

private fun fileIcon(file: RcloneRpc.RemoteFile): Pair<SabIcon, Color> = when {
    file.isDir -> SabIcon.Folder to Color(0xFFFFB84D)
    isPhoto(file) -> SabIcon.Image to Color(0xFF5EB1FF)
    isVideo(file) -> SabIcon.Play to Color(0xFFFF7EB6)
    isDoc(file) -> SabIcon.Doc to Color(0xFF9D7BFF)
    else -> SabIcon.Doc to Color(0xFF8FA3C8)
}

fun prettyDate(modTime: String): String {
    // rclone ModTime is RFC3339; show the date part, no fake "Today" claims
    // unless it really is today.
    if (modTime.length < 10) return ""
    val date = modTime.substring(0, 10)
    val today = java.time.LocalDate.now().toString()
    val yesterday = java.time.LocalDate.now().minusDays(1).toString()
    return when (date) {
        today -> "Today"
        yesterday -> "Yesterday"
        else -> date
    }
}

@Composable
fun FilesTab(
    unionName: String?,
    reloadSignal: Int,
    onUpload: () -> Unit,
    onPreview: (RcloneRpc.RemoteFile) -> Unit,
    onTrash: () -> Unit,
    onAddAccount: () -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<RcloneRpc.RemoteFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(FileFilter.All) }
    var sortMode by remember { mutableIntStateOf(0) } // 0 Name, 1 Date, 2 Size
    var deleteTarget by remember { mutableStateOf<RcloneRpc.RemoteFile?>(null) }
    var renameTarget by remember { mutableStateOf<RcloneRpc.RemoteFile?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(unionName, path, reload, reloadSignal) {
        if (unionName == null) return@LaunchedEffect
        loading = true
        error = null
        try {
            files = withContext(Dispatchers.IO) { RcloneRpc.listFiles(unionName, path) }
        } catch (e: Exception) {
            error = "Could not open files: ${e.message}"
            files = emptyList()
        }
        loading = false
    }

    val filtered = files.filter { f ->
        val matchesQuery = f.name.contains(query, ignoreCase = true)
        val matchesFilter = when (filter) {
            FileFilter.All -> true
            FileFilter.Photos -> !f.isDir && isPhoto(f)
            FileFilter.Videos -> !f.isDir && isVideo(f)
            FileFilter.Docs -> !f.isDir && isDoc(f)
            FileFilter.Audio -> !f.isDir && isAudio(f)
            FileFilter.Large -> !f.isDir && f.size >= 100_000_000L
        }
        matchesQuery && matchesFilter
    }
    val folders = filtered.filter { it.isDir }
    val shown = filtered.filter { !it.isDir }.let { list ->
        when (sortMode) {
            1 -> list.sortedByDescending { it.modTime }
            2 -> list.sortedByDescending { it.size }
            else -> list.sortedBy { it.name.lowercase() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 70.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
            item {
                Column {
                    GradientHeading("All ", "Files", 34)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            unionName == null ->
                                "Connect an account — your files will appear here"
                            path.isNotEmpty() -> path
                            else -> "${files.count { !it.isDir }} files · One storage · " +
                                "No downloads needed"
                        },
                        color = p.sub, fontSize = 14.5.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (path.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "← Back", color = p.accent, fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.pressScale {
                                path = path.substringBeforeLast('/', "")
                            }.padding(vertical = 4.dp),
                        )
                    }
                }
            }
            item {
                if (searching) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search files, folders, accounts...") },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            Text(
                                "Close", color = p.accent, fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.pressScale {
                                    searching = false; query = ""
                                }.padding(8.dp),
                            )
                        },
                    )
                } else {
                    SearchPill("Search every file, in every account...") { onTopSearch() }
                }
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    FileFilter.entries.forEach { f ->
                        val selected = filter == f
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .then(
                                    if (selected) {
                                        Modifier.background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color(0xFFD9D2FF), Color(0xFFB7A6FF),
                                                ),
                                            ),
                                        )
                                    } else {
                                        Modifier.background(p.glass)
                                            .border(1.dp, p.rim, RoundedCornerShape(50))
                                    },
                                )
                                .pressScale { filter = f }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(
                                f.label,
                                color = if (selected) Color(0xFF2A2350) else p.text,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            if (unionName == null) {
                item {
                    SabEmptyState(
                        icon = SabIcon.Cloud,
                        title = "No storage connected yet",
                        description = "Connect a Google account — your existing files " +
                            "will appear in one place, without downloading them " +
                            "to your phone.",
                        actionLabel = "Add Account",
                        onAction = onAddAccount,
                    )
                }
            } else {
                if (folders.isNotEmpty()) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            folders.take(3).forEach { folder ->
                                val (_, color) = fileIcon(folder)
                                GlassCard(
                                    Modifier.weight(1f), radius = 24.dp,
                                    onClick = { path = folder.path },
                                ) {
                                    Column(Modifier.padding(15.dp)) {
                                        Box(
                                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                                                .background(color.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SabIconView(SabIcon.Folder, color, size = 24.dp)
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            folder.name, color = p.text, fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text("Folder", color = p.sub, fontSize = 12.sp)
                                    }
                                }
                            }
                            repeat(3 - folders.take(3).size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                item {
                    SectionTitle(
                        "Recent Files",
                        trailing = "Sort: " + listOf("Name ↓", "Date ↓", "Size ↓")[sortMode],
                        onTrailing = { sortMode = (sortMode + 1) % 3 },
                    )
                }
                if (loading) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = p.accent)
                        }
                    }
                }
                if (error != null) {
                    item { Text(error!!, color = p.red, fontSize = 14.sp) }
                }
                if (!loading && shown.isEmpty() && folders.isEmpty() && error == null) {
                    item {
                        SabEmptyState(
                            icon = SabIcon.FolderOpen,
                            title = if (query.isNotEmpty() || filter != FileFilter.All) {
                                "Nothing found"
                            } else {
                                "Nothing here yet"
                            },
                            description = "Upload your first file to get started.",
                            actionLabel = "Upload",
                            onAction = onUpload,
                        )
                    }
                }
                itemsIndexed(shown, key = { i, f -> "$i-${f.path}" }) { i, file ->
                    Box(Modifier.appearIn(i)) {
                    FileRow(
                        file = file,
                        badge = unionName,
                        onClick = { onPreview(file) },
                        onRename = { renameTarget = file },
                        onDelete = { deleteTarget = file },
                    )
                    }
                }
                item {
                    Text(
                        "Open Trash →", color = p.accent, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.pressScale(onTrash).padding(vertical = 6.dp),
                    )
                }
            }
        }
        // Floating Upload pill above the dock, right side (as in the image).
        if (unionName != null) Box(
            Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp)
                .shadow(18.dp, RoundedCornerShape(50), clip = false)
                .clip(RoundedCornerShape(50))
                .background(p.gradient)
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                .pressScale(onUpload)
                .padding(horizontal = 24.dp, vertical = 15.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SabIconView(SabIcon.Upload, Color.White, size = 20.dp)
                Spacer(Modifier.width(9.dp))
                Text("Upload", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }

    deleteTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = p.glassStrong,
            title = { Text("Move to Trash?", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"${file.name}\" will move to Trash — it will not be deleted forever. " +
                        "If this file exists in multiple accounts, every copy will move to Trash.",
                    color = p.sub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                RcloneRpc.deleteFile(unionName!!, file.path)
                            }
                            journal(context, "delete-trash", file.path, "done")
                            Toast.makeText(context, "Moved to Trash", Toast.LENGTH_SHORT).show()
                            reload++
                        } catch (e: Exception) {
                            Toast.makeText(
                                context, "Delete fail: ${e.message}", Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }) { Text("Move to Trash", color = p.red) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { file ->
        RenameDialog(
            file = file,
            onDismiss = { renameTarget = null },
            onRename = { target ->
                renameTarget = null
                scope.launch {
                    try {
                        val parent = file.path.substringBeforeLast('/', "")
                        val dest = if (parent.isEmpty()) target else "$parent/$target"
                        withContext(Dispatchers.IO) {
                            RcloneRpc.renameFile(unionName!!, file.path, dest)
                        }
                        journal(context, "rename", file.path, "done")
                        reload++
                    } catch (e: Exception) {
                        Toast.makeText(
                            context, "Could not rename: ${e.message}", Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
        )
    }
}

@Composable
fun RenameDialog(
    file: RcloneRpc.RemoteFile,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    val p = sabPalette()
    var newName by remember(file.path) { mutableStateOf(file.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.glassStrong,
        title = { Text("Rename", color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val target = newName.trim()
                if (target.isEmpty() || target == file.name) onDismiss() else onRename(target)
            }) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun FileRow(
    file: RcloneRpc.RemoteFile,
    badge: String,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = sabPalette()
    val (icon, color) = fileIcon(file)
    var menu by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                    .background(color.copy(alpha = if (p.dark) 0.28f else 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                SabIconView(icon, color, size = 27.dp)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    file.name, color = p.text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(formatBytes(file.size), prettyDate(file.modTime))
                        .filter { it.isNotEmpty() }.joinToString(" · "),
                    color = p.sub, fontSize = 12.5.sp,
                )
            }
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .border(1.dp, p.rim, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(p.green))
                    Spacer(Modifier.width(6.dp))
                    Text(badge, color = p.sub, fontSize = 11.5.sp, maxLines = 1)
                }
            }
            Box {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).pressScale { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    SabIconView(SabIcon.MoreVert, p.sub, size = 19.dp)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Preview") },
                        onClick = { menu = false; onClick() },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = { menu = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash") },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
fun PreviewScreen(
    shareAccount: String? = null,
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onOpenViewer: (RcloneRpc.RemoteFile) -> Unit = {},
) {
    val p = sabPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRename by remember { mutableStateOf(false) }
    var showShareTimer by remember { mutableStateOf(false) }
    var shareRecordsState by remember { mutableStateOf(shareRecords(context)) }
    var showDelete by remember { mutableStateOf(false) }
    val docUri = remember(file.path) {
        DocumentsContract.buildDocumentUri(
            BuildConfig.DOCUMENTS_AUTHORITY, "$unionName:${file.path}",
        )
    }
    // Real thumbnail for images via the SAF provider, when it can be read.
    var bitmap by remember(file.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(file.path) {
        if (isPhoto(file)) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(docUri)?.use { input ->
                        val bytes = input.readBytes()
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }.getOrNull()
            }
        }
    }

    fun openExternal() {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(docUri, file.mimeType.ifEmpty { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun share() {
        try {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = file.mimeType.ifEmpty { "*/*" }
                        putExtra(Intent.EXTRA_STREAM, docUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    file.name,
                ),
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Could not share: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(SabIcon.Back, p.text, onBack)
                Text(
                    "File Preview", color = p.text, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                GlassCircle(SabIcon.Share, p.text, { share() })
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().height(300.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.dp, p.rim, RoundedCornerShape(28.dp))
                    .pressScale { onOpenViewer(file) },
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // Gradient mountain placeholder (drawn, not a fake photo).
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF3B2E6E), Color(0xFF9D5C8F),
                                    Color(0xFFF2A56B),
                                ),
                            ),
                        )
                        drawCircle(
                            Color(0xFFFFE3A3), size.minDimension * 0.09f,
                            Offset(size.width * 0.66f, size.height * 0.52f),
                        )
                        fun mountain(color: Color, vararg pts: Pair<Float, Float>) {
                            val path = Path()
                            pts.forEachIndexed { i, (x, y) ->
                                if (i == 0) path.moveTo(x * size.width, y * size.height)
                                else path.lineTo(x * size.width, y * size.height)
                            }
                            path.close()
                            drawPath(path, color)
                        }
                        mountain(
                            Color(0xFF4A4470),
                            0f to 0.68f, 0.34f to 0.34f, 0.55f to 0.62f,
                            0.78f to 0.42f, 1f to 0.66f, 1f to 0.78f, 0f to 0.78f,
                        )
                        mountain(
                            Color(0xFF232A4D),
                            0f to 0.78f, 0.42f to 0.4f, 0.62f to 0.7f,
                            0.8f to 0.5f, 1f to 0.74f, 1f to 0.82f, 0f to 0.82f,
                        )
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color(0xFF6E4A7A), Color(0xFF1B2347)),
                                startY = size.height * 0.82f,
                                endY = size.height,
                            ),
                            topLeft = Offset(0f, size.height * 0.82f),
                            size = androidx.compose.ui.geometry.Size(
                                size.width, size.height * 0.18f,
                            ),
                        )
                    }
                    val (icon, color) = fileIcon(file)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SabIconView(icon, Color.White.copy(alpha = 0.85f), size = 54.dp)
                    }
                }
                if (isPhoto(file)) {
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(16.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            if (bitmap != null) "PHOTO · ORIGINAL FILE" else "PHOTO",
                            color = Color.White, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                        )
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        when {
                            isPhoto(file) -> "IMAGE FILE"
                            isVideo(file) -> "VIDEO FILE"
                            isDoc(file) -> "DOCUMENT"
                            else -> "FILE"
                        },
                        color = p.accent, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        file.name, color = p.text, fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold, lineHeight = 31.sp,
                    )
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(formatBytes(file.size), prettyDate(file.modTime))
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                            color = p.sub, fontSize = 13.5.sp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(7.dp).clip(CircleShape).background(p.green))
                        Spacer(Modifier.width(5.dp))
                        Text(unionName, color = p.sub, fontSize = 13.5.sp)
                    }
                    Spacer(Modifier.height(18.dp))
                    GradientButton(
                        when {
                            isVideo(file) -> "Play"
                            isPhoto(file) -> "Open photo"
                            isAudio(file) -> "Play audio"
                            isPdf(file) -> "Open PDF"
                            isText(file) -> "Read"
                            else -> "Open"
                        },
                        Modifier.fillMaxWidth(),
                        icon = if (isVideo(file) || isAudio(file)) {
                            SabIcon.Play
                        } else {
                            SabIcon.Image
                        },
                    ) { onOpenViewer(file) }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        PreviewAction(SabIcon.Download, "Download", p.accent, Modifier.weight(1f)) {
                            openExternal()
                        }
                        PreviewAction(SabIcon.Share, "Share link", p.accent, Modifier.weight(1f)) {
                            showShareTimer = true
                        }
                        PreviewAction(SabIcon.Edit, "Rename", p.accent, Modifier.weight(1f)) {
                            showRename = true
                        }
                        PreviewAction(SabIcon.Trash, "Trash", p.red, Modifier.weight(1f)) {
                            showDelete = true
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(p.accent.copy(alpha = if (p.dark) 0.12f else 0.10f))
                            .border(1.dp, p.rim, RoundedCornerShape(20.dp))
                            .padding(15.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SabIconView(SabIcon.Cloud, p.accent, size = 26.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Streamed from Google Drive", color = p.text,
                                    fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "No permanent device copy required.",
                                    color = p.sub, fontSize = 12.5.sp,
                                )
                            }
                            SabIconView(SabIcon.CheckCircle, p.green, size = 23.dp)
                        }
                    }
                    val myShares = shareRecordsState.filter { it.path == file.path }
                    if (myShares.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        myShares.forEach { record ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SabIconView(SabIcon.Clock, p.accent, size = 20.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Share link · " +
                                            shareCountdown(
                                                record, System.currentTimeMillis(),
                                            ),
                                        color = p.text, fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        record.url, color = p.sub, fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    "Copy", color = p.accent, fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.pressScale {
                                        val clipboard = context.getSystemService(
                                            android.content.ClipboardManager::class.java,
                                        )
                                        clipboard?.setPrimaryClip(
                                            android.content.ClipData.newPlainText(
                                                "SabDrive link", record.url,
                                            ),
                                        )
                                        Toast.makeText(
                                            context, "Link copied", Toast.LENGTH_SHORT,
                                        ).show()
                                    }.padding(6.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SabIconView(SabIcon.Download, p.accent, size = 22.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Available offline", color = p.text,
                                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Coming soon — pinning is not built yet",
                                color = p.sub, fontSize = 12.5.sp,
                            )
                        }
                        Switch(
                            checked = false,
                            onCheckedChange = null,
                            enabled = false,
                            colors = SwitchDefaults.colors(
                                disabledCheckedThumbColor = Color.White,
                                disabledUncheckedThumbColor = Color.White,
                                disabledUncheckedTrackColor = p.track,
                            ),
                        )
                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            file = file,
            onDismiss = { showRename = false },
            onRename = { target ->
                showRename = false
                scope.launch {
                    try {
                        val parent = file.path.substringBeforeLast('/', "")
                        val dest = if (parent.isEmpty()) target else "$parent/$target"
                        withContext(Dispatchers.IO) {
                            RcloneRpc.renameFile(unionName, file.path, dest)
                        }
                        journal(context, "rename", file.path, "done")
                        onChanged()
                    } catch (e: Exception) {
                        Toast.makeText(
                            context, "Could not rename: ${e.message}", Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            containerColor = p.glassStrong,
            title = { Text("Move to Trash?", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"${file.name}\" will move to Trash — it will not be deleted forever.",
                    color = p.sub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                RcloneRpc.deleteFile(unionName, file.path)
                            }
                            journal(context, "delete-trash", file.path, "done")
                            Toast.makeText(context, "Moved to Trash", Toast.LENGTH_SHORT).show()
                            onChanged()
                        } catch (e: Exception) {
                            Toast.makeText(
                                context, "Delete fail: ${e.message}", Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }) { Text("Move to Trash", color = p.red) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            },
        )
    }

    if (showShareTimer) {
        var timerHours by remember { mutableStateOf(24L) }
        var creating by remember { mutableStateOf(false) }
        var createdUrl by remember { mutableStateOf<String?>(null) }
        var createError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!creating) showShareTimer = false },
            containerColor = p.glassStrong,
            title = { Text("Share link with timer", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Anyone with the link can open this file — no sign-in needed. " +
                            "Pick how long the link should stay open.",
                        color = p.sub, fontSize = 13.5.sp, lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1L to "1 hour", 24L to "1 day", 168L to "7 days", 0L to "No timer")
                            .forEach { (hours, label) ->
                                val selected = timerHours == hours
                                Box(
                                    Modifier.clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) p.accent.copy(alpha = 0.35f)
                                            else p.glass,
                                        )
                                        .border(1.dp, p.rim, RoundedCornerShape(50))
                                        .pressScale { timerHours = hours }
                                        .padding(horizontal = 13.dp, vertical = 9.dp),
                                ) {
                                    Text(
                                        label, color = p.text, fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Honest note: the timer is kept by SabDrive on this phone. " +
                            "Google links have no built-in expiry, so when the timer " +
                            "finishes the app marks the link closed and reminds you — " +
                            "fully switching it off needs one tap in Drive until the " +
                            "revoke step is built. A downloaded copy can never be taken back.",
                        color = p.amber, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                    if (shareAccount == null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Waiting for the account scan to find which account " +
                                "holds this file — try again in a moment.",
                            color = p.sub, fontSize = 12.5.sp,
                        )
                    }
                    if (createError != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(createError!!, color = p.red, fontSize = 13.sp)
                    }
                    if (createdUrl != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            createdUrl!!, color = p.accent, fontSize = 12.5.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                if (createdUrl == null) {
                    TextButton(
                        enabled = !creating && shareAccount != null,
                        onClick = {
                            creating = true
                            createError = null
                            scope.launch {
                                try {
                                    val url = withContext(Dispatchers.IO) {
                                        RcloneRpc.publicLink(shareAccount!!, file.path)
                                    }
                                    val now = System.currentTimeMillis()
                                    val record = ShareRecord(
                                        path = file.path, name = file.name,
                                        account = shareAccount!!, url = url,
                                        createdAt = now,
                                        expiresAt = shareExpiry(now, timerHours),
                                    )
                                    val updated = listOf(record) + shareRecordsState
                                    saveShareRecords(context, updated)
                                    shareRecordsState = updated
                                    journal(context, "share-link", file.path, "done")
                                    createdUrl = url
                                } catch (e: Exception) {
                                    createError = "Could not create link: ${e.message}"
                                }
                                creating = false
                            }
                        },
                    ) { Text(if (creating) "Creating…" else "Create link") }
                } else {
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(
                            android.content.ClipboardManager::class.java,
                        )
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                "SabDrive link", createdUrl,
                            ),
                        )
                        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                        showShareTimer = false
                    }) { Text("Copy link") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showShareTimer = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun PreviewAction(
    icon: SabIcon, label: String, color: Color, modifier: Modifier, onClick: () -> Unit,
) {
    val p = sabPalette()
    Column(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(p.glass)
            .border(1.dp, p.rim, RoundedCornerShape(20.dp))
            .pressScale(onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SabIconView(icon, color, size = 24.dp)
        Spacer(Modifier.height(6.dp))
        Text(label, color = p.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
