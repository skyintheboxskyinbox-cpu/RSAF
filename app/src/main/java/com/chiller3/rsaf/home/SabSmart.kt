/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive full search + cleanup review + memories. All answers come
 * from the on-device index (cached first, fresh scan progresses behind);
 * no AI API, no fake counts, delete always goes to Trash after review.
 */
package com.chiller3.rsaf.home

import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.rclone.RcloneRpc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = sabPalette()
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(Color(0xFFD9D2FF), Color(0xFFB7A6FF))),
                    )
                } else {
                    Modifier.background(p.glass).border(1.dp, p.rim, RoundedCornerShape(50))
                },
            )
            .pressScale(onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF2A2350) else p.text,
            fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}

@Composable
fun IndexFileRow(
    file: IndexFile,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val p = sabPalette()
    val (icon, color) = when (categoryOf(file)) {
        SabCategory.Photos -> SabIcon.Image to Color(0xFF5EB1FF)
        SabCategory.Videos -> SabIcon.Play to Color(0xFFFF7EB6)
        SabCategory.Audio -> SabIcon.Mic to Color(0xFF2FBF9B)
        SabCategory.Docs -> SabIcon.Doc to Color(0xFF9D7BFF)
        else -> SabIcon.Doc to Color(0xFF8FA3C8)
    }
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
                    listOf(
                        formatBytes(file.size), prettyDate(file.modTime),
                        file.accounts.firstOrNull() ?: "",
                    ).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = p.sub, fontSize = 12.5.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) trailing()
        }
    }
}

@Composable
fun SearchScreen(
    index: List<IndexFile>,
    scanning: Boolean,
    scanProgress: String?,
    accountNames: List<String>,
    hasAccounts: Boolean,
    onBack: () -> Unit,
    onOpen: (IndexFile) -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    var query by remember { mutableStateOf(SearchQuery()) }
    var recent by remember { mutableStateOf(recentSearches(context)) }
    val results = remember(index, query) { searchIndex(index, query) }
    val searching = query.text.isNotBlank() || query.category != null ||
        query.account != null || query.date != DateFilter.AnyTime ||
        query.size != SizeFilter.AnySize

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(SabIcon.Back, p.text, onBack, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    GradientHeading("", "Search", 30)
                    Text(
                        when {
                            !hasAccounts -> "Connect an account — then everything is searchable"
                            scanning -> scanProgress ?: "Searching ${accountNames.size} accounts…"
                            index.isEmpty() -> "No files indexed yet"
                            else -> "${index.size} files indexed · instant search"
                        },
                        color = p.sub, fontSize = 13.sp,
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = query.text,
                onValueChange = { query = query.copy(text = it) },
                placeholder = { Text("Search every file, in every account...") },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (query.text.isNotEmpty()) {
                        Text(
                            "Clear", color = p.accent, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.pressScale {
                                query = query.copy(text = "")
                            }.padding(8.dp),
                        )
                    }
                },
            )
        }
        if (scanning) {
            item {
                Column {
                    GradientBar(0.65f, Modifier.fillMaxWidth(), height = 7.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Showing saved results first — new files appear as the scan goes.",
                        color = p.sub, fontSize = 12.sp,
                    )
                }
            }
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                FilterChip("All", query.category == null) {
                    query = query.copy(category = null)
                }
                SabCategory.entries.forEach { category ->
                    FilterChip(category.label, query.category == category) {
                        query = query.copy(
                            category = if (query.category == category) null else category,
                        )
                    }
                }
            }
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                DateFilter.entries.forEach { date ->
                    FilterChip(date.label, query.date == date) {
                        query = query.copy(date = date)
                    }
                }
            }
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                SizeFilter.entries.forEach { size ->
                    FilterChip(size.label, query.size == size) {
                        query = query.copy(size = size)
                    }
                }
                if (accountNames.size > 1) {
                    accountNames.forEach { account ->
                        FilterChip(account, query.account == account) {
                            query = query.copy(
                                account = if (query.account == account) null else account,
                            )
                        }
                    }
                }
            }
        }
        if (!searching && recent.isNotEmpty()) {
            item {
                SectionTitle("Recent searches", trailing = "Clear all", onTrailing = {
                    clearRecentSearches(context)
                    recent = emptyList()
                })
            }
            itemsIndexed(recent, key = { _, r -> r }) { i, text ->
                Row(
                    Modifier.fillMaxWidth().appearIn(i)
                        .clip(RoundedCornerShape(20.dp)).background(p.glass)
                        .border(1.dp, p.rim, RoundedCornerShape(20.dp))
                        .pressScale { query = query.copy(text = text) }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SabIconView(SabIcon.Clock, p.sub, size = 18.dp)
                    Spacer(Modifier.width(11.dp))
                    Text(text, color = p.text, fontSize = 14.5.sp)
                }
            }
        }
        if (searching) {
            item {
                Text(
                    "${results.size} result${if (results.size == 1) "" else "s"}",
                    color = p.sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            if (results.isEmpty()) {
                item {
                    SabEmptyState(
                        icon = SabIcon.Search,
                        title = "Nothing found",
                        description = if (scanning) {
                            "Still scanning — results may appear in a moment. " +
                                "Try a shorter name or clear a filter."
                        } else {
                            "No file matches this search in any connected account. " +
                                "Try a shorter name or clear a filter."
                        },
                        actionLabel = "Clear search",
                        onAction = { query = SearchQuery() },
                    )
                }
            }
            itemsIndexed(results.take(200), key = { i, f -> "$i-${f.path}" }) { i, file ->
                Box(Modifier.appearIn(i)) {
                    IndexFileRow(file) {
                        rememberSearch(context, query.text)
                        recent = recentSearches(context)
                        onOpen(file)
                    }
                }
            }
            if (results.size > 200) {
                item {
                    Text(
                        "Showing the first 200 — add a word or filter to narrow down.",
                        color = p.sub, fontSize = 12.5.sp,
                    )
                }
            }
        } else if (hasAccounts && index.isNotEmpty()) {
            item { SectionTitle("Recently added") }
            itemsIndexed(index.take(20), key = { i, f -> "$i-${f.path}" }) { i, file ->
                Box(Modifier.appearIn(i)) {
                    IndexFileRow(file) { onOpen(file) }
                }
            }
        }
    }
}

