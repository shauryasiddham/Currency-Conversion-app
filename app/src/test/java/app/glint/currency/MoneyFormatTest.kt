package app.glint.currency

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyFormatTest {
    private fun f(a: Double, c: String) = MoneyFormat.format(a, CurrencyCatalog[c]!!)
    @Test fun indianGrouping() = assertEquals("₹12,34,567.50", f(1234567.5, "INR"))
    @Test fun wholeHasNoCents() = assertEquals("₹1,299", f(1299.0, "INR"))
    @Test fun centsKept() = assertEquals("S$19.81", f(19.81, "SGD"))
    @Test fun smallWholeKeepsCents() = assertEquals("S$0.46", f(0.46, "SGD"))
    @Test fun yenNoDecimals() = assertEquals("¥3,000", f(2999.6, "JPY"))
    @Test fun letterSymbolGetsSpace() = assertEquals("RM 15.90", f(15.9, "MYR"))
    @Test fun conversion() {
        val r = RatesSnapshot("USD", 0, "t", mapOf("USD" to 1.0, "SGD" to 1.29, "INR" to 84.6))
        assertEquals(19.81, r.convert(1299.0, "INR", "SGD")!!, 0.01)
    }
}
