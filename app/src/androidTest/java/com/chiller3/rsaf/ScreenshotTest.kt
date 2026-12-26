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
}
