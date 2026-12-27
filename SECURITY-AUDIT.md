# Audit Keamanan My Muses v3.0.1

Tanggal: 27 Desember 2026. Metode: unit review statis read-only memakai skill
`security-audit` Cloudflare (`advise.cjs`: 3 unit, 20 file, tanpa threat model).
Tiga reviewer paralel per unit, lalu second-check manual atas temuan utama
(verifikasi file:baris). Kode target tidak dijalankan, tidak ada kode diubah.
"Terkonfirmasi" = jalur serangan lengkap terbaca di source; belum uji perangkat fisik.
Severity hanya untuk temuan terkonfirmasi.

Asumsi penyerang: (1) halaman web/konten chat tidak tepercaya yang dirender di
WebView (termasuk hasil prompt-injection), (2) app lain di HP yang sama,
(3) orang yang memegang HP sesaat, (4) pembuat file backup/impor jahat,
(5) MITM jaringan/proxy. Model ancaman app: sesi login banyak akun Muse adalah
aset utama; PIN adalah gerbang UI, bukan enkripsi.

## Ringkasan

| Severity | Jumlah |
|---|---|
| High | 5 |
| Medium | 7 |
| Low | 9 |
| Perlu validasi | 8 |

Tidak ditemukan: kebocoran cookie lewat backup, command injection Shizuku,
komponen exported berbahaya selain catatan di bawah, cleartext, atau backup
Android cloud (`allowBackup=false`). Enkripsi snapshot cookie (AES-GCM,
AndroidKeyStore) sudah benar. Masalah utama ada di permukaan WebView/bridge
dan otomasi: konten tidak tepercaya bisa memicu aksi yang seharusnya butuh
keputusan pengguna.

## Temuan terkonfirmasi

### H1. [HIGH] Intent injection dari halaman web tanpa gesture/konfirmasi
- **Status 27 Des 2026 (v3.1.0): fixed — navigasi eksternal/blob hanya dengan gesture; skema aman (tel/mailto/sms/geo/market) langsung, lainnya dialog konfirmasi; intent:// dibersihkan jadi ACTION_VIEW skema aman/https, fallback hanya https (MainActivity, LinkPolicy).**
- Penyerang: halaman web jahat di tab overlay, atau link di chat Muse.
- Jalur: navigasi main-frame ke skema non-http(s) diteruskan ke
  `openExternalIntent()` tanpa cek `request.hasGesture()` dan tanpa dialog
  (`MainActivity.java:3357-3392`, `3434-3438`). `LinkPolicy.decide()` menjadikan
  semua skema tak dikenal `EXTERNAL_APP` (`LinkPolicy.java:61-64`). Untuk
  `intent://`, URI di-parse utuh `Intent.parseUri(..., URI_INTENT_SCHEME)` lalu
  `startActivity()` (`MainActivity.java:3403-3417`) — component/package/extras/
  flags dari URI tidak dibersihkan; `browser_fallback_url` dipakai tanpa
  validasi skema (`3408-3412`). Halaman cukup menjalankan
  `location='intent://...#Intent;component=...;end'` saat dimuat.
- Dampak: meluncurkan activity exported app lain mana pun dengan extras
  pilihan penyerang atas nama My Muses, tanpa ketukan pengguna. Skema
  `tel:`/`sms:`/`market:` dll juga terbuka otomatis.
- Perbaikan terkecil: teruskan hanya bila `request.hasGesture()`; dialog
  konfirmasi berisi tujuan; allowlist skema (`tel`, `mailto`, `sms`, `geo`,
  `market`); untuk `intent:` tolak atau strip component/package/flags dan
  hanya `ACTION_VIEW` dengan skema data dalam allowlist; fallback hanya https.

### H2. [HIGH] Auto-approve mengklik elemen apa pun berlabel izin, bukan hanya kartu approval Muse
- **Status 27 Des 2026 (v3.1.0): fixed — a[href] dikeluarkan dari kandidat, elemen di konten chat/markdown ditolak, label saja tidak cukup (perlu sibling Tolak atau konteks izin), guard sensitif diperluas (bayar/transfer/hapus/kirim email/jalankan perintah/bagikan file/install dll) (bridge.js).**
- Penyerang: konten yang dirender di chat (output hasil prompt-injection,
  pesan pihak lain, hasil tool).
