/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive Day-1 home UI, built on RSAF (GPL-3.0). Engine untouched.
 */
package com.chiller3.rsaf.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.BaseActivity
import com.chiller3.rsaf.BuildConfig
import com.chiller3.rsaf.rclone.KeepAliveService
import com.chiller3.rsaf.rclone.RcloneRpc
import com.chiller3.rsaf.settings.SettingsActivity
import com.chiller3.rsaf.ui.theme.AppTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val UNION_NAME = "sabdrive"

// ---- Foundations for Week-1 (index / journal / quota history). Schema first, features later. ----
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

private val segmentColors = listOf(
    Color(0xFF2E7D6B), Color(0xFFF2A93B), Color(0xFF4C7DD9), Color(0xFFE15A97),
    Color(0xFF7A5FD0), Color(0xFF38A3A5), Color(0xFFD96C4C), Color(0xFF6FA84C),
    Color(0xFF9AA3AD),
)

fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0) return "?"
    val gb = bytes / 1_000_000_000.0
    if (gb >= 1) return String.format("%.1f GB", gb)
    val mb = bytes / 1_000_000.0
    if (mb >= 1) return String.format("%.0f MB", mb)
    return "${bytes / 1000} KB"
}

private fun journal(context: Context, type: String, path: String, state: String) {
    val prefs = context.getSharedPreferences("sabdrive_journal", Context.MODE_PRIVATE)
    val old = prefs.getString("entries", "") ?: ""
    val line = "${System.currentTimeMillis()}|$type|$path|$state"
    prefs.edit().putString("entries", (line + "\n" + old).lines().take(200).joinToString("\n")).apply()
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
        AppTheme { SabDriveApp() }
    }
}

@Composable
fun SabDriveApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var accounts by remember { mutableStateOf<List<AccountInfo>>(emptyList()) }
    var unionName by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val hazeState = rememberHazeState()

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
        } catch (e: Exception) {
            message = "Account padhne me dikkat: ${e.message}"
        }
        loading = false
    }

    fun buildUnion() {
        val members = accounts.filter { it.healthy }.map { it.name }
        if (members.size < 2) {
            message = "Pehle kam se kam 2 Drive account jodo bhai"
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
                message = "Ek storage ban gaya — ${members.size} account jud gaye"
                reload++
            } catch (e: Exception) {
                message = "Ek storage nahi bana: ${e.message}"
            }
        }
    }

    Scaffold(
        bottomBar = {
            val barScale by animateFloatAsState(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 300f),
                label = "bar",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .hazeGlass(
                        input = HazeInput.Sources(hazeState),
                        style = GlassStyle.regular.then {
                            tint(Color.White.copy(alpha = 0.16f))
                            shape(RoundedCornerShape(28.dp))
                        },
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("Home", "Files", "Accounts").forEachIndexed { i, label ->
                    val selected = tab == i
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else Color.Transparent,
                            )
                            .clickable { tab = i }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            label,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .hazeSource(hazeState),
        ) {
            AnimatedContent(targetState = tab, label = "tab") { current ->
                when (current) {
                    0 -> HomeTab(accounts, unionName, loading, message,
                        onAccounts = { tab = 2 }, onFiles = { tab = 1 },
                        onBuildUnion = { buildUnion() }, onRefresh = { reload++ })
                    1 -> FilesTab(unionName)
                    else -> AccountsTab(accounts, unionName, loading,
                        onBuildUnion = { buildUnion() }, onRefresh = { reload++ })
                }
            }
        }
    }
}

