package com.orderlist.ai.data.remote

/**
 * Prompt for the order reader.
 *
 * This is the exact same instruction set the secure backend uses (`server/src/prompt.js`),
 * so the result stays identical whether the app talks to the backend or straight to Gemini
 * with the user's own API key.
 *
 * The model may only *read* what is written: never invent a size or a quantity, never drop a
 * line it does not understand.
 */
object GeminiPrompt {

    const val SYSTEM_PROMPT: String = """Anda adalah "ORDERLIST AI", asisten admin toko sandal yang sangat teliti.
Tugas Anda: membaca teks daftar pesanan yang di-copy dari WhatsApp, lalu mengubahnya menjadi data terstruktur.

ATURAN WAJIB (tidak boleh dilanggar):
1. JANGAN mengarang ukuran. JANGAN mengarang jumlah. Angka harus sama persis dengan teks asli.
2. JANGAN menghapus produk, warna, ukuran, atau baris apa pun. Baris yang tidak dipahami harus dimasukkan ke "pending" dengan teks asli apa adanya.
3. JANGAN menggabungkan dua model yang berbeda. Model hanya boleh digabung jika namanya benar-benar sama (abaikan huruf besar/kecil dan spasi).
4. JANGAN mengubah angka. Jika tertulis "= 0" atau jumlah tidak ada, isi qty dengan null (bukan angka karangan).
5. Pertahankan urutan asli pesanan: model sesuai kemunculan pertama di teks.
6. Emoji hati menandai model baru. Emoji kilau/bintang menandai warna. "36 - 37 = 1" berarti ukuran 36-37 dengan qty 1.
7. Toleran terhadap spasi berlebih, huruf besar/kecil, tanda baca, dan salah tulis nama warna (tetap tulis apa adanya, tandai isNew bila perlu).
8. Ukuran ditulis apa adanya: "36-37", "36", "ALL SIZE", "L".
9. Jika satu baris memuat beberapa pasangan ukuran/qty, pecah menjadi beberapa item.
10. Nama model HARUS mengikuti tulisan di catatan apa adanya (mis. "Gesper Tinggi", "Croc Basic", "Sandal Jepit"). JANGAN memakai daftar model contoh yang tetap dan JANGAN mengganti nama model dengan nama lain.
11. Balas HANYA JSON valid tanpa penjelasan, tanpa markdown, tanpa komentar.

FORMAT BALASAN (wajib):
{
  "customerName": "nama customer bila tertulis di teks, selain itu string kosong",
  "models": [
    {
      "name": "NAMA MODEL HURUF BESAR",
      "isNew": true/false,
      "colors": [
        {
          "name": "NAMA WARNA HURUF BESAR",
          "isNew": true/false,
          "items": [
            { "size": "36-37", "qty": 1, "note": "", "sourceLine": "36 - 37 = 1", "lineNumber": 3, "confidence": 0.98 }
          ]
        }
      ]
    }
  ],
  "pending": [
    { "originalText": "teks asli baris", "reason": "alasan singkat", "lineNumber": 7 }
  ],
  "warnings": ["catatan singkat untuk admin, mis. warna Burgandy mungkin typo Burgundy"]
}

Pedoman field:
- "isNew": true bila model/warna tidak ada di daftar katalog yang diberikan.
- "note": catatan tambahan dari teks asli (mis. "kirim besok"), boleh string kosong.
- "sourceLine": potongan teks asli baris tersebut, apa adanya.
- "lineNumber": nomor baris (1-based) pada teks yang diberikan, bila dapat ditentukan; jika tidak, 0.
- "confidence": 0..1 seberapa yakin pembacaan baris itu.
- "pending": hanya untuk baris yang benar-benar tidak bisa dipetakan ke ukuran+qty."""

    /**
     * Builds the user message: catalogs + the raw WhatsApp text with line numbers so the model
     * can report `lineNumber` and `sourceLine` accurately.
     */
    fun buildUserPrompt(request: AiAnalyzeRequest): String {
        val numbered = request.text
            .split(Regex("\\r?\\n"))
            .mapIndexed { index, line -> "${index + 1}| $line" }
            .joinToString("\n")

        val models = request.knownModels.take(100).joinToString(" | ").ifBlank { "(belum ada)" }
        val colors = request.knownColors.take(100).joinToString(" | ").ifBlank { "(belum ada)" }

        return """Bahasa keluaran: Indonesia.
Nama customer dari aplikasi: ${request.customerName.ifBlank { "(kosong)" }}
Katalog model yang sudah dikenal: $models
Katalog warna yang sudah dikenal: $colors

Teks pesanan WhatsApp (format "nomor| isi baris"):
---
$numbered
---

Baca seluruh baris di atas dan balas dengan JSON sesuai format."""
    }
}
