package app.glint.ui

import android.Manifest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.glint.GlintApp
import app.glint.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class TestGlintApp : GlintApp() {
    override fun onCreate() {
        if (!androidx.work.WorkManager.isInitialized()) androidx.work.WorkManager.initialize(this, androidx.work.Configuration.Builder().build())
        runCatching { com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(this) }
        super.onCreate()
        kotlinx.coroutines.runBlocking { container.settings.clearAll() } // the settings store outlives a single test
    }
}

/** Drives the real app from first launch: welcome screen → "Set up the AI first". */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = TestGlintApp::class)
class ModelSetupCrashTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() } }

    @Test fun setUpFromWelcome() {
        settle()
        compose.onNodeWithText("Set up the AI first", substring = true).performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Download", substring = true).performClick()
        settle()
    }

    @Test fun setUpFromWelcomeWithCamera() {
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<GlintApp>()).grantPermissions(Manifest.permission.CAMERA)
        settle()
        compose.onNodeWithText("Set up the AI first", substring = true).performScrollTo().performClick()
        settle()
    }

    @Test fun crashSheetShowsLastCrash() {
        val app = ApplicationProvider.getApplicationContext<GlintApp>()
        java.io.File(app.filesDir, "last_crash.txt").writeText("Glint 1.0.1 (code 2)\n\njava.lang.IllegalStateException: test\n\tat app.glint.Foo.bar(SourceFile:12)")
        compose.activityRule.scenario.recreate()
        settle()
        compose.onNodeWithText("Glint closed unexpectedly").assertExists()
        compose.onRoot().captureRoboImage("screenshots/7_crash_sheet.png")
        compose.onNodeWithText("Dismiss").performClick()
        settle()
        compose.onNodeWithText("Glint closed unexpectedly").assertDoesNotExist()
        assert(!java.io.File(app.filesDir, "last_crash.txt").exists())
    }

    @Test fun startScanning() {
        settle()
        compose.onNodeWithText("Start scanning").performClick()
        settle()
    }
}
