package app.glint.scan

import app.glint.currency.CurrencyCatalog

/**
 * What the text itself says about the currency of a price.
 */
sealed interface CurrencyHint {
    /** An unambiguous marker such as "S$", "₹", "INR", "€". */
    data class Explicit(val code: String) : CurrencyHint

    /** A marker shared by several currencies ("$", "¥", "kr", "Rs"). */
    data class Family(val family: SymbolFamily) : CurrencyHint

    data object None : CurrencyHint
}

enum class SymbolFamily(val members: List<String>) {
    DOLLAR(listOf("USD", "SGD", "AUD", "CAD", "NZD", "HKD", "TWD", "MXN", "BND", "FJD", "JMD", "TTD", "BSD", "BBD", "BZD", "LRD", "NAD", "GYD", "SRD", "SBD", "KYD", "XCD")),
    YEN(listOf("JPY", "CNY")),
    KRONE(listOf("SEK", "NOK", "DKK", "ISK")),
    RUPEE(listOf("INR", "PKR", "LKR", "NPR", "MUR", "SCR")),
    POUND(listOf("GBP", "EGP", "GIP", "FKP", "SHP")),
    PESO(listOf("PHP", "MXN", "ARS", "CLP", "COP", "UYU", "DOP", "CUP")),
}

data class PriceMatch(
    val amount: Double,
    val hint: CurrencyHint,
    /** 0..1 — how much this looks like a price rather than some other number. */
    val score: Float,
    /** Character range of the whole match (marker + number) within the line. */
    val start: Int,
    val end: Int,
    val raw: String,
) {
    /** Picks the final currency using the user's scan currency to break ties. */
    fun resolveCurrency(fallback: String): String = when (val h = hint) {
        is CurrencyHint.Explicit -> h.code
        is CurrencyHint.Family -> if (fallback in h.family.members) fallback else h.family.members.first()
        CurrencyHint.None -> fallback
    }
}

/**
 * Turns one line of OCR text into price candidates. Pure Kotlin, no Android types,
 * so it is fully unit tested (see PriceParserTest).
 */
object PriceParser {

    // Marker text -> hint. Symbols are matched case-sensitively, letter codes case-insensitively.
    private val explicitMarkers: Map<String, String> = buildMap {
        put("S$", "SGD"); put("SG$", "SGD"); put("US$", "USD"); put("U\$S", "USD")
        put("HK$", "HKD"); put("NT$", "TWD"); put("A$", "AUD"); put("AU$", "AUD")
        put("NZ$", "NZD"); put("C$", "CAD"); put("CA$", "CAD"); put("MX$", "MXN"); put("R$", "BRL")
        put("B$", "BND")
        put("₹", "INR"); put("€", "EUR"); put("₩", "KRW"); put("฿", "THB"); put("₱", "PHP")
        put("₫", "VND"); put("₺", "TRY"); put("₽", "RUB"); put("₪", "ILS"); put("৳", "BDT")
        put("₦", "NGN"); put("₴", "UAH"); put("₸", "KZT"); put("₮", "MNT"); put("₭", "LAK")
        put("៛", "KHR"); put("₵", "GHS"); put("₾", "GEL"); put("₼", "AZN"); put("₲", "PYG")
        put("₡", "CRC"); put("円", "JPY"); put("元", "CNY"); put("원", "KRW"); put("บาท", "THB")
        put("RM", "MYR"); put("Rp", "IDR"); put("zł", "PLN"); put("Kč", "CZK"); put("Ft", "HUF")
        put("Dhs", "AED"); put("Dh", "AED"); put("RMB", "CNY"); put("Rs.", "INR")
        put("CHF", "CHF"); put("Fr.", "CHF"); put("lei", "RON"); put("KSh", "KES"); put("E£", "EGP")
    }
    private val familyMarkers: Map<String, SymbolFamily> = mapOf(
        "$" to SymbolFamily.DOLLAR, "¥" to SymbolFamily.YEN, "￥" to SymbolFamily.YEN,
        "kr" to SymbolFamily.KRONE, "kr." to SymbolFamily.KRONE,
        "Rs" to SymbolFamily.RUPEE, "₨" to SymbolFamily.RUPEE, "Re" to SymbolFamily.RUPEE,
        "£" to SymbolFamily.POUND, "P" to SymbolFamily.PESO,
    )
    /** ISO codes that are also everyday English words; never treated as currency on their own. */
    private val isoStopWords = setOf(
        "ALL", "TOP", "CUP", "PEN", "MOP", "BAM", "GEL", "MAD", "BOB", "SOS", "LAK", "MRU",
        "NIO", "BIF", "STD", "GMD", "HNL", "WST", "SLL",
    )
    private val isoCodes: Set<String> = CurrencyCatalog.all.map { it.code }.toSet()

