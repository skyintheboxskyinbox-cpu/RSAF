/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive local index + pure search/cleanup/memories/share-timer logic.
 * The index is built on-device by scanning each connected account once
 * (recursive listing), cached to a private file, then search/categories/
 * cleanup/memories answer instantly from cache while a fresh scan
 * progresses in the background. No AI API, nothing leaves the phone.
 * Pure functions (no Android types) are unit-tested in ScreenshotTest.
 */
package com.chiller3.rsaf.home

import android.content.Context
import com.chiller3.rsaf.rclone.RcloneRpc
import java.io.File
import java.time.LocalDate

/** One file in one storage, with every account that holds a copy. */
data class IndexFile(
    val path: String,
    val name: String,
    val size: Long,
    val mime: String,
    val modTime: String,
    val accounts: List<String>,
) {
    fun toRemoteFile() = RcloneRpc.RemoteFile(path, name, size, mime, modTime, false)
}

enum class SabCategory(val label: String) {
    Photos("Photos"), Videos("Videos"), Docs("Docs"), Audio("Audio"), Large("Large Files"),
}

private fun extOf(name: String) = name.lowercase().substringAfterLast('.', "")

fun categoryOf(f: IndexFile): SabCategory? = when {
    f.mime.startsWith("image/") || extOf(f.name) in
        setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp") -> SabCategory.Photos
    f.mime.startsWith("video/") || extOf(f.name) in
        setOf("mp4", "mkv", "mov", "avi", "webm", "3gp") -> SabCategory.Videos
    f.mime.startsWith("audio/") || extOf(f.name) in
        setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac") -> SabCategory.Audio
    f.mime == "application/pdf" || f.mime.startsWith("text/") || extOf(f.name) in
        setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv") ->
        SabCategory.Docs
    else -> null
}

const val LARGE_FILE_BYTES = 100_000_000L

fun inCategory(f: IndexFile, category: SabCategory): Boolean =
    if (category == SabCategory.Large) f.size >= LARGE_FILE_BYTES
    else categoryOf(f) == category

/** Merge per-account listings into one-storage files (same path = one file). */
fun mergeIndex(perAccount: Map<String, List<RcloneRpc.RemoteFile>>): List<IndexFile> {
    val byPath = LinkedHashMap<String, IndexFile>()
    for ((account, files) in perAccount) {
        for (f in files) {
            if (f.isDir || f.path.isEmpty()) continue
            val existing = byPath[f.path]
            byPath[f.path] = if (existing == null) {
                IndexFile(f.path, f.name, f.size, f.mimeType, f.modTime, listOf(account))
            } else {
                existing.copy(accounts = (existing.accounts + account).distinct())
            }
        }
    }
    return byPath.values.sortedByDescending { it.modTime }
}

// ---------------- Full search (pure) ----------------

enum class DateFilter(val label: String, val days: Long) {
    AnyTime("Any time", -1), Today("Today", 1), Week("This week", 7),
    Month("This month", 31), Year("This year", 366),
}

enum class SizeFilter(val label: String, val minBytes: Long) {
    AnySize("Any size", 0), Over10Mb("Over 10 MB", 10_000_000),
    Over100Mb("Over 100 MB", 100_000_000), Over1Gb("Over 1 GB", 1_000_000_000),
}

data class SearchQuery(
    val text: String = "",
    val category: SabCategory? = null,
    val account: String? = null,
    val date: DateFilter = DateFilter.AnyTime,
    val size: SizeFilter = SizeFilter.AnySize,
)

