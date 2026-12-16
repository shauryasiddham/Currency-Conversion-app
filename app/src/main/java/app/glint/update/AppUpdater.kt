package app.glint.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import app.glint.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    /** From GitHub's asset digest ("sha256:…"); verified before installing when present. */
    val sha256: String?,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Self-update from this app's GitHub Releases. Release assets are named
 * `Glint-<versionName>-code<versionCode>.apk`; a higher versionCode means newer.
 * Android only accepts the update if it is signed with the same key as the installed app,
 * and always shows its own confirmation screen before installing.
 */
class AppUpdater(private val context: Context, private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong()

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        _state.value = UpdateState.Checking
        val result = runCatching { fetchLatest() }
        result.onFailure { _state.value = UpdateState.Failed("Couldn't check for updates (${it.message})") }
        val info = result.getOrNull()
        if (result.isSuccess) {
            _state.value = if (info != null && info.versionCode > currentVersionCode) UpdateState.Available(info) else UpdateState.UpToDate
        }
        info?.takeIf { it.versionCode > currentVersionCode }
    }

    private fun fetchLatest(): UpdateInfo? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = http.newCall(req).execute().use { r ->
            if (r.code == 404) return null // no releases yet
            check(r.isSuccessful) { "HTTP ${r.code}" }
            r.body.string()
        }
        val rel = json.parseToJsonElement(body).jsonObject
        val assets = rel["assets"]?.jsonArray ?: return null
        val re = Regex("""^Glint-(.+)-code(\d+)\.apk$""")
        val apk = assets.map { it.jsonObject }.firstNotNullOfOrNull { a ->
            val name = a.str("name") ?: return@firstNotNullOfOrNull null
            re.matchEntire(name)?.let { m -> a to m }
        } ?: return null
        val (asset, m) = apk
        return UpdateInfo(
            versionCode = m.groupValues[2].toLong(),
            versionName = m.groupValues[1],
            notes = rel.str("body")?.take(1500) ?: "",
            apkUrl = asset.str("browser_download_url")!!,
            apkSize = asset["size"]?.jsonPrimitive?.longOrNull ?: 0,
            sha256 = asset.str("digest")?.removePrefix("sha256:"),
        )
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.takeIf { it.isString }?.content

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun downloadAndInstall(info: UpdateInfo) = withContext(Dispatchers.IO) {
        if (!canInstall()) { _state.value = UpdateState.NeedsPermission(info); return@withContext }
        try {
            _state.value = UpdateState.Downloading(info, 0f)
            val apk = File(context.cacheDir, "update.apk")
            val md = MessageDigest.getInstance("SHA-256")
            http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                val total = r.body.contentLength().takeIf { it > 0 } ?: info.apkSize
                apk.outputStream().use { out ->
                    r.body.byteStream().use { input ->
                        val buf = ByteArray(256 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n); done += n
                            if (total > 0) _state.value = UpdateState.Downloading(info, done.toFloat() / total)
                        }
                    }
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256 != null && !hex.equals(info.sha256, true)) {
                apk.delete(); error("Downloaded update failed its integrity check")
            }
            _state.value = UpdateState.Installing(info)
            install(apk)
        } catch (t: Throwable) {
            _state.value = UpdateState.Failed(t.message ?: "Update failed")
        }
    }

    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("glint.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pi = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pi.intentSender)
        }
    }

    fun reportInstallFailure(msg: String) { _state.value = UpdateState.Failed(msg) }
    fun dismiss() { _state.value = UpdateState.Idle }
}

/** Receives the installer's result; launches Android's confirmation screen when it asks for one. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the app restarts into the new version
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed"
                (context.applicationContext as? app.glint.GlintApp)?.container?.updater?.reportInstallFailure(msg)
            }
        }
    }
}