    private val markersByLength: List<String> =
        (explicitMarkers.keys + familyMarkers.keys).sortedByDescending { it.length }

    private val keywordHints = listOf(
        "mrp", "price", "total", "now", "only", "sale", "rrp", "offer", "deal", "cost", "pay",
        "per", "each", "net", "amount", "special", "promo", "was", "save",
    )
    private val indianKeywords = listOf("mrp", "m.r.p", "incl. of all taxes", "inclusive of all taxes")

    private val units = listOf(
        "%", "kg", "mg", "g", "gm", "gms", "ml", "l", "ltr", "cl", "cm", "mm", "m", "km", "x", "pcs", "pc",
        "gb", "tb", "mb", "mah", "w", "v", "hz", "mp", "in", "inch", "\"", "°", "yrs", "yr", "min",
        "mins", "hrs", "hr", "h", "s", "sec", "kcal", "cal", "oz", "lb", "lbs", "pack", "pk", "k",
        "st", "nd", "rd", "th", "am", "pm", "mins", "days", "day", "months", "kwh", "fl",
    ).sortedByDescending { it.length }

    fun parse(line: String): List<PriceMatch> {
        val text = normalize(line)
        val lower = text.lowercase()
        val lineIsIndian = indianKeywords.any { it in lower }
        val results = mutableListOf<PriceMatch>()
        var i = 0
        while (i < text.length) {
            if (!text[i].isDigit()) { i++; continue }
            val numEnd = scanNumber(text, i)
            val span = NumberSpan(i, numEnd)
            i = numEnd
            match(text, lower, span, lineIsIndian)?.let(results::add)
        }
        return results
    }

    private data class NumberSpan(val start: Int, val end: Int)

    /** Fixes the commonest OCR confusions inside numbers and unifies odd spacing/punctuation. */
    internal fun normalize(s: String): String {
        val c = s.map {
            when (it) {
                ' ', ' ', ' ', ' ' -> ' '
                '，' -> ','; '．' -> '.'; '‚' -> ','
                else -> it
            }
        }.toCharArray()
        fun digitAt(j: Int) = j in c.indices && c[j].isDigit()
        fun sepAt(j: Int) = j in c.indices && (c[j] == '.' || c[j] == ',')
        repeat(2) { // two passes so "1OO" -> "100"
            for (j in c.indices) {
                val leftNum = digitAt(j - 1) || (sepAt(j - 1) && digitAt(j - 2))
                val rightNum = digitAt(j + 1) || (sepAt(j + 1) && digitAt(j + 2))
                if (!(leftNum && rightNum)) continue
                when (c[j]) {
                    'O', 'o', 'D', 'Q' -> c[j] = '0'
                    'l', 'I', '|' -> c[j] = '1'
                }
            }
        }
        return String(c)
    }

    private fun scanNumber(t: String, start: Int): Int {
        var j = start
        while (j < t.length) {
            val ch = t[j]
            if (ch.isDigit()) { j++; continue }
            if (ch in ".,'’" && j + 1 < t.length && t[j + 1].isDigit()) { j++; continue }
            // A single space only acts as a thousands separator before exactly three digits: "1 299,00".
            if (ch == ' ' && j + 3 < t.length + 1 && j + 1 < t.length) {
                val run = t.drop(j + 1).takeWhile { it.isDigit() }.length
                val prevRun = t.substring(start, j).takeLastWhile { it.isDigit() }.length
                if (run == 3 && prevRun in 1..3 && t.substring(start, j).none { it == '.' || it == ',' }) { j++; continue }
            }
            break
        }
        return j
    }

