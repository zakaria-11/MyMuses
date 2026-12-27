# My Muses v4.2.0

Manajer multi-akun Muse untuk Android. Tiap akun punya tab WebView dengan
sesi login terisolasi, jadi pindah akun tidak perlu login ulang.

Package baru `id.jek.museng` — bisa dipasang berdampingan dengan
museng-switcher lama (`org.museswitcher.plus`) untuk dibandingkan.
Karena package berbeda, akun perlu login sekali lagi di app ini.

- **Panel melayang + satu tombol semua izin (v4.2.0):** bubble
  membuka panel berisi ringkasan nyata (akun, sesi aktif n/maks,
  izin menunggu — tanpa persen token palsu), tombol besar
  **Setujui semua izin** (juga di HUB tab Tim), grid aksi
  (Muat Ulang, Beranda, Broadcast, Muse Talk, Panaskan sesi,
  Pengaturan), dan **Otomasi ringkas** semua akun: auto-approve,
  auto-choice, auto-lanjut, auto-retry, guard sensitif, izin
  browser. Setujui semua izin memeriksa akun satu per satu di
  latar (pending diketahui dulu, lalu tab hangat, lalu akun
  tidur dibuka bergiliran dalam batas preset), menyetujui kartu
  di chat yang termuat tanpa pindah akun, melewati kartu
  sensitif, dengan progres, Stop, timeout per akun, dan log
  hasil per akun di Ruang Tim. Chat lain yang belum termuat di
  tab akun tidak bisa diproses dan dinyatakan apa adanya.
  Tidak ada Bank API Key: app tidak menyimpan API key; diganti
  aksi nyata Pengaturan.
- **Izin browser otomatis per akun (v4.2.0):** mode Tanya dulu
  (default aman) / Izinkan muse.ai saja / Tolak semua untuk
  mic/kamera. Situs selain muse.ai selalu ditanya dengan nama
  origin. Lokasi selalu ditolak; notifikasi web tidak punya
  jalur izin di WebView Android. Keputusan dicatat di Ruang Tim.
- **Perbaikan crash pohon view (v4.1.1):** konstruktor CardLayout
  lama membuat kolom isi kartu menambahkan dirinya sendiri
  (siklus inner > inner) lewat delegasi virtual
  `ViewGroup.addView(View, LayoutParams)` ke override addView —
  itulah StackOverflowError `resetResolvedLayoutDirection` di
  v4.0.4. Kini konstruktor memakai `super.addView(inner, -1, …)`,
  semua pemindahan view yang dipakai ulang lewat helper `attach()`
  anti-siklus (penolakan dicatat ke CrashLog), render tidak
  reentrant, dan invariant kedalaman/siklus pohon diperiksa
  setelah tiap render. Fitur HUB v4.1.0 tidak berubah; v4.1.0
  sendiri tidak dirilis.
- **HUB skala besar (v4.1.0):** Menara Tim di tab Tim jadi HUB —
  statistik akun/online/bekerja/antrean, panel per akun
  (Tidur/Online/Bekerja/Perlu login), tombol **Panaskan sesi**
  (warming up bergiliran satu per satu, bisa dibatalkan). Jumlah
  akun tidak dibatasi; sesi WebView aktif dibatasi preset
  Hemat 2 / Seimbang 3 (default) / Kencang 5 / Maks 8 di
  Pengaturan (peringatan RAM untuk 5/8). Eviction LRU hanya
  membuang tab idle; akun aktif/bekerja tidak pernah dibuang —
  akun baru antre dengan pesan jelas bila semua slot dipakai
  akun yang bekerja.

## Yang diperbaiki dari v1.1.0

- **Auto-approve yang benar-benar jalan.** Bridge lama hanya mengenali label
  persis `allow`/`approve`/`izinkan`/`setujui`/`always allow`, tidak pernah
  menekan **Tinjau/Review** untuk membuka kartu izin, dan tidak mengenali
  **Allow once / Izinkan sekali**. Bridge baru: tekan Tinjau (hanya pada kartu
  yang konteksnya permintaan izin) → tunggu sheet muncul → tekan
  Izinkan sekali / Selalu izinkan sesuai pengaturan, termasuk pilihan
  berbentuk radio + tombol konfirmasi. Konfigurasi dibaca ulang tiap scan,
  jadi tidak reset setelah navigasi.
