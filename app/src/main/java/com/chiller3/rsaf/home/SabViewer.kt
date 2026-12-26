/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive in-app gallery + viewers. Clean phone-gallery style: 3-column
 * grid, date groups (Aaj/Kal/date), swipe + pinch zoom, video duration
 * badge + direct play. Platform players (MediaPlayer/PdfRenderer) stream
 * through the RSAF SAF provider fd — no full download first, no new libs
 * (Coil/Media3 would need verification-metadata regeneration; see status).
 */
package com.chiller3.rsaf.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.LruCache
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chiller3.rsaf.BuildConfig
import com.chiller3.rsaf.rclone.RcloneRpc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

fun docUriFor(unionName: String, file: RcloneRpc.RemoteFile): Uri =
    DocumentsContract.buildDocumentUri(
        BuildConfig.DOCUMENTS_AUTHORITY, "$unionName:${file.path}",
    )

fun isAudio(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType.startsWith("audio/") ||
        f.name.lowercase().substringAfterLast('.', "") in
        setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")

fun isPdf(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType == "application/pdf" || f.name.lowercase().endsWith(".pdf")

fun isText(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType.startsWith("text/") ||
        f.name.lowercase().substringAfterLast('.', "") in
        setOf("txt", "md", "csv", "log", "json", "xml")

private object ThumbCache : LruCache<String, Bitmap>(32 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
}

private fun loadThumbnail(context: Context, union: String, file: RcloneRpc.RemoteFile): Bitmap? {
    val key = "$union:${file.path}"
    ThumbCache.get(key)?.let { return it }
    val uri = docUriFor(union, file)
    val bitmap: Bitmap? = try {
        if (isVideo(file)) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.getScaledFrameAtTime(
                    1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 360,
                ) ?: retriever.frameAtTime
            } finally {
                retriever.release()
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 480 || bounds.outHeight / sample > 480) {
                    sample *= 2
                }
                BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }
        }
    } catch (e: Exception) {
        null
    }
    if (bitmap != null) ThumbCache.put(key, bitmap)
    return bitmap
}

private fun videoDurationMs(context: Context, union: String, file: RcloneRpc.RemoteFile): Long {
    return try {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, docUriFor(union, file))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: -1L
        } finally {
            retriever.release()
        }
    } catch (e: Exception) {
        -1L
    }
}

fun formatDuration(ms: Long): String {
    if (ms < 0) return ""
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
    else String.format("%d:%02d", m, s)
}

private fun dateLabel(modTime: String): String {
    if (modTime.length < 10) return "Purani files"
    val date = modTime.substring(0, 10)
    return when (date) {
        LocalDate.now().toString() -> "Aaj"
        LocalDate.now().minusDays(1).toString() -> "Kal"
        else -> date
    }
}