fun searchIndex(
    index: List<IndexFile>,
    query: SearchQuery,
    today: LocalDate = LocalDate.now(),
): List<IndexFile> {
    val needle = query.text.trim().lowercase()
    val tokens = needle.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val cutoff = if (query.date.days > 0) {
        today.minusDays(query.date.days - 1).toString()
    } else {
        null
    }
    return index.filter { f ->
        val haystack = (f.name + " " + f.path).lowercase()
        (tokens.isEmpty() || tokens.all { it in haystack }) &&
            (query.category == null || inCategory(f, query.category)) &&
            (query.account == null || query.account in f.accounts) &&
            (cutoff == null || f.modTime.take(10) >= cutoff) &&
            f.size >= query.size.minBytes
    }.sortedWith(
        compareByDescending<IndexFile> {
            needle.isNotEmpty() && it.name.lowercase().startsWith(needle)
        }.thenByDescending { it.modTime },
    )
}

// ---------------- Cleanup review (pure) ----------------

data class CleanupGroup(val title: String, val detail: String, val files: List<IndexFile>)

/**
 * Review-only suggestions: exact duplicates (same name+size in more than
 * one place), very large files, and old large files. Nothing is deleted
 * here; the UI asks Alex to pick, then moves picks to Trash.
 */
fun cleanupGroups(index: List<IndexFile>, today: LocalDate = LocalDate.now()): List<CleanupGroup> {
    val groups = mutableListOf<CleanupGroup>()
    val dupes = index.groupBy { it.name.lowercase() to it.size }
        .values.filter { it.size > 1 && it.first().size > 0 }
        .flatten().distinctBy { it.path }
        .sortedByDescending { it.size }
    if (dupes.isNotEmpty()) {
        groups += CleanupGroup(
            "Possible duplicates",
            "Same name and size in more than one place. Keep one, review the rest.",
            dupes,
        )
    }
    val large = index.filter { it.size >= 500_000_000L }.sortedByDescending { it.size }
    if (large.isNotEmpty()) {
        groups += CleanupGroup(
            "Very large files",
            "Each file is 500 MB or more. Deleting one frees the most space.",
            large,
        )
    }
    val oldCutoff = today.minusYears(1).toString()
    val oldLarge = index.filter {
        it.size >= LARGE_FILE_BYTES && it.modTime.take(10) < oldCutoff
    }.sortedBy { it.modTime }
    if (oldLarge.isNotEmpty()) {
        groups += CleanupGroup(
            "Old large files",
            "Over 100 MB and untouched for more than a year.",
            oldLarge,
        )
    }
    return groups
}

// ---------------- Memories (pure) ----------------

/** Photos/videos from this day in earlier years (on-this-day). */
fun memoriesOnThisDay(
    index: List<IndexFile>,
    today: LocalDate = LocalDate.now(),
): List<IndexFile> {
    val monthDay = today.toString().substring(5) // MM-DD
    return index.filter { f ->
        (categoryOf(f) == SabCategory.Photos || categoryOf(f) == SabCategory.Videos) &&
            f.modTime.length >= 10 &&
            f.modTime.substring(5, 10) == monthDay &&
            f.modTime.take(4) < today.year.toString()
    }.sortedByDescending { it.modTime }
}

// ---------------- Share-timer logic (pure) ----------------

data class ShareRecord(
    val path: String,
    val name: String,
    val account: String,
    val url: String,
    val createdAt: Long,
    val expiresAt: Long, // 0 = no timer
    val closed: Boolean = false,
)

fun shareExpiry(createdAt: Long, timerHours: Long): Long =
    if (timerHours <= 0) 0 else createdAt + timerHours * 3_600_000L

fun shareExpired(record: ShareRecord, now: Long): Boolean =
    !record.closed && record.expiresAt > 0 && now >= record.expiresAt

fun shareCountdown(record: ShareRecord, now: Long): String {
    if (record.closed) return "Closed"
    if (record.expiresAt <= 0) return "No timer"
    val left = record.expiresAt - now
    if (left <= 0) return "Timer finished"
    val hours = left / 3_600_000L
    return when {
        hours >= 24 -> "${hours / 24} day${if (hours / 24 == 1L) "" else "s"} left"
        hours >= 1 -> "$hours hour${if (hours == 1L) "" else "s"} left"
        else -> "${(left / 60_000L).coerceAtLeast(1)} min left"
    }
}

