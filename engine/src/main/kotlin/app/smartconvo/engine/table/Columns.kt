package app.smartconvo.engine.table

/** What a column holds, from its header words (and, for unnamed columns, its cells). */
enum class ColumnRole { DATE, VALUE_DATE, DETAILS, DEBIT, CREDIT, AMOUNT, BALANCE, REFERENCE, QUANTITY, UNIT_PRICE, ITEM, OTHER }

object Columns {
    fun roleOf(header: String): ColumnRole {
        val h = header.lowercase()
        return when {
            Regex("value\\s*date|posting\\s*date|posted").containsMatchIn(h) -> ColumnRole.VALUE_DATE
            Regex("\\bdate\\b|\\btxn\\s*dt\\b").containsMatchIn(h) -> ColumnRole.DATE
            Regex("balance").containsMatchIn(h) -> ColumnRole.BALANCE
            Regex("debit|withdraw|\\bdr\\b|paid\\s*out|money\\s*out").containsMatchIn(h) -> ColumnRole.DEBIT
            Regex("credit|deposit|\\bcr\\b|paid\\s*in|money\\s*in").containsMatchIn(h) -> ColumnRole.CREDIT
            Regex("unit\\s*price|\\brate\\b|price\\s*each|^price$").containsMatchIn(h) -> ColumnRole.UNIT_PRICE
            Regex("\\bqty\\b|quantity|\\bunits?\\b").containsMatchIn(h) -> ColumnRole.QUANTITY
            Regex("\\bref|cheque|chq|utr").containsMatchIn(h) -> ColumnRole.REFERENCE
            Regex("details|description|narration|particulars|remarks").containsMatchIn(h) -> ColumnRole.DETAILS
            Regex("amount|total|price|charge|fee|cost").containsMatchIn(h) -> ColumnRole.AMOUNT
            Regex("item|product|service").containsMatchIn(h) -> ColumnRole.ITEM
            else -> ColumnRole.OTHER
        }
    }
}
