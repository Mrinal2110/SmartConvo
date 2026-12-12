package app.smartconvo.engine.table

import java.math.BigDecimal
import java.math.RoundingMode

/** An amount read from a cell: sign, currency as printed (Rs, ₹, $…) and value. */
data class Amount(val value: BigDecimal, val currency: String?, val signed: Boolean) {
    val isNegative: Boolean get() = value.signum() < 0
}

/** Reading and writing money in table cells ("- Rs.1,624.00", "+ Rs.7.00", "2,000.00", "$20.00"). */
object Money {
    private val AMOUNT = Regex(
        "(?<![\\w.,])([+\\-−–])?\\s*(Rs\\.?|INR|₹|\\$|USD|US\\$|€|£)?\\s*(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+\\.\\d{1,2}|\\d+)(?:\\s*(Cr|Dr|CR|DR))?(?![\\w,])",
    )
    private val CURRENCY = Regex("Rs\\.?|INR|₹|\\$|USD|€|£")

    /** True when the cell is an amount (and not a date, an ID or a sentence). */
    fun isMoney(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 40 || t.contains('\n')) return false
        val m = AMOUNT.find(t) ?: return false
        val hasMark = m.groupValues[2].isNotEmpty() || m.groupValues[3].contains('.') || m.groupValues[3].contains(',')
        return hasMark && t.count { it.isLetter() } <= 12
    }

    fun parse(text: String): Amount? {
        val t = text.trim()
        val m = AMOUNT.findAll(t).firstOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[3].contains('.') || it.groupValues[3].contains(',') }
            ?: return null
        var v = BigDecimal(m.groupValues[3].replace(",", ""))
        val sign = m.groupValues[1]
        val crdr = m.groupValues[4].lowercase()
        val negative = sign == "-" || sign == "−" || sign == "–" || crdr == "dr"
        if (negative) v = v.negate()
        return Amount(v, m.groupValues[2].ifEmpty { null }?.let(::normalCurrency), sign.isNotEmpty() || crdr.isNotEmpty())
    }

    fun currencyIn(text: String): String? = CURRENCY.find(text)?.value?.let(::normalCurrency)

    private fun normalCurrency(c: String): String = when (c.trimEnd('.').uppercase()) {
        "RS", "INR", "₹" -> "Rs"
        "USD", "US$", "$" -> "$"
        else -> c
    }

    /**
     * "Rs 1,62,206.00" (Indian grouping for rupees), "$1,530.00" otherwise. [sign] adds "+" or "−".
     */
    fun format(v: BigDecimal, currency: String?, sign: Boolean = false): String {
        val abs = v.abs().setScale(2, RoundingMode.HALF_UP)
        val whole = abs.toBigInteger().toString()
        val cents = abs.toPlainString().substringAfter('.', "00")
        val grouped = if (currency == "Rs") indian(whole) else whole.reversed().chunked(3).joinToString(",").reversed()
        val prefix = when (currency) {
            null -> ""
            "$" -> "$"
            "Rs" -> "Rs "
            else -> "$currency "
        }
        val s = if (!sign) "" else if (v.signum() < 0) "−" else "+"
        return "$s$prefix$grouped.$cents"
    }

    private fun indian(whole: String): String {
        if (whole.length <= 3) return whole
        val last3 = whole.takeLast(3)
        val rest = whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "$rest,$last3"
    }
}
