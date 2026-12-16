package app.glint.ai

import android.app.ActivityManager
import android.content.Context

/** An on-device model file. Pinned to an exact upstream revision + checksum for integrity. */
data class ModelSpec(
    val id: String,
    val displayName: String,
    val url: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    /** Phones with less total RAM than this get the smaller model. */
    val minRamGb: Int,
) {
    companion object {
        val GEMMA4_E4B = ModelSpec(
            id = "gemma-4-e4b",
            displayName = "Gemma 4 E4B",
            url = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/" +
                "80a37bb066c198b9464c839124b8541c33d5463f/gemma-4-E4B-it.litertlm",
            fileName = "gemma-4-E4B-it.litertlm",
            sizeBytes = 3_486_040_064,
            sha256 = "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d",
            minRamGb = 7,
        )
        val GEMMA4_E2B = ModelSpec(
            id = "gemma-4-e2b",
            displayName = "Gemma 4 E2B",
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/" +
                "ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm",
            fileName = "gemma-4-E2B-it.litertlm",
            sizeBytes = 2_481_831_936,
            sha256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
            minRamGb = 4,
        )

        fun totalRamGb(context: Context): Double {
            val mi = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
            return mi.totalMem / 1_073_741_824.0
        }

        /** E4B on phones that can comfortably hold it (your Reno 13 Pro has 12 GB), else E2B. */
        fun bestFor(context: Context): ModelSpec =
            if (totalRamGb(context) >= GEMMA4_E4B.minRamGb) GEMMA4_E4B else GEMMA4_E2B
    }
}
