package app.glint.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceTrackerTest {
    private fun cand(amount: Double, x: Float, score: Float = 0.8f, y: Float = 500f) =
        Candidate(amount, "INR", score, Box(x, y, x + 200f, y + 60f), "₹$amount", "")

    @Test fun needsTwoFramesBeforeShowing() {
        val t = PriceTracker()
        assertTrue(t.update(listOf(cand(499.0, 100f)), 0, 1080f, 1920f).isEmpty())
        val out = t.update(listOf(cand(499.0, 104f)), 33, 1080f, 1920f)
        assertEquals(1, out.size)
        assertEquals(listOf(out[0].id), t.newlyStable)
    }

    @Test fun singleMisreadIsOutvoted() {
        val t = PriceTracker()
        t.update(listOf(cand(499.0, 100f)), 0, 1080f, 1920f)
        t.update(listOf(cand(499.0, 100f)), 33, 1080f, 1920f)
        val out = t.update(listOf(cand(489.0, 101f)), 66, 1080f, 1920f)
        assertEquals(499.0, out.single().amount, 0.0)
    }

    @Test fun holdsThroughABlurryFrameThenDrops() {
        val t = PriceTracker(holdMs = 500)
        t.update(listOf(cand(499.0, 100f)), 0, 1080f, 1920f)
        t.update(listOf(cand(499.0, 100f)), 33, 1080f, 1920f)
        assertEquals(1, t.update(emptyList(), 300, 1080f, 1920f).size)
        assertEquals(0, t.update(emptyList(), 900, 1080f, 1920f).size)
    }

    @Test fun primaryIsTheCentredOne() {
        val t = PriceTracker()
        val frame = listOf(cand(10.0, 20f, y = 50f), cand(20.0, 440f, y = 930f))
        t.update(frame, 0, 1080f, 1920f)
        val out = t.update(frame, 33, 1080f, 1920f)
        assertEquals(20.0, out.single { it.primary }.amount, 0.0)
    }

    @Test fun lowScoreIgnored() {
        val t = PriceTracker()
        t.update(listOf(cand(7.0, 100f, score = 0.1f)), 0, 1080f, 1920f)
        assertTrue(t.update(listOf(cand(7.0, 100f, score = 0.1f)), 33, 1080f, 1920f).isEmpty())
    }
}
