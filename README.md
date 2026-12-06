# ORDERLIST AI

Aplikasi Android untuk mengubah **daftar pesanan sandal yang di-copy dari WhatsApp** menjadi
**file Excel (.xlsx) profesional** — tanpa perlu memasukkan produk satu per satu.

```
WhatsApp  →  Tempel teks  →  Analisis AI  →  Periksa & edit  →  Excel siap cetak
```

| | |
|---|---|
| Bahasa | Kotlin + Jetpack Compose (Material 3) |
| Penyimpanan | Room (SQLite) + DataStore |
| Excel | FastExcel (`org.dhatim:fastexcel`) — library XLSX murni Java yang kompatibel Android |
| AI | Backend aman (Node.js/Express) → Google Gemini / OpenAI, **atau** mode "API key langsung" (BYOK) yang diketik pengguna di HP. **API key tidak pernah ditanam di APK** |
| Fallback | Parser lokal deterministik (tetap berfungsi 100% offline) |
| Build | GitHub Actions → APK debug & release (artifact) |

---

## 1. Fitur

### Input & pembacaan pesanan
- Text area besar untuk menempel teks WhatsApp (mendukung teks panjang).
- Tombol **Tempel dari Clipboard**, **Hapus Teks**, dan **Contoh**.
- Nama customer opsional.
- Pemahaman struktur pesanan:
  - ❤️ / ♥️ = awal **model** baru
  - ✨ / ⭐ = awal **warna**
  - `36 - 37 = 1` → **ukuran = qty**
  - satu model banyak warna, satu warna banyak ukuran
- **Judul model mengikuti catatan Anda**, bukan daftar contoh: `gesper tinggi`, `croc basic`,
  `sandal jepit`, `tali kulit`, dst. bisa ditulis huruf kecil dan tanpa emoji, tetap dikenali
  sebagai model (kata kunci model + baris berikutnya berupa warna).
- Toleran terhadap spasi berlebih, huruf besar/kecil, tanda baca (`=` `:` `–` `/` `→`),
  `36-37=1`, `36 / 37 : 2`, `36,37 = 2`, `2 pcs 36-37`, `ALL SIZE = 1`, `L = 3`,
  prefix timestamp WhatsApp (`[05/12/2025, 10:21] Bu Iin:`), dan multi-pasangan dalam satu baris
  (`36-37 = 1, 38-39 = 2`).

### Halaman proses AI yang jujur
Halaman proses hanya menampilkan langkah yang benar-benar dijalankan:
`Membaca teks → Mengenali model & warna → AI membaca pesanan → Mengelompokkan ukuran & qty →
Memeriksa data → Selesai`, lengkap dengan detail nyata (jumlah baris, model, warna, pasang).

### Halaman hasil analisis yang bisa diedit
- Dikelompokkan per **model → warna → ukuran**.
- Setiap baris bisa **diedit, dihapus, ditambah, dipindahkan** ke model/warna lain.
- Nama model dan warna bisa diubah; model/warna baru bisa ditambahkan.
- Indikator status: **Model baru**, **Warna baru**, **Perlu diperiksa**, **Kemungkinan typo**,
  **Qty belum terbaca**, **AI vs lokal berbeda**.
- Total per warna, per model, dan total keseluruhan dihitung ulang otomatis.
- **Data Perlu Diperiksa**: baris asli WhatsApp yang tidak dapat dipahami tetap ditampilkan
  apa adanya, dan bisa diperbaiki manual menjadi baris pesanan.

### Generate Excel
Susunan file **mengikuti contoh `Rekap_Belanja_Okta_Cideng_Rapi.xlsx`** yang di-upload:

1. **Rekap Belanja** (satu sheet utama):
   - baris 1 `CUSTOMER HELNI MAJALENGKA` — band navy, huruf putih, rata tengah;
   - baris 2 `DAFTAR KEBUTUHAN BELANJA` — navy, rata tengah;
   - baris 3 ringkas: tanggal · sumber analisis · jumlah model/warna/baris ukuran;
   - baris 4 `TOTAL KESELURUHAN: 11 Pasang` — band hijau muda, langsung terlihat di atas;
   - **per model**: band navy berisi nama model apa adanya dari catatan;
   - **per warna**: band rose `WARNA: BURGANDY` + `Total: 3` di kolom kanan;
   - tabel `No | Size | Qty | Keterangan` (header biru, baris data baris tipis,
     ukuran tunggal seperti `37` ditulis sebagai angka, rentang `36-37` tetap teks);
   - penutup `RINGKASAN TOTAL PER MODEL` (`No | Model | Total Qty | Unit`) + baris
     `TOTAL KESELURUHAN` berwarna hijau muda.