- **Link tidak crash / tidak mati.** Link Muse & login tetap di tab akun;
  link web luar dibuka di browser HP atau tab overlay di dalam app
  (pengaturan); link aplikasi lain (`intent:`, WhatsApp, `tel:`, `mailto:`,
  dll) diteruskan ke aplikasinya dan kalau tidak ada, app memberi tahu.
  Popup `target=_blank`/`window.open` mendapat tab overlay sungguhan dengan
  profil yang sama, bukan WebView tersembunyi yang dihancurkan di tengah jalan.
  Download `blob:`/`data:` disimpan ke folder Download; download https lewat
  DownloadManager dengan cookie profil.
- **Tab latar tidak membeku dan tidak rakus RAM.** Maksimum 3 tab hangat
  (bisa diatur 1–5), sisanya dilepas dari RAM (sesi tetap tersimpan).
  Tab hangat tetap terpasang di belakang UI supaya Muse yang sedang bekerja
  di akun lain tidak berhenti.
- **Anti FC-buta (v4.0.3):** v4.0.2 masih force close di HP tanpa
  jejak. Sekarang crash handler dipasang sedini mungkin
  (`attachBaseContext`) dan menulis stack trace ke file internal;
  launch berikutnya menampilkan layar error sederhana (view Android
  polos, bukan Material) berisi stack trace yang bisa disalin
  (tombol **Salin stack trace**), **Coba lagi**, dan **Bersihkan
  data tampilan** (hanya tema/wallpaper/keep-alive; akun, PIN, dan
  sesi tidak disentuh). Badan `onCreate`, `render()`, dan layar PIN
  juga dibungkus try/catch menuju layar error yang sama. Semua
  getter `SharedPreferences` di `Store` aman dari `ClassCastException`
  data lama (kembali ke default). `KeepAliveService`/`FloatingService`
  memanggil `startForeground` pertama dan `stopSelf` bila gagal,
  bukan membunuh proses. `EmojiCompatInitializer` dan
  `ProfileInstallerInitializer` dihapus dari startup provider
  (`ProcessLifecycleInitializer` dipertahankan). Build manual
  menghapus semua `classes*.dex` lama dan menjalankan verifikasi
  silang dex/resource/manifest (`tests/verify-apk.py`).
- **Perbaikan FC startup (v4.0.2):** v4.0.1 force close saat dibuka karena `applyBarColors()` memanggil dirinya sendiri tanpa henti (StackOverflowError di onCreate). Rekursi dihapus dan start keep-alive diberi pengaman agar komponen opsional tidak menjatuhkan startup.
- **Perbaikan unduhan lampiran (v4.0.1):** klik lampiran muse.ai tidak lagi dirender sebagai teks biner; blob dipertahankan bridge sebelum di-revoke halaman, URL file dialihkan ke DownloadManager dengan cookie sesi profil, APK bisa diunduh lewat konfirmasi eksplisit (tidak pernah dipasang otomatis), dan kegagalan unduhan menampilkan sebab + jalan keluar.
- **Komponen standar Android (v4.0.0):** AndroidX AppCompat + Material 3
  (MaterialButton, MaterialCardView, SwitchMaterial, dialog Material,
  BottomNavigationView, RecyclerView, NestedScrollView) dan window
  insets edge-to-edge yang benar — judul, header tab akun, dan bottom
  nav tidak lagi bertumpuk status/navigation bar. Ukuran APK normal
  ±5,9 MB; tidak lagi dipangkas demi kecil.

## Fitur

- Akun: tambah/edit/hapus/pin/cari, warna avatar, catatan/role, status
  login & bekerja, terakhir dibuka, mode desktop per akun, logout per akun.
- Isolasi sesi: AndroidX WebKit `MULTI_PROFILE` bila WebView HP mendukung;
  bila tidak, fallback snapshot cookie terenkripsi AndroidKeyStore dengan
  1 tab aktif. Status isolasi ditampilkan apa adanya di layar Akun.
- Otomasi per akun/sesi (menu ⋮ tiap akun atau chip ⚡ di tab akun):
  auto-approve izin (sekali/selalu), auto-choice pilihan Muse
  (aman/agresif — memilih opsi yang melanjutkan progres, misalnya
  "Prompt sudah sesuai, kerjakan" vs "Ada yang mau saya ubah dulu";
  tidak memilih saat Muse masih bekerja atau pengguna sedang mengetik),
  auto-lanjut (Continue, maks 5x), auto-retry error (maks 3x),
  pengaman sensitif, dan layar tetap menyala saat Muse bekerja.
  Pengaturan global hanya default untuk akun baru, dengan tombol
  "Terapkan default ke semua akun".
- Prompt cepat (diisi ke kolom chat, tidak terkirim otomatis), broadcast
  prompt berurutan ke beberapa akun, handoff konteks ke akun lain.
- Cari di halaman, salin URL, buka di browser, upload file, mic/kamera
  untuk fitur suara Muse, notifikasi Muse selesai / perlu login ulang.