- Jalur: `clickables()` memindai seluruh DOM termasuk `a[href]`
  (`bridge.js:136-139`). Label spesifik "Allow once"/"Selalu izinkan" dianggap
  cukup tanpa konteks dialog: `contextOk()` true untuk kind `always`/`once`
  (`bridge.js:183-185`). Link markdown berteks "Allow once" dengan href
  `intent://`/URL eksternal diklik otomatis tiap scan 1,5 detik
  (`bridge.js:602`) lalu masuk jalur H1. Guard sensitif daftar kata sempit
  (`bridge.js:95-105`): "bayar", "transfer", "hapus akun", "kirim email",
  "jalankan perintah", "bagikan file" tidak terblokir, termasuk di tab latar.
- Dampak: persetujuan izin tool berbahaya tanpa pengguna melihat isinya, atau
  navigasi/intent otomatis dari konten chat.
- Perbaikan terkecil: batasi klik pada kontainer dialog approval Muse,
  keluarkan `a[href]` dari kandidat, perluas guard sensitif (bayar, transfer,
  hapus, delete, kirim, share, run, install).

### H3. [HIGH] Mic/kamera WebView diberikan ke origin mana pun tanpa cek origin
- **Status 27 Des 2026 (v3.1.0): fixed — grant mic/kamera otomatis hanya origin muse.ai; origin lain dialog berisi host; hanya resource audio/video yang diberikan; Shizuku tidak lagi memberi RECORD_AUDIO/CAMERA permanen (MainActivity).**
- Penyerang: situs https jahat di overlay/popup, atau host sesi di tab akun.
- Jalur: `onPermissionRequest()` tidak memeriksa `request.getOrigin()`
  (`MainActivity.java:3579-3612`). Bila izin Android sudah ada — tombol
  "Siapkan izin via Shizuku" memberi `RECORD_AUDIO`+`CAMERA` permanen
  (`2100-2101`) — `getUserMedia` dari origin mana pun langsung di-`grant()`
  untuk semua resource yang diminta (`3601`). Dialog sistem (bila izin belum
  ada) tidak menampilkan origin.
- Dampak: situs jahat dari link chat merekam mic/kamera diam-diam selama
  overlay terbuka.
- Perbaikan terkecil: grant hanya origin `https://muse.ai` (+ subdomain
  yang benar-benar perlu); origin lain tampilkan dialog native berisi origin;
  grant hanya resource audio/video yang dipetakan.

### H4. [HIGH] Token bridge bocor ke JavaScript halaman; interface terpasang di semua origin
- **Status 27 Des 2026 (v3.1.0): fixed — token tidak lagi di global (boolean marker, token di closure), token per-WebView/per-akun, bridge hanya di tab akun, batas native blob 25 MB + blokir ekstensi berbahaya, cap ukuran pesan bridge (bridge.js, MainActivity). Sisa: interface tetap ada di tab akun untuk semua origin yang dimuat di tab itu; token tidak terbaca halaman, tapi XSS di muse.ai tetap bisa memanggil fungsi bridge halaman itu sendiri.**
- Penyerang: skrip apa pun di origin `*.muse.ai` (skrip pihak ketiga, XSS,
  subdomain kurang tepercaya).
- Jalur: token disimpan ke global yang bisa dibaca halaman
  `window.__musengBridgeInstalled = TOKEN` (`bridge.js:7-8`); skrip di-inject
  ke main world (`MainActivity.java:3313-3324`, `3449`).
  `addJavascriptInterface(new Bridge(a.id), "MusengBridge")` terpasang di
  semua WebView — tab akun, popup, overlay eksternal (`3306`, `3639`) — dan
  satu token sama untuk semua akun selama proses hidup (`173-174`). Pemegang
  token bisa memanggil `MusengBridge.postMessage(token, ...)` (`3900-3910`),
  termasuk `blob_download`: menulis file base64 sewenang-wenang (nama+MIME
  pilihan pengirim, tanpa batas ukuran native) ke Download publik
  (`3979-3988`, `3850-3868`), memalsukan state/notifikasi (`3920-3943`),
  menyuntik kartu approval palsu (`3963-3977`).
