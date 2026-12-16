package app.glint.currency

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

@Serializable
data class RatesSnapshot(
    val base: String,
    val updatedEpochSec: Long,
    val source: String,
    /** Units of each currency per 1 [base]. */
    val rates: Map<String, Double>,
) {
    fun rate(from: String, to: String): Double? {
        val f = rates[from] ?: return null
        val t = rates[to] ?: return null
        return t / f
    }

    fun convert(amount: Double, from: String, to: String): Double? = rate(from, to)?.let { amount * it }
}

/**
 * Exchange rates that always work offline: starts from the snapshot bundled in the APK
 * (refreshed by CI on every release), and replaces it whenever an online refresh succeeds.
 */
class RatesRepository(
    private val context: Context,
    private val http: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "rates.json")
    private val _snapshot = MutableStateFlow(loadInitial())
    val snapshot: StateFlow<RatesSnapshot> = _snapshot.asStateFlow()

    private fun loadInitial(): RatesSnapshot {
        val bundled = context.assets.open("rates_seed.json").use { json.decodeFromString<RatesSnapshot>(it.reader().readText()) }
        val saved = runCatching { json.decodeFromString<RatesSnapshot>(file.readText()) }.getOrNull()
        return if (saved != null && saved.updatedEpochSec >= bundled.updatedEpochSec) saved else bundled
    }

    /** Returns true when fresh rates were fetched. Safe to call often; it is cheap. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val fresh = runCatching { fetchPrimary() }.getOrNull() ?: runCatching { fetchFallback() }.getOrNull()
        if (fresh == null || fresh.rates.size < 30) return@withContext false
        if (fresh.updatedEpochSec < _snapshot.value.updatedEpochSec) return@withContext false
        val tmp = File(file.parentFile, "rates.json.tmp")
        tmp.writeText(json.encodeToString(RatesSnapshot.serializer(), fresh))
        tmp.renameTo(file)
        _snapshot.value = fresh
        true
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            r.body.string()
        }

    private fun fetchPrimary(): RatesSnapshot {
        val root = json.parseToJsonElement(get("https://open.er-api.com/v6/latest/USD")).jsonObject
        check(root["result"]?.jsonPrimitive?.content == "success")
        val rates = root["rates"]!!.jsonObject.mapValues { it.value.jsonPrimitive.double }
        return RatesSnapshot("USD", root["time_last_update_unix"]!!.jsonPrimitive.long, "open.er-api.com", rates)
    }

    private fun fetchFallback(): RatesSnapshot {
        val root = json.parseToJsonElement(
            get("https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json")
        ).jsonObject
        val date = root["date"]!!.jsonPrimitive.content
        val epoch = java.time.LocalDate.parse(date).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
        val known = CurrencyCatalog.all.map { it.code }.toSet()
        val rates = root["usd"]!!.jsonObject
            .mapKeys { it.key.uppercase() }
            .filterKeys { it in known }
            .mapValues { it.value.jsonPrimitive.double }
        return RatesSnapshot("USD", epoch, "fawazahmed0/currency-api", rates)
    }
}
