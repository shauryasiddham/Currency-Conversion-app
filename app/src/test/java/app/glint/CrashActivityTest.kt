package app.glint

import android.content.Intent
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class CrashActivityTest {
    @Test fun showsReportAndClearsIt() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val f = java.io.File(ctx.filesDir, "last_crash.txt").apply { writeText("boom") }
        val intent = Intent(ctx, CrashActivity::class.java).putExtra(CrashActivity.EXTRA_REPORT, "java.lang.IllegalStateException: boom")
        val activity = Robolectric.buildActivity(CrashActivity::class.java, intent).setup().get()
        fun texts(v: android.view.View): List<String> = when (v) {
            is TextView -> listOf(v.text.toString())
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
            else -> emptyList()
        }
        val all = texts(activity.window.decorView)
        assertTrue(all.any { "IllegalStateException: boom" in it })
        assertTrue("Copy" in all)
        assertFalse(f.exists())
    }
}
