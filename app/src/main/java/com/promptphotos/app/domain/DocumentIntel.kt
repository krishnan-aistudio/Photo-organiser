/*
  FILE OVERVIEW
  Document intelligence from OCR text: is this a bill, invoice, receipt, ticket, identity document
  or general document, and what are its merchant, date, total, currency and reference number.
  Simple, explainable rules; results are shown for review and the user can correct them.
*/

package com.promptphotos.app.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** The smart collection a document belongs to. */
enum class DocCollection(val key: String, val title: String, val description: String) {
    BILLS("bills", "Bills", "Electricity, phone, water, gas and other bills."),
    INVOICES("invoices", "Shopping invoices", "Invoices and shop receipts."),
    TICKETS("tickets", "Travel tickets", "Train, flight and bus tickets, boarding passes and bookings."),
    IDENTITY("identity", "Identity & other documents", "ID cards and official papers. No ID numbers are extracted."),
    SCANNED("scanned", "General scanned documents", "Pages, notes and other photos with a lot of text."),
}

/** A document type and the collection (album) it belongs to. */
enum class DocType(val key: String, val title: String, val collection: DocCollection) {
    BILL("bill", "Bill", DocCollection.BILLS),
    INVOICE("invoice", "Invoice", DocCollection.INVOICES),
    RECEIPT("receipt", "Receipt", DocCollection.INVOICES),
    TICKET("ticket", "Ticket / booking", DocCollection.TICKETS),
    IDENTITY("identity", "Identity / official document", DocCollection.IDENTITY),
    GENERAL("general", "Document", DocCollection.SCANNED);

    /** Bills, invoices and receipts are treated alike for "Receipts". */
    val isReceiptLike: Boolean get() = this == BILL || this == INVOICE || this == RECEIPT

