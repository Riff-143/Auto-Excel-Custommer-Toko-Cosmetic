package com.orderlist.ai.domain.parser

import com.orderlist.ai.domain.text.TextUtils

/** Everything that can go wrong on a single quantity line. */
enum class ParseIssue {
    QTY_MISSING,
    QTY_ZERO,
    QTY_OUT_OF_RANGE,
    SIZE_MISSING,
    SIZE_OUT_OF_RANGE,
    AMBIGUOUS,
}

/**
 * Result of reading one line such as `36 - 37 = 2`.
 *
 * [size] and [qty] are kept exactly as written (only whitespace/dash normalisation is applied).
 * The parser NEVER invents a size or a quantity: if a value cannot be read it stays `null`
 * and an issue is reported so the UI can ask the user.
 */
data class SizeQtyLine(
    val size: String = "",
    val qty: Int? = null,
    val note: String = "",
    val issues: Set<ParseIssue> = emptySet(),
    val confidence: Float = 1f,
    val raw: String = "",
) {
    val isComplete: Boolean
        get() = size.isNotBlank() && qty != null && qty > 0 &&
            ParseSpec.MISSING_ISSUES.none { it in issues }
}

object ParseSpec {
    val SIZE_RANGE = 15..50
    val QTY_RANGE = 1..999
    val MISSING_ISSUES = setOf(ParseIssue.QTY_MISSING, ParseIssue.SIZE_MISSING)
}

/**
 * Reads size + quantity lines from WhatsApp order text.
 *
 * Supported shapes (all real-world variants seen in customer chats):
 * ```
 * 36 - 37 = 1        34-35=1          36/37 : 2        40 – 41 → 1
 * 36-37 = 1 pcs      36,37 = 2        ALL SIZE = 1     L = 3
 * 36-37              36-37 = 2 (kirim besok)           1 pcs 36-37
 * ```
 */
object SizeQtyParser {

    private const val SEP = """(?:=>|->|→|-?>|~|=|:|;)"""

