package app.glint.currency

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * An ISO-4217 currency.
 * @param decimals minor-unit digits used when displaying amounts (0 for JPY, 3 for KWD…).
 */
data class Currency(
    val code: String,
    val name: String,
    val symbol: String,
    val flag: String,
    val decimals: Int,
)

object MoneyFormat {
    /**
     * Formats an amount for display. INR uses Indian lakh grouping (1,25,000),
     * which is what people in India expect to read.
     */
    fun format(amount: Double, currency: Currency, withSymbol: Boolean = true, compact: Boolean = false): String {
        // "₹1,299" not "₹1,299.00": cents are only shown when there are some.
        val whole = kotlin.math.abs(amount - kotlin.math.round(amount)) < 0.005
        val decimals = when {
            compact && kotlin.math.abs(amount) >= 1000 -> 0
            whole && kotlin.math.abs(amount) >= 1 -> 0
            else -> currency.decimals
        }
        val rounded = BigDecimal.valueOf(amount).setScale(decimals, RoundingMode.HALF_UP)
        val number = if (currency.code == "INR") indian(rounded, decimals) else western(rounded, decimals)
        if (!withSymbol) return number
        val sym = currency.symbol
        // Letter-based symbols read better with a thin space: "RM 12.90", "CHF 4.50".
        val glue = if (sym.last().isLetter()) " " else ""
        return if (number.startsWith("-")) "-$sym$glue${number.drop(1)}" else "$sym$glue$number"
    }

    private fun western(value: BigDecimal, decimals: Int): String {
        val pattern = if (decimals == 0) "#,##0" else "#,##0." + "0".repeat(decimals)
        return DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(value)
    }

    private fun indian(value: BigDecimal, decimals: Int): String {
        val negative = value.signum() < 0
        val plain = value.abs().toPlainString()
        val intPart = plain.substringBefore('.')
        val frac = if (decimals > 0) "." + plain.substringAfter('.', "").padEnd(decimals, '0') else ""
        val grouped = if (intPart.length <= 3) intPart else {
            val last3 = intPart.takeLast(3)
            val rest = intPart.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$rest,$last3"
        }
        return (if (negative) "-" else "") + grouped + frac
    }
}
