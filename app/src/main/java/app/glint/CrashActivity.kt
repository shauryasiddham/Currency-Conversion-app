package app.glint

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Bare-bones error screen, opened by [CrashReporter] the moment Glint crashes.
 * Runs in its own process with plain Android views (no Compose, no GPU effects, no app container),
 * so it still works when whatever crashed the main app would crash again on relaunch.
 */
class CrashActivity : Activity() {
    companion object { const val EXTRA_REPORT = "report" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = intent.getStringExtra(EXTRA_REPORT) ?: "(no report)"
        CrashReporter.shownByCrashScreen(this)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val title = TextView(this).apply {
            text = "Glint closed unexpectedly"
            textSize = 22f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }
        val hint = TextView(this).apply {
            text = "Tap Copy and paste this to whoever is fixing Glint. Nothing is sent anywhere automatically."
            textSize = 14f; setTextColor(0xFFB4B8CC.toInt()); setPadding(0, pad / 2, 0, pad / 2)
        }
        val body = TextView(this).apply {
            text = report; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(0xFFD8DAE6.toInt())
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFF07080D.toInt()); setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            addView(HorizontalScrollView(this@CrashActivity).apply { addView(body) })
        }
        val copy = Button(this).apply {
            text = "Copy"
            setOnClickListener {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Glint crash report", report))
                Toast.makeText(this@CrashActivity, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        val share = Button(this).apply {
            text = "Share"
            setOnClickListener {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Share crash report"))
            }
        }
        val close = Button(this).apply { text = "Close"; setOnClickListener { finishAndRemoveTask() } }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(copy, share, close).forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF12141F.toInt())
            setPadding(pad, pad * 2, pad, pad)
            fitsSystemWindows = true
            addView(title); addView(hint)
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        setContentView(root)
    }
}