2. **Perlu Diperiksa** — hanya dibuat bila ada baris yang belum final (teks asli, alasan,
   konteks model/warna). Baris yang perlu dicek di sheet utama diberi latar oranye lembut.

Contoh susunan lengkap (per baris & per kolom) ada di `docs/CONTOH-HASIL-EXCEL.txt`.

Format cetak: A4 portrait, *fit to width*, judul + total diulang di setiap halaman,
gridline dimatikan, border rapi, siap dibuka di **Microsoft Excel** dan **Google Sheets**.

File disimpan di penyimpanan aplikasi, bisa langsung **dibagikan** (WhatsApp/Drive/email) via
FileProvider, atau disimpan ke folder **Unduhan/ORDERLIST AI** (Android 10+).

### Riwayat pesanan
- Nama customer, tanggal, isi pesanan, hasil analisis, total barang, file Excel.
- Cari nama customer, buka & edit, generate ulang Excel, bagikan file, hapus riwayat.
- Pesanan **otomatis tersimpan** setelah analisis, sehingga aman bila aplikasi ditutup.

### Katalog model & warna
- Menyimpan model/warna yang disetujui → dasar penandaan **MODEL BARU** / **WARNA BARU**.
- Katalog **bukan daftar putih**: model tak dikenal tetap masuk pesanan.

### Desain
Material 3, clean minimalist, rounded cards, navigasi bawah, aksen hijau, **light & dark mode**,
ikon adaptif, tipografi mudah dibaca.

---

## 2. Arsitektur

```
┌──────────────────────────── Android (APK) ────────────────────────────┐
│  Jetpack Compose UI (Material 3)                                      │
│        │                                                              │
│  ViewModels (StateFlow)                                               │
│        │                                                              │
│  OrderAnalysisPipeline ──► OrderTextParser (offline, deterministik)    │
│        │            └────► AiApiClient ──► HTTPS ──► Backend           │
│        │                                              (API key aman)  │
│        └──► AnalysisMerger ──► AnalysisValidator                      │
│                                   │                                   │
│                    Room (orders, exports, catalog)                    │
│                                   │                                   │
│                          ExcelExporter (FastExcel)                    │
└───────────────────────────────────────────────────────────────────────┘
```

### Mengapa AI + parser lokal?
AI sangat baik untuk teks berantakan, tetapi bisa **menghilangkan baris**. Parser lokal
deterministik dan cakupannya lengkap, tetapi kaku. Karena itu:

1. Parser lokal **selalu** dijalankan.
2. AI (jika dikonfigurasi) membaca teks yang sama.
3. `AnalysisMerger` membandingkan keduanya:
   - baris yang dipahami lokal tetapi hilang dari AI → **dipulihkan** (flag *Dipulihkan parser lokal*),
   - qty berbeda antara AI dan lokal → **ditandai konflik**, tidak dipilih diam-diam,
   - baris yang tidak dipahami keduanya → masuk **Data Perlu Diperiksa** dengan teks asli,
   - dua model berbeda **tidak pernah** digabung.
4. `AnalysisValidator` menjadi jaring pengaman terakhir: qty ≤ 0 → `null` (bukan angka karangan),
   duplikat digabung dengan catatan, ukuran dinormalisasi (`36 / 37` → `36-37`), id dirapikan.

### Yang tidak pernah dilakukan AI
Mengarang ukuran, mengarang qty, mengubah angka, menghapus produk tak dikenal,
menggabungkan dua model berbeda, atau membuang baris yang gagal dipahami.

---

## 3. Struktur project