    private val EXPLICIT_QTY = Regex("""$SEP\s*(\d{1,3})(?!\d)""")
    private val UNIT_QTY = Regex(
        """(?<!\d)(\d{1,3})\s*(?:pcs|pc|pasang|psg|psang|buah|bh|unit|biji|set|kodi)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PAREN_QTY = Regex("""\(\s*(\d{1,3})\s*(?:pcs|pc|pasang|psg)?\s*\)""", RegexOption.IGNORE_CASE)
    private val WORD_QTY = Regex(
        """$SEP\s*(satu|dua|tiga|empat|lima|enam|tujuh|delapan|sembilan|sepuluh)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val RANGE_SIZE = Regex(
        """(?<!\d)(\d{1,2})\s*(?:-|/|~|\bs/d\b|\bsd\b)\s*(\d{1,2})(?!\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val SPACE_RANGE_SIZE = Regex("""(?<!\d)(\d{2})\s+(\d{2})(?!\d)""")
    private val MULTI_SIZE = Regex("""(?<!\d)(\d{1,2}(?:\s*[,&+]\s*\d{1,2})+)(?!\d)""")
    private val SINGLE_SIZE = Regex("""(?<!\d)(\d{1,2})(?!\d)""")
    private val ALPHA_SIZE = Regex(
        """(?<![A-Za-z])(ALL\s?SIZE|ALLSIZE|XXXL|XXL|XL|L|M|S)(?![A-Za-z])""",
        RegexOption.IGNORE_CASE,
    )
    private val NOTE_IN_PARENS = Regex("""\(([^()]{1,60})\)""")
    private val TRAILING_NUMBER = Regex("""(?<![\d,.\-])(\d{1,3})\s*$""")
    private val LETTERS = Regex("""[A-Za-z]{2,}""")

    private val PAIR = Regex(
        """(?<!\d)(\d{1,2})\s*(?:-|/|~)\s*(\d{1,2})\s*$SEP\s*(\d{1,3})(?!\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val SINGLE_PAIR = Regex(
        """(?<!\d)(\d{1,2})\s*$SEP\s*(\d{1,3})(?!\d)""",
        RegexOption.IGNORE_CASE,
    )

    private val NOTE_STOPWORDS = setOf(
        "pcs", "pc", "pasang", "psg", "psang", "buah", "bh", "unit", "biji", "set", "kodi",
        "size", "ukuran", "qty", "jumlah", "warna", "code", "kode",
    )

    private val WORD_NUMBERS = mapOf(
        "satu" to 1, "dua" to 2, "tiga" to 3, "empat" to 4, "lima" to 5,
        "enam" to 6, "tujuh" to 7, "delapan" to 8, "sembilan" to 9, "sepuluh" to 10,
    )

    /**
     * Quick check used to decide whether a line is a quantity line at all.
     * Deliberately conservative: model names like `SANDAL CROSS 7 CM` must not match.
     */
    fun looksLikeItem(line: String): Boolean {
        val text = cleanForMatch(line)
        if (text.isBlank()) return false
        if (EXPLICIT_QTY.containsMatchIn(text)) return true
        if (UNIT_QTY.containsMatchIn(text)) return true
        if (PAREN_QTY.containsMatchIn(text)) return true
        if (RANGE_SIZE.containsMatchIn(text)) return true
        // `ALL SIZE = 3` etc. only when a separator with a number exists
        if (ALPHA_SIZE.containsMatchIn(text) && EXPLICIT_QTY.containsMatchIn(text)) return true
        return false
    }

    fun parseLine(line: String): List<SizeQtyLine> {
        val text = cleanForMatch(line)
        if (text.isBlank()) return emptyList()
        val note = extractNote(text)
        val work = NOTE_IN_PARENS.replace(text) { match ->
            if (match.groupValues[1].any { it.isDigit() }) match.value else " "
        }

        val compound = parseCompound(work, note, line)
        if (compound != null) return compound

        return listOf(parseSingle(work, note, line))
    }

    private fun cleanForMatch(line: String): String {
        val (_, rest) = TextUtils.splitLeadingSymbols(line)
        return TextUtils.collapseSpaces(TextUtils.stripVariationSelectors(rest))
            .trim('-', '•', '·', '*', '>', '~', ':', ',', ';', ' ')
    }

    private fun extractNote(text: String): String {
        val notes = NOTE_IN_PARENS.findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() && it.none { ch -> ch.isDigit() } }
            .toList()
        return notes.joinToString(" ").trim()
    }

    /** Handles `36-37 = 1, 38-39 = 2` and `36=1 38=2` on a single physical line. */
    private fun parseCompound(text: String, note: String, raw: String): List<SizeQtyLine>? {
        val matches = PAIR.findAll(text).toList()
        if (matches.size >= 2) {
            return matches.map { m ->
                val from = m.groupValues[1].toIntOrNull()
                val to = m.groupValues[2].toIntOrNull()
                val qty = m.groupValues[3].toIntOrNull()
                build(
                    size = "${from}-${to}",
                    qty = qty,
                    note = note,
                    raw = raw,
                    explicitQty = true,
                    numericSizes = listOfNotNull(from, to),
                )
            }
        }
        val remainder = if (matches.size == 1) PAIR.replace(text) { "  " } else text
        val singles = SINGLE_PAIR.findAll(remainder).toList()
        if (singles.size >= 2) {
            return singles.map { m ->
                val sizeNumber = m.groupValues[1].toIntOrNull()
                val qty = m.groupValues[2].toIntOrNull()
                build(
                    size = m.groupValues[1],
                    qty = qty,
                    note = note,
                    raw = raw,
                    explicitQty = true,
                    numericSizes = listOfNotNull(sizeNumber),
                )
            }
        }
        return null
    }

    private fun parseSingle(text: String, note: String, raw: String): SizeQtyLine {
        var work = text
        var qty: Int? = null
        var explicitQty = false
        var qtyPadding = 0f

        // 1. quantity after a separator, the most frequent WhatsApp style
        EXPLICIT_QTY.find(work)?.let { match ->
            qty = match.groupValues[1].toIntOrNull()
            work = work.removeRange(match.range)
            explicitQty = true
        }
        // 2. `1 pcs`
        if (qty == null) UNIT_QTY.find(work)?.let { match ->
            qty = match.groupValues[1].toIntOrNull()
            work = work.removeRange(match.range)
            explicitQty = true
        }
        // 3. `(2)`
        if (qty == null) PAREN_QTY.find(work)?.let { match ->
            qty = match.groupValues[1].toIntOrNull()
            work = work.removeRange(match.range)
            explicitQty = true
        }
        // 4. `= dua`
        if (qty == null) WORD_QTY.find(work)?.let { match ->
            qty = WORD_NUMBERS[match.groupValues[1].lowercase()]
            work = work.removeRange(match.range)
            explicitQty = qty != null
        }

        // 5. size
        var size = ""
        var numericSizes: List<Int> = emptyList()
        RANGE_SIZE.find(work)?.let { match ->
            val from = match.groupValues[1].toIntOrNull()
            val to = match.groupValues[2].toIntOrNull()
            if (from != null && to != null) {
                size = "$from-$to"
                numericSizes = listOf(from, to)
                work = work.removeRange(match.range)
            }
        }
        if (size.isEmpty()) {
            MULTI_SIZE.find(work)?.let { match ->
                val parts = match.groupValues[1].split(Regex("""\s*[,&+]\s*"""))
                    .mapNotNull { it.trim().toIntOrNull() }
                if (parts.size >= 2) {
                    size = parts.joinToString(",")
                    numericSizes = parts
                    work = work.removeRange(match.range)
                }
            }
        }
        if (size.isEmpty()) {
            SPACE_RANGE_SIZE.find(work)?.let { match ->
                val from = match.groupValues[1].toIntOrNull()
                val to = match.groupValues[2].toIntOrNull()
                if (from != null && to != null && from in ParseSpec.SIZE_RANGE && to in ParseSpec.SIZE_RANGE) {
                    size = "$from-$to"
                    numericSizes = listOf(from, to)
                    work = work.removeRange(match.range)
                }
            }
        }
        if (size.isEmpty()) {
            SINGLE_SIZE.find(work)?.let { match ->
                val value = match.groupValues[1].toIntOrNull()
                if (value != null && value in ParseSpec.SIZE_RANGE) {
                    size = match.groupValues[1]
                    numericSizes = listOf(value)
                    work = work.removeRange(match.range)
                }
            }
        }
        if (size.isEmpty() && !TextUtils.hasDigit(work)) {
            ALPHA_SIZE.find(work)?.let { match ->
                size = match.groupValues[1].uppercase().replace("  ", " ").replace("ALLSIZE", "ALL SIZE")
                work = work.removeRange(match.range)
            }
        }

        // 6. last resort: trailing number is the quantity when the rest holds only a size
        if (qty == null && size.isNotEmpty()) {
            TRAILING_NUMBER.find(work)?.let { match ->
                val candidate = match.groupValues[1].toIntOrNull()
                if (candidate != null && candidate in ParseSpec.QTY_RANGE) {
                    qty = candidate
                    qtyPadding = 0.25f
                    work = work.removeRange(match.range)
                }
            }
        }

        // 7. whatever letters remain is a useful note (`kirim besok`, `warna biru`)
        val noteWords = LETTERS.findAll(work).map { it.value }
            .filterNot { it.lowercase() in NOTE_STOPWORDS }
            .toList()
        val extraNote = noteWords.joinToString(" ").trim()
        val finalNote = listOf(note, extraNote).filter { it.isNotBlank() }.joinToString(" · ")

        return build(
            size = size,
            qty = qty,
            note = finalNote,
            raw = raw,
            explicitQty = explicitQty,
            numericSizes = numericSizes,
            qtyPadding = qtyPadding,
        )
    }

    private fun build(
        size: String,
        qty: Int?,
        note: String,
        raw: String,
        explicitQty: Boolean,
        numericSizes: List<Int>,
        qtyPadding: Float = 0f,
    ): SizeQtyLine {
        val issues = mutableSetOf<ParseIssue>()
        var confidence = 1f

        if (size.isBlank()) {
            issues += ParseIssue.SIZE_MISSING
            confidence -= 0.5f
        }
        if (qty == null) {
            issues += ParseIssue.QTY_MISSING
            confidence -= 0.4f
        } else {
            if (qty == 0) issues += ParseIssue.QTY_ZERO
            if (qty !in ParseSpec.QTY_RANGE && qty != 0) issues += ParseIssue.QTY_OUT_OF_RANGE
            if (!explicitQty) confidence -= qtyPadding
        }
        if (numericSizes.any { it !in ParseSpec.SIZE_RANGE }) {
            issues += ParseIssue.SIZE_OUT_OF_RANGE
            confidence -= 0.2f
        }
        if (issues.isNotEmpty()) confidence = confidence.coerceIn(0.05f, 0.95f)

        return SizeQtyLine(
            size = size,
            qty = qty,
            note = note,
            issues = issues,
            confidence = confidence.coerceIn(0.05f, 1f),
            raw = raw.trim(),
        )
    }
}
