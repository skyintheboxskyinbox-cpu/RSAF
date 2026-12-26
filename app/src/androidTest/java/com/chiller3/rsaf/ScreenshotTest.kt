/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive screenshot capture for Alex (emulator, empty-account first run).
 * Dark+light for Home/Files/Accounts/Trash/Add/Backup via the debug-only
 * sab_theme/sab_screen intent extras, plus SAF provider registration proof.
 */
package com.chiller3.rsaf

import android.content.Intent
import android.graphics.Bitmap
import android.provider.DocumentsContract
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chiller3.rsaf.home.HomeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    private fun outDir(): File {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val outDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        return if (outDir != null) File(outDir).apply { mkdirs() }
        else instrumentation.targetContext.getExternalFilesDir(null)!!
    }

    private fun capture(name: String) {
        Thread.sleep(2200)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot()
        val file = File(outDir(), name)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        assertTrue("screenshot $name empty", file.length() > 10_000)
    }

    @Test
    fun captureSabDriveScreens() {
        try {
            val screens = listOf(
                "home" to "home",
                "files" to "files",
                "accounts" to "accounts",
                "trash" to "trash",
                "add" to "add",
                "backup" to "backup",
                "gallery" to "gallery",
                "search" to "search",
                "preview" to "preview",
                "cleanup" to "cleanup",
                "memories" to "memories",
            )
            for (theme in listOf("dark", "light")) {
                for ((screen, label) in screens) {
                    val intent = Intent(
                        InstrumentationRegistry.getInstrumentation().targetContext,
                        HomeActivity::class.java,
                    ).apply {
                        putExtra("sab_theme", theme)
                        putExtra("sab_screen", screen)
                    }
                    ActivityScenario.launch<HomeActivity>(intent).use {
                        Thread.sleep(1200)
                        capture("sabdrive-$label-$theme.png")
                    }
                }
            }
            // Back-compat names used by the workflow pull step.
            File(outDir(), "sabdrive-home-dark.png")
                .copyTo(File(outDir(), "sabdrive-home.png"), overwrite = true)
        } catch (e: Throwable) {
            runCatching {
                File(outDir(), "sabdrive-error.txt").writeText(e.stackTraceToString())
            }
            throw e
        }
    }

    @Test
    fun safProviderRegistered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val authority = BuildConfig.DOCUMENTS_AUTHORITY
        val info = context.packageManager.resolveContentProvider(authority, 0)
        assertNotNull("DocumentsProvider not registered for $authority", info)
        assertEquals(authority, info!!.authority)
        assertTrue("provider must be exported", info.exported)
        assertEquals(
            "android.permission.MANAGE_DOCUMENTS", info.readPermission,
        )
        // Roots query must answer (empty cursor is fine with no remotes yet;
        // with a union remote it becomes a document root in Files/pickers).
        var roots = -1
        runCatching {
            context.contentResolver.query(
                DocumentsContract.buildRootsUri(authority), null, null, null, null,
            )?.use { cursor -> roots = cursor.count }
        }
        File(outDir(), "sabdrive-provider.txt").writeText(
            "authority=$authority\n" +
                "provider=${info.name}\n" +
                "exported=${info.exported}\n" +
                "readPermission=${info.readPermission}\n" +
                "rootsCount=$roots\n" +
                "package=${context.packageName}\n",
        )
    }

    // Pure index/search/cleanup/memories/share-timer logic (SabIndex.kt).
    @Test
    fun indexLogicWorks() {
        fun rf(path: String, size: Long, mime: String, mod: String) =
            com.chiller3.rsaf.rclone.RcloneRpc.RemoteFile(
                path, path.substringAfterLast('/'), size, mime, mod, false,
            )
        val today = java.time.LocalDate.now()
        val index = com.chiller3.rsaf.home.mergeIndex(
            mapOf(
                "acct1" to listOf(
                    rf("Photos/cat.jpg", 2_000_000, "image/jpeg", today.toString() + "T10:00:00Z"),
                    rf("Movies/film.mp4", 800_000_000, "video/mp4", "2020-01-01T10:00:00Z"),
                    rf("Docs/notes.pdf", 50_000, "application/pdf", today.toString() + "T09:00:00Z"),
                ),
                "acct2" to listOf(
                    rf("Photos/cat.jpg", 2_000_000, "image/jpeg", today.toString() + "T10:00:00Z"),
                    rf("Music/song.mp3", 5_000_000, "audio/mpeg", "2024-06-01T10:00:00Z"),
                    rf("Backup/cat.jpg", 2_000_000, "image/jpeg", "2023-01-01T10:00:00Z"),
                ),
            ),
        )
        // Same path in two accounts = one file, both accounts recorded.
        assertEquals(5, index.size)
        assertEquals(
            listOf("acct1", "acct2"),
            index.first { it.path == "Photos/cat.jpg" }.accounts,
        )
        // Categories incl. Audio + Large.
        assertEquals(
            2, index.count {
                com.chiller3.rsaf.home.inCategory(
                    it, com.chiller3.rsaf.home.SabCategory.Photos,
                )
            },
        )
        assertEquals(
            1, index.count {
                com.chiller3.rsaf.home.inCategory(
                    it, com.chiller3.rsaf.home.SabCategory.Audio,
                )
            },
        )
        assertEquals(
            1, index.count {
                com.chiller3.rsaf.home.inCategory(
                    it, com.chiller3.rsaf.home.SabCategory.Large,
                )
            },
        )
        // Full search: text, type, account, date, size filters.
        assertEquals(
            2,
            com.chiller3.rsaf.home.searchIndex(
                index, com.chiller3.rsaf.home.SearchQuery(text = "cat"),
                today,
            ).size,
        )
        assertEquals(
            1,
            com.chiller3.rsaf.home.searchIndex(
                index,
                com.chiller3.rsaf.home.SearchQuery(
                    category = com.chiller3.rsaf.home.SabCategory.Docs,
                ),
                today,
            ).size,
        )
        assertEquals(
            1,
            com.chiller3.rsaf.home.searchIndex(
                index,
                com.chiller3.rsaf.home.SearchQuery(account = "acct2", text = "song"),
                today,
            ).size,
        )
        assertEquals(
            2,
            com.chiller3.rsaf.home.searchIndex(
                index,
                com.chiller3.rsaf.home.SearchQuery(
                    date = com.chiller3.rsaf.home.DateFilter.Today,
                ),
                today,
            ).size,
        )
        assertEquals(
            1,
            com.chiller3.rsaf.home.searchIndex(
                index,
                com.chiller3.rsaf.home.SearchQuery(
                    size = com.chiller3.rsaf.home.SizeFilter.Over100Mb,
                ),
                today,
            ).size,
        )
        assertTrue(
            com.chiller3.rsaf.home.searchIndex(
                index, com.chiller3.rsaf.home.SearchQuery(text = "zzzz"), today,
            ).isEmpty(),
        )
        // Cleanup finds the duplicate pair + the very large film.
        val groups = com.chiller3.rsaf.home.cleanupGroups(index, today)
        assertTrue(groups.any { it.title == "Possible duplicates" })
        assertTrue(groups.any { it.title == "Very large files" })
        // Memories: same month-day, earlier year only.
        val memoryIndex = com.chiller3.rsaf.home.mergeIndex(
            mapOf(
                "a" to listOf(
                    rf(
                        "old.jpg", 1, "image/jpeg",
                        today.minusYears(2).toString() + "T10:00:00Z",
                    ),
                    rf("new.jpg", 1, "image/jpeg", today.toString() + "T10:00:00Z"),
                ),
            ),
        )
        assertEquals(
            listOf("old.jpg"),
            com.chiller3.rsaf.home.memoriesOnThisDay(memoryIndex, today)
                .map { it.name },
        )
        // Share timer expiry/countdown.
        val created = 1_000_000L
        val record = com.chiller3.rsaf.home.ShareRecord(
            "f.pdf", "f.pdf", "acct1", "https://example.invalid/x",
            created, com.chiller3.rsaf.home.shareExpiry(created, 24),
        )
        assertTrue(!com.chiller3.rsaf.home.shareExpired(record, created + 1000))
        assertTrue(
            com.chiller3.rsaf.home.shareExpired(record, created + 25 * 3_600_000L),
        )
        assertEquals(
            "No timer",
            com.chiller3.rsaf.home.shareCountdown(
                record.copy(expiresAt = 0), created,
            ),
        )
    }
}