/** Clean gallery: 3-col grid, small gap, date headings. Nothing experimental. */
@Composable
fun GalleryScreen(
    title: String,
    media: List<RcloneRpc.RemoteFile>,
    unionName: String?,
    onBack: () -> Unit,
    onOpen: (RcloneRpc.RemoteFile, List<RcloneRpc.RemoteFile>) -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val sorted = remember(media) { media.sortedByDescending { it.modTime } }
    val grouped = remember(sorted) { sorted.groupBy { dateLabel(it.modTime) } }

    Column(Modifier.fillMaxSize().padding(top = 14.dp)) {
        TopBar(onTopSearch, onBell, onAvatar, bellDot)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassCircle(SabIcon.Back, p.text, onBack, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                GradientHeading("", title, 30)
                Text(
                    if (unionName == null) {
                        "Account jodne ke baad photos/videos yahan dikhenge"
                    } else {
                        "${sorted.size} items · ek storage se direct"
                    },
                    color = p.sub, fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (sorted.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth(), radius = 26.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SabIconView(SabIcon.Image, p.accent, size = 44.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Abhi gallery khali hai", color = p.text,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Upload ki hui photos aur videos yahan gallery jaise " +
                            "dikhenge — tap karte hi direct khulenge.",
                        color = p.sub, fontSize = 13.5.sp, lineHeight = 19.sp,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                grouped.forEach { (label, itemsInGroup) ->
                    item(span = { GridItemSpan(3) }, key = "head-$label") {
                        Text(
                            label, color = p.text, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 14.dp, bottom = 7.dp),
                        )
                    }
                    items(itemsInGroup, key = { it.path }) { file ->
                        GalleryCell(file, unionName!!) { onOpen(file, sorted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryCell(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onClick: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { loadThumbnail(context, unionName, file) }
    }
    val duration by produceState(-1L, file.path) {
        if (isVideo(file)) {
            value = withContext(Dispatchers.IO) { videoDurationMs(context, unionName, file) }
        }
    }
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp))
            .background(p.glass)
            .pressScale(onClick),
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
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF3B2E6E).copy(alpha = 0.8f),
                            Color(0xFF9D5C8F).copy(alpha = 0.8f),
                        ),
                    ),
                )
                drawCircle(
                    Color(0xFFFFE3A3).copy(alpha = 0.8f), size.minDimension * 0.1f,
                    Offset(size.width * 0.7f, size.height * 0.34f),
                )
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SabIconView(
                    if (isVideo(file)) SabIcon.Play else SabIcon.Image,
                    Color.White.copy(alpha = 0.9f), size = 30.dp,
                )
            }
        }
        if (isVideo(file)) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SabIconView(SabIcon.Play, Color.White, size = 12.dp)
                if (duration > 0) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        formatDuration(duration), color = Color.White,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/** Full viewer router by file type. */
@Composable
fun ViewerScreen(
    file: RcloneRpc.RemoteFile,
    siblings: List<RcloneRpc.RemoteFile>,
    unionName: String,
    onBack: () -> Unit,
) {
    when {
        isPhoto(file) -> PhotoViewer(file, siblings.filter { isPhoto(it) }, unionName, onBack)
        isVideo(file) -> VideoPlayerScreen(file, unionName, onBack)
        isAudio(file) -> AudioPlayerScreen(file, unionName, onBack)
        isPdf(file) -> PdfViewerScreen(file, unionName, onBack)
        isText(file) -> TextViewerScreen(file, unionName, onBack)
        else -> UnsupportedViewer(file, unionName, onBack)
    }
}

@Composable
private fun ViewerTopBar(title: String, onBack: () -> Unit) {
    val p = sabPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCircle(SabIcon.Back, p.text, onBack, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PhotoViewer(
    file: RcloneRpc.RemoteFile,
    photos: List<RcloneRpc.RemoteFile>,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val list = if (photos.isEmpty()) listOf(file) else photos
    val startIndex = list.indexOfFirst { it.path == file.path }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { list.size }
    val current = list[pagerState.currentPage.coerceIn(0, list.lastIndex)]

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(current.name, onBack)
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            val photo = list[page]
            var scale by remember(photo.path) { mutableFloatStateOf(1f) }
            var offset by remember(photo.path) { mutableStateOf(Offset.Zero) }
            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                scale = (scale * zoomChange).coerceIn(1f, 5f)
                offset = if (scale > 1f) offset + panChange else Offset.Zero
            }
            val bitmap by produceState<Bitmap?>(null, photo.path) {
                value = withContext(Dispatchers.IO) {
                    // Full image, sampled only if huge (memory safety).
                    runCatching {
                        context.contentResolver.openInputStream(
                            docUriFor(unionName, photo),
                        )?.use { input ->
                            val bytes = input.readBytes()
                            val bounds = BitmapFactory.Options()
                                .apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            var sample = 1
                            while (bounds.outWidth / sample > 2400 ||
                                bounds.outHeight / sample > 2400
                            ) {
                                sample *= 2
                            }
                            BitmapFactory.decodeByteArray(
                                bytes, 0, bytes.size,
                                BitmapFactory.Options().apply { inSampleSize = sample },
                            )
                        }
                    }.getOrNull()
                }
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(photo.path) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1f) {
                                scale = 1f; offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        })
                    }
                    .transformable(transformState),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = photo.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    )
                } else {
                    CircularProgressIndicator(color = p.accent)
                }
            }
        }
        Text(
            "${pagerState.currentPage + 1} / ${list.size} · pinch zoom, swipe next/prev",
            color = p.sub, fontSize = 12.5.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun VideoPlayerScreen(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val activity = context as? Activity
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var landscape by remember { mutableStateOf(false) }
    val player = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player.stop() }
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && player.isPlaying) {
                player.pause()
                playing = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player.currentPosition.toLong() }.getOrDefault(position)
            delay(500)
        }
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(file.name, onBack)
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(20.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                try {
                                    player.reset()
                                    player.setDataSource(
                                        context, docUriFor(unionName, file),
                                    )
                                    player.setSurface(holder.surface)
                                    player.setOnPreparedListener { mp ->
                                        duration = mp.duration.toLong()
                                        mp.start()
                                        playing = true
                                    }
                                    player.setOnCompletionListener { playing = false }
                                    player.setOnErrorListener { _, what, extra ->
                                        error = "Video chal nahi paya (error $what/$extra). " +
                                            "Phone ka codec is format ko support nahi " +
                                            "karta hoga — jaise kuch HEVC files."
                                        playing = false
                                        true
                                    }
                                    player.prepareAsync()
                                } catch (e: Exception) {
                                    error = "Video khul nahi paya: ${e.message}"
                                }
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder, format: Int, width: Int, height: Int,
                            ) = Unit

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                runCatching { player.setSurface(null) }
                            }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (error == null && !playing) {
                Box(
                    Modifier.size(68.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        .pressScale {
                            runCatching {
                                if (duration > 0 && position >= duration - 500) {
                                    player.seekTo(0)
                                }
                                player.start()
                                playing = true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SabIconView(SabIcon.Play, Color.White, size = 34.dp)
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth(), radius = 22.dp) {
                Column(Modifier.padding(17.dp)) {
                    Text(error!!, color = p.red, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(12.dp))
                    GradientButton("VLC / dusre player me kholo", Modifier.fillMaxWidth()) {
                        openExternal(context, unionName, file)
                    }
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Slider(
                value = if (duration > 0) {
                    position.toFloat() / duration.toFloat()
                } else {
                    0f
                },
                onValueChange = { fraction ->
                    if (duration > 0) {
                        val target = (fraction * duration).toLong()
                        position = target
                        runCatching { player.seekTo(target.toInt()) }
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = p.accent,
                    activeTrackColor = p.accent,
                    inactiveTrackColor = p.track,
                ),
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${formatDuration(position)} / ${formatDuration(duration)}",
                    color = p.sub, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                GlassCircle(
                    if (playing) SabIcon.Pause else SabIcon.Play, p.text,
                    {
                        runCatching {
                            if (playing) {
                                player.pause(); playing = false
                            } else {
                                player.start(); playing = true
                            }
                        }
                    },
                    size = 48.dp,
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(p.glass)
                        .border(1.dp, p.rim, RoundedCornerShape(50))
                        .pressScale {
                            landscape = !landscape
                            activity?.requestedOrientation = if (landscape) {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Text(
                        if (landscape) "Portrait" else "Fullscreen",
                        color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Direct stream ho raha hai — poori file download nahi hoti. " +
                    "Seek engine ke support par hai; phone par test baki hai.",
                color = p.sub, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun AudioPlayerScreen(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    val player = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        try {
            player.setDataSource(context, docUriFor(unionName, file))
            player.setOnPreparedListener { mp ->
                duration = mp.duration.toLong()
                mp.start()
                playing = true
            }
            player.setOnCompletionListener { playing = false }
            player.setOnErrorListener { _, what, extra ->
                error = "Audio chal nahi paya (error $what/$extra)."
                playing = false
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            error = "Audio khul nahi paya: ${e.message}"
        }
        onDispose {
            runCatching { player.stop() }
            player.release()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && player.isPlaying) {
                player.pause()
                playing = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player.currentPosition.toLong() }.getOrDefault(position)
            delay(500)
        }
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(file.name, onBack)
        Spacer(Modifier.height(30.dp))
        GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(96.dp).clip(CircleShape).background(p.gradient),
                    contentAlignment = Alignment.Center,
                ) {
                    SabIconView(SabIcon.Mic, Color.White, size = 44.dp)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    file.name, color = p.text, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, maxLines = 2,
                )
                Text(formatBytes(file.size), color = p.sub, fontSize = 13.sp)
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(error!!, color = p.red, fontSize = 14.sp)
                } else {
                    Spacer(Modifier.height(14.dp))
                    Slider(
                        value = if (duration > 0) {
                            position.toFloat() / duration.toFloat()
                        } else {
                            0f
                        },
                        onValueChange = { fraction ->
                            if (duration > 0) {
                                val target = (fraction * duration).toLong()
                                position = target
                                runCatching { player.seekTo(target.toInt()) }
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = p.accent,
                            activeTrackColor = p.accent,
                            inactiveTrackColor = p.track,
                        ),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            formatDuration(position), color = p.sub, fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(formatDuration(duration), color = p.sub, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.size(68.dp).clip(CircleShape).background(p.gradient)
                            .pressScale {
                                runCatching {
                                    if (playing) {
                                        player.pause(); playing = false
                                    } else {
                                        player.start(); playing = true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SabIconView(
                            if (playing) SabIcon.Pause else SabIcon.Play,
                            Color.White, size = 32.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfViewerScreen(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var descriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(file.path) {
        try {
            val fd = context.contentResolver.openFileDescriptor(
                docUriFor(unionName, file), "r",
            )
            if (fd == null) {
                error = "PDF khul nahi paya"
            } else {
                descriptor = fd
                renderer = PdfRenderer(fd)
            }
        } catch (e: Exception) {
            error = "PDF khul nahi paya: ${e.message}"
        }
        onDispose {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(file.name, onBack)
        val pdf = renderer
        when {
            error != null -> Text(error!!, color = p.red, fontSize = 14.sp)
            pdf == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.accent)
            }
            else -> {
                val pagerState = rememberPagerState { pdf.pageCount }
                HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                    var scale by remember(page) { mutableFloatStateOf(1f) }
                    var offset by remember(page) { mutableStateOf(Offset.Zero) }
                    val transformState = rememberTransformableState { zoom, pan, _ ->
                        scale = (scale * zoom).coerceIn(1f, 4f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                    }
                    val bitmap by produceState<Bitmap?>(null, page) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                synchronized(pdf) {
                                    pdf.openPage(page).use { pdfPage ->
                                        val bmp = Bitmap.createBitmap(
                                            pdfPage.width * 2, pdfPage.height * 2,
                                            Bitmap.Config.ARGB_8888,
                                        )
                                        bmp.eraseColor(android.graphics.Color.WHITE)
                                        pdfPage.render(
                                            bmp, null, null,
                                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                        )
                                        bmp
                                    }
                                }
                            }.getOrNull()
                        }
                    }
                    Box(
                        Modifier.fillMaxSize().transformable(transformState),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = bitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Page ${page + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    },
                            )
                        } else {
                            CircularProgressIndicator(color = p.accent)
                        }
                    }
                }
                Text(
                    "Page ${pagerState.currentPage + 1} / ${pdf.pageCount} · swipe + pinch zoom",
                    color = p.sub, fontSize = 12.5.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun TextViewerScreen(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val text by produceState<String?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(docUriFor(unionName, file))
                    ?.use { input ->
                        val cap = 512 * 1024
                        val buffer = ByteArray(cap + 1)
                        var total = 0
                        while (total < buffer.size) {
                            val read = input.read(buffer, total, buffer.size - total)
                            if (read < 0) break
                            total += read
                        }
                        val bytes = buffer.copyOf(total)
                        val truncated = bytes.size > cap
                        String(bytes, 0, minOf(bytes.size, cap), Charsets.UTF_8) +
                            if (truncated) "\n\n… (badi file, pehla hissa dikha rahe hain)" else ""
                    } ?: "File khul nahi payi"
            }.getOrElse { "File khul nahi payi: ${it.message}" }
        }
    }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(file.name, onBack)
        GlassCard(Modifier.fillMaxSize(), radius = 24.dp) {
            val content = text
            if (content == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = p.accent)
                }
            } else {
                Text(
                    content, color = p.text, fontSize = 14.sp, lineHeight = 21.sp,
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                )
            }
        }
    }
}

@Composable
private fun UnsupportedViewer(
    file: RcloneRpc.RemoteFile,
    unionName: String,
    onBack: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ViewerTopBar(file.name, onBack)
        GlassCard(Modifier.fillMaxWidth(), radius = 26.dp) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SabIconView(SabIcon.Doc, p.accent, size = 46.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Ye file type app ke andar nahi khulta",
                    color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    "Photos, videos, audio, PDF aur text SabDrive ke andar " +
                        "direct khulte hain. Is file ko dusri app me kholo.",
                    color = p.sub, fontSize = 13.5.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(16.dp))
                GradientButton("Dusri app me kholo", Modifier.fillMaxWidth()) {
                    openExternal(context, unionName, file)
                }
            }
        }
    }
}

fun openExternal(context: Context, unionName: String, file: RcloneRpc.RemoteFile) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUriFor(unionName, file), file.mimeType.ifEmpty { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    } catch (e: Exception) {
        android.widget.Toast.makeText(
            context, "File khul nahi payi: ${e.message}", android.widget.Toast.LENGTH_LONG,
        ).show()
    }
}