@Composable
fun CleanupScreen(
    index: List<IndexFile>,
    unionName: String?,
    scanning: Boolean,
    onBack: () -> Unit,
    onOpen: (IndexFile) -> Unit,
    onChanged: () -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val groups = remember(index) { cleanupGroups(index) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirm by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val selectedFiles = index.filter { it.path in selected }
    val selectedBytes = selectedFiles.sumOf { it.size.coerceAtLeast(0) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassCircle(SabIcon.Back, p.text, onBack, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        GradientHeading("", "Cleanup", 30)
                        Text(
                            if (scanning) {
                                "Scanning — suggestions update as files are found"
                            } else {
                                "Review first. Nothing is deleted without you."
                            },
                            color = p.sub, fontSize = 13.sp,
                        )
                    }
                }
            }
            if (groups.isEmpty()) {
                item {
                    SabEmptyState(
                        icon = SabIcon.CheckCircle,
                        title = if (index.isEmpty()) "Nothing to review yet" else "All clean",
                        description = if (index.isEmpty()) {
                            "Connect an account and let the scan finish — " +
                                "duplicates and large old files will appear here."
                        } else {
                            "No duplicates or very large old files found " +
                                "in ${index.size} indexed files."
                        },
                    )
                }
            }
            groups.forEach { group ->
                item {
                    Column {
                        SectionTitle(group.title, trailing = "${group.files.size} files")
                        Spacer(Modifier.height(3.dp))
                        Text(group.detail, color = p.sub, fontSize = 12.5.sp)
                    }
                }
                itemsIndexed(
                    group.files.take(50),
                    key = { i, f -> "${group.title}-$i-${f.path}" },
                ) { i, file ->
                    val isSelected = file.path in selected
                    Box(Modifier.appearIn(i)) {
                        IndexFileRow(
                            file,
                            trailing = {
                                Box(
                                    Modifier.size(30.dp).clip(CircleShape)
                                        .background(
                                            if (isSelected) p.red else p.glass,
                                        )
                                        .border(1.dp, p.rim, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        SabIconView(SabIcon.Check, Color.White, size = 17.dp)
                                    }
                                }
                            },
                        ) {
                            selected = if (isSelected) {
                                selected - file.path
                            } else {
                                selected + file.path
                            }
                        }
                    }
                }
            }
        }
        if (selected.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(p.glassStrong)
                    .border(1.dp, p.rim, RoundedCornerShape(28.dp))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${selected.size} selected · ${formatBytes(selectedBytes)}",
                            color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "They move to Trash — not deleted forever.",
                            color = p.sub, fontSize = 12.5.sp,
                        )
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(p.red)
                            .pressScale { confirm = true }
                            .padding(horizontal = 20.dp, vertical = 13.dp),
                    ) {
                        Text(
                            "Move to Trash", color = Color.White,
                            fontWeight = FontWeight.Bold, fontSize = 14.5.sp,
                        )
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!working) confirm = false },
            containerColor = p.glassStrong,
            title = { Text("Move ${selected.size} files to Trash?", color = p.text) },
            text = {
                Text(
                    "This frees ${formatBytes(selectedBytes)} after Trash empties. " +
                        "Files stay restorable from Drive Trash for 30 days. " +
                        "If a file exists in multiple accounts, every copy moves.",
                    color = p.sub,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !working && unionName != null,
                    onClick = {
                        working = true
                        scope.launch {
                            var done = 0
                            var failed = 0
                            for (file in selectedFiles) {
                                try {
                                    withContext(Dispatchers.IO) {
                                        RcloneRpc.deleteFile(unionName!!, file.path)
                                    }
                                    journal(context, "delete-trash", file.path, "done")
                                    done++
                                } catch (e: Exception) {
                                    failed++
                                }
                            }
                            working = false
                            confirm = false
                            selected = emptySet()
                            Toast.makeText(
                                context,
                                "Moved $done to Trash" +
                                    if (failed > 0) " · $failed failed" else "",
                                Toast.LENGTH_LONG,
                            ).show()
                            onChanged()
                        }
                    },
                ) { Text(if (working) "Moving…" else "Move to Trash", color = p.red) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun MemoriesScreen(
    index: List<IndexFile>,
    unionName: String?,
    onBack: () -> Unit,
    onOpen: (IndexFile, List<IndexFile>) -> Unit,
    onTopSearch: () -> Unit,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    bellDot: Boolean,
) {
    val p = sabPalette()
    val memories = remember(index) { memoriesOnThisDay(index) }
    val media = remember(index) {
        index.filter {
            categoryOf(it) == SabCategory.Photos || categoryOf(it) == SabCategory.Videos
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item { TopBar(onTopSearch, onBell, onAvatar, bellDot) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(SabIcon.Back, p.text, onBack, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    GradientHeading("", "Memories", 30)
                    Text(
                        "On this day, in earlier years",
                        color = p.sub, fontSize = 13.sp,
                    )
                }
            }
        }
        if (memories.isEmpty()) {
            item {
                SabEmptyState(
                    icon = SabIcon.Calendar,
                    title = "No memories for today",
                    description = if (media.isEmpty()) {
                        "When your photos and videos are indexed, " +
                            "ones from this day in earlier years will appear here."
                    } else {
                        "None of your ${media.size} photos and videos were taken " +
                            "on this day in an earlier year. Check back tomorrow."
                    },
                )
            }
            if (media.isNotEmpty()) {
                item { SectionTitle("Your oldest photos & videos") }
                itemsIndexed(
                    media.sortedBy { it.modTime }.take(20),
                    key = { i, f -> "$i-${f.path}" },
                ) { i, file ->
                    Box(Modifier.appearIn(i)) {
                        IndexFileRow(file) { onOpen(file, media) }
                    }
                }
            }
        } else {
            item {
                Text(
                    "${memories.size} from this day",
                    color = p.sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            itemsIndexed(memories, key = { i, f -> "$i-${f.path}" }) { i, file ->
                Box(Modifier.appearIn(i)) {
                    IndexFileRow(file) { onOpen(file, memories) }
                }
            }
        }
    }
}