    private fun match(text: String, lower: String, span: NumberSpan, lineIsIndian: Boolean): PriceMatch? {
        val raw = text.substring(span.start, span.end)

        // Context rejection: dates, times, phone numbers, model numbers, ranges.
        val before = text.getOrNull(span.start - 1)
        val after = text.getOrNull(span.end)
        if (before != null && (before.isLetter() && before !in "$€£¥₹₩฿₱₫" && !endsWithMarker(text, span.start))) {
            // "A320", "iPhone15", "x2" — glued to letters, not a price.
            return null
        }
        if (before == '#' || before == '+' || before == ':' || before == '/' || before == '-') return null
        if (after == ':' || (after == '/' && text.getOrNull(span.end + 1)?.isDigit() == true)) return null
        if (after == '-' && text.getOrNull(span.end + 1)?.isDigit() == true) return null
        if (after != null && after.isLetter() && !startsWithMarker(text, span.end) && !startsWithUnit(lower, span.end)) {
            // "12abc" – glued to a word that is neither a currency nor a unit.
            if (!(after == 'k' || after == 'K')) return null
        }
        if (startsWithUnit(lower, skipSpaces(text, span.end, 1))) return null

        val pre = markerBefore(text, span.start)
        val post = if (pre == null) markerAfter(text, span.end) else null
        val iso = if (pre == null && post == null) isoNear(text, span) else null
        val hint: CurrencyHint = (pre ?: post ?: iso)?.second ?: CurrencyHint.None
        val hasMarker = hint != CurrencyHint.None

        val amountInfo = parseAmount(raw, explicitCode = (hint as? CurrencyHint.Explicit)?.code) ?: return null
        val (amount, hasDecimals) = amountInfo
        if (amount <= 0.0 || amount >= 1e10) return null

        val digitCount = raw.count { it.isDigit() }
        val plainDigits = raw.all { it.isDigit() }
        if (!hasMarker && plainDigits && digitCount >= 7) return null // barcodes, phones
        if (!hasMarker && plainDigits && digitCount == 4 && amount in 1900.0..2099.0) return null // years
        if (digitCount > 12) return null

        val dashSuffix = Regex("""^\s?(/-|/=|\.-|,-|,—|\.—)""").find(text.substring(span.end))
        val windowStart = (span.start - 14).coerceAtLeast(0)
        val leftWindow = lower.substring(windowStart, span.start)
        val keyword = keywordHints.any { k -> Regex("""\b${Regex.escape(k)}\b""").containsMatchIn(leftWindow) }
        val indianHint = lineIsIndian || indianKeywords.any { it in leftWindow }

        var finalHint = hint
        if (finalHint == CurrencyHint.None && (indianHint || dashSuffix != null)) {
            // "MRP 499" and "499/-" are distinctly South-Asian price conventions.
            finalHint = CurrencyHint.Family(SymbolFamily.RUPEE)
        }

        var score = 0.15f
        score += when (hint) {
            is CurrencyHint.Explicit -> 0.6f
            is CurrencyHint.Family -> 0.5f
            CurrencyHint.None -> 0f
        }
        if (dashSuffix != null) score += 0.35f
        if (keyword) score += 0.25f
        if (indianHint && hint == CurrencyHint.None) score += 0.2f
        if (hasDecimals) {
            score += 0.2f
            val cents = raw.takeLast(2)
            if (cents in setOf("99", "95", "90", "49", "50", "00")) score += 0.05f
        }
        if (!hasMarker && !hasDecimals && digitCount == 1) score -= 0.1f

        val matchStart = pre?.first ?: span.start
        val matchEnd = maxOf(span.end + (dashSuffix?.value?.length ?: 0), post?.first ?: span.end)
        return PriceMatch(
            amount = amount,
            hint = finalHint,
            score = score.coerceIn(0f, 1f),
            start = matchStart,
            end = matchEnd,
            raw = text.substring(matchStart, matchEnd).trim(),
        )
    }

    /**
     * Parses a numeric string with unknown thousands/decimal conventions.
     * Returns (amount, hadDecimalPart) or null when it can't be a price.
     */
    internal fun parseAmount(raw: String, explicitCode: String? = null): Pair<Double, Boolean>? {
        val cleaned = raw.replace("'", "").replace("’", "").replace(" ", "")
        val threeDecimals = explicitCode != null && (CurrencyCatalog[explicitCode]?.decimals == 3)
        val dots = cleaned.count { it == '.' }
        val commas = cleaned.count { it == ',' }
        if (dots == 0 && commas == 0) return cleaned.toDoubleOrNull()?.let { it to false }

        val last = maxOf(cleaned.lastIndexOf('.'), cleaned.lastIndexOf(','))
        val digitsAfterLast = cleaned.length - last - 1
        val lastSep = cleaned[last]

        val decimalSep: Char? = when {
            dots > 0 && commas > 0 -> if (digitsAfterLast <= 2 || (digitsAfterLast == 3 && threeDecimals)) lastSep else null
            dots + commas > 1 -> null // same separator repeated => grouping only
            digitsAfterLast in 1..2 -> lastSep
            digitsAfterLast == 3 && (threeDecimals || cleaned.startsWith("0")) -> lastSep
            digitsAfterLast == 3 -> null
            else -> return null // "12.3456" is not a price
        }
        if (dots > 0 && commas > 0 && decimalSep == null) return null

        val intPart = if (decimalSep != null) cleaned.substring(0, last) else cleaned
        val fracPart = if (decimalSep != null) cleaned.substring(last + 1) else ""
        if (!validGrouping(intPart)) return null
        val digits = intPart.filter { it.isDigit() }
        val value = "$digits${if (fracPart.isNotEmpty()) ".$fracPart" else ""}".toDoubleOrNull() ?: return null
        return value to fracPart.isNotEmpty()
    }

