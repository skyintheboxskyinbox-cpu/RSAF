/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive UI matching the GPT UI pack (Dark/Light, 8 screens), built on
 * RSAF (GPL-3.0). Engine/SAF/config/union/quota logic untouched; only UI
 * wiring. Real data only: no sample numbers are shown as if real.
 */
package com.chiller3.rsaf.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.BaseActivity
import com.chiller3.rsaf.BuildConfig
import com.chiller3.rsaf.rclone.KeepAliveService
import com.chiller3.rsaf.rclone.RcloneRpc
import com.chiller3.rsaf.settings.SettingsActivity
import com.chiller3.rsaf.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val UNION_NAME = "sabdrive"
const val MAX_ACCOUNTS = 50

// ---- Foundations for Week-1 (index / journal / quota history). ----
data class IndexEntry(
    val account: String, val driveFileId: String, val parentId: String, val path: String,
    val name: String, val mime: String, val size: Long, val md5: String?, val sha256: String?,
    val modified: String, val trashed: Boolean, val lastSeenAt: Long,
)

data class JournalEntry(
    val id: Long, val type: String, val source: String, val targetAccount: String?,
    val path: String, val size: Long, val state: String, val time: Long,
)

data class QuotaSnapshot(val account: String, val used: Long, val free: Long, val time: Long)

data class AccountInfo(
    val name: String,
    val usage: RcloneRpc.Usage?,
    val healthy: Boolean,
    val error: String?,
)

enum class SubScreen { None, Trash, AddAccount, Backup, Preview, Gallery, Viewer, Search, Cleanup, Memories }

class Flag {
    @Volatile var value: Boolean = false
}

fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0) return "—"
    val gb = bytes / 1_000_000_000.0
    if (bytes == 0L) return "0 GB"
    if (gb >= 1) {
        return if (gb % 1.0 == 0.0) String.format("%.0f GB", gb)
        else String.format("%.1f GB", gb)
    }
    val mb = bytes / 1_000_000.0
    if (mb >= 1) return String.format("%.0f MB", mb)
    if (bytes >= 1000) return "${bytes / 1000} KB"
    return "$bytes B"
}

/** "337.5" + "GB" style split for big numbers. */
fun gbParts(bytes: Long): Pair<String, String> {
    val gb = bytes / 1_000_000_000.0
    return if (gb >= 100 || gb == 0.0) {
        String.format("%.0f", gb) to "GB"
    } else {
        String.format("%.1f", gb) to "GB"
    }
}

fun journal(context: Context, type: String, path: String, state: String) {
    val prefs = context.getSharedPreferences("sabdrive_journal", Context.MODE_PRIVATE)
    val old = prefs.getString("entries", "") ?: ""
    val line = "${System.currentTimeMillis()}|$type|$path|$state"
    prefs.edit().putString("entries", (line + "\n" + old).lines().take(200).joinToString("\n")).apply()
}

fun journalEntries(context: Context): List<JournalEntry> {
    val raw = context.getSharedPreferences("sabdrive_journal", Context.MODE_PRIVATE)
        .getString("entries", "") ?: ""
    return raw.lines().mapNotNull { line ->
        val parts = line.split("|")
        if (parts.size < 4) null
        else JournalEntry(
            id = parts[0].toLongOrNull() ?: 0, type = parts[1], source = parts[2],
            targetAccount = null, path = parts[2], size = -1, state = parts[3],
            time = parts[0].toLongOrNull() ?: 0,
        )
    }
}

private fun saveQuotaHistory(context: Context, accounts: List<AccountInfo>) {
    val prefs = context.getSharedPreferences("sabdrive_quota", Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    val lines = accounts.mapNotNull { a ->
        val u = a.usage ?: return@mapNotNull null
        "${a.name}|${u.used ?: -1}|${u.free ?: -1}|${u.total ?: -1}|$now"
    }
    if (lines.isNotEmpty()) {
        prefs.edit().putString("latest", lines.joinToString("\n")).apply()
    }
}

class HomeActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeepAliveService.startWithScanOnce(this)
    }

    @Composable
    override fun ActivityContent() {
        val context = LocalContext.current
        val systemDark = isSystemInDarkTheme()
        // Debug-only screenshot hook: intent extras force theme/screen so the
        // emulator test can capture dark+light. No effect in release builds.
        val debugTheme = if (BuildConfig.DEBUG) intent?.getStringExtra("sab_theme") else null
        val debugScreen = if (BuildConfig.DEBUG) intent?.getStringExtra("sab_screen") else null
        var darkOverride by remember {
            mutableStateOf<Boolean?>(
                when (debugTheme) {
                    "dark" -> true
                    "light" -> false
                    else -> when (
                        context.getSharedPreferences("sabdrive_ui", Context.MODE_PRIVATE)
                            .getString("theme", "system")
                    ) {
                        "dark" -> true
                        "light" -> false
                        else -> null
                    }
                },
            )
        }
        AppTheme(darkThemeOverride = darkOverride) {
            SabDriveApp(
                initialScreen = debugScreen,
                onToggleTheme = {
                    val next = !(darkOverride ?: systemDark)
                    darkOverride = next
                    context.getSharedPreferences("sabdrive_ui", Context.MODE_PRIVATE)
                        .edit().putString("theme", if (next) "dark" else "light").apply()
                },
            )
        }
    }
}

