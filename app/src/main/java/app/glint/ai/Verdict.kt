package app.glint.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Verdict(
    val product: String = "",
    val category: String = "",
    /** steal | good | fair | pricey | ripoff | unsure */
    val verdict: String = "unsure",
    val score: Int = 50,
    @SerialName("typical_low") val typicalLow: Double? = null,
    @SerialName("typical_high") val typicalHigh: Double? = null,
    val confidence: String = "low",
    val reasoning: String = "",
    val tip: String = "",
) {
    val positive: Boolean get() = verdict == "steal" || verdict == "good"

    companion object {
        val SCHEMA = """
        {"type":"object","properties":{
          "product":{"type":"string"},
          "category":{"type":"string"},
          "verdict":{"type":"string","enum":["steal","good","fair","pricey","ripoff","unsure"]},
          "score":{"type":"integer","minimum":0,"maximum":100},
          "typical_low":{"type":"number"},
          "typical_high":{"type":"number"},
          "confidence":{"type":"string","enum":["low","medium","high"]},
          "reasoning":{"type":"string"},
          "tip":{"type":"string"}
        },"required":["product","verdict","score","typical_low","typical_high","confidence","reasoning","tip"]}
        """.trimIndent()

        private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

        /** Tolerant parse: finds the JSON object even if the model wrapped it in prose or ``` fences. */
        fun parse(text: String): Verdict? {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching { json.decodeFromString<Verdict>(text.substring(start, end + 1)) }.getOrNull()
                ?.let { v ->
                    v.copy(
                        score = v.score.coerceIn(0, 100),
                        verdict = v.verdict.lowercase().takeIf { it in setOf("steal", "good", "fair", "pricey", "ripoff", "unsure") } ?: "unsure",
                    )
                }
        }

        /** Pulls the "reasoning" text out of a half-finished JSON stream so we can show it live. */
        fun partialReasoning(text: String): String? {
            val m = Regex(""""reasoning"\s*:\s*"((?:[^"\\]|\\.)*)""").find(text) ?: return null
            return m.groupValues[1].replace("\\n", " ").replace("\\\"", "\"")
        }

        fun partialProduct(text: String): String? =
            Regex(""""product"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(text)?.groupValues?.get(1)
    }
}
