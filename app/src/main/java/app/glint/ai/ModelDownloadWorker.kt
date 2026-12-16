package app.glint.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.glint.GlintApp
import app.glint.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext

/**
 * Downloads the model as a foreground job so it keeps going with the app closed.
 * Resumable: bytes already on disk are kept and the download continues with an HTTP Range request.
 * After downloading, the file's SHA-256 is checked against the pinned value before it is used.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_SPEED = "speed"
        const val KEY_PHASE = "phase" // "download" | "verify"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "model_download"
        private const val NOTIF_ID = 4201
    }

    private val app get() = applicationContext as GlintApp

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(0, 0, "Preparing…")

    private fun foreground(done: Long, total: Long, text: String): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "AI model download", NotificationManager.IMPORTANCE_LOW))
        val pct = if (total > 0) (done * 100 / total).toInt() else 0
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_glint)
            .setContentTitle("Downloading Glint's on-device AI")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, pct, total == 0L)
            .build()
        return ForegroundInfo(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val mm = app.container.modelManager
        val spec = mm.spec
        val target = mm.modelFile
        val part = mm.partFile
        target.parentFile?.mkdirs()

        try {
            setForeground(foreground(part.length(), spec.sizeBytes, "Starting…"))
            if (!target.exists()) {
                download(spec, part)
                verify(spec, part)
                if (!part.renameTo(target)) throw IOException("Could not move the model into place")
            }
            Result.success()
        } catch (e: ChecksumMismatch) {
            part.delete()
            Result.failure(workDataOf(KEY_ERROR to "The download was corrupted. Please try again."))
        } catch (e: IOException) {
            if (runAttemptCount < 6) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Network error")))
        }
    }

    private suspend fun download(spec: ModelSpec, part: File) {
        val http = app.container.http
        var existing = part.length()
        if (existing > spec.sizeBytes) { part.delete(); existing = 0 }
        if (existing == spec.sizeBytes) return

        val req = Request.Builder().url(spec.url)
            .header("Range", "bytes=$existing-")
            .header("User-Agent", "Glint-Android")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Server said ${resp.code}")
            // 200 means the server ignored Range: start from scratch.
            val append = resp.code == 206
            if (!append) existing = 0
            val body = resp.body
            FileOutputStream(part, append).use { out ->
                val buf = ByteArray(1 shl 20)
                var done = existing
                var lastReport = 0L
                var speedBytes = 0L
                var speedSince = System.nanoTime()
                var speed = 0L
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        speedBytes += n
                        val now = System.nanoTime()
                        if (now - speedSince > 1_000_000_000L) {
                            speed = speedBytes * 1_000_000_000L / (now - speedSince)
                            speedBytes = 0; speedSince = now
                        }
                        if (now - lastReport > 400_000_000L) {
                            lastReport = now
                            setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to spec.sizeBytes, KEY_SPEED to speed, KEY_PHASE to "download"))
                            setForeground(foreground(done, spec.sizeBytes, "${done / 1_048_576} / ${spec.sizeBytes / 1_048_576} MB"))
                        }
                    }
                }
            }
        }
        if (part.length() != spec.sizeBytes) throw IOException("Download ended early — will resume")
    }

    private class ChecksumMismatch : Exception()

    private suspend fun verify(spec: ModelSpec, file: File) {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 20)
        var done = 0L
        var last = 0L
        file.inputStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                done += n
                if (System.nanoTime() - last > 300_000_000L) {
                    last = System.nanoTime()
                    setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to spec.sizeBytes, KEY_PHASE to "verify"))
                }
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (!hex.equals(spec.sha256, ignoreCase = true)) throw ChecksumMismatch()
    }
}