@Composable
fun SabDriveApp(initialScreen: String? = null, onToggleTheme: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember {
        mutableIntStateOf(
            when (initialScreen) {
                "files" -> 1
                "accounts" -> 2
                else -> 0
            },
        )
    }
    var sub by remember {
        mutableStateOf(
            when (initialScreen) {
                "trash" -> SubScreen.Trash
                "add" -> SubScreen.AddAccount
                "backup" -> SubScreen.Backup
                "gallery" -> SubScreen.Gallery
                "search" -> SubScreen.Search
                "cleanup" -> SubScreen.Cleanup
                "memories" -> SubScreen.Memories
                "preview" -> SubScreen.Preview
                else -> SubScreen.None
            },
        )
    }
    var previewFile by remember {
        mutableStateOf<RcloneRpc.RemoteFile?>(
            if (initialScreen == "preview") {
                RcloneRpc.RemoteFile(
                    "Sample-photo.jpg", "Sample-photo.jpg", 4_200_000,
                    "image/jpeg", "", false,
                )
            } else {
                null
            },
        )
    }
    var viewerFile by remember { mutableStateOf<RcloneRpc.RemoteFile?>(null) }
    var viewerSiblings by remember { mutableStateOf<List<RcloneRpc.RemoteFile>>(emptyList()) }
    var galleryTitle by remember { mutableStateOf("Gallery") }
    var viewerReturn by remember { mutableStateOf(SubScreen.Gallery) }
    var loading by remember { mutableStateOf(true) }
    var accounts by remember { mutableStateOf<List<AccountInfo>>(emptyList()) }
    var unionName by remember { mutableStateOf<String?>(null) }
    var rootFiles by remember { mutableStateOf<List<RcloneRpc.RemoteFile>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var filesReload by remember { mutableIntStateOf(0) }
    var showBell by remember { mutableStateOf(false) }
    var indexFiles by remember { mutableStateOf<List<IndexFile>>(emptyList()) }
    var indexScanning by remember { mutableStateOf(false) }
    var indexProgress by remember { mutableStateOf<String?>(null) }
    var indexReload by remember { mutableIntStateOf(0) }

    // Upload sheet state (real picked file + real byte progress).
    var uploadVisible by remember { mutableStateOf(false) }
    var uploadName by remember { mutableStateOf("") }
    var uploadSize by remember { mutableLongStateOf(-1L) }
    var uploadMime by remember { mutableStateOf("") }
    var uploadCopied by remember { mutableLongStateOf(0L) }
    var uploadState by remember { mutableStateOf("idle") } // running/done/error/cancelled
    var uploadPaused by remember { mutableStateOf(false) }
    var uploadError by remember { mutableStateOf<String?>(null) }
    var uploadDuplicate by remember { mutableStateOf<String?>(null) }
    val cancelFlag = remember { Flag() }
    val pauseFlag = remember { Flag() }

    LaunchedEffect(reload) {
        loading = true
        try {
            val (accs, union) = withContext(Dispatchers.IO) {
                val raw = RcloneRpc.remoteConfigsRaw
                val drives = raw.filter { it.value["type"] == "drive" }.keys.sorted()
                val union = raw.entries.firstOrNull { it.value["type"] == "union" }?.key
                val infos = drives.map { name ->
                    try {
                        AccountInfo(name, RcloneRpc.getUsage(name), true, null)
                    } catch (e: Exception) {
                        AccountInfo(name, null, false, e.message)
                    }
                }
                infos to union
            }
            accounts = accs
            unionName = union
            saveQuotaHistory(context, accs)
            if (union != null) {
                rootFiles = withContext(Dispatchers.IO) {
                    runCatching { RcloneRpc.listFiles(union, "") }.getOrDefault(emptyList())
                }
            }
        } catch (e: Exception) {
            message = "Could not read accounts: ${e.message}"
        }
        loading = false
    }

    // Local index: cached results first (instant), then a progressive
    // per-account scan refreshes search/categories/cleanup/memories.
    LaunchedEffect(accounts, indexReload) {
        val (cached, scannedAt) = withContext(Dispatchers.IO) { loadIndexCache(context) }
        if (cached.isNotEmpty() && indexFiles.isEmpty()) indexFiles = cached
        val healthy = accounts.filter { it.healthy }.map { it.name }
        val stale = System.currentTimeMillis() - scannedAt > 6 * 3_600_000L
        if (healthy.isEmpty() || (!stale && cached.isNotEmpty() && indexReload == 0)) {
            return@LaunchedEffect
        }
        indexScanning = true
        val perAccount = mutableMapOf<String, List<RcloneRpc.RemoteFile>>()
        healthy.forEachIndexed { i, account ->
            indexProgress = "Scanning $account (${i + 1} of ${healthy.size})…"
            val files = withContext(Dispatchers.IO) {
                runCatching { RcloneRpc.listFilesRecursive(account) }
                    .getOrDefault(emptyList())
            }
            perAccount[account] = files.take(20_000)
            indexFiles = mergeIndex(perAccount)
        }
        withContext(Dispatchers.IO) { saveIndexCache(context, indexFiles) }
        indexProgress = null
        indexScanning = false
    }

    fun buildUnion() {
        val members = accounts.filter { it.healthy }.map { it.name }
        if (members.isEmpty()) {
            message = "Connect one Google Drive account first — one is enough to start"
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    RcloneRpc.createUnion(UNION_NAME, members)
                    members.forEach { m ->
                        runCatching {
                            RcloneRpc.setRemoteConfig(
                                m,
                                RcloneRpc.RemoteConfig(hardBlocked = true, reportUsage = true),
                            )
                        }
                    }
                    runCatching {
                        RcloneRpc.setRemoteConfig(
                            UNION_NAME,
                            RcloneRpc.RemoteConfig(hardBlocked = false, reportUsage = true),
                        )
                    }
                }
                journal(context, "union", UNION_NAME, "done:${members.size}")
                message = "One storage is ready — ${members.size} accounts connected"
                reload++
            } catch (e: Exception) {
                message = "Could not create one storage: ${e.message}"
            }
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val union = unionName
        if (uri == null) return@rememberLauncherForActivityResult
        if (union == null) {
            Toast.makeText(
                context, "Connect accounts and create one storage first", Toast.LENGTH_LONG,
            ).show()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val picked = withContext(Dispatchers.IO) { queryPickedFile(context, uri) }
            uploadName = picked.name
            uploadSize = picked.size
            uploadMime = picked.mime
            uploadCopied = 0
            uploadState = "running"
            uploadPaused = false
            uploadError = null
            uploadDuplicate = null
            cancelFlag.value = false
            pauseFlag.value = false
            uploadVisible = true
            // Real duplicate check against the union root listing.
            uploadDuplicate = withContext(Dispatchers.IO) {
                runCatching {
                    val names = RcloneRpc.listFiles(union, "").map { it.name.lowercase() }
                    if (picked.name.lowercase() in names) "duplicate" else "none"
                }.getOrNull()
            }
            try {
                val name = withContext(Dispatchers.IO) {
                    uploadUriToUnion(
                        context, union, "", uri, picked,
                        isPaused = { pauseFlag.value },
                        isCancelled = { cancelFlag.value },
                        onProgress = { uploadCopied = it },
                    )
                }
                journal(context, "upload", name, "done")
                uploadState = "done"
                filesReload++
                reload++
            } catch (e: UploadCancelled) {
                journal(context, "upload", picked.name, "cancelled")
                uploadState = "cancelled"
            } catch (e: Exception) {
                journal(context, "upload", picked.name, "failed")
                uploadState = "error"
                uploadError = e.message
            }
        }
    }

    fun startUpload() = uploadLauncher.launch(arrayOf("*/*"))

    BackHandler(enabled = sub != SubScreen.None || uploadVisible) {
        if (uploadVisible) uploadVisible = false else sub = SubScreen.None
    }

    val dockTab = when (sub) {
        SubScreen.Trash, SubScreen.Preview, SubScreen.Gallery, SubScreen.Viewer,
            SubScreen.Search, SubScreen.Cleanup, SubScreen.Memories -> 1
        SubScreen.AddAccount -> 2
        SubScreen.Backup -> 0
        SubScreen.None -> tab
    }
    val sick = accounts.filter { !it.healthy }

    SabBackground {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(
                    Modifier.fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 104.dp),
                ) {
                    AnimatedContent(
                        targetState = sub to tab,
                        label = "screen",
                        transitionSpec = {
                            (fadeIn(tween(220)) +
                                slideInHorizontally(
                                    spring(dampingRatio = 0.85f, stiffness = 300f),
                                ) { it / 14 } +
                                scaleIn(
                                    spring(dampingRatio = 0.85f, stiffness = 300f),
                                    initialScale = 0.985f,
                                )) togetherWith
                                (fadeOut(tween(140)) +
                                    slideOutHorizontally(tween(180)) { -it / 18 })
                        },
                    ) { (currentSub, currentTab) ->
                        when (currentSub) {
                            SubScreen.Trash -> TrashScreen(
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.AddAccount -> AddAccountScreen(
                                accountCount = accounts.size,
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.Backup -> BackupScreen(
                                rootFiles = rootFiles,
                                hasUnion = unionName != null,
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.Preview -> {
                                val file = previewFile
                                if (file != null && (unionName != null || initialScreen == "preview")) {
                                    PreviewScreen(
                                        shareAccount = indexFiles.firstOrNull {
                                            it.path == file.path
                                        }?.accounts?.firstOrNull(),
                                        file = file,
                                        unionName = unionName ?: UNION_NAME,
                                        onBack = { sub = SubScreen.None },
                                        onChanged = { filesReload++; sub = SubScreen.None },
                                        onOpenViewer = { f ->
                                            viewerReturn = SubScreen.Preview
                                            viewerFile = f
                                            viewerSiblings = rootFiles
                                            sub = SubScreen.Viewer
                                        },
                                    )
                                } else {
                                    LaunchedEffect(Unit) { sub = SubScreen.None }
                                }
                            }
                            SubScreen.Gallery -> GalleryScreen(
                                title = galleryTitle,
                                media = indexFiles.filter { file ->
                                    when (galleryTitle) {
                                        "Photos" -> inCategory(file, SabCategory.Photos)
                                        "Videos" -> inCategory(file, SabCategory.Videos)
                                        "Docs" -> inCategory(file, SabCategory.Docs)
                                        "Audio" -> inCategory(file, SabCategory.Audio)
                                        "Large Files" -> inCategory(file, SabCategory.Large)
                                        else -> inCategory(file, SabCategory.Photos) ||
                                            inCategory(file, SabCategory.Videos)
                                    }
                                }.map { it.toRemoteFile() }
                                    .ifEmpty {
                                        rootFiles.filter {
                                            !it.isDir && (isPhoto(it) || isVideo(it))
                                        }
                                    },
                                unionName = unionName,
                                onBack = { sub = SubScreen.None },
                                onOpen = { file, siblings ->
                                    viewerReturn = SubScreen.Gallery
                                    viewerFile = file
                                    viewerSiblings = siblings
                                    sub = SubScreen.Viewer
                                },
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.Viewer -> {
                                val file = viewerFile
                                if (file != null && unionName != null) {
                                    ViewerScreen(
                                        file = file,
                                        siblings = viewerSiblings,
                                        unionName = unionName!!,
                                        onBack = { sub = viewerReturn },
                                    )
                                } else {
                                    LaunchedEffect(Unit) { sub = SubScreen.None }
                                }
                            }
                            SubScreen.Search -> SearchScreen(
                                index = indexFiles,
                                scanning = indexScanning,
                                scanProgress = indexProgress,
                                accountNames = accounts.map { it.name },
                                hasAccounts = accounts.isNotEmpty(),
                                onBack = { sub = SubScreen.None },
                                onOpen = { file ->
                                    previewFile = file.toRemoteFile()
                                    sub = SubScreen.Preview
                                },
                                onTopSearch = { },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.Cleanup -> CleanupScreen(
                                index = indexFiles,
                                unionName = unionName,
                                scanning = indexScanning,
                                onBack = { sub = SubScreen.None },
                                onOpen = { file ->
                                    previewFile = file.toRemoteFile()
                                    sub = SubScreen.Preview
                                },
                                onChanged = { filesReload++; indexReload++ },
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.Memories -> MemoriesScreen(
                                index = indexFiles,
                                unionName = unionName,
                                onBack = { sub = SubScreen.None },
                                onOpen = { file, siblings ->
                                    viewerReturn = SubScreen.Memories
                                    viewerFile = file.toRemoteFile()
                                    viewerSiblings = siblings.map { it.toRemoteFile() }
                                    sub = SubScreen.Viewer
                                },
                                onTopSearch = { sub = SubScreen.Search },
                                onBell = { showBell = true },
                                onAvatar = onToggleTheme,
                                bellDot = sick.isNotEmpty(),
                            )
                            SubScreen.None -> when (currentTab) {
                                0 -> HomeTab(
                                    accounts = accounts,
                                    unionName = unionName,
                                    rootFiles = rootFiles,
                                    loading = loading,
                                    message = message,
                                    onAccounts = { tab = 2 },
                                    onFiles = { tab = 1 },
                                    onUpload = { startUpload() },
                                    onBackup = { sub = SubScreen.Backup },
                                    onGallery = { title ->
                                        galleryTitle = title
                                        sub = SubScreen.Gallery
                                    },
                                    indexFiles = indexFiles,
                                    indexScanning = indexScanning,
                                    onSearch = { sub = SubScreen.Search },
                                    onCleanup = { sub = SubScreen.Cleanup },
                                    onMemories = { sub = SubScreen.Memories },
                                    onAddAccount = { sub = SubScreen.AddAccount },
                                    onBuildUnion = { buildUnion() },
                                    onTopSearch = { sub = SubScreen.Search },
                                    onBell = { showBell = true },
                                    onAvatar = onToggleTheme,
                                    bellDot = sick.isNotEmpty(),
                                )
                                1 -> FilesTab(
                                    unionName = unionName,
                                    reloadSignal = filesReload,
                                    onUpload = { startUpload() },
                                    onPreview = { previewFile = it; sub = SubScreen.Preview },
                                    onTrash = { sub = SubScreen.Trash },
                                    onAddAccount = { sub = SubScreen.AddAccount },
                                    onTopSearch = { sub = SubScreen.Search },
                                    onBell = { showBell = true },
                                    onAvatar = onToggleTheme,
                                    bellDot = sick.isNotEmpty(),
                                )
                                else -> AccountsTab(
                                    accounts = accounts,
                                    unionName = unionName,
                                    loading = loading,
                                    onBuildUnion = { buildUnion() },
                                    onRefresh = { reload++ },
                                    onAddAccount = { sub = SubScreen.AddAccount },
                                    onTopSearch = { sub = SubScreen.Search },
                                    onBell = { showBell = true },
                                    onAvatar = onToggleTheme,
                                    bellDot = sick.isNotEmpty(),
                                )
                            }
                        }
                    }
                }
            }
            val dockHidden = sub == SubScreen.Viewer
            val dockOffset by animateFloatAsState(
                if (dockHidden) 1f else 0f,
                spring(dampingRatio = 1f, stiffness = 800f),
                label = "dock-hide",
            )
            if (dockOffset < 0.99f) {
                Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                        .padding(bottom = 14.dp)
                        .graphicsLayer {
                            translationY = dockOffset * 140f
                            alpha = 1f - dockOffset
                        },
                ) {
                    SabDock(dockTab) { i ->
                        sub = SubScreen.None
                        tab = i
                    }
                }
            }
            if (uploadVisible) {
                val mostFree = accounts.filter { it.healthy }
                    .maxByOrNull { it.usage?.free ?: -1 }
                UploadSheet(
                    name = uploadName,
                    size = uploadSize,
                    mime = uploadMime,
                    copied = uploadCopied,
                    state = uploadState,
                    paused = uploadPaused,
                    error = uploadError,
                    duplicate = uploadDuplicate,
                    targetAccount = mostFree?.name,
                    targetFree = mostFree?.usage?.free,
                    onPauseToggle = {
                        uploadPaused = !uploadPaused
                        pauseFlag.value = uploadPaused
                    },
                    onCancel = { cancelFlag.value = true },
                    onClose = { uploadVisible = false },
                )
            }
        }
    }

    if (showBell) {
        val p = sabPalette()
        AlertDialog(
            onDismissRequest = { showBell = false },
            containerColor = p.glassStrong,
            title = { Text("Notifications", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (sick.isEmpty()) {
                        "All good. No notifications."
                    } else {
                        sick.joinToString("\n") { "${it.name} needs attention — check its sign-in." }
                    },
                    color = p.sub,
                )
            },
            confirmButton = {
                TextButton(onClick = { showBell = false }) { Text("OK") }
            },
        )
    }
}

@Composable
private fun HomeTab(
    accounts: List<AccountInfo>,
    unionName: String?,
    rootFiles: List<RcloneRpc.RemoteFile>,
    loading: Boolean,
    message: String?,
    onAccounts: () -> Unit,
    onFiles: () -> Unit,
    onUpload: () -> Unit,
    onBackup: () -> Unit,
    onGallery: (String) -> Unit,
    indexFiles: List<IndexFile> = emptyList(),
    indexScanning: Boolean = false,
    onSearch: () -> Unit = onFiles,
    onCleanup: () -> Unit = onFiles,
    onMemories: () -> Unit = onFiles,
    onAddAccount: () -> Unit,
    onBuildUnion: () -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val total = accounts.sumOf { it.usage?.total ?: 0 }
    val used = accounts.sumOf { it.usage?.used ?: 0 }
    val free = accounts.sumOf { it.usage?.free ?: 0 }
    val healthy = accounts.count { it.healthy }
    // Short screens (e.g. 320x640): compact heading/hero/ring so the
    // Upload/Files/Backup/Add Account row sits fully above the floating
    // dock without scrolling. Tall phones keep the GPT layout as-is.
    val compact = LocalConfiguration.current.screenHeightDp < 700

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = if (compact) 6.dp else 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 18.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Column {
                GradientHeading("Unified\n", "Cloud Storage", if (compact) 28 else 35)
                Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                Text(
                    when (accounts.size) {
                        0 -> "Connect one account to start — add more anytime.\nNo storage on your phone."
                        1 -> "1 Google account · One storage\nNo storage on your phone."
                        else -> "${accounts.size} Google accounts · One storage\nNo storage on your phone."
                    },
                    color = p.sub,
                    fontSize = if (compact) 13.5.sp else 15.sp,
                    lineHeight = if (compact) 18.sp else 21.sp,
                )
                if (loading) {
                    Spacer(Modifier.height(4.dp))
                    Text("Checking accounts…", color = p.accent, fontSize = 13.sp)
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 30.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(
                        horizontal = 14.dp,
                        vertical = if (compact) 12.dp else 18.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StorageRing(
                        total = total, used = used, free = free,
                        compact = compact, onTap = onAccounts,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SabIconView(SabIcon.Layers, p.sub, size = 19.dp)
                            Spacer(Modifier.width(7.dp))
                            Text("Total Storage", color = p.sub, fontSize = 12.5.sp, maxLines = 1)
                        }
                        val (num, unit) = gbParts(total)
                        Text(
                            "$num $unit", color = p.text,
                            fontSize = if (compact) 21.sp else 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                        LegendRow(Color(0xFF9D7BFF), "Used", formatBytes(used))
                        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
                        LegendRow(ringTrackColor(p.dark), "Free", formatBytes(free))
                        Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.rim))
                        Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                        Row(
                            Modifier.fillMaxWidth().pressScale(onAccounts),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DriveMark(size = 19.dp)
                            Spacer(Modifier.width(9.dp))
                            Text(
                                "${accounts.size} Accounts", color = p.text, maxLines = 1,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.weight(1f))
                            SabIconView(SabIcon.ChevronRight, p.sub, size = 17.dp)
                        }
                        Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                        Row(
                            Modifier.fillMaxWidth().pressScale(onAccounts),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(21.dp).clip(CircleShape).background(p.green),
                                contentAlignment = Alignment.Center,
                            ) {
                                SabIconView(SabIcon.Check, Color.White, size = 13.dp)
                            }
                            Spacer(Modifier.width(9.dp))
                            Text(
                                "$healthy Healthy", color = p.text,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            SabIconView(SabIcon.ChevronRight, p.sub, size = 17.dp)
                        }
                    }
                }
            }
        }
        if (message != null) {
            item {
                GlassCard(Modifier.fillMaxWidth(), radius = 20.dp) {
                    Text(message, color = p.accent, fontSize = 13.5.sp,
                        modifier = Modifier.padding(16.dp))
                }
            }
        }
        if (unionName == null && accounts.isNotEmpty()) {
            item {
                GradientButton(
                    if (accounts.size == 1) "Create One Storage" else "Create One Storage — connect all accounts",
                    Modifier.fillMaxWidth(),
                    icon = SabIcon.Layers,
                    onClick = onBuildUnion,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                ActionTile(SabIcon.Upload, "Upload", true, Modifier.weight(1f), compact, onUpload)
                ActionTile(SabIcon.Folder, "Files", false, Modifier.weight(1f), compact, onFiles)
                ActionTile(SabIcon.Refresh, "Backup", false, Modifier.weight(1f), compact, onBackup)
                ActionTile(SabIcon.AddPerson, if (compact) "Add\nAccount" else "Add Account", false, Modifier.weight(1f), compact, onAddAccount)
            }
        }
        item {
            SearchPill(
                if (compact) "Search all files..." else "Search all files, folders and accounts...",
                onSearch,
            )
        }
        item {
            // Real counts from the on-device index; "—" until a scan exists.
            val hasData = indexFiles.isNotEmpty()
            fun count(category: SabCategory): String =
                if (hasData) {
                    indexFiles.count { inCategory(it, category) }.toString()
                } else if (indexScanning) {
                    "…"
                } else {
                    "—"
                }
            Row(
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                CategoryCard(
                    SabIcon.Image, "Photos",
                    count(SabCategory.Photos), p.blue, Modifier.width(96.dp),
                ) { onGallery("Photos") }
                CategoryCard(
                    SabIcon.Play, "Videos",
                    count(SabCategory.Videos), p.pink, Modifier.width(96.dp),
                ) { onGallery("Videos") }
                CategoryCard(
                    SabIcon.Doc, "Docs",
                    count(SabCategory.Docs), Color(0xFF9D7BFF), Modifier.width(96.dp),
                ) { onGallery("Docs") }
                CategoryCard(
                    SabIcon.Mic, "Audio",
                    count(SabCategory.Audio), Color(0xFF2FBF9B), Modifier.width(96.dp),
                ) { onGallery("Audio") }
                CategoryCard(
                    SabIcon.Folder, "Large Files",
                    count(SabCategory.Large), p.orange, Modifier.width(96.dp),
                ) { onGallery("Large Files") }
            }
        }
        if (accounts.isNotEmpty()) {
            item {
                Text(
                    when {
                        indexScanning -> "Indexing your accounts — counts update as files are found"
                        indexFiles.isNotEmpty() ->
                            "${indexFiles.size} files indexed · " +
                                if (accounts.size == 1) {
                                    "1 account"
                                } else {
                                    "${accounts.size} accounts"
                                }
                        else -> "Counts appear after the first scan"
                    },
                    color = p.sub, fontSize = 12.sp,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                GlassCard(Modifier.weight(1f).appearIn(1), radius = 24.dp, onClick = onMemories) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SabIconView(SabIcon.Calendar, p.pink, size = 27.dp)
                        Spacer(Modifier.width(11.dp))
                        Column {
                            Text(
                                "Memories", color = p.text, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "On this day", color = p.sub, fontSize = 12.sp,
                            )
                        }
                    }
                }
                GlassCard(Modifier.weight(1f).appearIn(2), radius = 24.dp, onClick = onCleanup) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SabIconView(SabIcon.Shield, p.green, size = 27.dp)
                        Spacer(Modifier.width(11.dp))
                        Column {
                            Text(
                                "Cleanup", color = p.text, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Duplicates & large", color = p.sub, fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 26.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SabIconView(SabIcon.Rocket, p.text, size = 29.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Storage forecast",
                            color = p.sub, fontSize = 12.5.sp,
                        )
                        Text(
                            if (accounts.isEmpty()) {
                                "Connect accounts to see it"
                            } else {
                                "Needs a few days of history"
                            },
                            color = p.accent, fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold, lineHeight = 18.sp,
                        )
                    }
                    Box(Modifier.width(1.dp).height(42.dp).background(p.rim))
                    Spacer(Modifier.width(14.dp))
                    SabIconView(SabIcon.CloudUpload, p.text, size = 29.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            if (unionName != null) "Ready" else "— GB",
                            color = p.accent, fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text("backed up today", color = p.sub, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, value: String) {
    val p = sabPalette()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(13.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, color = p.sub, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Text(value, color = p.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Faint purple ring track: clearly visible even at 0 GB, both themes. */
private fun ringTrackColor(dark: Boolean): Color =
    if (dark) Color(0xFF8B6FF0).copy(alpha = 0.42f)
    else Color(0xFF9D7BFF).copy(alpha = 0.38f)

@Composable
private fun StorageRing(
    total: Long, used: Long, free: Long, compact: Boolean = false, onTap: () -> Unit,
) {
    val p = sabPalette()
    val fraction = if (total > 0) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(
        fraction, spring(dampingRatio = 0.85f, stiffness = 400f), label = "ring",
    )
    val freeGb by animateFloatAsState(
        free / 1_000_000_000f, spring(dampingRatio = 0.8f, stiffness = 200f), label = "countup",
    )
    Box(
        Modifier.size(if (compact) 112.dp else 138.dp).pressScale(onTap),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = if (compact) 13.dp.toPx() else 13.5.dp.toPx()
            val inset = stroke / 2 + 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            // Soft purple glow under the track, then the faint purple
            // track itself — the full ring reads even with no accounts.
            drawArc(
                color = Color(0xFF9D7BFF).copy(alpha = if (p.dark) 0.16f else 0.14f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = stroke + 10.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        ringTrackColor(p.dark),
                        Color(0xFFF07BD8).copy(alpha = if (p.dark) 0.30f else 0.26f),
                        ringTrackColor(p.dark),
                    ),
                ),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // Specular glint riding the top-left of the ring (liquid glass).
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = if (p.dark) 0.55f else 0.75f),
                        Color.Transparent,
                    ),
                ),
                startAngle = -165f, sweepAngle = 95f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = stroke * 0.42f, cap = StrokeCap.Round),
            )
            if (animated > 0.003f) {
                // Glow pass, then the gradient arc.
                drawArc(
                    color = Color(0xFF9D7BFF).copy(alpha = 0.35f),
                    startAngle = -90f, sweepAngle = 360f * animated, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = stroke + 14.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF6EA8FF), Color(0xFF9D7BFF),
                            Color(0xFFF07BD8), Color(0xFF6EA8FF),
                        ),
                    ),
                    startAngle = -90f, sweepAngle = 360f * animated, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SabIconView(SabIcon.Cloud, p.accent, size = if (compact) 24.dp else 30.dp)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (freeGb >= 100 || freeGb == 0f) String.format("%.0f", freeGb)
                    else String.format("%.1f", freeGb),
                    color = p.text, fontSize = if (compact) 24.sp else 29.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.width(4.dp))
                Text("GB", color = p.text, fontSize = if (compact) 14.sp else 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp))
            }
            Text("Free", color = p.sub, fontSize = if (compact) 12.sp else 14.sp)
        }
    }
}