// ---------------- Cache + prefs (Android side) ----------------

private const val INDEX_FILE = "sabdrive_index.tsv"
private const val INDEX_META = "sabdrive_index"

fun saveIndexCache(context: Context, index: List<IndexFile>) {
    runCatching {
        val text = index.joinToString("\n") { f ->
            listOf(
                f.path, f.name, f.size.toString(), f.mime, f.modTime,
                f.accounts.joinToString(","),
            ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
        }
        File(context.filesDir, INDEX_FILE).writeText(text)
        context.getSharedPreferences(INDEX_META, Context.MODE_PRIVATE).edit()
            .putLong("scannedAt", System.currentTimeMillis())
            .putInt("count", index.size)
            .apply()
    }
}

fun loadIndexCache(context: Context): Pair<List<IndexFile>, Long> {
    val scannedAt = context.getSharedPreferences(INDEX_META, Context.MODE_PRIVATE)
        .getLong("scannedAt", 0L)
    val file = File(context.filesDir, INDEX_FILE)
    if (!file.exists()) return emptyList<IndexFile>() to 0L
    val index = runCatching {
        file.readLines().mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size < 6) {
                null
            } else {
                IndexFile(
                    path = parts[0], name = parts[1],
                    size = parts[2].toLongOrNull() ?: -1,
                    mime = parts[3], modTime = parts[4],
                    accounts = parts[5].split(",").filter { it.isNotEmpty() },
                )
            }
        }
    }.getOrDefault(emptyList())
    return index to scannedAt
}

fun recentSearches(context: Context): List<String> =
    (context.getSharedPreferences("sabdrive_search", Context.MODE_PRIVATE)
        .getString("recent", "") ?: "").lines().filter { it.isNotBlank() }

fun rememberSearch(context: Context, text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val updated = (listOf(clean) + recentSearches(context).filter { it != clean }).take(8)
    context.getSharedPreferences("sabdrive_search", Context.MODE_PRIVATE).edit()
        .putString("recent", updated.joinToString("\n")).apply()
}

fun clearRecentSearches(context: Context) {
    context.getSharedPreferences("sabdrive_search", Context.MODE_PRIVATE).edit()
        .remove("recent").apply()
}

// Video/audio resume positions, keyed by union path.
fun saveResumePosition(context: Context, path: String, positionMs: Long, durationMs: Long) {
    val prefs = context.getSharedPreferences("sabdrive_resume", Context.MODE_PRIVATE)
    // Finished (or barely started) = start fresh next time.
    if (positionMs < 5_000 || (durationMs > 0 && positionMs >= durationMs - 5_000)) {
        prefs.edit().remove(path).apply()
    } else {
        prefs.edit().putLong(path, positionMs).apply()
    }
}

fun resumePosition(context: Context, path: String): Long =
    context.getSharedPreferences("sabdrive_resume", Context.MODE_PRIVATE)
        .getLong(path, 0L)

fun shareRecords(context: Context): List<ShareRecord> {
    val raw = context.getSharedPreferences("sabdrive_shares", Context.MODE_PRIVATE)
        .getString("records", "") ?: ""
    return raw.lines().mapNotNull { line ->
        val p = line.split("\t")
        if (p.size < 7) {
            null
        } else {
            ShareRecord(
                path = p[0], name = p[1], account = p[2], url = p[3],
                createdAt = p[4].toLongOrNull() ?: 0,
                expiresAt = p[5].toLongOrNull() ?: 0,
                closed = p[6] == "1",
            )
        }
    }
}

fun saveShareRecords(context: Context, records: List<ShareRecord>) {
    val text = records.joinToString("\n") { r ->
        listOf(
            r.path, r.name, r.account, r.url,
            r.createdAt.toString(), r.expiresAt.toString(),
            if (r.closed) "1" else "0",
        ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
    }
    context.getSharedPreferences("sabdrive_shares", Context.MODE_PRIVATE).edit()
        .putString("records", text).apply()
}
