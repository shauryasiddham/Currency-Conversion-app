package app.glint.scan

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlin.math.hypot

/**
 * Live, fully on-device price scanning:
 * CameraX streams ~720p frames -> ML Kit's bundled text model (no download, no internet)
 * -> [PriceParser] -> [PriceTracker] -> overlay positions already in PreviewView coordinates.
 */
class LiveScanner(context: Context) {
    private val appContext = context.applicationContext
    val controller = LifecycleCameraController(appContext).apply {
        setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        // 720p is the sweet spot: sharp enough for small tag text, fast enough for ~15-25 fps OCR.
        imageAnalysisResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            ).build()
        isTapToFocusEnabled = true
        isPinchToZoomEnabled = true
    }
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "glint-ocr").apply { priority = Thread.NORM_PRIORITY + 1 } }
    private val tracker = PriceTracker()

    private val _prices = MutableStateFlow<List<TrackedPrice>>(emptyList())
    val prices: StateFlow<List<TrackedPrice>> = _prices.asStateFlow()
    private val _locks = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    /** Emits when a new price becomes stable — drives the lock haptic. */
    val locks: SharedFlow<Long> = _locks.asSharedFlow()
    private val _fps = MutableStateFlow(0f)
    val fps: StateFlow<Float> = _fps.asStateFlow()

    /** Currency used when the text has no symbol (or an ambiguous one like "$"). */
    @Volatile var fallbackCurrency: String = "USD"
    @Volatile private var running = false
    private var previewView: PreviewView? = null
    private var lastFrameAt = 0L

    fun bind(view: PreviewView, owner: LifecycleOwner) {
        previewView = view
        view.controller = controller
        controller.bindToLifecycle(owner)
        resume()
    }

    fun resume() {
        val view = previewView ?: return
        if (running) return
        running = true
        tracker.reset()
        controller.setImageAnalysisAnalyzer(
            worker,
            MlKitAnalyzer(listOf(recognizer), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, worker) { result ->
                if (!running) return@MlKitAnalyzer
                val text = result.getValue(recognizer) ?: return@MlKitAnalyzer
                process(text, view.width.toFloat(), view.height.toFloat())
            }
        )
    }

    fun pause() {
        running = false
        controller.clearImageAnalysisAnalyzer()
        _prices.value = emptyList()
    }

    /** Releases the camera while another screen covers the scanner (saves battery), keeping the last frame on screen. */
    fun sleep() { pause(); controller.unbind() }

    fun wake(owner: LifecycleOwner) { controller.bindToLifecycle(owner); resume() }

    fun setTorch(on: Boolean) { controller.enableTorch(on) }

    /** Grabs exactly what the user sees right now. Must be called on the main thread. */
    fun snapshot(): Bitmap? = previewView?.bitmap

    private fun process(text: Text, w: Float, h: Float) {
        val now = System.currentTimeMillis()
        if (lastFrameAt != 0L) _fps.value = _fps.value * 0.8f + (1000f / (now - lastFrameAt).coerceAtLeast(1)) * 0.2f
        lastFrameAt = now

        val lines = text.textBlocks.flatMap { it.lines }
        val candidates = ArrayList<Candidate>()
        for (line in lines) {
            val lineBox = line.boundingBox ?: continue
            for (m in PriceParser.parse(line.text)) {
                val box = boxForRange(line, m.start, m.end) ?: Box(
                    lineBox.left.toFloat(), lineBox.top.toFloat(), lineBox.right.toFloat(), lineBox.bottom.toFloat()
                )
                candidates += Candidate(
                    amount = m.amount,
                    currency = m.resolveCurrency(fallbackCurrency),
                    score = m.score,
                    box = box,
                    raw = m.raw,
                    context = contextAround(lines, box),
                )
            }
        }
        val tracked = tracker.update(candidates, now, w, h)
        tracker.newlyStable.forEach { _locks.tryEmit(it) }
        _prices.value = tracked
    }

    /** Maps a character range of a line onto the union of the OCR "elements" (words) it covers. */
    private fun boxForRange(line: Text.Line, start: Int, end: Int): Box? {
        var cursor = 0
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -1f; var b = -1f
        for (el in line.elements) {
            val idx = line.text.indexOf(el.text, cursor).takeIf { it >= 0 } ?: continue
            val elEnd = idx + el.text.length
            cursor = elEnd
            if (elEnd <= start || idx >= end) continue
            val bb = el.boundingBox ?: continue
            l = minOf(l, bb.left.toFloat()); t = minOf(t, bb.top.toFloat())
            r = maxOf(r, bb.right.toFloat()); b = maxOf(b, bb.bottom.toFloat())
        }
        return if (r < 0) null else Box(l, t, r, b)
    }

    /** The nearest few lines of text — a product name usually sits right above its price. */
    private fun contextAround(lines: List<Text.Line>, box: Box): String =
        lines.mapNotNull { ln -> ln.boundingBox?.let { bb -> ln.text to hypot(bb.exactCenterX() - box.cx, bb.exactCenterY() - box.cy) } }
            .sortedBy { it.second }
            .take(8)
            .joinToString(" · ") { it.first }
            .take(400)

    fun close() {
        pause()
        recognizer.close()
        worker.shutdown()
    }
}
