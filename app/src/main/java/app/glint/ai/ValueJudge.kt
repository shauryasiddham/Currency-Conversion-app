package app.glint.ai

import android.content.Context
import android.graphics.Bitmap
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import app.glint.settings.AiBackend
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Locale

data class JudgeRequest(
    val image: Bitmap?,
    val rawPrice: String,
    val amount: Double,
    val currency: String,
    val converted: Double?,
    val homeCurrency: String,
    val contextText: String,
    val userNote: String?,
    val countryHint: String?,
)

sealed interface JudgeEvent {
    data class Loading(val stage: String) : JudgeEvent
    data class Streaming(val text: String, val product: String?, val reasoning: String?) : JudgeEvent
    data class Done(val verdict: Verdict, val backend: String, val seconds: Double) : JudgeEvent
    data class Failed(val message: String) : JudgeEvent
}

enum class EngineStatus { COLD, LOADING, READY, FAILED }

/**
 * Runs Gemma 4 fully on the phone (LiteRT-LM) to judge whether a price is worth it.
 * The engine is loaded once and kept warm while the app is open; [release] frees its memory.
 */
class ValueJudge(private val context: Context, private val models: ModelManager) {
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var engineBackend: String = ""
    private val _status = MutableStateFlow(EngineStatus.COLD)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    private fun backendFor(choice: AiBackend, gpu: Boolean): Backend =
        if (gpu && choice != AiBackend.CPU) Backend.GPU() else Backend.CPU()

    /** Loads the model if needed. GPU first (≈10x faster prefill); falls back to CPU if the GPU path fails. */
    suspend fun warmUp(choice: AiBackend) = withContext(Dispatchers.Default) {
        mutex.withLock { ensureEngine(choice) }
    }

    private fun ensureEngine(choice: AiBackend): Engine {
        engine?.let { return it }
        check(models.isReady) { "The AI model isn't downloaded yet" }
        _status.value = EngineStatus.LOADING
        val attempts = when (choice) {
            AiBackend.CPU -> listOf(false)
            AiBackend.GPU -> listOf(true)
            AiBackend.AUTO -> listOf(true, false)
        }
        var lastError: Throwable? = null
        for (gpu in attempts) {
            try {
                val e = Engine(
                    EngineConfig(
                        modelPath = models.modelFile.absolutePath,
                        backend = backendFor(choice, gpu),
                        visionBackend = backendFor(choice, gpu),
                        audioBackend = null,
                        maxNumTokens = 4096,
                        maxNumImages = 1,
                        cacheDir = context.cacheDir.absolutePath,
                    )
                )
                e.initialize()
                engine = e
                engineBackend = if (gpu) "GPU" else "CPU"
                _status.value = EngineStatus.READY
                return e
            } catch (t: Throwable) {
                lastError = t
            }
        }
        _status.value = EngineStatus.FAILED
        throw IllegalStateException("Couldn't start the on-device AI: ${lastError?.message}", lastError)
    }

    fun judge(req: JudgeRequest, choice: AiBackend, deepThinking: Boolean): Flow<JudgeEvent> = flow {
        val started = System.nanoTime()
        if (engine == null) emit(JudgeEvent.Loading("Waking up the on-device AI…"))
        val result = runCatching {
            mutex.withLock {
                val e = ensureEngine(choice)
                emit(JudgeEvent.Loading(if (req.image != null) "Looking at the product…" else "Thinking…"))
                val contents = buildList {
                    req.image?.let { add(Content.ImageBytes(jpeg(it))) }
                    add(Content.Text(userPrompt(req)))
                }
                // First try with JSON-constrained decoding; if this model/runtime refuses, ask nicely instead.
                val text = try {
                    run(e, contents, deepThinking, constrained = true) { emit(it) }
                } catch (t: Throwable) {
                    run(e, contents, deepThinking, constrained = false) { emit(it) }
                }
                Verdict.parse(text) ?: error("The AI answered in an unexpected format. Try again.")
            }
        }
        result.fold(
            onSuccess = { emit(JudgeEvent.Done(it, engineBackend, (System.nanoTime() - started) / 1e9)) },
            onFailure = { emit(JudgeEvent.Failed(it.message ?: "Something went wrong")) },
        )
    }.flowOn(Dispatchers.Default)