- Dampak: penulisan file drive-by ke Download (APK/HTML phishing), spoofing
  status & notifikasi.
- Perbaikan terkecil: jangan simpan token di global (closure + boolean);
  token per-WebView/per-akun; batas ukuran & ekstensi/MIME di native;
  pertimbangkan `WebViewCompat.addWebMessageListener` allowlist origin.

### H5. [HIGH] Mode fallback: sesi akun lain bocor ke akun yang dibuka pertama / setelah hapus akun aktif
- **Status 27 Des 2026 (v3.1.0): fixed — penanda persisten pemilik cookie live; restore wajib bila target bukan pemilik (termasuk buka pertama setelah restart); hapus/logout pemilik membersihkan cookie + WebStorage dan penanda (MainActivity, Store).**
- Boundary: antar-akun di mode tanpa `MULTI_PROFILE`.
- Jalur: `activeAccountId` mulai `null`, tidak diinisialisasi dari
  `lastAccountId`. `openAccount` hanya save+restore snapshot bila
  `activeAccountId != null` (`MainActivity.java:2985-2992`). Cookie live akun
  A dari sesi sebelumnya tetap ada, jadi membuka akun B pertama kali setelah
  restart menampilkan sesi A di bawah label B; `onPause` lalu menyimpan cookie
  itu sebagai snapshot B (`370-372`), menimpa snapshot B asli — permanen.
  Jalur kedua: hapus akun aktif fallback hanya menghapus snapshot, cookie live
  tidak dibersihkan dan `activeAccountId` di-null-kan (`1086-1092`), akun
  berikutnya mewarisi sesi akun yang dihapus.
- Dampak: kerahasiaan/integritas antar-akun runtuh di mode fallback; tindakan
  bisa terkirim atas nama akun salah.
- Perbaikan terkecil: bila `!multiProfile` dan target ≠ pemilik cookie live
  (termasuk saat `activeAccountId == null`), selalu
  `CookieSnapshots.restore(target)` sebelum WebView dibuat; simpan penanda
  persisten pemilik cookie live. Hapus/logout akun aktif fallback:
  `removeAllCookies` + `WebStorage.deleteAllData()`.

### M1. [MEDIUM] Impor backup jahat diam-diam mengaktifkan proxy penyerang + otomasi penuh
- **Status 27 Des 2026 (v3.1.0): fixed — validasi app/versi, dialog ringkasan perubahan keamanan, "Impor aman" (default: tanpa proxy/otomasi/timpa tim) vs "Impor lengkap" eksplisit (MainActivity, Store).**
- Penyerang: pembuat file backup yang membujuk pengguna mengimpor via SAF.
- Jalur: `importBackupJson` tidak memeriksa `app`/`version`, tanpa
  pratinjau/konfirmasi; langsung menerapkan settings: `defaultAutoApprove`,
  `defaultGuardSensitive`, proxy global aktif ke host/port file
  (`Store.java:507-523`), tetap diterapkan walau semua akun dilewati karena
  duplikat (`472-474`). Akun baru membawa `autoApprove`/`guardSensitive=false`/
  proxy per-akun (`479-491`). Data Ruang Tim ditimpa wholesale
  (`TeamData.java:229-240` via `MainActivity.java:4191-4195`). Mitigasi
  parsial: toast "Proxy aktif" (`MainActivity.java:1965`); sesi/cookie tidak
  bisa diimpor.
- Dampak: trafik WebView lewat proxy penyerang, approval otomatis tanpa guard,
  riwayat tim diganti (pesan/skill bisa diteruskan ke Muse sebagai instruksi).
- Perbaikan terkecil: ringkasan perubahan keamanan + konfirmasi eksplisit
  sebelum menerapkan; atau abaikan field proxy/otomasi dari impor; validasi
  `app`/`version`.

### M2. [MEDIUM] Panel bubble melewati PIN: lihat akun + ubah otomasi tanpa autentikasi
- **Status 27 Des 2026 (v3.1.0): fixed — panel bubble menghormati kunci PIN yang sama (validitas unlock bersama, grace 2 menit sama seperti app); saat terkunci hanya tombol buka aplikasi, tanpa nama akun/toggle (FloatingService, Store, MainActivity).**
- Penyerang: orang memegang HP layar terbuka saat bubble aktif — persis
  ancaman yang PIN dimaksudkan menahan.
