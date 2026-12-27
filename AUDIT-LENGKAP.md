# Audit Lengkap My Muses v3.2.2 → perbaikan v3.2.3

Tanggal: 27 Des 2026. Metode: tiga reviewer paralel read-only (bug fungsional,
keamanan sisa, kesenjangan fitur + performa) atas source v3.2.2, lalu perbaikan
terkonfirmasi High/Medium di v3.2.3 (versionCode 323). Konteks pemilik:
jangan mengandalkan ukuran app kecil tapi banyak bug — fokus kualitas.
Belum ada uji HP fisik untuk v3.2.3; verifikasi sebatas kompilasi
`./build-manual.sh` BUILD_OK, test bridge Node lulus semua, tanda tangan APK
identik v3.2.2 (SHA-256 sertifikat f9bd462d…ef272), APK 217.800 byte.

## Ringkasan temuan dan status

### Fungsional High — semua fixed di v3.2.3
- H1 Handler/diskusi zombie setelah recreate/destroy; ganti tema membunuh tab
  hangat + minta PIN lagi. Fixed: tema/wallpaper/alpha repaint in-place tanpa
  recreate, onDestroy batalkan callback + tandai diskusi mati, configChanges
  manifest diperluas.
- H2 Desync Store bubble vs MainActivity saling menimpa akun/otomasi. Fixed:
  reload di onResume Main + bubble reload sebelum save.
- H3 Bridge tidak scan saat document.hidden: otomasi/status/notifikasi latar
  mati. Fixed: guard hidden dihapus, scan latar interval 6 detik.
- H4 Fill prompt menimpa draf dan bisa masuk field salah (kotak cari). Fixed:
  tolak COMPOSER_BUSY, composer hanya textarea/contenteditable chat,
  verifikasi hasil fill.
- H5 Eviction tab membunuh akun working/peserta diskusi/target broadcast.
  Fixed: semua dilindungi, pool boleh melebihi batas sementara.
- H6 Diskusi race Stop + tanpa watchdog callback JS (macet selamanya, otomasi
  terjeda). Fixed: session token semua callback, pending dicatat sebelum
  fill, watchdog 12 detik per evaluateJavascript, Stop kedua memaksa.
- H7 Proxy status aktif palsu, executor bocor, reload salah tab. Fixed:
  appliedProxy hanya setelah sukses, satu executor, reload target akun dan
  tidak saat working, validasi host, label Cek IP jujur.
- H8 Profil overlay ephemeral bocor tiap render (storage tumbuh). Fixed:
  semua jalur tutup menghapus profil.

### Fungsional Medium — fixed
M1 power policy onResume/state; M3 token pending-fill + guard broadcast saat
diskusi; M4 konteks auto-approve per kartu; M5 streak reset per URL/jeda +
pruning hash; M6 WebView blank gagal profil tidak di-pool; M7 impor remap ID
tim + clamp + terapkan live + laporan parsial; M8 dialog validasi
OnShowListener; M9/M10 kerja berat (blob decode, baca impor) ke thread latar;
M11 update checker receiver/guard/parse versi; M12 dialog lifecycle-safe;
M13 deny pendingWebPermission lama; M14 notifikasi openAccountId + intent
tertunda saat PIN; M15 cleanup hapus akun lengkap; M16 bubble clamp, tutup
sentuh luar, toggle Auto jujur, addView try/catch; M17 skip item JSON rusak
per-item; M18 pruning opens_* >30 hari + cap approval/stok/prompt/akun.

### Keamanan sisa — fixed, satu partial
- S1 Regresi PIN bubble (validUntil MAX_VALUE, panel basi melewati relock,
  intent eksternal sebelum relock). Fixed: grace selalu now+120 detik
  direfresh foreground, cek PIN tiap aksi panel, panel tutup saat
  kedaluwarsa, relock di awal handleOpenIntent.
- S2 contextOk auto-approve tautologis; choice/continue tanpa pengecualian
  konten chat; streak reset tiap scan. Fixed semuanya di bridge.js + test.
- S3 Fungsi bridge global bisa dipanggil skrip halaman; token bisa bocor via
  penimpaan window.MusengBridge. Fixed: interface ditangkap sekali di
  closure, fungsi native wajib token argumen, injeksi hanya https muse.ai.
- S4 Unduhan drive-by tanpa konfirmasi; cookie akun ke DownloadManager host
  mana pun; data URL decode tanpa cap. Fixed: konfirmasi nama+host, blokir
  ekstensi berbahaya + cap 25 MB semua jalur, cap sebelum decode, cookie
  hanya host sesi tab akun.