    private suspend fun run(
        engine: Engine,
        contents: List<Content>,
        deepThinking: Boolean,
        constrained: Boolean,
        onEvent: suspend (JudgeEvent) -> Unit,
    ): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of(SYSTEM_PROMPT + if (constrained) "" else "\n\nReply with ONLY a JSON object with keys: product, category, verdict, score, typical_low, typical_high, confidence, reasoning, tip."),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.3, seed = 7),
            thinkingConfig = if (deepThinking) ThinkingConfig(enableThinking = true, thinkingTokenBudget = 768) else ThinkingConfig(enableThinking = false),
            enableResponseFormat = constrained,
        )
        val sb = StringBuilder()
        engine.createConversation(config).use { conv ->
            val flow = if (constrained) conv.sendMessageAsync(Contents.of(contents), responseFormat = ResponseFormat.json(Verdict.SCHEMA))
            else conv.sendMessageAsync(Contents.of(contents))
            flow.collect { msg ->
                val chunk = textOf(msg)
                // Some runtimes stream deltas, others the whole text so far; handle both.
                if (chunk.startsWith(sb) && sb.isNotEmpty()) { sb.setLength(0); sb.append(chunk) } else sb.append(chunk)
                val s = sb.toString()
                onEvent(JudgeEvent.Streaming(s, Verdict.partialProduct(s), Verdict.partialReasoning(s)))
            }
        }
        return sb.toString()
    }

    private fun textOf(m: Message): String =
        m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

    private fun jpeg(b: Bitmap): ByteArray {
        // ~768px on the long side keeps vision tokens (and latency) low without losing the product.
        val scale = 768f / maxOf(b.width, b.height)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true) else b
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }

    private fun userPrompt(r: JudgeRequest): String {
        val cur = CurrencyCatalog[r.currency]
        val home = CurrencyCatalog[r.homeCurrency]
        val priceStr = cur?.let { MoneyFormat.format(r.amount, it) } ?: "${r.amount} ${r.currency}"
        val homeStr = if (r.converted != null && home != null && r.homeCurrency != r.currency)
            "That is about ${MoneyFormat.format(r.converted, home)} (${home.code}) in the shopper's home currency." else ""
        val country = r.countryHint ?: "a country that uses ${cur?.name ?: r.currency}"
        return buildString {
            appendLine("Price seen: \"${r.rawPrice}\" = $priceStr (${r.currency}, ${cur?.name ?: ""}).")
            if (homeStr.isNotEmpty()) appendLine(homeStr)
            appendLine("Where they are shopping: $country.")
            if (r.contextText.isNotBlank()) appendLine("Other text visible near the price: \"${r.contextText.take(400)}\"")
            if (!r.userNote.isNullOrBlank()) appendLine("The shopper adds: \"${r.userNote.take(200)}\"")
            appendLine("Today's date: ${LocalDate.now()}.")
            appendLine()
            appendLine("Is this a good price for this product here? Give typical_low and typical_high in ${r.currency}.")
            append("score: 100 = exceptional value, 50 = normal market price, 0 = a rip-off.")
        }
    }

    fun release() {
        if (!mutex.tryLock()) return // mid-inference; try again later
        try {
            engine?.close()
            engine = null
            _status.value = EngineStatus.COLD
        } finally { mutex.unlock() }
    }

    companion object {
        val SYSTEM_PROMPT = """
            You are Glint, an honest, street-smart shopping advisor living inside a camera app. The shopper has pointed their camera at a price. Decide whether it is good value for that product where they are shopping.

            How to judge:
            - Identify the product from the photo and the visible text: brand, model, size/quantity, quality cues. If you genuinely cannot tell what it is, use verdict "unsure" and say what you'd need to see.
            - Compare with typical prices in the shopping location (the country implied by the price's currency), not the shopper's home country. The home-currency figure is only to help them feel the size of the price.
            - Consider the kind of place if visible (airport, tourist strip, supermarket, street market, luxury boutique) — context changes what's fair.
            - Unit prices matter: a bigger pack can be cheaper per unit.
            - Your price knowledge comes from training data that may be 1-2 years old and you cannot see live prices. Allow for inflation, and lower your confidence for niche items and fast-moving prices (electronics, fresh food, fashion).
            - Never invent specific shops, websites, or claim you checked current prices.
            - Be direct, specific and brief. No filler, no moralising.
        """.trimIndent()
    }
}