- Jalur: `FloatingService.togglePanel()` tidak memeriksa status kunci;
  menampilkan nama akun + status login (`FloatingService.java:212-228`) dan
  toggle menulis `a.autoApprove`/`a.autoChoiceMode` + `store.saveAccounts()`
  (`272-284`). Kontras `MainActivity` mengunci (`212-215`, relock 2 menit
  `349-353`) dan `handleOpenIntent` menolak saat locked (`291`).
- Dampak: auto-approve dinyalakan diam-diam tanpa PIN; daftar akun terbaca.
- Perbaikan terkecil: panel cek flag kunci yang sama; bila terkunci hanya
  tombol membuka app ke lock screen.

### M3. [MEDIUM] Restore cookie menghilangkan HttpOnly, umur 180 hari, scope melebar
- **Status 27 Des 2026 (v3.1.0): partial — restore kini HttpOnly, tanpa perpanjangan Expires, scope snapshot dipersempit ke muse.ai/auth.meta.com/accounts.google.com, URL lama di luar allowlist tidak di-restore (CookieSnapshots). Sisa: getCookie tidak melaporkan path/host-only/expiry asli, jadi atribut itu tidak bisa dipulihkan persis; perlu uji HP apakah sesi fallback tetap awet tanpa Expires.**
- Penyerang: script di origin terkait (XSS/subdomain diambil alih).
- Jalur: `getCookie` hanya `name=value`; restore memasang
  `Domain=<host>; Path=/; Secure; Expires=+180 hari`
  (`CookieSnapshots.java:72-86`) tanpa `HttpOnly`, tanpa mempertahankan
  path/host-only/expiry asli. Snapshot mencakup cookie sesi `auth.meta.com`,
  `facebook.com`, `instagram.com`, `accounts.google.com` (`30-38`).
- Dampak: cookie sesi yang semula HttpOnly terbaca `document.cookie` setelah
  satu switch akun fallback → eksfiltrasi token sesi termasuk IdP; cookie
  berumur pendek hidup 180 hari di klien.
- Perbaikan terkecil: tambah `; HttpOnly` (validasi provider menghormati),
  jangan perpanjang expiry, persempit `SESSION_URLS`.

### M4. [MEDIUM] Overlay eksternal berbagi profil akun, bridge, cookie pihak ketiga; popup tanpa gesture
- **Status 27 Des 2026 (v3.1.0): partial — overlay/popup profil ephemeral terpisah, tanpa bridge, cookie pihak ketiga mati, popup hanya dengan gesture, host sesi dipersempit ke host login persis, unduhan overlay tidak membawa cookie akun (MainActivity, LinkPolicy). Sisa: mode fallback tanpa MULTI_PROFILE cookie store tetap bersama (batasan WebView), dan unduhan blob dari situs luar di overlay kini ditolak.**
- Jalur: overlay/popup memakai profil akun sama (`MainActivity.java:3653-3704`,
  `3685-3691`), popup memasang `MusengBridge`, cookie pihak ketiga diterima
  (`3617-3643`, `3637`; tab akun `3303`), `onCreateWindow` mengabaikan
  `isUserGesture` (`3528-3547`), `setJavaScriptCanOpenWindowsAutomatically(true)`
  (`3285`, `3622`). Host sesi luas: semua subdomain `meta.com`/`facebook.com`/
  `instagram.com`/`meta.ai` dimuat di tab akun (`LinkPolicy.java:24-35`).
- Dampak: tracking dalam profil sesi, popup phishing, kebingungan login,
  permukaan file-chooser/download/izin sama seperti Muse untuk situs luar.
- Perbaikan terkecil: profil terpisah/ephemeral overlay tanpa bridge; tolak
  popup tanpa gesture; persempit host sesi ke host login persis.

