package app.glint

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Remembers why the app last closed unexpectedly, so the report can be shown (and copied) on the next launch.
 *
 * Two sources:
 *  - our own uncaught-exception handler, which saves the full Kotlin/Java stack trace;
 *  - Android's exit history (ApplicationExitInfo), which also covers native crashes (e.g. a GPU driver
 *    or AI-runtime crash) and "app not responding" kills that no Java handler can see.
 *
 * Nothing leaves the phone: the report is only shown to you, and copied if you tap Copy.
 */
object CrashReporter {
    private const val PREFS = "crash"
    private const val KEY_SEEN = "seen_exit_ts"

    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val report = runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                (header(app) + "Thread: ${thread.name}\n\n" + sw.toString().take(60_000)).also { file(app).writeText(it) }
            }.getOrNull()
            if (report != null && !inCrashProcess()) {
                // Show it straight away in a separate, plain process: if the app crashes on every launch,
                // the in-app sheet would never get a chance to appear.
                runCatching {
                    app.startActivity(
                        Intent(app, CrashActivity::class.java)
                            .putExtra(CrashActivity.EXTRA_REPORT, report.take(100_000))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                }
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun inCrashProcess() = Application.getProcessName().endsWith(":crash")

    /**
     * Called by [CrashActivity] once it has shown the report, so the app doesn't show it again.
     * (If Android blocked the crash screen, e.g. the crash happened in the background, the report stays
     * on disk and the in-app sheet shows it on the next launch instead.)
     */
    fun shownByCrashScreen(context: Context) {
        file(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_SEEN, System.currentTimeMillis() + 5_000).commit()
    }

    /** The report from the last crash, if there is one the user hasn't dismissed yet. */
    fun pending(context: Context): String? {
        val own = file(context).takeIf { it.exists() }?.readText()
        val exit = latestUnseenExit(context)
        return when {
            own != null && exit != null -> own + "\n\n--- Android exit record ---\n" + exit
            own != null -> own
            exit != null -> header(context) + exit
            else -> null
        }
    }

    fun dismiss(context: Context) {
        file(context).delete()
        val newest = exits(context).maxOfOrNull { it.timestamp } ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_SEEN, newest).apply()
    }

    private fun exits(context: Context): List<ApplicationExitInfo> = runCatching {
        context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 5)
            .filter {
                it.reason == ApplicationExitInfo.REASON_CRASH ||
                    it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    it.reason == ApplicationExitInfo.REASON_ANR ||
                    it.reason == ApplicationExitInfo.REASON_LOW_MEMORY
            }
    }.getOrDefault(emptyList())

    private fun latestUnseenExit(context: Context): String? {
        val seen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SEEN, 0L)
        val e = exits(context).filter { it.timestamp > seen }.maxByOrNull { it.timestamp } ?: return null
        val kind = when (e.reason) {
            ApplicationExitInfo.REASON_CRASH -> "Crash (Java/Kotlin)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Crash (native code)"
            ApplicationExitInfo.REASON_ANR -> "Not responding (ANR)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Killed: low memory"
            else -> "Exit reason ${e.reason}"
        }
        val trace = if (e.reason == ApplicationExitInfo.REASON_ANR) {
            runCatching { e.traceInputStream?.bufferedReader()?.use { it.readText() }?.take(20_000) }.getOrNull()
        } else null
        return buildString {
            append("When: ").append(stamp(e.timestamp)).append('\n')
            append("Kind: ").append(kind).append('\n')
            append("Detail: ").append(e.description ?: "(none)").append('\n')
            append("Memory at exit: ").append(e.pss / 1024).append(" MB\n")
            if (trace != null) append('\n').append(trace)
        }
    }

    private fun header(context: Context): String {
        val v = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        return "Glint ${v?.versionName} (code ${v?.longVersionCode}) · ${context.packageName}\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Logged: ${stamp(System.currentTimeMillis())}\n\n"
    }

    private fun stamp(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
}