```
app/src/main/java/com/orderlist/ai/
├── MainActivity.kt, OrderListApplication.kt, AppContainer.kt
├── data/
│   ├── local/        Room: entities, DAOs, database
│   ├── remote/       DTO, AiApiClient (OkHttp), AiAnalysisMapper
│   └── repo/         OrderRepository, CatalogRepository, SettingsRepository, ExcelFileStore
├── domain/
│   ├── model/        OrderAnalysis, ModelGroup, ColorGroup, OrderItem, PendingLine
│   ├── parser/       OrderTextParser, SizeQtyParser
│   ├── text/         TextUtils (emoji, WhatsApp prefix, Levenshtein), ColorKnowledge
│   └── analysis/     OrderAnalysisPipeline, AnalysisMerger, AnalysisValidator
├── excel/            ExcelExporter, ExcelTheme
└── ui/               theme, components, navigation, screens, viewmodel
app/src/test/java/com/orderlist/ai/    Unit test parser, merger, validator, Excel, AI client
server/                                 Backend AI (Express) + test + deploy config
.github/workflows/build.yml             CI: test → build APK → artifact
scripts/verify_xlsx.py                  Validasi file Excel hasil unit test (openpyxl)
```

---

## 4. Build & instal APK

### Otomatis (GitHub Actions) — cara utama
1. Push ke branch `main` atau `arena/**` (atau jalankan **Actions → Build APK → Run workflow**).
2. Workflow `Build APK` menjalankan:
   - `npm test` untuk backend,
   - unit test Kotlin (parser, merger, validator, Excel, AI client),
   - `assembleDebug` + `assembleRelease`,
   - verifikasi file Excel contoh dengan openpyxl,
   - upload artifact.
3. Buka tab **Actions → run terbaru → Artifacts**:
   - `ORDERLIST-AI-APK` → `ORDERLIST-AI-debug.apk` dan `ORDERLIST-AI-release.apk`
   - `ORDERLIST-AI-excel-sample` → contoh file Excel hasil aplikasi
4. Unduh APK, izinkan "Instal dari sumber tidak dikenal", lalu instal.

Release APK ditandatangani dengan keystore development yang ikut di repo
(`keystore/orderlist-release.p12`) supaya update antar build tidak bentrok signature.
Untuk build privat, timpa dengan secrets (lihat bawah).

### Lokal (Android Studio)
```bash
git clone <repo>
cd <repo>
# buka folder ini di Android Studio (JDK 17, Android SDK 35)
./gradlew :app:assembleDebug        # APK: app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # unit test
```

### Signing dengan keystore sendiri
```bash
# 1. buat keystore
keytool -genkeypair -v -keystore my-release.jks -alias orderlist \
  -keyalg RSA -keysize 2048 -validity 10000
# 2. tambahkan 4 secrets di GitHub (Settings → Secrets → Actions)
ORDERLIST_KEYSTORE_BASE64      # base64 -w0 my-release.jks
ORDERLIST_KEYSTORE_PASSWORD
ORDERLIST_KEY_ALIAS
ORDERLIST_KEY_PASSWORD
```
(Workflow saat ini memakai `keystore/keystore.properties`; ganti isinya atau sesuaikan
`app/build.gradle.kts` bila memakai secrets.)

---

## 5. Konfigurasi AI yang aman

Aplikasi punya **dua cara** memanggil AI. Kunci API **tidak pernah** ditanam di dalam APK —
tidak ada satu baris pun kunci di source code.

| Mode | Di mana kuncinya | Cocok untuk |
|---|---|---|
| **Backend aman** (disarankan) | di environment server (`server/.env` / Render) | toko dengan beberapa HP, kunci tidak pernah menyentuh perangkat |
| **API key langsung** (BYOK) | diketik pengguna di **Pengaturan**, disimpan di penyimpanan privat aplikasi | pemakaian pribadi/cepat: tempel kunci, langsung jalan tanpa server |

Keamanan mode BYOK:
- kunci dikirim sebagai header `x-goog-api-key` (bukan di URL), jadi tidak muncul di log proxy/URL;
- kunci **tidak** ikut Android cloud backup maupun transfer perangkat
  (`res/xml/backup_rules.xml` & `data_extraction_rules.xml` mengecualikan file DataStore);