### M5. [MEDIUM] Auto-choice agresif & auto-continue/retry tanpa guard sensitif memadai
- **Status 27 Des 2026 (v3.1.0): fixed — daftar sensitif yang sama untuk auto-choice (label semua opsi + konteks) dan auto-continue/retry; mode agresif berhenti bila opsi mana pun sensitif (bridge.js).**
- Jalur: mode agresif memilih opsi pertama tanpa kata "lanjut"
  (`bridge.js:323-330`); cek sensitif hanya label, daftar sempit
  (`277-281`, `303-312`) — opsi pertama "Hapus akun" lolos.
  `tryAutoContinueRetry` (`422-458`) tanpa guard sensitif, dijalankan setelah
  auto-approve terblokir sensitif (`480-485`).
- Dampak: tindakan destruktif/pembayaran terkonfirmasi otomatis.
- Perbaikan terkecil: `sensitiveHit` yang sama di semua otomasi (label +
  konteks), tambah kata destruktif umum.

### M6. [MEDIUM] Dialog error SSL tanpa host/detail, "Tetap lanjut" untuk host sesi login
- **Status 27 Des 2026 (v3.1.0): fixed — dialog menampilkan host + jenis error; host sesi/login selalu cancel tanpa tombol lanjut (MainActivity).**
- Penyerang: MITM (Wi-Fi/proxy jahat; relevan karena proxy per akun).
- Jalur: `onReceivedSslError` pesan generik tanpa host/jenis error, tombol
  "Tetap lanjut" → `handler.proceed()` (`MainActivity.java:3478-3487`),
  berlaku juga `muse.ai`/host login.
- Dampak: pengguna tidak bisa membedakan sertifikat kedaluwarsa vs serangan
  sesi; sekali lanjut cookie terekspos MITM.
- Perbaikan terkecil: tampilkan host + jenis error; host sesi selalu cancel.

### M7. [MEDIUM] PIN tanpa rate-limit/lockout; hash cepat untuk ruang PIN kecil
- **Status 27 Des 2026 (v3.1.0): fixed — backoff persisten (5x gagal: 30 dtk berlipat, maks 15 mnt), PIN baru minimum 6 digit, PBKDF2-HMAC-SHA256 210rb iterasi (hash lama di-upgrade saat login PIN berhasil), perbandingan constant-time, fail-closed (Store, MainActivity).**
- Penyerang: pemegang HP device tidak terkunci, termasuk otomasi input.
- Jalur: PIN 4-8 digit (`MainActivity.java:1856`), percobaan tak terbatas
  tanpa jeda/counter (`600-612`). Hash SHA-256 salt 16 byte iterasi 20.000×
  (`Store.java:361-382`); PIN 4 digit ruangnya 10.000, brute offline sekejap
  bila hash bocor.
- Perbaikan terkecil: backoff eksponensial persisten, minimum 6 digit, KDF
  lebih mahal (PBKDF2 iterasi tinggi/scrypt).

## Low

- **L1. Logout/hapus fallback tidak membersihkan WebStorage; logout akun
  non-aktif mengganggu cookie akun aktif; residu snapshot multi-profile.**
  `MainActivity.java:1058-1092`. Samakan pembersihan kedua mode (cookie +
  WebStorage + snapshot selalu); sentuh cookie live hanya bila pemiliknya.
- **L2. Backup ekspor plaintext sensitif tanpa peringatan/opsi enkripsi.**
  Nama/catatan akun, prompt, proxy, isi tim (`Store.java:411-459`,
  `TeamData.java:218-226`, ekspor `MainActivity.java:4173-4176`). Tidak ada
  sesi/PIN — benar. Tambah peringatan dan/atau ekspor terenkripsi password.
- **L3. Impor tanpa batas ukuran/jumlah, diterapkan sebagian saat gagal.**
  `MainActivity.java:4185-4191`, `Store.java:466-506`, `TeamData.java:233-237`
  (melewati cap 500 pesan `118`); `addAccount` langsung simpan (`210-211`).
  Cap ukuran/jumlah/panjang, parse-validasi penuh dulu (transaksional).
- **L4. Ubah/hapus PIN tanpa PIN lama** (`MainActivity.java:1851-1875`);
  akses sesaat (<2 menit relock `349-352`) jadi akses persisten.