@Composable
private fun HomeTab(
    accounts: List<AccountInfo>,
    unionName: String?,
    loading: Boolean,
    message: String?,
    onAccounts: () -> Unit,
    onFiles: () -> Unit,
    onBuildUnion: () -> Unit,
    onRefresh: () -> Unit,
) {
    val total = accounts.sumOf { it.usage?.total ?: 0 }
    val used = accounts.sumOf { it.usage?.used ?: 0 }
    val free = accounts.sumOf { it.usage?.free ?: 0 }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        item {
            Text("Mera Storage", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    loading -> "Account dekh raha hu…"
                    accounts.isEmpty() -> "Abhi koi Drive account nahi juda"
                    unionName != null -> "${accounts.size} account • ek storage taiyaar"
                    else -> "${accounts.size} account jude hain • ek storage banana baki hai"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StorageRing(accounts, total, used, free, onAccounts)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.take(8).forEachIndexed { i, a ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(10.dp).clip(CircleShape)
                                        .background(segmentColors[i % segmentColors.size]),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(a.name, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        if (accounts.size > 8) {
                            Text("Baaki ${accounts.size - 8}", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (message != null) {
            item { Text(message, color = MaterialTheme.colorScheme.primary) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onFiles, modifier = Modifier.weight(1f)) { Text("Files kholo") }
                OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                    Text("Refresh")
                }
            }
        }
        if (unionName == null && accounts.size >= 2) {
            item {
                Button(onClick = onBuildUnion, modifier = Modifier.fillMaxWidth()) {
                    Text("Ek Storage Banao — saare account jodo")
                }
            }
        }
        item {
            Text("Categories", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Photos", "Videos", "Docs", "Badi Files").forEach { label ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).clickable { onFiles() },
                    ) {
                        Text(label, modifier = Modifier.padding(14.dp), fontSize = 13.sp)
                    }
                }
            }
            Text(
                "Category search agle update me index ke saath tez hoga.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StorageRing(
    accounts: List<AccountInfo>,
    total: Long,
    used: Long,
    free: Long,
    onTap: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (total > 0) used.toFloat() / total.toFloat() else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 120f),
        label = "ring",
    )
    Box(
        modifier = Modifier.size(230.dp).clickable { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 26.dp.toPx()
            val inset = stroke / 2 + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = Color.Gray.copy(alpha = 0.18f), startAngle = -90f, sweepAngle = 360f,
                useCenter = false, topLeft = topLeft, size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // Big accounts coloured, rest grouped as one segment.
            val sorted = accounts.sortedByDescending { it.usage?.used ?: 0 }
            val segments = mutableListOf<Pair<String, Long>>()
            sorted.take(8).forEach { segments.add(it.name to (it.usage?.used ?: 0)) }
            val rest = sorted.drop(8).sumOf { it.usage?.used ?: 0 }
            if (rest > 0) segments.add("Baaki" to rest)
            var start = -90f
            val denom = if (total > 0) total.toFloat() else 1f
            val actual = if (total > 0) used.toFloat() / total.toFloat() else 0f
            val scale = if (actual > 0f) progress / actual else 0f
            segments.forEachIndexed { i, (_, segUsed) ->
                val sweep = 360f * (segUsed.toFloat() / denom) * scale
                if (sweep > 0.5f) {
                    drawArc(
                        color = segmentColors[i % segmentColors.size],
                        startAngle = start, sweepAngle = sweep.coerceAtMost(360f),
                        useCenter = false, topLeft = topLeft, size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatBytes(free), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("khali hai", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${formatBytes(used)} / ${formatBytes(total)} bhara",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AccountsTab(
    accounts: List<AccountInfo>,
    unionName: String?,
    loading: Boolean,
    onBuildUnion: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        item {
            Text("Mere Accounts", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(
                "${accounts.size} / 50 account • " +
                    if (unionName != null) "ek storage: $unionName" else "ek storage abhi nahi bana",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loading) item { CircularProgressIndicator() }
        if (accounts.isEmpty() && !loading) {
            item {
                Text("Pehla Drive account jodo. Advanced screen me Add remote → Drive chuno, " +
                    "apna Google login setup karo, Allow dabao.")
            }
        }
        items(accounts, key = { it.name }) { a ->
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(12.dp).clip(CircleShape).background(
                                if (a.healthy) Color(0xFF2E9E5B) else Color(0xFFD64545),
                            ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(a.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            if (a.healthy) formatBytes(a.usage?.free) + " khali" else "dikkat hai",
                            fontSize = 13.sp,
                        )
                    }
                    if (a.healthy && (a.usage?.total ?: 0) > 0) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = {
                                ((a.usage?.used ?: 0).toFloat() /
                                    (a.usage?.total ?: 1).toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Text(
                            "${formatBytes(a.usage?.used)} / ${formatBytes(a.usage?.total)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!a.healthy) {
                        Text(
                            "Ye account abhi jawab nahi de raha. Baaki pool chalega; " +
                                "ise Advanced me check karo.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    context.startActivity(Intent(context, SettingsActivity::class.java))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Account Jodo / Advanced") }
        }
        if (accounts.size >= 2) {
            item {
                OutlinedButton(onClick = onBuildUnion, modifier = Modifier.fillMaxWidth()) {
                    Text(if (unionName == null) "Ek Storage Banao" else "Ek Storage dobara banao")
                }
            }
        }
        item {
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Text("Refresh")
            }
        }
        item {
            Text(
                "Based on RSAF (GPL-3.0) • github.com/chenxiaolong/RSAF",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FilesTab(unionName: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<RcloneRpc.RemoteFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<RcloneRpc.RemoteFile?>(null) }
    var renameTarget by remember { mutableStateOf<RcloneRpc.RemoteFile?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(unionName, path, reload) {
        if (unionName == null) return@LaunchedEffect
        loading = true
        error = null
        try {
            files = withContext(Dispatchers.IO) { RcloneRpc.listFiles(unionName, path) }
        } catch (e: Exception) {
            error = "Files nahi khuli: ${e.message}"
            files = emptyList()
        }
        loading = false
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null || unionName == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    var display = "file"
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) display = c.getString(idx) ?: display
                    }
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val parentId = if (path.isEmpty()) "$unionName:" else "$unionName:$path"
                    val parentUri = DocumentsContract.buildDocumentUri(
                        BuildConfig.DOCUMENTS_AUTHORITY, parentId,
                    )
                    val created = DocumentsContract.createDocument(
                        context.contentResolver, parentUri, mime, display,
                    ) ?: throw IllegalStateException("File nahi bani")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        context.contentResolver.openOutputStream(created)?.use { output ->
                            input.copyTo(output)
                        }
                    }
                    display
                }
                journal(context, "upload", name, "done")
                Toast.makeText(context, "Upload ho gaya: $name", Toast.LENGTH_LONG).show()
                reload++
            } catch (e: Exception) {
                journal(context, "upload", uri.toString(), "failed")
                Toast.makeText(context, "Upload fail: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("Saari Files", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        if (unionName == null) {
            Text("Pehle Accounts me 2 Drive jod ke Ek Storage Banao, phir yahan saari files dikhengi.")
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (path.isNotEmpty()) {
                TextButton(onClick = {
                    path = path.substringBeforeLast('/', "")
                }) { Text("← Peeche") }
            }
            Text(
                if (path.isEmpty()) "Ek Storage" else path,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }) {
                Text("+ Upload")
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Is folder me dhundho") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))
        if (loading) CircularProgressIndicator()
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        val shown = files.filter { it.name.contains(query, ignoreCase = true) }
        if (!loading && shown.isEmpty() && error == null) {
            Text("Yahan kuch nahi hai. Upload karke pehli file daalo.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.path }) { file ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (file.isDir) {
                            path = file.path
                        } else {
                            try {
                                val uri = DocumentsContract.buildDocumentUri(
                                    BuildConfig.DOCUMENTS_AUTHORITY,
                                    "$unionName:${file.path}",
                                )
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(
                                            uri,
                                            file.mimeType.ifEmpty { "*/*" },
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                )
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context, "File khul nahi payi: ${e.message}",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Text(if (file.isDir) "F" else file.name.substringAfterLast('.', "?").take(3).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            Text(
                                if (file.isDir) "Folder" else formatBytes(file.size),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!file.isDir) {
                            TextButton(onClick = { renameTarget = file }) { Text("Naam") }
                            TextButton(onClick = { deleteTarget = file }) { Text("Delete") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    deleteTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Trash me bhejein?") },
            text = {
                Text(
                    "\"${file.name}\" Trash me jayegi, hamesha ke liye nahi udegi. " +
                        "Agar ye file kai account me hai to saari copy Trash me jayengi.",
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
                            Toast.makeText(context, "Trash me gaya", Toast.LENGTH_SHORT).show()
                            reload++
                        } catch (e: Exception) {
                            Toast.makeText(
                                context, "Delete fail: ${e.message}", Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }) { Text("Trash me bhejo") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Ruko") }
            },
        )
    }

    renameTarget?.let { file ->
        var newName by remember(file.path) { mutableStateOf(file.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Naam badlo") },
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
                    renameTarget = null
                    if (target.isEmpty() || target == file.name) return@TextButton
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
                                context, "Naam nahi badla: ${e.message}", Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }) { Text("Badlo") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Ruko") }
            },
        )
    }
}
