package app.glint.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceParserTest {

    private fun best(line: String, fallback: String = "SGD"): Pair<Double, String>? =
        PriceParser.parse(line).maxByOrNull { it.score }?.let { it.amount to it.resolveCurrency(fallback) }

    private fun assertPrice(line: String, amount: Double, code: String, fallback: String = "SGD") {
        val got = best(line, fallback)
        assertEquals("amount for \"$line\"", amount, got?.first ?: Double.NaN, 0.0001)
        assertEquals("currency for \"$line\"", code, got?.second)
    }

    private fun assertNoPrice(line: String) {
        val got = PriceParser.parse(line)
        assertTrue("expected no price in \"$line\" but got $got", got.isEmpty())
    }

    // ---- India -------------------------------------------------------------------------

    @Test fun rupeeSymbol() = assertPrice("₹1,299", 1299.0, "INR")
    @Test fun rupeeSymbolWithSpace() = assertPrice("₹ 499", 499.0, "INR")
    @Test fun rupeeDecimals() = assertPrice("₹2,499.00", 2499.0, "INR")
    @Test fun lakhGrouping() = assertPrice("₹1,25,000", 125000.0, "INR")
    @Test fun lakhGroupingLarge() = assertPrice("₹12,34,567.50", 1234567.5, "INR")
    @Test fun rsDot() = assertPrice("Rs. 450", 450.0, "INR")
    @Test fun rsNoSpace() = assertPrice("Rs450", 450.0, "INR")
    @Test fun inrCode() = assertPrice("INR 2,499", 2499.0, "INR")
    @Test fun mrpImpliesRupee() = assertPrice("MRP 499", 499.0, "INR")
    @Test fun mrpWithTaxes() = assertPrice("M.R.P. ₹ 1,099.00 (Incl. of all taxes)", 1099.0, "INR")
    @Test fun slashDash() = assertPrice("Price 350/-", 350.0, "INR")
    @Test fun rsFamilyRespectsFallback() = assertPrice("Rs 500", 500.0, "PKR", fallback = "PKR")

    // ---- Singapore / dollars -------------------------------------------------------------

    @Test fun sgdSymbol() = assertPrice("S$12.90", 12.9, "SGD")
    @Test fun sgdCodeAfter() = assertPrice("12.90 SGD", 12.9, "SGD")
    @Test fun bareDollarUsesFallbackDollar() = assertPrice("$4.50", 4.5, "SGD", fallback = "SGD")
    @Test fun bareDollarDefaultsToUsdWhenFallbackIsNotDollar() = assertPrice("$4.50", 4.5, "USD", fallback = "INR")
    @Test fun usDollar() = assertPrice("US$ 19.99", 19.99, "USD")
    @Test fun hawkerMenu() = assertPrice("Chicken Rice 4.50", 4.5, "SGD")

    // ---- Europe / Asia ---------------------------------------------------------------------

    @Test fun euroSuffixComma() = assertPrice("1.299,00 €", 1299.0, "EUR")
    @Test fun euroPrefix() = assertPrice("€9,99", 9.99, "EUR")
    @Test fun euroSpaceGrouping() = assertPrice("1 299,00 €", 1299.0, "EUR")
    @Test fun yenKanji() = assertPrice("3,000円", 3000.0, "JPY")
    @Test fun yenSymbolFallbackCny() = assertPrice("¥88", 88.0, "CNY", fallback = "CNY")
    @Test fun yenSymbolDefaultJpy() = assertPrice("¥1,200", 1200.0, "JPY")
    @Test fun ringgit() = assertPrice("RM 15.90", 15.9, "MYR")
    @Test fun baht() = assertPrice("฿250", 250.0, "THB")
    @Test fun rupiahDots() = assertPrice("Rp 25.000", 25000.0, "IDR")
    @Test fun pound() = assertPrice("£3.49", 3.49, "GBP")
    @Test fun kroner() = assertPrice("49,95 kr", 49.95, "SEK", fallback = "SEK")
    @Test fun swissApostrophe() = assertPrice("CHF 1'250.00", 1250.0, "CHF")
    @Test fun kuwaitiThreeDecimals() = assertPrice("KWD 1.250", 1.25, "KWD")

    // ---- OCR noise ------------------------------------------------------------------------

    @Test fun letterOInsideNumber() = assertPrice("₹1,O99", 1099.0, "INR")
    @Test fun letterLInsideNumber() = assertPrice("S$1l.50", 11.5, "SGD")

    // ---- Things that are NOT prices ------------------------------------------------------------

    @Test fun weight() = assertNoPrice("500g")
    @Test fun volume() = assertNoPrice("Net Vol 250 ml")
    @Test fun percent() = assertNoPrice("20% off")
    @Test fun date() = assertNoPrice("12/05/2026")
    @Test fun time() = assertNoPrice("10:30")
    @Test fun barcode() = assertNoPrice("8901234567890")
    @Test fun phone() = assertNoPrice("+65 61234567")
    @Test fun year() = assertNoPrice("Since 1998")
    @Test fun modelNumber() = assertNoPrice("Galaxy A55")
    @Test fun storage() = assertNoPrice("256 GB")

    // ---- Scoring -------------------------------------------------------------------------------

    @Test fun explicitBeatsBare() {
        val matches = PriceParser.parse("2 for ₹199")
        val best = matches.maxBy { it.score }
        assertEquals(199.0, best.amount, 0.0)
    }

    @Test fun multiplePricesOnOneLine() {
        val m = PriceParser.parse("Was S$29.90 Now S$19.90")
        assertEquals(listOf(29.9, 19.9), m.map { it.amount })
    }

    @Test fun parseAmountRules() {
        assertEquals(1299.0, PriceParser.parseAmount("1,299")!!.first, 0.0)
        assertEquals(12.5, PriceParser.parseAmount("12,5")!!.first, 0.0)
        assertEquals(0.5, PriceParser.parseAmount("0.500")!!.first, 0.0)
        assertEquals(null, PriceParser.parseAmount("12.3456"))
        assertEquals(null, PriceParser.parseAmount("1,2,3"))
    }
}