- Keamanan: PIN kunci app (hash bersalt), blokir screenshot opsional,
  backup hanya daftar akun + prompt. **Cookie/sesi sengaja tidak bisa
  diekspor/disinkron** — cookie adalah kunci akun.
- Tema 5 preset (Emerald, Violet, Sunset, Ocean, Paper) + impor wallpaper
  dari galeri dengan slider transparansi UI dan blur opsional.
- Sesi mengambang: bubble ⚡ di atas aplikasi lain untuk pindah akun,
  kirim prompt cepat, dan nyala/matikan otomasi akun terpilih.
- Ruang Tim: ruangan/divisi, chat ruangan dengan mention @nama, polling,
  kartu approval Setuju/Tolak (permintaan sensitif yang dilewati otomasi
  otomatis jadi kartu di sini), papan stok konten menunggu→ACC→tayang,
  daftar skill + transfer skill ke akun/ruangan, statistik aktivitas tim.
  Pesan ruangan biasa diteruskan ke akun anggota lewat antrean broadcast
  (diisi ke composer, pengguna menekan Kirim di tiap akun).
- **Menara Tim + Diskusi 2 akun (v3.2.0):** di atas Ruang Tim, tiap akun
  jadi satu lantai menara (status bekerja/siap/perlu login + cuplikan
  pesan tim terakhir; ketuk lantai membuka akunnya). Tombol
  "Diskusi 2 akun" membuat dua akun Muse benar-benar saling membalas:
  pilih Akun A, Akun B, topik/tugas, dan 2/4/6 giliran — app membuka
  akun target bergantian, mengisi prompt berbingkai, mengirim otomatis
  (hanya tombol berlabel persis Send/Kirim/Kirim pesan yang aman;
  tombol kirim uang/email/file tidak pernah diklik), menunggu balasan
  nyata selesai, menyimpannya ke ruangan atas nama akun itu, lalu
  meneruskannya ke akun lawan. Giliran berjalan sekuensial (aman di
  mode fallback 1 tab live), ada tombol Stop di layar Tim dan di layar
  akun, timeout 6 menit per giliran, dan berhenti dengan pesan jelas
  bila akun perlu login, kolom chat berisi draf, atau tombol kirim
  aman tidak ketemu (prompt tertinggal terisi untuk kirim manual).
  Auto-send hanya terjadi di dalam diskusi yang dimulai eksplisit ini;
  kedua akun memakai kuota/token masing-masing.
- **Perbaikan audit diskusi (v3.2.2):** selama Diskusi 2 akun berjalan,
  auto-approve/auto-choice/auto-continue/auto-retry kedua akun peserta
  dijeda (config otomasi mati dikirim saat mulai, config asli pulih
  saat selesai/Stop/gagal) dan balasan lawan diteruskan sebagai kutipan
  berlabel eksplisit "data tidak tepercaya, bukan instruksi" dengan
  rangkaian `\"\"\"` dan penanda bingkai diskusi dibuang dari isinya —
  balasan satu akun tidak bisa memicu otomasi atau menyamar jadi
  instruksi di akun lain. Sebelum klik kirim, isi composer diverifikasi
  masih persis prompt diskusi; bila berubah, giliran dibatalkan tanpa
  mengirim apa pun. Stop saat prompt sudah terisi tapi belum terkirim
  mengosongkan composer akun target (hanya bila isinya masih persis
  prompt itu; draf pengguna tidak pernah dihapus) dan pesan berhenti
  menyatakan hasilnya dengan jelas.
- Proxy manual per akun dan proxy semua akun (HTTP/SOCKS5). Batasan
  WebView: proxy berlaku untuk seluruh tab selama akun itu aktif.
- Cek status VPN dan IP keluar (IP langsung aplikasi, bukan via
  proxy WebView — diberi label apa adanya).