- S5 Update receiver exported + aset tak divalidasi. Fixed:
  RECEIVER_NOT_EXPORTED, allowlist host GitHub, nama asset persis.
  Distribusi masih kunci debug (lihat sisa risiko).
- S6 Overlay redirect ke host sesi tanpa gesture; popup fail-open. Fixed:
  dialog konfirmasi redirect, popup fail-closed, setAllowContentAccess
  false. PARTIAL: cookie pihak ketiga tab akun sengaja tetap aktif karena
  mematikannya berisiko memutus login Meta/Google dan belum terverifikasi
  di HP fisik.
- S7 Otomasi pulih seketika saat diskusi selesai walau kartu izin pending.
  Fixed: jeda sampai tab idle tanpa kartu pending atau dibuka manual;
  sanitasi nama akun/topik.
- S8 Impor backup tanpa cap; impor aman menerapkan setting keamanan. Fixed:
  cap 2 MB thread latar, cap jumlah/panjang, clamp maxWarm 1–5, impor aman
  abaikan externalLinkMode, ringkasan dilengkapi.
- Kecil lain fixed: snapshot cookie selalu dihapus saat logout/hapus, panel
  FLAG_NOT_TOUCH_MODAL, data_extraction_rules.xml, filterTouchesWhenObscured,
  framing handoff tak-tepercaya, teks Shizuku, wallpaper bounds decode, cap
  approval, mic/kamera wajib https, hash PIN kosong ditolak,
  removeAllCookies callback sebelum setCookie.

## Kesenjangan fitur vs pembanding (video museng-switcher v1.1.0, Musenatix Free v1.2.1)

| Fitur | Status My Muses | Keputusan |
|---|---|---|
| Penghemat penyimpanan/cache limit | Sebagian: info ukuran + bersihkan manual, tanpa batas otomatis; angka cache meremehkan cache WebView | Layak, prioritas berikutnya |
| Kuota akun | Belum; hanya counter lokal | Counter lokal jujur layak; kuota asli tidak (tanpa API, scraping menyesatkan) |
| Antrean broadcast | Sudah punya | Persist antrean layak (sekarang hilang saat proses mati) |
| Prompt cepat | Sudah punya | Setara |
| 8 tema + bahasa | Sebagian: 5 tema, UI Indonesia hardcoded | 3 tema nilai rendah; i18n tidak layak sekarang |
| Backup .musebackup/WebDAV | Sebagian: JSON via SAF tanpa cookie | Ekstensi murah; WebDAV tunda sampai backup terenkripsi |
| Auto-sync cookie | Sebagian lokal (snapshot terenkripsi fallback) | Jangan ditiru: cookie kunci master akun |
| Jaga slot hidup/bebas baterai | Sudah punya (opt-in) | Setara |
| Wallpaper | Sudah punya, lebih | Setara |

## Performa/ukuran/storage
APK v3.2.2 terukur 201.337 byte; v3.2.3 217.800 byte. Tanpa native .so,
tanpa Compose; dex 88% APK. Startup tanpa WebView/network di onCreate.
Tab hangat default 3 (1–5) LRU; v3.2.3 melindungi tab working/diskusi.
Cache WebView belum dibatasi otomatis (kesenjangan di atas). Bridge scan
1,5 detik membaca innerText penuh adalah beban CPU terbesar di chat panjang;
belum diubah di v3.2.3 selain scan latar 6 detik.

## Sisa risiko / ditunda dengan alasan
- Kunci signing masih debug (password publik, keystore lokal ter-gitignore):
  kebocoran keystore = update palsu diterima Android. Rotasi kunci perlu
  migrasi terencana (pengguna reinstall), jangan diam-diam.
- Cookie pihak ketiga tab akun tetap aktif (S6 partial di atas).
- Backup plaintext tanpa enkripsi password (fitur baru, ditunda; UI sudah
  menjelaskan isi).
- Proxy fail-open addDirect dipertahankan (keputusan perilaku pemilik).
- CI workflow action per-tag tanpa pin SHA/permissions dan deps manual tanpa
  checksum: belum diubah (di luar bundel app).
- Perlu validasi HP: penimpaan window.MusengBridge, redirect POST/cookie
  unduhan, iframe mic/kamera, selector Stop tersembunyi, deteksi login,
  race cookie fallback, capture balasan prematur, composer exact-match,
  klik ganda sintetis.

## Butuh uji HP fisik (v3.2.3)
Tema/wallpaper tanpa reload tab; diskusi + Stop di semua fase; PIN bubble
kedaluwarsa; proxy gagal/berhasil; unduhan konfirmasi; impor backup lama;
auto-approve kartu asli; otomasi saat app di latar; fill prompt saat draf
ada; bubble drag/panel; login tetap awet (cookie pihak ketiga tidak diubah).