    /** Accepts western 1,234,567 / 1.234.567 and Indian 12,34,567 grouping. */
    private fun validGrouping(intPart: String): Boolean {
        val groups = intPart.split(',', '.')
        if (groups.size == 1) return groups[0].isNotEmpty()
        if (groups[0].isEmpty() || groups[0].length > 3) return false
        if (groups.last().length != 3) return false
        val middle = groups.drop(1).dropLast(1)
        val western = middle.all { it.length == 3 }
        val indian = middle.all { it.length == 2 } && groups[0].length <= 2
        return western || indian
    }

    private fun skipSpaces(t: String, from: Int, max: Int): Int {
        var j = from
        var n = 0
        while (j < t.length && t[j] == ' ' && n < max) { j++; n++ }
        return j
    }

    private fun startsWithUnit(lower: String, at: Int): Boolean {
        if (at >= lower.length) return false
        for (u in units) {
            if (lower.startsWith(u, at)) {
                val next = lower.getOrNull(at + u.length)
                if (next == null || !next.isLetter()) return true
            }
        }
        return false
    }

    private fun endsWithMarker(t: String, end: Int): Boolean = markerBefore(t, end) != null
    private fun startsWithMarker(t: String, start: Int): Boolean = markerAfter(t, start) != null

    private fun hintFor(marker: String): CurrencyHint =
        explicitMarkers[marker]?.let { CurrencyHint.Explicit(it) }
            ?: familyMarkers[marker]?.let { CurrencyHint.Family(it) }
            ?: CurrencyHint.None

    private fun isWordChar(c: Char?) = c != null && c.isLetterOrDigit()

    /** Marker immediately before a number, allowing one space: "₹ 1,299", "S$12", "Rs.499". */
    private fun markerBefore(t: String, numStart: Int): Pair<Int, CurrencyHint>? {
        var end = numStart
        if (end > 0 && t[end - 1] == ' ') end--
        for (m in markersByLength) {
            val s = end - m.length
            if (s < 0) continue
            val ok = if (m.first().isLetter()) t.regionMatches(s, m, 0, m.length, ignoreCase = m.length > 1 && m != "P")
            else t.regionMatches(s, m, 0, m.length)
            if (!ok) continue
            // Letter markers must start a word ("Rs 50" yes, "Mrs 50" no).
            if (m.first().isLetter() && isWordChar(t.getOrNull(s - 1))) continue
            if (m == "P" && end == numStart) { /* "P250" Philippine style */ } else if (m == "P") continue
            return s to hintFor(m)
        }
        // A bare ISO code before the number: "INR 2,499", "SGD12.90".
        val iso = Regex("""([A-Za-z]{3})\s?$""").find(t.substring(0, numStart))
        if (iso != null) {
            val code = iso.groupValues[1]
            if (code == code.uppercase() || code.uppercase() in setOf("INR", "SGD", "USD", "EUR", "GBP", "MYR", "THB", "JPY", "AUD")) {
                val up = code.uppercase()
                if (up in isoCodes && up !in isoStopWords && !isWordChar(t.getOrNull(iso.range.first - 1))) {
                    return iso.range.first to CurrencyHint.Explicit(up)
                }
            }
        }
        return null
    }

    /** Marker right after a number: "1.299,00 €", "3000円", "12 kr", "450 INR". Returns (endIndex, hint). */
    private fun markerAfter(t: String, numEnd: Int): Pair<Int, CurrencyHint>? {
        val s = skipSpaces(t, numEnd, 1)
        for (m in markersByLength) {
            if (m == "P" || m == "Re" || m == "Rs" || m == "Rs.") continue // prefix-only markers
            if (m.endsWith("$") && m.length > 1) continue // "S$" etc. are prefix-only
            val ok = if (m.first().isLetter()) t.regionMatches(s, m, 0, m.length, ignoreCase = true)
            else t.regionMatches(s, m, 0, m.length)
            if (!ok) continue
            if (m.last().isLetter() && isWordChar(t.getOrNull(s + m.length))) continue
            return (s + m.length) to hintFor(m)
        }
        val iso = Regex("""^([A-Z]{3})(?![A-Za-z])""").find(t.substring(s))
        if (iso != null) {
            val code = iso.groupValues[1]
            if (code in isoCodes && code !in isoStopWords) return (s + 3) to CurrencyHint.Explicit(code)
        }
        return null
    }

    /** Fallback: an ISO code a few characters away, e.g. "Price (SGD): 12.90". */
    private fun isoNear(t: String, span: NumberSpan): Pair<Int, CurrencyHint>? {
        val from = (span.start - 12).coerceAtLeast(0)
        val window = t.substring(from, span.start)
        val m = Regex("""\b([A-Z]{3})\b""").findAll(window).lastOrNull() ?: return null
        val code = m.groupValues[1]
        if (code !in isoCodes || code in isoStopWords) return null
        return (from + m.range.first) to CurrencyHint.Explicit(code)
    }
}