    companion object {
        /** Look-up from the key saved in the database. */
        fun of(key: String?): DocType? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Details read from a document or screenshot's text. Every field is a best guess from OCR:
 * the app shows them for review and the user can correct them ([userEdited]).
 */
data class DocInfo(
    /** What kind of document (null for non-documents). */
    val type: DocType? = null,
    /** For screenshots: what they show. */
    val screenshotType: ScreenshotType? = null,
    /** Shop or organisation name. */
    val merchant: String? = null,
    /** Start of the day, in milliseconds, in the phone's time zone. */
    val date: Long? = null,
    /** Plain number with a dot for decimals, e.g. "1249.50". */
    val amount: String? = null,
    /** Currency code such as INR or USD. */
    val currency: String? = null,
    /** Invoice/order/transaction/booking number. */
    val reference: String? = null,
    /** True once the user corrected the details; scans never overwrite them. */
    val userEdited: Boolean = false,
)

/**
 * Finds documents and receipts and pulls out their key fields with simple, explainable rules.
 * Works on the text ML Kit read on the phone. Results are suggestions, never facts.
 */
object DocumentIntel {
    /** Text shorter than this is not treated as a document. */
    const val MIN_DOC_TEXT = 60

    /** Phrases that point to each document type. */
    private val TYPE_WORDS: List<Pair<DocType, List<String>>> = listOf(
        DocType.IDENTITY to listOf(
            "government of india", "aadhaar", "unique identification", "income tax department", "permanent account number",
            "passport", "republic of india", "driving licence", "driving license", "election commission", "voter",
            "date of birth", "identity card", "national insurance", "social security",
        ),
        DocType.TICKET to listOf(
            "pnr", "boarding pass", "e-ticket", "eticket", "electronic reservation slip", "irctc", "flight", "departure", "arrival",
            "seat", "coach", "berth", "gate", "train no", "booking id", "passenger", "journey", "bus ticket", "itinerary",
        ),
        DocType.BILL to listOf(
            "electricity", "consumer no", "consumer number", "bill amount", "due date", "units consumed", "meter", "billing period",
            "broadband", "postpaid", "mobile bill", "water bill", "gas bill", "amount due", "previous balance", "late fee",
        ),
        DocType.INVOICE to listOf(
            "tax invoice", "invoice", "gstin", "hsn", "order id", "order no", "sold by", "ship to", "bill to", "qty", "quantity",
            "unit price", "cgst", "sgst", "igst", "vat",
        ),
        DocType.RECEIPT to listOf(
            "receipt", "total", "subtotal", "sub total", "cash", "change", "thank you", "visit again", "card", "tip",
            "amount paid", "payment received", "bill no", "table", "gst",
        ),
    )

    /** What kind of document this text looks like, or null if it isn't one. */
    fun classify(text: String): DocType? {
        val t = normalise(text)
        if (t.length < MIN_DOC_TEXT / 2) return null
        /** Count how many phrases of each type appear. */
        val scores = TYPE_WORDS.map { (type, words) -> type to words.count { t.contains(it) } }
        val best = scores.maxBy { it.second }
        return when {
            // Identity documents only need a strong signal: two different official phrases.
            best.first == DocType.IDENTITY && best.second >= 2 -> DocType.IDENTITY
            scores.first { it.first == DocType.IDENTITY }.second >= 2 -> DocType.IDENTITY
            best.second >= 2 -> best.first
            t.length >= MIN_DOC_TEXT -> DocType.GENERAL
            else -> null
        }
    }

    /** Reads the details from a document's or screenshot's text. Identity documents get no numbers extracted. */
    fun extract(text: String, type: DocType?, zone: ZoneId = ZoneId.systemDefault()): DocInfo {
        // Privacy: nothing is extracted from identity documents.
        if (type == DocType.IDENTITY) return DocInfo(type = type)
        val (amount, currency) = amount(text)
        return DocInfo(
            type = type,
            merchant = merchant(text),
            date = date(text)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            amount = amount,
            currency = currency,
            reference = reference(text),
        )
    }

    // ------------------------------------------------------------------ amount

    /** A number like "1,249.50" or "12,34,567" or "567". */
    private const val NUM = """(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)"""
    /** Currency symbols and codes. */
    private val CUR = """(₹|rs\.?|inr|\$|usd|€|eur|£|gbp)"""
    /** Words that usually precede the total, most specific first. */
    private val KEYED_AMOUNT = listOf(
        "grand total", "total amount", "amount paid", "net payable", "net amount", "amount payable", "total payable",
        "bill amount", "amount due", "total due", "you paid", "paid", "total", "amount",
    )
    /** A currency sign followed by a number. */
    private val CURRENCY_FIRST = Regex("""$CUR\s?$NUM""", RegexOption.IGNORE_CASE)

    /** The total, preferring amounts next to words like "Grand total", then the largest amount with a currency sign. */
    fun amount(text: String): Pair<String?, String?> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Try each keyword in order; the first line containing it with an amount wins.
        for (key in KEYED_AMOUNT) {
            for ((i, line) in lines.withIndex()) {
                val l = line.lowercase()
                val at = l.indexOf(key)
                if (at < 0) continue
                // "Subtotal" must not count as "total".
                if (key == "total" && (l.contains("subtotal") || l.contains("sub total"))) continue
                val rest = line.substring(at + key.length)
                /** The amount is on the same line after the keyword, or on the next line. */
                val found = firstAmount(rest) ?: lines.getOrNull(i + 1)?.let { next -> firstAmount(next) }
                if (found != null) return found.first to (found.second ?: currencyIn(text))
            }
        }
        /** Fallback: the largest amount that has a currency sign. */
        val all = CURRENCY_FIRST.findAll(text).mapNotNull { m -> toPlain(m.groupValues[2])?.let { it to currencyCode(m.groupValues[1]) } }.toList()
        val max = all.maxByOrNull { it.first.toDouble() } ?: return null to null
        return max.first to max.second
    }

    /** First amount in a piece of text, with its currency if one is written. */
    private fun firstAmount(s: String): Pair<String, String?>? {
        CURRENCY_FIRST.find(s)?.let { m -> toPlain(m.groupValues[2])?.let { return it to currencyCode(m.groupValues[1]) } }
        // A bare number right after the keyword, e.g. "Total: 1,249.00" (ignore things like dates).
        val m = Regex("""^[\s:=\-]*$NUM(?![/\-.]\d)""").find(s) ?: return null
        return toPlain(m.groupValues[1])?.let { it to null }
    }

    /** "1,249.5" -> "1249.50"; rejects zero and absurd values. */
    private fun toPlain(n: String): String? {
        val v = n.replace(",", "")
        val d = v.toDoubleOrNull() ?: return null
        if (d <= 0.0 || d > 100_000_000) return null
        return if (v.contains('.')) String.format(Locale.US, "%.2f", d) else v.trimStart('0').ifEmpty { "0" }
    }

    /** The first currency written anywhere in the text. */
    private fun currencyIn(text: String): String? = CURRENCY_FIRST.find(text)?.let { currencyCode(it.groupValues[1]) }

    /** Symbol or code -> ISO currency code. */
    private fun currencyCode(sym: String): String? = when (sym.lowercase().trimEnd('.')) {
        "₹", "rs", "inr" -> "INR"
        "$", "usd" -> "USD"
        "€", "eur" -> "EUR"
        "£", "gbp" -> "GBP"
        else -> null
    }

    // ------------------------------------------------------------------ date

    /** Numeric day-month-year dates such as 12/03/2024. */
    private val DMY = Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})\b""")
    /** Year-first dates such as 2024-03-12. */
    private val YMD = Regex("""\b(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})\b""")
    /** Dates such as "12 Mar 2024" or "12th March, 2024". */
    private val D_MON_Y = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?[\s\-]+([A-Za-z]{3,9})[\s\-,]+(\d{2,4})\b""")
    /** Dates such as "March 12, 2024". */
    private val MON_D_Y = Regex("""\b([A-Za-z]{3,9})\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /**
     * The first date in the text. Numeric dates are read day-first (as in India and the UK)
     * unless the first number can't be a day; the user can correct it on the review screen.
     */
    fun date(text: String): LocalDate? {
        /** All dates found, with their position; the earliest in the text wins. */
        val candidates = ArrayList<Pair<Int, LocalDate>>()
        YMD.findAll(text).forEach { m -> make(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { candidates += m.range.first to it } }
        DMY.findAll(text).forEach { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            /** Day-first unless the second number cannot be a month. */
            val d = if (b > 12 && a <= 12) make(y, a, b) else make(y, b, a)
            d?.let { candidates += m.range.first to it }
        }
        D_MON_Y.findAll(text).forEach { m -> month(m.groupValues[2])?.let { mon -> make(year(m.groupValues[3]), mon, m.groupValues[1].toInt())?.let { candidates += m.range.first to it } } }
        MON_D_Y.findAll(text).forEach { m -> month(m.groupValues[1])?.let { mon -> make(m.groupValues[3].toInt(), mon, m.groupValues[2].toInt())?.let { candidates += m.range.first to it } } }
        return candidates.minByOrNull { it.first }?.second
    }

    /** Two-digit years mean 20xx. */
    private fun year(s: String): Int = s.toInt().let { if (s.length == 2) 2000 + it else it }
    private val FULL_MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

    /** 1–12 for a month name or its usual short form ("Mar", "Sept"), else null. */
    fun month(s: String): Int? {
        val l = s.lowercase()
        FULL_MONTHS.indexOf(l).takeIf { it >= 0 }?.let { return it + 1 }
        MONTHS.indexOf(l).takeIf { it >= 0 }?.let { return it + 1 }
        return if (l == "sept") 9 else null
    }
    /** Builds a date, or null if it is impossible or outside 1990-2100. */
    private fun make(y: Int, m: Int, d: Int): LocalDate? =
        if (y !in 1990..2100) null else try { LocalDate.of(y, m, d) } catch (_: Exception) { null }

    // ------------------------------------------------------------------ reference

    /** "Invoice no", "Order ID", "Transaction ID", "PNR"... followed by the number. */
    private val REF = Regex(
        """(invoice\s*(?:no|number|#)|bill\s*(?:no|number)|order\s*(?:id|no|number|#)|receipt\s*(?:no|number)|ref(?:erence)?\s*(?:no|number|id)?|transaction\s*(?:id|no)|txn\s*(?:id|no)?|utr(?:\s*no)?|upi\s*ref(?:\s*no)?|pnr(?:\s*no)?|booking\s*(?:id|ref|no))\s*[:#.\-]*\s*([A-Za-z0-9][A-Za-z0-9\-/]{3,30})""",
        RegexOption.IGNORE_CASE,
    )

    /** An invoice, order, transaction or booking number. Must contain at least one digit. */
    fun reference(text: String): String? =
        REF.findAll(text).map { it.groupValues[2].trimEnd('-', '/') }.firstOrNull { v -> v.any(Char::isDigit) && v.length >= 4 }

    // ------------------------------------------------------------------ merchant

    /** Lines that look like names but aren't (headings, labels). */
    private val NOT_A_NAME = listOf(
        "tax invoice", "invoice", "receipt", "bill", "welcome", "cash memo", "original", "duplicate", "copy", "payment",
        "successful", "paid", "transaction", "order", "date", "time", "gstin", "phone", "tel", "mobile", "www", "http", "e-ticket",
    )
    /** "Paid to X", "Sold by X" and similar. */
    private val PAID_TO = Regex("""(?:paid to|sent to|payment to|sold by|merchant[:\s]+|from)\s*[:\-]?\s*([A-Za-z][A-Za-z0-9&.' ]{2,40})""", RegexOption.IGNORE_CASE)

    /** The shop or organisation: "Paid to X" / "Sold by X", else the first name-like line near the top. */
    fun merchant(text: String): String? {
        PAID_TO.find(text)?.let { m -> clean(m.groupValues[1])?.let { return it } }
        val top = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(5)
        return top.firstNotNullOfOrNull { clean(it) }
    }

    /** Accepts a line as a name only if it is 3-40 chars, mostly letters and not a heading word. */
    private fun clean(s: String): String? {
        val v = s.trim().trimEnd('.', ',', ':', '-').replace(Regex("\\s+"), " ")
        if (v.length !in 3..40) return null
        val letters = v.count { it.isLetter() }
        if (letters < 3 || letters < v.length * 0.6) return null
        val l = v.lowercase()
        if (NOT_A_NAME.any { l == it || l.startsWith("$it ") || l.startsWith("$it:") }) return null
        return v
    }

    /** Lower case, single spaces, padded so whole-phrase checks work at the ends. */
    private fun normalise(text: String) = " " + text.lowercase().replace(Regex("\\s+"), " ") + " "

    /** Date format used on screen, e.g. "12 Mar 2024". */
    private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    /** Formats a stored date for display. */
    fun formatDate(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().format(DAY)

    /** Parses a date typed by the user on the review screen (day-first numeric, or "12 Mar 2024"). */
    fun parseUserDate(s: String): LocalDate? = try {
        LocalDate.parse(s.trim(), DAY)
    } catch (_: DateTimeParseException) {
        date(s)
    }
}
