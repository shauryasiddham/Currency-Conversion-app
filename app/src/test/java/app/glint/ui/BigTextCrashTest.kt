package app.glint.ui

import android.Manifest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.glint.GlintApp
import app.glint.MainActivity
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A phone with "Display size" and "Font size" turned up (common on ColorOS): ~360dp wide, text at 130%. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h792dp-xxhdpi", application = TestGlintApp::class)
class BigTextCrashTest {
    init { RuntimeEnvironment.setFontScale(1.3f) }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() } }

    @Test fun welcomeThenSetup() {
        settle()
        compose.onRoot().captureRoboImage("screenshots/big_1_welcome.png")
        compose.onNodeWithText("Set up the AI first", substring = true).performScrollTo().performClick()
        settle()
        compose.onRoot().captureRoboImage("screenshots/big_2_setup.png")
        compose.onNodeWithText("Download", substring = true).performScrollTo().performClick()
        settle()
    }

    @Test fun relaunchWithCamera() {
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<GlintApp>()).grantPermissions(Manifest.permission.CAMERA)
        settle()
        compose.onNodeWithText("Start scanning").performClick()
        settle()
        compose.onRoot().captureRoboImage("screenshots/big_3_scan.png")
    }
}
