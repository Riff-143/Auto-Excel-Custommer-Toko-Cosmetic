package com.orderlist.ai.domain.text

import kotlin.math.min

/**
 * Low level text helpers that make WhatsApp copy/paste text predictable:
 * invisible characters, fancy dashes, WhatsApp chat prefixes, emoji bullets, ...
 *
 * Everything here is pure Kotlin (no Android dependencies) so it can be unit tested on the JVM.
 */
object TextUtils {

    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u2060\\uFEFF\\u00AD]")
    private val VARIATION_SELECTORS = Regex("[\\uFE0F\\uFE0E]")
    private val MULTI_SPACE = Regex("[ \\t\\u00A0\\u2007\\u202F]+")
    private val ZERO_WIDTH_JOINER = Regex("\\u200D")

    /** WhatsApp desktop format: `[05/12/2025, 10:21] Budi:` */
    private val WA_PREFIX_BRACKET = Regex(
        """^\s*\[?\d{1,2}[/.\-]\d{1,2}[/.\-]\d{2,4}[,\s]+\d{1,2}[:.]\d{2}(?::\d{2})?\s*(?:[AaPp]\.?[Mm]\.?)?\]?\s*(?:-\s*)?""",
    )

    /** WhatsApp mobile format: `05/12/25 10.21 - Budi: pesan` */
    private val WA_PREFIX_DASH = Regex("""^\s*\d{1,2}[/.\-]\d{1,2}[/.\-]\d{2,4}\s+\d{1,2}[:.]\d{2}\s*[-–]\s*""")

    /** `Budi:` or `~Budi:` sender label at the beginning of a forwarded line. */
    private val WA_SENDER = Regex("""^\s*~?[A-Za-z0-9 .'_+]{2,32}:\s*""")

    private val BULLETS = Regex("""^[\s\-–—•·*▪▫◦‣⁃►▶➤➢✓✔✅>»+~]+""")

    fun normalizeRaw(text: String): String = text
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace('\u2028', '\n')
        .replace(INVISIBLE, "")
        .replace(ZERO_WIDTH_JOINER, "")
        .replace('\u2013', '-') // en dash
        .replace('\u2014', '-') // em dash
        .replace('\u2212', '-') // minus sign
        .replace('\u00D7', 'x') // multiplication sign
        .replace('\uFF1D', '=') // full width equals
        .replace('\uFF1A', ':') // full width colon
        .replace('\uFF0B', '+')

    fun stripChatPrefix(line: String): String {
        var out = line.trim()
        out = WA_PREFIX_BRACKET.replace(out, "")
        out = WA_PREFIX_DASH.replace(out, "")
        return out
    }

    /** Removes a `Name:` sender label, but only when the rest still contains content. */
    fun stripSenderLabel(line: String): String {
        val m = WA_SENDER.find(line) ?: return line
        val rest = line.substring(m.range.last + 1)
        return if (rest.any { it.isLetterOrDigit() }) rest else line
    }

    fun stripBullets(line: String): String = BULLETS.replace(line, "")

    fun collapseSpaces(text: String): String = MULTI_SPACE.replace(text, " ").trim()

    fun stripVariationSelectors(text: String): String = VARIATION_SELECTORS.replace(text, "")

    /** True when the line carries no letters at all (emoji only, punctuation only, ...). */
    fun isSymbolOnly(text: String): Boolean = text.none { it.isLetterOrDigit() }

    fun hasDigit(text: String): Boolean = text.any { it.isDigit() }

    /** Uppercase display name, whitespace collapsed. */
    fun displayName(text: String): String = collapseSpaces(stripVariationSelectors(text))
        .trim()
        .trim('=', ':', '-', '.', ',', '(', ')', '/')
        .trim()
        .uppercase()

    /** Key used for comparisons: letters and digits only. */
    fun key(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    /** Splits a line into `[leading symbols][rest]` where symbols are emoji/dashes/bullets. */
    fun splitLeadingSymbols(line: String): Pair<String, String> {
        val trimmed = line.trimStart()
        var index = 0
        while (index < trimmed.length) {
            val cp = trimmed.codePointAt(index)
            if (isMarkerCodePoint(cp) || Character.isWhitespace(cp)) {
                index += Character.charCount(cp)
            } else {
                break
            }
        }
        return trimmed.substring(0, index) to trimmed.substring(index)
    }

    fun containsHeart(text: String): Boolean = text.codePoints().anyMatch { isHeartCodePoint(it) }

    fun containsSparkle(text: String): Boolean = text.codePoints().anyMatch { isSparkleCodePoint(it) }

    private fun isMarkerCodePoint(cp: Int): Boolean =
        isHeartCodePoint(cp) || isSparkleCodePoint(cp) || isBulletCodePoint(cp) ||
            cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3

    fun isHeartCodePoint(cp: Int): Boolean = cp in HEARTS

    fun isSparkleCodePoint(cp: Int): Boolean = cp in SPARKLES

    private fun isBulletCodePoint(cp: Int): Boolean = cp in BULLETS_CP

    // Hearts used as "new model" markers in WhatsApp order lists.
    private val HEARTS: Set<Int> = buildSet {
        add(0x2764) // ❤
        add(0x2665) // ♥
        add(0x2763)
        addAll(0x1F493..0x1F49F) // 💓..💟
        add(0x1F5A4) // 🖤
        add(0x1F9E1) // 🧡
        addAll(0x1F90D..0x1F90F) // 🤍 🤎 🩷 (approx)
        add(0x1FA75) // 🩵
        add(0x1FA76) // 🩶
        add(0x1F63D)
        add(0x1F970)
    }

    // Sparkles / diamonds / bullets used as "new colour" markers.
    private val SPARKLES: Set<Int> = buildSet {
        add(0x2728) // ✨
        add(0x2B50) // ⭐
        add(0x1F31F) // 🌟
        add(0x1F4AB) // 💫
        add(0x1F538) // 🔸
        add(0x1F539) // 🔹
        add(0x1F536) // 🔶
        add(0x1F537) // 🔷
        add(0x1F48E) // 💎
        add(0x2734)
        add(0x2733)
        add(0x273F)
        add(0x2740)
        add(0x1F33C)
        add(0x1F338)
        add(0x2600)
        add(0x1F4A0)
        add(0x25CF)
        add(0x25CB)
        add(0x25AA)
        add(0x25AB)
        add(0x2022)
        add(0x00B7)
        add(0x2726)
        add(0x2727)
        add(0x2795)
        add(0x2796)
        add(0x2B55)
        add(0x1F7E1)
        add(0x1F7E0)
        add(0x1F7E2)
        add(0x1F7E3)
        add(0x1F7E4)
    }

    private val BULLETS_CP: Set<Int> = setOf(
        0x2D, 0x2013, 0x2014, 0x2192, 0x27A1, 0x27A4, 0x25B6, 0x25BA, 0x27A2, 0x27A3,
        0x2713, 0x2714, 0x2705, 0x274C, 0x00AB, 0x00BB, 0x003E, 0x002A, 0x002B, 0x007E,
        0x25AA, 0x25AB, 0x25E6, 0x2043, 0x2023, 0x2219,
    )

    /** Classic Levenshtein distance with an early exit budget. */
    fun levenshtein(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(
                    min(current[j - 1] + 1, previous[j] + 1),
                    previous[j - 1] + cost,
                )
                rowMin = min(rowMin, current[j])
            }
            if (rowMin > max) return rowMin
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val distance = levenshtein(a, b)
        return 1.0 - distance.toDouble() / maxOf(a.length, b.length)
    }
}

/** One physical line of the pasted text, with its original 1-based line number. */
data class SourceLine(
    val number: Int,
    val raw: String,
    val cleaned: String,
)

object LineSplitter {
    fun split(rawText: String): List<SourceLine> {
        val normalized = TextUtils.normalizeRaw(rawText)
        return normalized
            .split('\n')
            .mapIndexedNotNull { index, raw ->
                val withoutPrefix = TextUtils.stripSenderLabel(TextUtils.stripChatPrefix(raw))
                val cleaned = TextUtils.collapseSpaces(withoutPrefix)
                if (cleaned.isBlank()) null else SourceLine(index + 1, raw, cleaned)
            }
    }
}
