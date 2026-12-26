/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive upload: copies a picked/shared file into the union remote via the
 * RSAF SAF DocumentsProvider, so rclone routes it to the most-free account
 * (union create_policy=mfs). Real byte progress, pause and cancel.
 */
package com.chiller3.rsaf.home

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.chiller3.rsaf.BuildConfig
import kotlinx.coroutines.delay

data class PickedFile(val name: String, val size: Long, val mime: String)

fun queryPickedFile(context: Context, uri: Uri): PickedFile {
    var name = "file"
    var size = -1L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (ni >= 0) name = c.getString(ni) ?: name
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
        }
    }
    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
    return PickedFile(name, size, mime)
}

class UploadCancelled : Exception("cancelled")

/**
 * Upload [uri] into [unionName]:[path]. Returns display name.
 * [onProgress] gets bytes copied so far. Throws [UploadCancelled] on cancel
 * (partial document is deleted best-effort).
 */
suspend fun uploadUriToUnion(
    context: Context,
    unionName: String,
    path: String,
    uri: Uri,
    picked: PickedFile,
    isPaused: () -> Boolean,
    isCancelled: () -> Boolean,
    onProgress: (Long) -> Unit,
): String {
    val parentId = if (path.isEmpty()) "$unionName:" else "$unionName:$path"
    val parentUri = DocumentsContract.buildDocumentUri(
        BuildConfig.DOCUMENTS_AUTHORITY, parentId,
    )
    val created = DocumentsContract.createDocument(
        context.contentResolver, parentUri, picked.mime, picked.name,
    ) ?: throw IllegalStateException("Could not create file")
    try {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open file")
        val output = context.contentResolver.openOutputStream(created)
            ?: throw IllegalStateException("Upload did not start")
        input.use { ins ->
            output.use { outs ->
                val buffer = ByteArray(256 * 1024)
                var copied = 0L
                while (true) {
                    if (isCancelled()) throw UploadCancelled()
                    while (isPaused() && !isCancelled()) delay(200)
                    if (isCancelled()) throw UploadCancelled()
                    val read = ins.read(buffer)
                    if (read < 0) break
                    outs.write(buffer, 0, read)
                    copied += read
                    onProgress(copied)
                }
                outs.flush()
            }
        }
    } catch (e: Exception) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, created) }
        throw e
    }
    return picked.name
}