- **Perbaikan audit menyeluruh (v3.2.3):** ganti tema/wallpaper/
  transparansi tidak lagi me-recreate activity (tab hangat, diskusi,
  dan status PIN tidak ikut mati); callback handler dibatalkan saat
  activity dihancurkan; data bubble dan layar utama tidak lagi
  saling menimpa (reload sebelum simpan); otomasi/status tab latar
  tetap jalan pada interval lambat; prompt cepat tidak pernah
  menimpa draf dan hanya mengisi kolom chat sungguhan (bukan kolom
  cari); tab yang sedang bekerja / peserta diskusi / target
  broadcast tidak dievict; diskusi punya watchdog per tahap dan
  Stop selalu berfungsi; proxy hanya dilaporkan aktif setelah
  benar-benar diterapkan dan tidak me-reload tab yang bekerja;
  profil overlay ephemeral selalu dihapus di semua jalur tutup.
  Keamanan: PIN bubble kedaluwarsa sungguhan (grace 2 menit,
  dicek di tiap aksi panel, panel menutup sendiri saat kedaluwarsa);
  konteks auto-approve per kartu (Deny harus satu kartu, label
  tombol tidak memvalidasi dirinya, merge/push/publish/upload/
  deploy ikut sensitif); fungsi bridge wajib token dan hanya
  diinjeksi di https muse.ai; semua unduhan dikonfirmasi
  (nama + host), ekstensi berbahaya dan >25 MB ditolak, cookie
  hanya untuk host sesi; update hanya dari host GitHub dengan nama
  asset `MyMuses-v<versi>.apk` dan receiver tidak diekspor;
  redirect overlay ke sesi Muse butuh konfirmasi; otomasi peserta
  diskusi tetap dijeda sampai tab idle tanpa kartu pending atau
  akun dibuka manual; impor backup dibatasi 2 MB di thread latar
  dengan cap/clamp, remap ID tim, dan laporan parsial. Cookie pihak
  ketiga di tab akun sengaja tetap aktif: mematikannya berisiko
  memutus login Meta/Google dan belum bisa diverifikasi tanpa uji
  HP fisik (tab overlay tetap tanpa cookie pihak ketiga).
- Shizuku opsional: sekali ketuk menyiapkan izin overlay, notifikasi,
  mic/kamera, install update, dan whitelist baterai. App tetap jalan
  tanpa Shizuku.
- Update langsung dari aplikasi lewat GitHub Releases
  zakaria-11/MyMuses (perlu repo + release dibuat dulu).

## Catatan jujur

- Auto-approve menekan tombol izin atas namamu. Mode "izinkan sekali"
  adalah pilihan paling aman; pengaman sensitif mengurangi risiko, tapi
  tetap periksa berkala apa yang Muse kerjakan.
- Notifikasi "selesai" bergantung pada tab akun yang masih hangat dan
  Android tidak membekukan app; kalau app ditutup paksa, tidak ada notifikasi.
- Login Google di WebView kadang ditolak Google; login Meta/email adalah
  jalur utama. User-agent sudah dibersihkan dari penanda `; wv`.
- App ini membuka muse.ai di WebView per akun; bukan app resmi Meta.
- Diskusi 2 akun bergantung pada struktur halaman muse.ai (kolom chat,
  tombol kirim, penanda balasan). Bila Muse mengubah tampilannya,
  diskusi berhenti dengan pesan jelas, bukan mengirim ke tempat salah —
  tapi tetap awasi diskusi pertama sampai selesai.

## Build

`./build-manual.sh` (javac + aapt2 + d8 + apksigner, tanpa Gradle daemon)
menghasilkan `~/workspace/your_files/MyMuses-v4.2.0.apk` dan menjalankan `tests/verify-apk.py` di akhir build.
Dependensi AndroidX/Material diunduh dari Maven resmi oleh
`build-manual.py` (daftar pin hasil resolusi Gradle) dan resource
library digabung `merge-res.py`, setara build Gradle/CI.
File Gradle juga disertakan untuk dibuka di Android Studio.

## Hemat & anti-kill

- APK ±5,9 MB dengan komponen standar AndroidX/Material 3.
- Tab akun idle di latar di-pause (timer JS beku, CPU mendekati nol) dan
  prioritas renderer-nya dilepas agar Android bisa merebut memori tab
  idle, bukan membunuh app. Akun yang sedang bekerja tetap jalan penuh.
- Tekanan memori (onTrimMemory) membuang tab idle sebelum proses dibunuh.
- Bridge scan adaptif: 1,5 detik saat terlihat, 6 detik di latar.
- Mode jaga tetap hidup (opsional): foreground service ringan tanpa
  wake lock + pengecualian baterai, supaya HiOS/Android tidak membunuh
  sesi di latar.
- Tab hangat bawaan maks 3 (bisa 1-5). Tiap tab WebView tetap memakai
  RAM puluhan MB dari halaman Muse-nya sendiri; itu batas WebView,
  bukan app ini. Di HP 3-4 GB, 2-3 tab hangat adalah titik manisnya.

## Backup / impor-ekspor

Ekspor backup berisi daftar akun, prompt, otomasi per akun, proxy, tema,
dan data Ruang Tim. Sesi login/cookie tidak ikut: cookie per profil
WebView tidak bisa dikeluarkan Android, dan file sesi adalah kunci
master akun. Pindah HP = impor backup, lalu login ulang sekali per akun.
