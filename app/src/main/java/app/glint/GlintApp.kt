package app.glint

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.glint.ai.ModelManager
import app.glint.ai.ValueJudge
import app.glint.currency.RatesRepository
import app.glint.data.GlintDatabase
import app.glint.feedback.Feedback
import app.glint.settings.SettingsRepository
import app.glint.update.AppUpdater
import app.glint.update.BackgroundWork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** A frozen frame plus where the chosen price sits in it (view pixels). */
data class Capture(val recordId: Long, val bitmap: Bitmap, val box: app.glint.scan.Box?)

/** Simple manual dependency container — one instance per process. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    val scansDir = java.io.File(app.filesDir, "scans")
    val settings = SettingsRepository(app)
    val rates = RatesRepository(app, http)
    val db = GlintDatabase.create(app)
    val modelManager = ModelManager(app)
    val judge = ValueJudge(app, modelManager)
    val updater = AppUpdater(app, http)
    val feedback = Feedback(app)

    /** Hands the full-resolution frozen frame from the scanner to the result screen without disk I/O. */
    @Volatile var lastCapture: Capture? = null
}

open class GlintApp : Application() {
    lateinit var container: AppContainer
        private set
    private var releaseJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this) // first, so a crash while starting up is captured too
        if (getProcessName().endsWith(":crash")) return // the crash screen's process needs none of the app
        container = AppContainer(this)
        BackgroundWork.schedule(this)

        // Free the multi-GB AI engine if the app has been in the background for a while.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                releaseJob = container.scope.launch { delay(90_000); container.judge.release() }
            }
            override fun onStart(owner: LifecycleOwner) {
                releaseJob?.cancel()
                container.scope.launch { container.rates.refresh() }
            }
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized && level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) container.judge.release()
    }
}
