package app.glint.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Minimal rectangle so the tracker stays pure Kotlin and unit-testable. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f

    fun iou(o: Box): Float {
        val ix = max(0f, min(right, o.right) - max(left, o.left))
        val iy = max(0f, min(bottom, o.bottom) - max(top, o.top))
        val inter = ix * iy
        val union = width * height + o.width * o.height - inter
        return if (union <= 0f) 0f else inter / union
    }

    fun lerp(to: Box, t: Float) = Box(
        left + (to.left - left) * t, top + (to.top - top) * t,
        right + (to.right - right) * t, bottom + (to.bottom - bottom) * t,
    )
}

data class Candidate(
    val amount: Double,
    val currency: String,
    val score: Float,
    val box: Box,
    val raw: String,
    val context: String,
)

data class TrackedPrice(
    val id: Long,
    val amount: Double,
    val currency: String,
    val box: Box,
    val score: Float,
    val raw: String,
    val context: String,
    /** True once seen in enough consecutive frames to be trusted. */
    val stable: Boolean,
    val primary: Boolean,
)

/**
 * Smooths OCR across frames:
 *  - matches detections to existing tracks by overlap, so overlays glide instead of jumping;
 *  - votes on the amount over recent frames, so a single misread digit doesn't flicker through;
 *  - only reports a price as stable after [minHits] sightings, and keeps it briefly after it
 *    disappears ([holdMs]) so a blurry frame doesn't make it blink out.
 */
class PriceTracker(
    private val minHits: Int = 2,
    private val holdMs: Long = 650,
    private val minScore: Float = 0.3f,
    private val smoothing: Float = 0.45f,
) {
    private class Track(
        val id: Long,
        var box: Box,
        var currency: String,
        var score: Float,
        var raw: String,
        var context: String,
        var hits: Int,
        var lastSeen: Long,
        val votes: ArrayDeque<Double> = ArrayDeque(),
    ) {
        fun amount(): Double = votes.groupingBy { it }.eachCount().maxBy { it.value }.key
    }

    private val tracks = mutableListOf<Track>()
    private var nextId = 1L
    /** Ids that became stable during the latest [update]; used for the "lock" haptic. */
    var newlyStable: List<Long> = emptyList()
        private set

    fun reset() { tracks.clear(); newlyStable = emptyList() }

    fun update(candidates: List<Candidate>, nowMs: Long, viewWidth: Float, viewHeight: Float): List<TrackedPrice> {
        val fresh = mutableListOf<Long>()
        val unmatched = tracks.toMutableSet()
        for (c in candidates.filter { it.score >= minScore }.sortedByDescending { it.score }) {
            val best = unmatched.maxByOrNull { matchScore(it, c) }?.takeIf { matchScore(it, c) > 0.25f }
            if (best != null) {
                unmatched.remove(best)
                best.box = best.box.lerp(c.box, smoothing)
                best.currency = c.currency
                best.score = best.score * 0.6f + c.score * 0.4f
                best.raw = c.raw
                best.context = c.context
                best.lastSeen = nowMs
                best.votes.addLast(c.amount); if (best.votes.size > 5) best.votes.removeFirst()
                best.hits++
                if (best.hits == minHits) fresh += best.id
            } else {
                val t = Track(nextId++, c.box, c.currency, c.score, c.raw, c.context, 1, nowMs)
                t.votes.addLast(c.amount)
                tracks += t
                if (minHits <= 1) fresh += t.id
            }
        }
        tracks.removeAll { nowMs - it.lastSeen > holdMs }
        newlyStable = fresh

        val visible = tracks.filter { it.hits >= minHits }
        val primaryId = visible.maxByOrNull { prominence(it, viewWidth, viewHeight) }?.id
        return visible.map {
            TrackedPrice(it.id, it.amount(), it.currency, it.box, it.score, it.raw, it.context, true, it.id == primaryId)
        }
    }

    private fun matchScore(t: Track, c: Candidate): Float {
        val iou = t.box.iou(c.box)
        val dist = abs(t.box.cx - c.box.cx) + abs(t.box.cy - c.box.cy)
        val near = if (dist < max(t.box.height, c.box.height) * 1.5f) 0.3f else 0f
        val sameAmount = if (t.votes.contains(c.amount)) 0.2f else 0f
        return iou + near + sameAmount
    }

    /** Big, confident prices near the centre of the frame are what the user is pointing at. */
    private fun prominence(t: Track, w: Float, h: Float): Float {
        if (w <= 0f || h <= 0f) return t.score
        val size = (t.box.height / h).coerceIn(0f, 0.25f) * 4f
        val dx = abs(t.box.cx - w / 2f) / (w / 2f)
        val dy = abs(t.box.cy - h / 2f) / (h / 2f)
        val centrality = 1f - ((dx + dy) / 2f).coerceIn(0f, 1f)
        return t.score * 0.45f + size * 0.3f + centrality * 0.25f
    }
}