- **L5. `checkPin` fail-open & rapuh prefs rusak.** Hash kosong diterima
  (`Store.java:372`), kegagalan hash menyimpan `""` (`363-366`, `385`), salt
  non-hex crash (`395-400`). Hanya via korupsi/tamper privilege sama.
- **L6. Panel overlay tanpa `FLAG_SECURE`, tidak menutup sendiri, touch-modal.**
  `FloatingService.java:134-137`, `298-302`; panel menampilkan akun/prompt
  (`212-228`, `247-257`) meski blokir screenshot aktif
  (`MainActivity.java:338-342`). Tambah `FLAG_SECURE` mengikuti setting,
  `FLAG_NOT_TOUCH_MODAL`, tutup saat sentuh luar/timeout.
- **L7. Proxy fail-open & indikator menyesatkan.** `addDirect()` fallback
  langsung diam-diam (`MainActivity.java:1957-1960`), `appliedProxy` diset
  sebelum sukses (`1939-1947`), "Cek IP" koneksi langsung dilabeli via proxy
  (`2056-2072`).
- **L8. Download drive-by tanpa konfirmasi/batas ukuran native.**
  `blob:`/`data:`/`onDownloadStart` langsung simpan ke Download
  (`3393`, `3740-3848`); ekstensi/MIME halaman dipertahankan (`.apk`); batas
  25 MB hanya di `bridge.js:564`. Termasuk link `data:`/`blob:` via
  `LinkPolicy.java:52-54` → `saveDataUrl` (`3830-3867`).
- **L9. Update checker tidak memvalidasi URL aset/nama file/checksum.**
  Aset `.apk` pertama dari JSON release apa adanya
  (`MainActivity.java:2125-2178`, unduh+install `2205-2244`). Mitigasi: HTTPS
  api.github.com, konfirmasi pengguna, Android menolak beda tanda tangan.
  Allowlist host unduhan + SHA-256 release.

## Perlu validasi (belum severity)

1. **Isolasi profil gagal diam-diam ke profil default.** `setProfile()`
   exception → lanjut profil bersama (`MainActivity.java:3261-3272`, popup
   `3536-3542`, overlay `3685-3691`), UI tetap klaim isolasi. High bila
   terjadi. Perlu uji provider WebView mana yang gagal. Perbaikan: fail-closed.
2. **Sesi logout bisa bangkit dari snapshot.** `save` tidak menghapus snapshot
   lama bila cookie kosong (`CookieSnapshots.java:52-57`); logout via web lalu
   switch → snapshot lama ter-restore (`MainActivity.java:2988-2991`).
   Tergantung invalidasi token server. Perbaikan: save kosong = hapus snapshot.
3. **Token bridge ke halaman eksternal via fallback blob.**
   Skrip fallback bertoken di-inject ke origin mana pun
   (`MainActivity.java:3810-3825`); bila halaman bisa menimpa
   `window.MusengBridge`, H4 berlaku untuk situs eksternal. Uji di perangkat.
4. **`MainActivity` exported menerima `openAccountId`+`fillText` dari app
   mana pun** (`AndroidManifest.xml:28-38`, `MainActivity.java:284-302`,
   dirancang untuk FloatingService `FloatingService.java:331-336`). Teks hanya
   mengisi composer (`4016-4028`), fallback clipboard (`4032-4041`). Dampak
   tergantung ID akun diketahui (UUID acak; backup memuat id). Perbaikan:
   pending-fill di Store internal, intent cukup membuka app.
5. **Signing distribusi.** Release tanpa `signingConfig`
   (`app/build.gradle.kts:17-21`), CI unggah APK debug
   (`.github/workflows/android.yml:20-25`), `build-manual/debug.keystore` ada
   tapi ter-cover `.gitignore`. Validasi sertifikat APK distribusi +
   debuggable; bila keystore debug itu yang menandatangani distribusi,
   kebocorannya = update palsu diterima Android. Keystore release di luar repo.
6. **Transfer antar-perangkat (D2D).** `allowBackup=false`
   (`AndroidManifest.xml:25`) tanpa `dataExtractionRules`; targetSdk 35.
   Validasi apakah D2D Android 12+ tetap membawa data sesi. Tambah
   `data_extraction_rules.xml` mengecualikan semua domain.