@Composable
private fun ActionTile(
    icon: SabIcon, label: String, filled: Boolean, modifier: Modifier,
    compact: Boolean = false, onClick: () -> Unit,
) {
    val p = sabPalette()
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.height(if (compact) 64.dp else 74.dp)
            .then(
                if (filled) {
                    Modifier.clip(shape).background(p.gradient)
                        .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                } else {
                    Modifier.clip(shape).background(p.glass).border(1.dp, p.rim, shape)
                },
            )
            .pressScale(onClick)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (filled) 0.26f else 0.10f),
                        Color.Transparent,
                    ),
                ),
            )
            .padding(vertical = if (compact) 8.dp else 12.dp, horizontal = if (compact) 2.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SabIconView(icon, if (filled) Color.White else p.text, size = if (compact) 20.dp else 25.dp)
        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        Text(
            label, color = if (filled) Color.White else p.text,
            fontSize = if (compact) 10.sp else 11.sp,
            lineHeight = if (compact) 11.sp else 14.sp,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold, maxLines = 2,
        )
    }
}

@Composable
private fun CategoryCard(
    icon: SabIcon, label: String, count: String, color: Color,
    modifier: Modifier, onClick: () -> Unit,
) {
    val p = sabPalette()
    Box(
        modifier.height(112.dp).clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(color.copy(alpha = if (p.dark) 0.20f else 0.16f), p.glass),
                ),
            )
            .border(1.dp, p.rim, RoundedCornerShape(22.dp))
            .pressScale(onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(0f, size.height * 0.82f)
                cubicTo(
                    size.width * 0.3f, size.height * 0.62f,
                    size.width * 0.55f, size.height * 0.98f,
                    size.width, size.height * 0.72f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(
                path,
                Brush.horizontalGradient(
                    listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.95f)),
                ),
            )
            // Second, lighter wave cresting above the first + glow orb.
            val wave2 = Path().apply {
                moveTo(0f, size.height * 0.92f)
                cubicTo(
                    size.width * 0.35f, size.height * 0.70f,
                    size.width * 0.6f, size.height * 1.02f,
                    size.width, size.height * 0.82f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(wave2, Color.White.copy(alpha = if (p.dark) 0.14f else 0.20f))
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.12f),
                    radius = size.width * 0.55f,
                ),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.85f, size.height * 0.12f),
            )
        }
        Column(Modifier.padding(12.dp)) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = if (p.dark) 0.28f else 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                SabIconView(icon, color, size = 23.dp)
            }
            Spacer(Modifier.height(8.dp))
            Text(label, color = p.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

fun isPhoto(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType.startsWith("image/") ||
        f.name.lowercase().substringAfterLast('.', "") in
        setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp")

fun isVideo(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType.startsWith("video/") ||
        f.name.lowercase().substringAfterLast('.', "") in
        setOf("mp4", "mkv", "mov", "avi", "webm", "3gp")

fun isDoc(f: RcloneRpc.RemoteFile): Boolean =
    f.mimeType.startsWith("application/pdf") || f.mimeType.startsWith("text/") ||
        f.name.lowercase().substringAfterLast('.', "") in
        setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv")

@Composable
private fun AccountsTab(
    accounts: List<AccountInfo>,
    unionName: String?,
    loading: Boolean,
    onBuildUnion: () -> Unit,
    onRefresh: () -> Unit,
    onAddAccount: () -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val total = accounts.sumOf { it.usage?.total ?: 0 }
    val used = accounts.sumOf { it.usage?.used ?: 0 }
    val free = accounts.sumOf { it.usage?.free ?: 0 }
    val healthy = accounts.count { it.healthy }
    val sick = accounts.filter { !it.healthy }
    val (totalNum, totalUnit) = gbParts(total)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Column {
                GradientHeading("My ", "Accounts", 34)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${accounts.size} Google Drive accounts · Smart upload routing",
                    color = p.sub, fontSize = 14.5.sp,
                )
                if (loading) {
                    Spacer(Modifier.height(4.dp))
                    Text("Checking accounts…", color = p.accent, fontSize = 13.sp)
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "TOTAL STORAGE", color = p.sub, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
                            )
                            Text(
                                "$totalNum $totalUnit", color = p.text, fontSize = 40.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Box(
                            Modifier.size(58.dp).clip(CircleShape)
                                .background(p.accent.copy(alpha = if (p.dark) 0.20f else 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SabIconView(SabIcon.Layers, p.accent, size = 29.dp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(formatBytes(used), color = p.text, fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold)
                            Text("Used", color = p.sub, fontSize = 13.sp)
                        }
                        Box(Modifier.width(1.dp).height(42.dp).background(p.rim))
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(formatBytes(free), color = p.text, fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold)
                            Text("Available", color = p.sub, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    GradientBar(
                        if (total > 0) used.toFloat() / total.toFloat() else 0f,
                        Modifier.fillMaxWidth(), height = 9.dp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.rim))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SabIconView(SabIcon.CheckCircle, p.green, size = 19.dp)
                        Spacer(Modifier.width(7.dp))
                        Text("$healthy Healthy", color = p.green, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        SabIconView(SabIcon.Warning, p.amber, size = 19.dp)
                        Spacer(Modifier.width(7.dp))
                        Text("${sick.size} Need attention", color = p.amber, fontSize = 13.sp, maxLines = 1,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (sick.isNotEmpty()) {
            item {
                val first = sick.first()
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                        .background(p.amber.copy(alpha = if (p.dark) 0.16f else 0.14f))
                        .border(1.dp, p.amber.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SabIconView(SabIcon.Warning, p.amber, size = 26.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${first.name} needs sign-in", color = p.text,
                                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Your files stay safe; uploads are paused.",
                                color = p.sub, fontSize = 12.5.sp,
                            )
                        }
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(Color(0xFFFFC65C))
                                .pressScale {
                                    context.startActivity(
                                        Intent(context, SettingsActivity::class.java),
                                    )
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Text("Fix", color = Color(0xFF3A2A00), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(
                "Connected accounts",
                trailing = "Manage all ${accounts.size}",
                onTrailing = {
                    context.startActivity(Intent(context, SettingsActivity::class.java))
                },
            )
        }
        if (accounts.isEmpty() && !loading) {
            item {
                SabEmptyState(
                    icon = SabIcon.People,
                    title = "No account connected yet",
                    description = "Connect your first Google Drive account — " +
                        "its existing files will appear in one storage.",
                    actionLabel = "Add Account",
                    onAction = onAddAccount,
                )
            }
        }
        items(accounts.chunked(2), key = { row -> row.joinToString("-") { it.name } }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { idx, account ->
                    val number = accounts.indexOf(account) + 1
                    AccountCard(account, number, Modifier.weight(1f), onRefresh)
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            GradientButton(
                "Add Account",
                Modifier.fillMaxWidth(),
                icon = SabIcon.Plus,
                trailing = if (accounts.size >= MAX_ACCOUNTS) "Limit reached" else "${accounts.size} connected",
                onClick = onAddAccount,
            )
        }
        if (accounts.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth(), radius = 50.dp, onClick = onBuildUnion) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (unionName == null) "Create One Storage"
                            else "Rebuild One Storage ($unionName)",
                            color = p.text, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        )
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Based on RSAF (GPL-3.0) · github.com/chenxiaolong/RSAF",
                    color = p.sub, fontSize = 11.sp, modifier = Modifier.weight(1f),
                )
                Text(
                    "Refresh", color = p.accent, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.pressScale(onRefresh).padding(6.dp),
                )
            }
        }
    }
}

private val accountColors = listOf(
    Color(0xFF8B6FF0), Color(0xFF5B8DEF), Color(0xFFE8A33D), Color(0xFFE15A7A),
    Color(0xFF2FBF9B), Color(0xFFDD76F4), Color(0xFF4CC3E8), Color(0xFFF07B4D),
)

@Composable
private fun AccountCard(
    account: AccountInfo, number: Int, modifier: Modifier, onRefresh: () -> Unit,
) {
    val p = sabPalette()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val usage = account.usage
    val fraction = if (usage?.total != null && usage.total > 0) {
        ((usage.used ?: 0).toFloat() / usage.total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val statusColor = if (account.healthy) p.green else p.red
    GlassCard(modifier, radius = 24.dp) {
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(accountColors[(number - 1) % accountColors.size]),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$number", color = Color.White, fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        account.name, color = p.text, fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            if (account.healthy) "Healthy" else "Sign-in needed",
                            color = statusColor, fontSize = 11.5.sp,
                        )
                    }
                }
                Box {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).pressScale { menu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        SabIconView(SabIcon.MoreVert, p.sub, size = 18.dp)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Refresh") },
                            onClick = { menu = false; onRefresh() },
                        )
                        DropdownMenuItem(
                            text = { Text("Advanced settings") },
                            onClick = {
                                menu = false
                                context.startActivity(
                                    Intent(context, SettingsActivity::class.java),
                                )
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "${formatBytes(usage?.used).removeSuffix(" GB")} / ${formatBytes(usage?.total)}",
                    color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${formatBytes(usage?.free)} free", color = p.sub, fontSize = 11.5.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (account.healthy) {
                GradientBar(fraction, Modifier.fillMaxWidth(), height = 6.dp)
            } else {
                Box(
                    Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                        .background(p.track),
                ) {
                    Box(
                        Modifier.fillMaxWidth(fraction.coerceAtLeast(0.04f)).height(6.dp)
                            .clip(RoundedCornerShape(50)).background(p.red),
                    )
                }
            }
        }
    }
}
