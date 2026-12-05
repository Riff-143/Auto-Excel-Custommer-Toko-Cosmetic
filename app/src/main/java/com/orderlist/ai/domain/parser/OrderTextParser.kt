package com.orderlist.ai.domain.parser

import com.orderlist.ai.domain.model.AnalysisSource
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.domain.text.ColorKnowledge
import com.orderlist.ai.domain.text.LineSplitter
import com.orderlist.ai.domain.text.TextUtils

/**
 * Deterministic, offline parser for WhatsApp sandal order lists.
 *
 * It is the fallback when the AI backend is not configured, and it is also the
 * "guardrail" that verifies the AI answer: every line the local parser understands
 * is compared with the AI result so that nothing silently disappears.
 *
 * Rules taken from the real message format:
 * * a heart emoji starts a new **model**
 * * a sparkle emoji starts a **colour**
 * * `36 - 37 = 1` is **size = quantity**
 * * one model can have many colours, one colour many sizes
 * * unexpected lines are never dropped, they are kept for manual review
 */
class OrderTextParser(
    private val knownModels: Set<String> = emptySet(),
    private val knownColors: Set<String> = emptySet(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private class ColorAcc(val name: String) {
        var isNew: Boolean = false
        val items = mutableListOf<OrderItem>()
        val seenKeys = mutableMapOf<String, Int>() // "size|qty" -> index
    }

    private class ModelAcc(val name: String, val original: String) {
        var isNew: Boolean = false
        val colors = LinkedHashMap<String, ColorAcc>()
    }

    private val productKeywords = listOf(
        "SANDAL", "SANDAL ", "SEPATU", "SLOP", "CROCS", "FLAT", "FLATS", "HEELS", "WEDGES",
        "MODEL", "KODE", "TYPE", "TIPE", "ART", "SPORT", "SEPATU ",
    )

    private val noteKeywords = setOf(
        "kirim", "dikirim", "tolong", "kak", "catatan", "note", "ongkir", "alamat", "transfer",
        "bayar", "lunas", "dp", "besok", "paket", "resi", "wa", "hp", "trimakasih", "terimakasih",
        "mohon", "minta", "jangan", "sama", "dengan", "yang", "untuk", "dari", "kalau", "bisa",
    )

    private val noisePatterns = listOf(
        Regex("""^(terima\s*kasih|makasih|thanks|thank\s*you|tq|siap|ok(e)?|oke\s*kak|sudah|done|sudah\s*kak|baik|noted|sip)[\s\W]*$""", RegexOption.IGNORE_CASE),
        Regex("""^(assalamu|salam|selamat\s*(pagi|siang|sore|malam)|halo|hallo|hai|hi)[\s\W]*$""", RegexOption.IGNORE_CASE),
    )

    fun parse(rawText: String, customerName: String = ""): OrderAnalysis {
        val lines = LineSplitter.split(rawText)
        val models = LinkedHashMap<String, ModelAcc>()
        val pending = mutableListOf<PendingLine>()
        val warnings = mutableListOf<String>()
        var ignored = 0
        var mergedDuplicates = 0
        val qtyConflicts = mutableListOf<String>()

        var currentModel: ModelAcc? = null
        var currentColor: ColorAcc? = null
        var pendingSeq = 0

        fun startModel(name: String, original: String, modelKey: String): ModelAcc {
            val existing = models[modelKey]
            if (existing != null) return existing
            val acc = ModelAcc(
                name = name,
                original = original,
            ).also {
                it.isNew = isNewModel(name)
                models[modelKey] = it
            }
            return acc
        }

        fun startColor(model: ModelAcc, name: String): ColorAcc {
            val key = TextUtils.key(name)
            return model.colors.getOrPut(key) {
                ColorAcc(name).also { it.isNew = isNewColor(name) }
            }
        }

        fun addPending(line: String, reason: String, number: Int, suggestion: SizeQtyLine? = null) {
            pendingSeq += 1
            pending += PendingLine(
                id = "p$pendingSeq",
                originalText = line,
                reason = reason,
                lineNumber = number,
                contextModel = currentModel?.name,
                contextColor = currentColor?.name,
                suggestedSize = suggestion?.size?.takeIf { it.isNotBlank() },
                suggestedQty = suggestion?.qty,
            )
        }

        fun attach(line: String, number: Int, parsed: SizeQtyLine, forcedColor: String? = null) {
            val existingModel = currentModel
            val modelAcc = existingModel ?: startModel("TANPA MODEL", "TANPA MODEL", TextUtils.key("TANPA MODEL")).also {
                it.isNew = false
                currentModel = it
                warnings += "Ada baris pesanan sebelum nama model (baris $number). Dikelompokkan ke \"TANPA MODEL\"."
            }

            val forced = forcedColor?.let { startColor(modelAcc, it) }
            val existingColor = forced ?: currentColor
            val colorAcc = existingColor ?: startColor(modelAcc, "TANPA WARNA").also {
                it.isNew = false
                currentColor = it
                warnings += "Baris $number tidak menyebut warna. Dikelompokkan ke \"TANPA WARNA\"."
            }
            if (forced != null) currentColor = colorAcc

            if (parsed.size.isBlank()) {
                addPending(line, "Ukuran tidak ditemukan", number, parsed)
                return
            }

            val flags = mutableSetOf<ItemFlag>()
            if (modelAcc.name == "TANPA MODEL" || colorAcc.name == "TANPA WARNA") flags += ItemFlag.NEEDS_REVIEW
            if (modelAcc.isNew) flags += ItemFlag.NEW_MODEL
            if (colorAcc.isNew) flags += ItemFlag.NEW_COLOR
            if (ParseIssue.QTY_MISSING in parsed.issues) {
                flags += ItemFlag.NEEDS_REVIEW
                flags += ItemFlag.QTY_UNKNOWN
            }
            if (ParseIssue.QTY_ZERO in parsed.issues) {
                flags += ItemFlag.NEEDS_REVIEW
                flags += ItemFlag.QTY_UNKNOWN
            }
            if (ParseIssue.QTY_OUT_OF_RANGE in parsed.issues) flags += ItemFlag.NEEDS_REVIEW
            if (ParseIssue.SIZE_OUT_OF_RANGE in parsed.issues) flags += ItemFlag.NEEDS_REVIEW
            if (ParseIssue.SIZE_MISSING in parsed.issues) flags += ItemFlag.SIZE_UNKNOWN

            val typoSuggestion = ColorKnowledge.typoSuggestion(colorAcc.name)
            if (typoSuggestion != null) flags += ItemFlag.TYPO_SUSPECTED

            val safeQty = parsed.qty?.takeIf { it in ParseSpec.QTY_RANGE }
            val noteParts = mutableListOf<String>()
            if (parsed.note.isNotBlank()) noteParts += parsed.note
            if (typoSuggestion != null) noteParts += "Mungkin warna: $typoSuggestion"
            if (parsed.qty == 0) noteParts += "Qty tertulis 0"
            if (ParseIssue.QTY_MISSING in parsed.issues) noteParts += "Qty belum tertulis"

            val dedupeKey = "${parsed.size}|${safeQty ?: "?"}"
            val existingIndex = colorAcc.seenKeys[dedupeKey]
            if (existingIndex != null) {
                mergedDuplicates += 1
            } else {
                val sameSizeDifferentQty = colorAcc.seenKeys.keys.firstOrNull {
                    it.substringBefore('|') == parsed.size && safeQty != null && !it.endsWith("|$safeQty")
                }
                if (sameSizeDifferentQty != null) {
                    flags += ItemFlag.NEEDS_REVIEW
                    noteParts += "Ukuran sama muncul lebih dari sekali dengan qty berbeda"
                    qtyConflicts += "${modelAcc.name} · ${colorAcc.name} · size ${parsed.size}"
                }
                val item = OrderItem(
                    id = "tmp-${modelAcc.name.hashCode()}-${colorAcc.name.hashCode()}-${colorAcc.items.size}",
                    size = parsed.size,
                    qty = safeQty,
                    note = noteParts.joinToString(" · "),
                    flags = flags,
                    sourceLine = line,
                    lineNumber = number,
                    confidence = parsed.confidence,
                )
                colorAcc.seenKeys[dedupeKey] = colorAcc.items.size
                colorAcc.items += item
            }
        }

        for (line in lines) {
            val text = line.cleaned
            if (text.isBlank()) continue
            val (symbols, restRaw) = TextUtils.splitLeadingSymbols(text)
            var body = TextUtils.collapseSpaces(TextUtils.stripVariationSelectors(restRaw))
            if (body.isBlank()) {
                ignored += 1
                continue
            }
            if (isNoise(body)) {
                ignored += 1
                continue
            }

            val hasHeart = TextUtils.containsHeart(symbols) || TextUtils.containsHeart(body)
            val hasSparkle = TextUtils.containsSparkle(symbols) || TextUtils.containsSparkle(body)
            val itemLike = SizeQtyParser.looksLikeItem(body)
            val modelHeader = looksLikeModelHeader(body) && !itemLike

            when {
                // 1. heart = new model (possibly with an inline size/qty after the name)
                hasHeart && !modelHeaderOnlyColor(body) -> {
                    val split = if (itemLike) splitModelAndItem(body) else null
                    val modelName = TextUtils.displayName(split?.first ?: body)
                    if (modelName.isBlank()) {
                        addPending(line.raw, "Nama model kosong", line.number)
                    } else {
                        val acc = startModel(modelName, body, TextUtils.key(modelName))
                        currentModel = acc
                        currentColor = null
                        if (split != null) parseItemBody(split.second, line.raw, line.number, ::attach, ::addPending)
                    }
                }

                // 2. explicit product keyword without heart
                modelHeader -> {
                    val modelName = TextUtils.displayName(body)
                    currentModel = startModel(modelName, body, TextUtils.key(modelName))
                    currentColor = null
                }

                // 3. size / qty line
                itemLike -> {
                    // `BLUE 36-37 = 1` : colour written on the same line as the size
                    val inlineColor = detectInlineColor(body)
                    parseItemBody(body, line.raw, line.number, ::attach, ::addPending, inlineColor)
                }

                // 4. sparkle = colour
                hasSparkle -> {
                    val colorName = ColorKnowledge.normalize(body)
                    if (colorName.isBlank()) {
                        addPending(line.raw, "Nama warna kosong", line.number)
                    } else {
                        val model = currentModel ?: startModel("TANPA MODEL", "TANPA MODEL", TextUtils.key("TANPA MODEL")).also {
                            it.isNew = false
                            currentModel = it
                            warnings += "Ada warna sebelum nama model (baris ${line.number}). Dikelompokkan ke \"TANPA MODEL\"."
                        }
                        currentColor = startColor(model, colorName)
                    }
                }

                // 5. a known colour name on its own line
                ColorKnowledge.isKnown(body) -> {
                    val model = currentModel ?: startModel("TANPA MODEL", "TANPA MODEL", TextUtils.key("TANPA MODEL")).also {
                        it.isNew = false
                        currentModel = it
                        warnings += "Ada warna sebelum nama model (baris ${line.number}). Dikelompokkan ke \"TANPA MODEL\"."
                    }
                    currentColor = startColor(model, ColorKnowledge.normalize(body))
                }

                // 6. no digits: either a new model name, a new colour, or just a note
                !TextUtils.hasDigit(body) -> {
                    if (looksLikeNote(body) && currentModel != null) {
                        addPending(line.raw, "Baris catatan, bukan data pesanan", line.number)
                    } else if (looksLikeModelHeader(body) || currentModel == null) {
                        val modelName = TextUtils.displayName(body)
                        currentModel = startModel(modelName, body, TextUtils.key(modelName))
                        currentColor = null
                    } else {
                        currentColor = startColor(currentModel, ColorKnowledge.normalize(body))
                    }
                }

                // 7. anything else is preserved for the user
                else -> addPending(line.raw, "Baris tidak dapat dipahami", line.number)
            }
        }

        // ---- convert accumulators into the immutable domain model -------------
        val modelGroups = models.values.mapIndexed { mi, model ->
            ModelGroup(
                id = "m$mi",
                name = model.name,
                isNewModel = model.isNew,
                originalName = model.original.takeIf { it.trim().uppercase() != model.name },
                colors = model.colors.values.mapIndexed { ci, color ->
                    ColorGroup(
                        id = "m${mi}c$ci",
                        name = color.name,
                        isNewColor = color.isNew,
                        items = color.items.mapIndexed { ii, item -> item.copy(id = "m${mi}c${ci}i$ii") },
                    )
                }.filter { it.items.isNotEmpty() }.ifEmpty {
                    listOf(
                        ColorGroup(
                            id = "m${mi}c0",
                            name = "TANPA WARNA",
                            items = listOf(
                                OrderItem(
                                    id = "m${mi}c0i0",
                                    size = "",
                                    qty = null,
                                    flags = setOf(ItemFlag.NEEDS_REVIEW, ItemFlag.QTY_UNKNOWN, ItemFlag.SIZE_UNKNOWN),
                                    note = "Model ini belum memiliki baris ukuran",
                                ),
                            ),
                        ),
                    )
                },
            )
        }

        if (models.isEmpty() && pending.isEmpty() && rawText.isNotBlank()) {
            warnings += "Tidak ada pesanan yang bisa dibaca. Periksa kembali teks yang ditempel."
        }
        if (ignored > 0) warnings += "$ignored baris sapaan/emoji diabaikan (bukan data pesanan)."
        if (pending.isNotEmpty()) warnings += "${pending.size} baris tidak dapat dipahami dan disimpan di Data Perlu Diperiksa."
        if (mergedDuplicates > 0) warnings += "$mergedDuplicates baris duplikat digabung (ukuran & qty sama)."
        qtyConflicts.distinct().forEach { warnings += "Ukuran sama dengan qty berbeda: $it." }

        return OrderAnalysis(
            customerName = customerName.trim(),
            sourceText = rawText,
            models = modelGroups,
            pending = pending,
            warnings = warnings,
            source = AnalysisSource.LOCAL,
            engineName = "Parser lokal",
            createdAt = clock(),
        )
    }

    private fun parseItemBody(
        body: String,
        raw: String,
        number: Int,
        attach: (String, Int, SizeQtyLine, String?) -> Unit,
        addPending: (String, String, Int, SizeQtyLine?) -> Unit,
        inlineColor: String? = null,
    ) {
        val parsedLines = SizeQtyParser.parseLine(body)
        if (parsedLines.isEmpty()) {
            addPending(raw, "Baris tidak dapat dipahami", number, null)
            return
        }
        parsedLines.forEach { parsed ->
            if (parsed.size.isBlank() && parsed.qty == null) {
                addPending(raw, "Ukuran dan jumlah tidak ditemukan", number, parsed)
            } else {
                attach(raw, number, parsed, inlineColor)
            }
        }
    }

    /** `36 - 37 = 1` split out of `SANDAL X 36-37 = 1`. */
    private fun splitModelAndItem(body: String): Pair<String, String>? {
        val sizeMatch = Regex("""(?<!\d)\d{1,2}\s*(?:-|/|~)\s*\d{1,2}(?!\d)""").find(body)
        val qtyMatch = Regex("""(?:=|\:)\s*\d{1,3}""").find(body)
        val start = listOfNotNull(sizeMatch?.range?.first, qtyMatch?.range?.first).minOrNull() ?: return null
        if (start <= 2) return null
        val head = body.substring(0, start).trim()
        val tail = body.substring(start).trim()
        return if (head.any { it.isLetter() } && tail.any { it.isDigit() }) head to tail else null
    }

    private fun detectInlineColor(body: String): String? {
        val firstDigit = body.indexOfFirst { it.isDigit() }
        if (firstDigit <= 0) return null
        val head = body.substring(0, firstDigit).trim().trimEnd(':', '=', '-').trim()
        if (head.isEmpty() || head.length > 30) return null
        return if (ColorKnowledge.isKnown(head)) ColorKnowledge.normalize(head) else null
    }

    private fun modelHeaderOnlyColor(body: String): Boolean = ColorKnowledge.isKnown(body)

    private fun isNoise(body: String): Boolean {
        if (TextUtils.hasDigit(body)) return false
        if (noisePatterns.any { it.matches(body) }) return true
        return TextUtils.isSymbolOnly(body)
    }

    /** Notes such as `tolong dikirim cepat ya kak` must not become a colour. */
    private fun looksLikeNote(body: String): Boolean {
        val lower = body.lowercase()
        if (lower.contains(':') || lower.contains('=')) return true
        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 3) return true
        return words.any { it in noteKeywords }
    }

    private fun looksLikeModelHeader(body: String): Boolean {
        val upper = body.uppercase()
        if (productKeywords.any { upper.startsWith(it) }) return true
        // ALL CAPS with two or more words is very likely a model name ("SANDAL CROSS 7 CM")
        val words = body.split(Regex("\\s+")).filter { it.any { ch -> ch.isLetter() } }
        if (words.size >= 2 && upper == body) return true
        return false
    }

    private fun isNewModel(name: String): Boolean {
        val key = TextUtils.key(name)
        return knownModels.isNotEmpty() && knownModels.none { TextUtils.key(it) == key }
    }

    private fun isNewColor(name: String): Boolean {
        val key = TextUtils.key(name)
        if (knownColors.isNotEmpty() && knownColors.none { TextUtils.key(it) == key }) return true
        return !ColorKnowledge.isKnown(name) && ColorKnowledge.typoSuggestion(name) == null
    }
}