7. **Bypass navigasi via redirect/POST; `setAllowContentAccess(true)`
   (`3291`, `3628`); cookie unduhan saat redirect (`3761-3767`); race
   `removeAllCookies` async di restore (`CookieSnapshots.java:64-86`);
   tapjacking panel (`filterTouchesWhenObscured` belum diset); merged
   manifest final + `ShizukuProvider` exported tanpa permission
   (`AndroidManifest.xml:55-60`, pola lazim Shizuku).** Semua perlu uji
   perangkat/merged manifest.
8. **Rantai pasok CI.** Action pin per tag, Gradle curl tanpa checksum, tanpa
   blok `permissions` (`.github/workflows/android.yml:5-19`). Dampak terbatas
   integritas artifact debug. Pin SHA, verifikasi hash, `permissions: read`.

## Bukan temuan (kontrol sudah ada / fitur disengaja)

- Enkripsi snapshot cookie AES-GCM + AndroidKeyStore, IV acak, tag 128-bit
  (`CookieSnapshots.java:97-122`). Kunci tidak terikat PIN — PIN gerbang UI,
  itu model ancaman app.
- Backup tidak berisi cookie/sesi/PIN/hash (`Store.java:411-459`); impor
  membuat UUID baru (`475`), tidak bisa menimpa profil/sesi existing; tidak
  ada path traversal/deserialisasi berbahaya, SAF + `org.json`.
- Plaintext SharedPreferences `MODE_PRIVATE` (`Store.java:125`,
  `TeamData.java:86`): sandbox per-UID, tidak ada pembaca berhak lebih rendah
  selain jalur backup/root.
- Shell/Shizuku bukan command injection: pemanggil satu-satunya daftar
  perintah tetap, interpolasi hanya `getPackageName()`
  (`MainActivity.java:2094-2108`); tidak ada su/exec lain; pemberian izin
  massal setelah izin Shizuku + ketukan, diungkapkan UI (`1704-1706`).
  Hardening: mic/kamera permanen padahal perlu sesaat.
- Manifest: `allowBackup=false`, `usesCleartextTraffic=false`, service
  `exported=false`, PendingIntent immutable, notifikasi generik, tidak ada
  deep-link VIEW/BROWSABLE, izin berbahaya terpetakan ke fitur.
- WebView: `setAllowFileAccess(false)`, mixed content never, Safe Browsing,
  skema `javascript:`/`file:`/`content:` diblokir, http host sesi upgrade
  https, geolocation ditolak, nama file unduhan disanitasi.
- Broadcast/handoff/prompt cepat hanya mengisi composer, tidak auto-send.
  Auto-approve/choice opt-in per akun; yang dilaporkan cakupannya (H2/M5).
- Dependensi dipin persis, repo hanya google()+mavenCentral().

## Status perbaikan v3.1.0 (27 Desember 2026)

Semua temuan High (5) dan Medium (7) diperbaiki di v3.1.0; status per
temuan ditandai di bawah judul masing-masing di atas. Ringkas: H1-H5
fixed, M1/M2/M5/M6/M7 fixed, M3/M4 partial dengan sisa risiko yang
dijelaskan pada temuannya. Temuan Low tidak diubah kecuali yang sejalan
langsung (ubah/hapus PIN kini butuh PIN lama; panel bubble FLAG_SECURE
mengikuti setting; snapshot kosong menghapus snapshot lama; setProfile
gagal kini fail-closed). APK dibangun ulang dengan signing key yang sama
seperti v3.0.1. Belum uji perangkat fisik.

## Prioritas perbaikan

1. H3 cek origin mic/kamera + H1 gesture/allowlist intent (drive-by dari web).
2. H2 batasi auto-approve ke kartu approval asli, keluarkan `a[href]`.
3. H4 token bridge tidak di global, batas blob_download native.
4. H5 restore wajib pembukaan pertama/hapus akun di mode fallback.
5. M1 konfirmasi impor field keamanan; M2 panel bubble hormati PIN.
6. M6 SSL host sesi fail-closed; M7 rate-limit PIN; M3 HttpOnly restore.
7. Sisanya Low/validasi, terutama fail-closed setProfile dan signing release.