- kunci tidak pernah ditulis ke file Excel, riwayat, atau log; UI hanya menampilkan bentuk tersamar
  (`AIza••••••7890`) dan menyediakan tombol **Hapus**;
- risikonya: siapa pun yang memegang HP yang tidak terkunci bisa memakai kuota kunci itu — karena
  itu mode backend tetap disarankan untuk operasional toko.

### 5.1 Jalankan backend secara lokal
```bash
cd server
cp .env.example .env
# isi GEMINI_API_KEY (atau OPENAI_API_KEY), APP_TOKEN, AI_PROVIDER
npm install
npm start            # http://localhost:8080  (GET /health, POST /api/analyze)
npm test             # 14 test
```
`AI_PROVIDER=mock` bisa dipakai tanpa API key untuk mencoba alur aplikasi.

### 5.2 Deploy gratis (Render)
1. Buat **Web Service** baru di [Render](https://render.com) dari repo ini, root directory `server`
   (atau gunakan `render.yaml` yang sudah disediakan).
2. Environment variables:
   - `AI_PROVIDER=gemini`
   - `GEMINI_API_KEY=<kunci Anda>`
   - `GEMINI_MODEL=gemini-2.0-flash`
   - `APP_TOKEN=<string acak panjang>` ← dikirim aplikasi sebagai `X-App-Token`
3. Setelah deploy, cek `https://<service>.onrender.com/health`.

Alternatif: Railway, Fly.io, VPS dengan `Dockerfile`, atau Vercel (`vercel.json` + `api/index.js`).

### 5.3 Hubungkan aplikasi

**Mode backend:**
1. Buka **Pengaturan → Sumber AI → Backend aman**.
2. Isi **URL backend** (contoh `https://orderlist-ai.onrender.com`).
3. Isi **Token aplikasi** (sama dengan `APP_TOKEN` di server).
4. Tekan **Tes koneksi** → harus muncul "Terhubung. Provider: … Model: …".

**Mode API key langsung (tanpa server):**
1. Buka **Pengaturan → Sumber AI → API key langsung**.
2. Tempel kunci dari [Google AI Studio](https://aistudio.google.com/apikey)
   (tombol **Tempel dari clipboard**), model biarkan `gemini-2.0-flash`.
3. Tekan **Tes kunci** → "Terhubung. Provider: gemini · Model: gemini-2.0-flash".
4. Tekan **Hapus** kapan pun untuk menghapus kunci dari perangkat.

**Keduanya:** matikan **Gunakan AI** bila ingin sepenuhnya offline (parser lokal).

Kalau backend mati/kuota habis, aplikasi **tetap berjalan** memakai parser lokal dan
menampilkan alasannya di halaman hasil.

### 5.4 Kontrak API
`POST /api/analyze`
```json
{
  "text": "♥️SANDAL CROSS 7 CM\n✨BLUE\n36 - 37 = 1",
  "customerName": "Bu Iin",
  "knownModels": ["SANDAL CROSS 7 CM"],
  "knownColors": ["BLUE"],
  "locale": "id"
}
```
Balasan:
```json
{
  "customerName": "",
  "models": [{
    "name": "SANDAL CROSS 7 CM",
    "isNew": false,
    "colors": [{ "name": "BLUE", "isNew": false,
      "items": [{ "size": "36-37", "qty": 1, "note": "", "sourceLine": "36 - 37 = 1", "lineNumber": 3, "confidence": 0.99 }]
    }]
  }],
  "pending": [{ "originalText": "kirim besok", "reason": "catatan", "lineNumber": 7 }],
  "warnings": [],
  "provider": "gemini",
  "model": "gemini-2.0-flash"
}
```
`GET /health` → `{ "status": "ok", "provider": "gemini", "model": "gemini-2.0-flash", "version": "1.0.0" }`

Server juga memvalidasi ulang jawaban model (tipe data, batas qty, duplikat, baris kosong →
`pending`), jadi APK tidak pernah menerima data mentah yang aneh.

---

## 6. Cara pakai (untuk pemilik toko)

1. Buka WhatsApp, copy daftar pesanan.
2. Buka **ORDERLIST AI → Buat Pesanan**.
3. Isi nama customer (opsional), tekan **Tempel**, lalu **ANALISIS DENGAN AI**.
4. Periksa hasil:
   - badge **Model baru** / **Warna baru** → cek ejaan, ubah bila perlu,
   - badge **Perlu diperiksa** → perbaiki di bagian *Data perlu diperiksa*,
   - tombol katalog (ikon ➕ di atas) menyimpan model/warna ke katalog.
5. Tekan **GENERATE EXCEL** → pilih **Bagikan** (WhatsApp/Drive) atau **Simpan**.
6. Riwayat tersimpan otomatis; buka tab **Riwayat** untuk cari, edit, atau generate ulang.

---

## 7. Testing

```bash
./gradlew :app:testDebugUnitTest      # 43 unit test (domain, Excel, AI, Robolectric)
cd server && npm test                 # 14 test backend
```
Cakupan unit test:
- `OrderTextParserTest` — contoh resmi dari spesifikasi, spasi/kapital/tanda baca acak,
  timestamp WhatsApp, duplikat, qty 0, baris tak dikenal, model/warna baru, urutan asli.
- `AnalysisValidatorTest` — qty negatif/0, duplikat, model berbeda tidak digabung, ukuran.
- `AnalysisMergerTest` — baris hilang dari AI dipulihkan, konflik qty ditandai, pending dipertahankan.
- `ExcelExporterTest` — file dibuka ulang dengan Apache POI: judul, customer, model, total,
  merged cells, sheet ringkasan, sheet pemeriksaan, nama file aman.
- `AiIntegrationTest` — MockWebServer: endpoint, header token, error 401, server mati.
- `AppSmokeTest` (Robolectric) — Room benar-benar terbuka & menyimpan pesanan di SQLite,
  berkas Excel tertulis ke penyimpanan aplikasi, dan FileProvider menghasilkan URI `content://`
  yang bisa dibaca balik.
- CI juga memvalidasi `.xlsx` memakai **openpyxl** (`scripts/verify_xlsx.py`).

---

## 8. Keamanan & privasi

- Tidak ada API key AI di APK. Mode backend hanya menyimpan URL + token aplikasi; mode
  API key langsung menyimpan kunci yang diketik pengguna di penyimpanan privat (di luar backup).
- Backend: verifikasi token (`X-App-Token`), rate limit per IP, batas panjang teks,
  validasi ketat jawaban model, CORS terbatas.
- Semua data pesanan tersimpan **lokal** di HP (Room). Tidak ada upload selain teks pesanan
  ke backend AI saat Anda menekan Analisis.
- File Excel dibuat di penyimpanan aplikasi; dibagikan hanya atas tindakan Anda.
- Keystore development ikut di repo agar build CI konsisten — **jangan** pakai untuk Play Store.

---

## 9. Troubleshooting

| Masalah | Penyebab & solusi |
|---|---|
| "Server AI sedang bermasalah" | Backend down/kuota habis. Aplikasi otomatis memakai parser lokal; cek `/health`. |
| "Server menolak akses" | `APP_TOKEN` di server beda dengan token di Pengaturan. |
| "API key Gemini tidak valid" | Kunci salah/terhapus. Buat baru di Google AI Studio, tempel ulang lewat **Pengaturan → API key langsung → Tempel dari clipboard**. |
| "Kuota Gemini habis" | Batas gratis harian tercapai. Tunggu reset, ganti kunci/model, atau pakai mode backend. |
| Qty bertanda `?` | Teks asli tidak menulis jumlah. Perbaiki manual — aplikasi tidak mengarang angka. |
| Model terbaca "TANPA MODEL" | Pesanan muncul sebelum nama model di teks. Bisa dipindahkan ke model yang benar. |
| Excel tidak bisa dibuka | Pastikan file terkirim utuh (bukan teks). Format `.xlsx`, kompatibel Excel & Google Sheets. |
| APK tidak bisa di-install (update) | Signature berbeda (mis. sebelumnya build debug). Hapus aplikasi lama lalu instal lagi. |

---

## 10. Lisensi

Kode aplikasi: MIT. Library pihak ketiga mengikuti lisensinya masing-masing
(FastExcel Apache-2.0, opczip Apache-2.0, AndroidX Apache-2.0, OkHttp Apache-2.0).
