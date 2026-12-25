/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SabDrive screenshot capture for Alex (emulator, empty-account first run).
 */
package com.chiller3.rsaf

import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chiller3.rsaf.home.HomeActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    private fun capture(name: String) {
        Thread.sleep(2500)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot()
        // AGP pulls additionalTestOutputDir to the host; app external files are
        // deleted when connected tests uninstall the app.
        val outDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val dir = if (outDir != null) File(outDir).apply { mkdirs() }
            else instrumentation.targetContext.getExternalFilesDir(null)
        val file = File(dir, name)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        assertTrue("screenshot $name empty", file.length() > 10_000)
    }

    @Test
    fun captureSabDriveScreens() {
      try {
        ActivityScenario.launch(HomeActivity::class.java).use {
            Thread.sleep(3000)
            capture("sabdrive-home.png")
            runCatching {
                onView(withText("Files")).perform(click())
                capture("sabdrive-files.png")
            }.onFailure { println("Files tab capture failed: $it") }
            runCatching {
                onView(withText("Accounts")).perform(click())
                capture("sabdrive-accounts.png")
            }.onFailure { println("Accounts tab capture failed: $it") }
        }
      } catch (e: Throwable) {
        runCatching {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            File(dir, "sabdrive-error.txt").writeText(e.stackTraceToString())
        }
        throw e
      }
    }
}
