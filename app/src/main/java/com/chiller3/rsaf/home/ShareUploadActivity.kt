/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive share-sheet target: other apps can Share -> SabDrive and the file
 * uploads into the union (most-free account routing). No union yet = honest
 * message + open app, nothing is silently dropped.
 */
package com.chiller3.rsaf.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiller3.rsaf.BaseActivity
import com.chiller3.rsaf.rclone.RcloneRpc
import com.chiller3.rsaf.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ShareUploadActivity : BaseActivity() {
    private var sharedUris: List<Uri> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedUris = extractUris(intent)
    }

    private fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                uris ?: emptyList()
            }
            else -> emptyList()
        }
    }

    @Composable
    override fun ActivityContent() {
        AppTheme {
            ShareUploadScreen(sharedUris, onDone = { finish() })
        }
    }
}

@Composable
private fun ShareUploadScreen(uris: List<Uri>, onDone: () -> Unit) {
    val context = LocalContext.current
    val p = sabPalette()
    var status by remember { mutableStateOf("Taiyaar kar raha hu…") }
    var detail by remember { mutableStateOf("") }
    var finished by remember { mutableStateOf(false) }
    var needsSetup by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (uris.isEmpty()) {
            status = "Koi file nahi mili"
            detail = "Share me file nahi aayi. Dobara try karo."
            finished = true
            return@LaunchedEffect
        }
        val union = withContext(Dispatchers.IO) {
            runCatching {
                RcloneRpc.remoteConfigsRaw.entries
                    .firstOrNull { it.value["type"] == "union" }?.key
            }.getOrNull()
        }
        if (union == null) {
            status = "Pehle ek storage banao"
            detail = "SabDrive me Google account jod ke ek storage banao, " +
                "phir Share se seedha upload hoga."
            needsSetup = true
            finished = true
            return@LaunchedEffect
        }
        var done = 0
        var failed = 0
        for (uri in uris) {
            try {
                val picked = withContext(Dispatchers.IO) { queryPickedFile(context, uri) }
                status = "Upload ho raha hai: ${picked.name}"
                detail = "${done + failed + 1} / ${uris.size} file"
                withContext(Dispatchers.IO) {
                    uploadUriToUnion(
                        context, union, "", uri, picked,
                        isPaused = { false },
                        isCancelled = { false },
                        onProgress = { copied ->
                            detail = "${formatBytes(copied)} / ${formatBytes(picked.size)}"
                        },
                    )
                }
                journal(context, "upload-share", picked.name, "done")
                done++
            } catch (e: Exception) {
                journal(context, "upload-share", uri.toString(), "failed")
                failed++
                detail = "Fail: ${e.message}"
            }
        }
        status = when {
            failed == 0 -> "Upload ho gaya"
            done == 0 -> "Upload fail"
            else -> "$done ho gaya, $failed fail"
        }
        if (failed == 0) detail = "$done file ek storage me chali gayi."
        finished = true
    }

    SabBackground {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    SabLogo(size = 54.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        status, color = p.text, fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(detail, color = p.sub, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(20.dp))
                    if (finished) {
                        if (needsSetup) {
                            GradientButton("SabDrive kholo", Modifier.fillMaxWidth()) {
                                context.startActivity(
                                    Intent(context, HomeActivity::class.java),
                                )
                                onDone()
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        GradientButton("Band karo", Modifier.fillMaxWidth()) { onDone() }
                    } else {
                        GradientBar(0.35f, Modifier.fillMaxWidth(), height = 9.dp)
                    }
                }
            }
        }
    }
}
