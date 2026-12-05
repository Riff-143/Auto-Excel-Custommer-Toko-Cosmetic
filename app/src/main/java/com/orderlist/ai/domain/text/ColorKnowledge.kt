package com.orderlist.ai.domain.text

/**
 * Colour knowledge used by the local parser and by the validation layer.
 *
 * The parser never rewrites a colour that the customer wrote - it only *flags* a possible
 * typo. Recognised names are used to decide whether a colour is "new" for the catalog.
 */
object ColorKnowledge {

    /** Colours that are common in Indonesian sandal / footwear orders (EN + ID). */
    val knownColors: Set<String> = setOf(
        // English
        "BLACK", "WHITE", "OFF WHITE", "BEIGE", "NUDE", "CREAM", "IVORY", "BROWN", "TAN",
        "CHAMPAGNE", "KHAKI", "OLIVE", "SAGE", "MINT", "TOSCA", "TEAL", "TURQUOISE",
        "BLUE", "NAVY", "DENIM", "LIGHT BLUE", "SKY BLUE", "BABY BLUE",
        "GREEN", "ARMY", "FOREST GREEN", "LIME", "YELLOW", "MUSTARD", "GOLD", "ROSE GOLD",
        "ORANGE", "CORAL", "PEACH", "APRICOT", "RED", "MAROON", "BURGUNDY", "BORDEAUX",
        "PINK", "DUSTY PINK", "BABY PINK", "FUSCHIA", "FUCHSIA", "MAGENTA", "ROSE", "BLUSH",
        "PURPLE", "LILAC", "MAUVE", "PLUM", "LAVENDER", "VIOLET",
        "GREY", "GRAY", "SILVER", "CHARCOAL", "TAUPE", "COFFEE", "MOCCA", "MOCHA",
        "TERRA", "TERRACOTTA", "EARTH", "COKLAT", "METALIC", "METALLIC", "GLOSSY", "MATTE",
        "MULTICOLOR", "MULTI", "RAINBOW", "PRINT", "MOTIF", "BATIK", "FLORAL", "ANIMAL PRINT",
        // Bahasa Indonesia
        "PUTIH", "HITAM", "MERAH", "BIRU", "HIJAU", "KUNING", "UNGU", "COKELAT", "ABU",
        "ABU-ABU", "ABU ABU", "JINGGA", "ORANGE MUDA", "MERAH MUDA", "BIRU MUDA",
        "HIJAU MUDA", "KUNING MUDA", "UNGU MUDA", "CREAM MUDA", "KREM", "KREM MUDA",
        "BORDO", "MARUN", "TOSCA MUDA", "ROSE GOLD", "COKSU", "COKLAT SUSU",
        "SILVER METALIK", "BENING", "TRANSPARAN", "SUSU", "KOPI", "KOPI SUSU",
    )

    private val typoMap: Map<String, String> = mapOf(
        "BURGANDY" to "BURGUNDY",
        "BURGUNDI" to "BURGUNDY",
        "BORGUNDY" to "BURGUNDY",
        "BURGUNDY" to "BURGUNDY",
        "TOSKA" to "TOSCA",
        "KAKI" to "KHAKI",
        "KHAKHI" to "KHAKI",
        "CREME" to "CREAM",
        "KREM" to "CREAM",
        "WHITHE" to "WHITE",
        "BELACK" to "BLACK",
        "GRAY" to "GREY",
    )

    private val separators = Regex("""\s*[/&+]\s*""")

    /** Cleans a colour label without changing its meaning: `nude  / khaki` -> `NUDE / KHAKI`. */
    fun normalize(name: String): String {
        val upper = TextUtils.displayName(name)
        val joined = separators.replace(upper) { " / " }
        return TextUtils.collapseSpaces(joined).trim(' ', '/')
    }

    /** Colour tokens of a label, e.g. `NUDE / KHAKI` -> [NUDE, KHAKI]. */
    fun tokens(name: String): List<String> =
        normalize(name).split(" / ", "/", "&", "+")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun isKnown(name: String): Boolean {
        val normalized = normalize(name)
        if (normalized.isEmpty()) return false
        if (normalized in knownColors) return true
        val parts = tokens(normalized)
        if (parts.isEmpty()) return false
        return parts.all { part -> part in knownColors }
    }

    /** Returns a better spelling when the label looks like a typo of a known colour. */
    fun typoSuggestion(name: String): String? {
        val normalized = normalize(name)
        if (normalized.isEmpty()) return null
        typoMap[normalized]?.let { fixed ->
            if (!fixed.equals(normalized, ignoreCase = true)) return fixed
        }
        if (isKnown(normalized)) return null
        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        for (candidate in knownColors) {
            if (candidate.length < 4) continue
            val distance = TextUtils.levenshtein(normalized, candidate, max = 2)
            if (distance in 1..2 && distance < bestDistance) {
                best = candidate
                bestDistance = distance
            }
        }
        return best
    }

    /** Merges obvious spelling variations of already known colours. */
    fun aliases(name: String): String? = typoMap[normalize(name)]?.takeIf { it != normalize(name) }
}
