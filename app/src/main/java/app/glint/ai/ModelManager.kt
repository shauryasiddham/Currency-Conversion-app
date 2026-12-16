package app.glint.ai

import android.content.Context
import android.os.StatFs
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface ModelState {
    data object Missing : ModelState
    data class Paused(val done: Long, val total: Long) : ModelState
    data class Waiting(val done: Long, val total: Long, val reason: String) : ModelState
    data class Downloading(val done: Long, val total: Long, val bytesPerSec: Long) : ModelState
    data class Verifying(val done: Long, val total: Long) : ModelState
    data class Failed(val message: String) : ModelState
    data object Ready : ModelState
}

class ModelManager(private val context: Context) {
    val spec: ModelSpec = ModelSpec.bestFor(context)
    private val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "models")
    val modelFile = File(dir, spec.fileName)
    val partFile = File(dir, spec.fileName + ".part")
    private val wm = WorkManager.getInstance(context)
    private val workName = "model-download"
    private val fileTick = MutableStateFlow(0)

    val isReady: Boolean get() = modelFile.exists() && modelFile.length() == spec.sizeBytes

    /** Free space we need: the model plus a safety margin for the GPU shader cache. */
    fun hasEnoughSpace(): Boolean {
        dir.mkdirs()
        val free = StatFs(dir.path).availableBytes
        return free > (spec.sizeBytes - partFile.length()) + 400L * 1_048_576
    }

    fun freeBytes(): Long { dir.mkdirs(); return StatFs(dir.path).availableBytes }

    val state: Flow<ModelState> = combine(wm.getWorkInfosForUniqueWorkFlow(workName), fileTick) { infos, _ ->
        val info = infos.firstOrNull()
        when {
            isReady -> ModelState.Ready
            info == null -> if (partFile.exists()) ModelState.Paused(partFile.length(), spec.sizeBytes) else ModelState.Missing
            info.state == WorkInfo.State.RUNNING -> {
                val p = info.progress
                val total = p.getLong(ModelDownloadWorker.KEY_TOTAL, spec.sizeBytes)
                val done = p.getLong(ModelDownloadWorker.KEY_DONE, partFile.length())
                if (p.getString(ModelDownloadWorker.KEY_PHASE) == "verify") ModelState.Verifying(done, total)
                else ModelState.Downloading(done, total, p.getLong(ModelDownloadWorker.KEY_SPEED, 0))
            }
            info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ->
                ModelState.Waiting(partFile.length(), spec.sizeBytes,
                    if (info.runAttemptCount > 0) "Connection dropped — retrying" else "Waiting for Wi-Fi")
            info.state == WorkInfo.State.FAILED ->
                ModelState.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed")
            info.state == WorkInfo.State.CANCELLED -> ModelState.Paused(partFile.length(), spec.sizeBytes)
            else -> if (partFile.exists()) ModelState.Paused(partFile.length(), spec.sizeBytes) else ModelState.Missing
        }
    }

    fun start(allowMobileData: Boolean) {
        val req = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        wm.enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, req)
    }

    fun pause() { wm.cancelUniqueWork(workName) }

    fun delete() {
        wm.cancelUniqueWork(workName)
        modelFile.delete(); partFile.delete()
        wm.pruneWork()
        fileTick.value++
    }
}
