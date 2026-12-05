# ORDERLIST AI — Backend

Proxy AI kecil dan aman untuk aplikasi Android ORDERLIST AI.

Tujuannya satu: **API key penyedia AI tidak boleh ikut ke dalam APK.** Aplikasi hanya tahu
URL backend ini dan (opsional) sebuah token. Kunci Gemini/OpenAI hanya ada di environment
server.

```
APK ──POST /api/analyze──► Backend ──► Gemini / OpenAI ──► JSON tervalidasi ──► APK
```

## Fitur

- `POST /api/analyze` — membaca teks WhatsApp menjadi JSON terstruktur.
- `GET /health` — status provider & model (untuk tombol **Tes koneksi**).
- Prompt ketat: AI dilarang mengarang ukuran/qty, dilarang membuang baris, dilarang menggabungkan model.
- Validasi ulang server-side (`src/validate.js`): batas tipe, qty 1–999, ukuran dinormalisasi,
  duplikat digabung, baris tak terbaca dipindah ke `pending`.
- Token `X-App-Token`, rate limit per IP, batas panjang teks 20.000 karakter.
- Provider `mock` untuk demo tanpa API key.
- 14 test (`npm test`), tanpa database, tanpa state permanen.

## Menjalankan lokal

```bash
cd server
cp .env.example .env
# AI_PROVIDER=mock  → tanpa API key (jawaban deterministik untuk uji alur)
# AI_PROVIDER=gemini + GEMINI_API_KEY=...  → AI sungguhan
npm install
npm start
curl http://localhost:8080/health
```

Contoh permintaan:

```bash
curl -X POST http://localhost:8080/api/analyze \
  -H 'Content-Type: application/json' \
  -H 'X-App-Token: token-rahasia' \
  -d '{
    "text": "♥️SANDAL CROSS 7 CM\n✨BLUE\n36 - 37 = 1\n✨ Burgandy\n34 - 35 = 1\n36 - 37 = 2",
    "customerName": "Bu Iin",
    "knownModels": ["SANDAL CROSS 7 CM"],
    "knownColors": ["BLUE"]
  }'
```

## Deploy

### Render (paling mudah, ada free tier)
1. Push repo ini ke GitHub.
2. Render → **New → Web Service** → pilih repo, **Root Directory: `server`**.
3. Build: `npm install --omit=dev` · Start: `node src/index.js`.
4. Environment:
   | Key | Value |
   |---|---|
   | `AI_PROVIDER` | `gemini` |
   | `GEMINI_API_KEY` | kunci dari https://aistudio.google.com/apikey |
   | `GEMINI_MODEL` | `gemini-2.0-flash` |
   | `APP_TOKEN` | string acak panjang (mis. `openssl rand -hex 24`) |
5. Buka `https://<service>.onrender.com/health`.

`render.yaml` di root repo sudah menyiapkan service ini otomatis.

### Docker / VPS
```bash
docker build -t orderlist-ai-backend .
docker run -p 8080:8080 --env-file .env orderlist-ai-backend
```

### Vercel
`vercel.json` + `api/index.js` sudah tersedia:
```bash
vercel --prod
# set env vars: AI_PROVIDER, GEMINI_API_KEY, APP_TOKEN
```

## Pindah ke OpenAI (atau OpenRouter/Groq)

```env
AI_PROVIDER=openai
OPENAI_API_KEY=sk-...
OPENAI_MODEL=gpt-4o-mini
# OPENAI_BASE_URL=https://openrouter.ai/api/v1   # endpoint kompatibel lainnya
```

## Kontrak API

### `GET /health`
```json
{ "status": "ok", "provider": "gemini", "model": "gemini-2.0-flash", "version": "1.0.0" }
```

### `POST /api/analyze`
Header: `Content-Type: application/json`, `X-App-Token: <APP_TOKEN>` (wajib bila `APP_TOKEN` diset).

Body:
```json
{
  "text": "string (wajib, ≤ 20000 karakter)",
  "customerName": "string (opsional)",
  "knownModels": ["SANDAL CROSS 7 CM"],
  "knownColors": ["BLUE", "TOSCA"],
  "locale": "id"
}
```

Respons `200`:
```json
{
  "customerName": "",
  "models": [
    {
      "name": "SANDAL CROSS 7 CM",
      "isNew": false,
      "note": "",
      "colors": [
        {
          "name": "BURGANDY",
          "isNew": true,
          "items": [
            { "size": "34-35", "qty": 1, "note": "", "sourceLine": "34 - 35 = 1", "lineNumber": 5, "confidence": 0.98 }
          ]
        }
      ]
    }
  ],
  "pending": [{ "originalText": "kirim besok", "reason": "catatan", "lineNumber": 8 }],
  "warnings": [],
  "provider": "gemini",
  "model": "gemini-2.0-flash"
}
```

Error:
| Status | Arti |
|---|---|
| 400 | body kosong / teks kosong |
| 401 | token aplikasi salah |
| 413 | teks terlalu panjang |
| 429 | rate limit |
| 5xx | provider AI gagal (APK otomatis memakai parser lokal) |

## Struktur

```
server/
├── src/index.js       Express app, auth, rate limit, route
├── src/providers.js   Gemini / OpenAI / mock + pemanggilan
├── src/prompt.js      System prompt & penyusunan pesan dengan nomor baris
├── src/validate.js    Normalisasi & pengamanan jawaban model
├── test/              node:test (14 test)
├── Dockerfile, render.yaml, vercel.json, .env.example
```

## Catatan biaya

Satu permintaan analisis biasanya menghabiskan beberapa ribu token. Dengan
`gemini-2.0-flash` biayanya sangat kecil; tetap gunakan `APP_TOKEN` dan `RATE_LIMIT_MAX`
agar kuota tidak disalahgunakan orang lain.
