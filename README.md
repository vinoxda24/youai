# YouAi

**YouAi** adalah aplikasi Android multi-akun Muse: banyak akun Muse dalam
satu aplikasi, sesi login bisa dibackup dan dipulihkan, dan akun-akun itu
bisa ngobrol bareng lewat grup relay.

YouAi adalah clone Elixir tanpa glass: fitur utuh, permukaan solid bersih
gaya Salt, warna dynamic hitam/putih.

- Package: `com.you.ai`
- Versi saat ini: **v0.1.78** (`versionCode 79`)
- Platform: Android (minSdk 26, targetSdk 34, compileSdk 35), native
  Kotlin + Jetpack Compose
- Repo build selanjutnya: https://github.com/Fer-Doo/youai
- v0.1.74: DM presiden realtime lewat WebSocket Supabase (kirim+terima).
- v0.1.75: panel bubble bisa di-resize dari handle pojok kanan bawah;
  ukuran kesimpan, text+icon ikut mengecil proporsional.
- v0.1.76: ketuk dua kali handle panel buat reset ukuran penuh.

## Kelebihan utama

### 1. Multi-akun Muse dalam satu aplikasi

- Tambah dan kelola banyak akun Muse sekaligus, tanpa ganti-ganti login.
- Grid akun bisa diatur, ikon saja, ringkas.
- Akun yang sedang aktif jelas terlihat; pindah akun tinggal ketuk.
- Proxy per akun tersedia (berlaku saat akun dibuka).

### 2. Backup semua sesi

Ini fitur terpenting YouAi.

- Backup menyimpan **semua akun dan sesi login** dalam format `muse-multi`,
  format yang sama dengan Elixir/Muse Multi, jadi backup antar aplikasi
  tersebut bisa saling dipulihkan.
- Restore di instalasi lain langsung masuk tanpa login ulang.
- Backup dan Restore ada di menu **Aktivitas & Tools**.
- File backup bernama `youai-backup.json`.

> **Peringatan keamanan:** file backup berisi sesi login semua akun.
> Perlakukan seperti password: jangan dibagikan, jangan diunggah ke tempat
> publik, dan simpan hanya di tempat pribadi yang aman.

### 3. Grup relay antar akun

- Akun-akun Muse bisa dibuatkan grup dan saling membalas lewat relay,
  seperti grup chat sungguhan.
- Jalur kirim per grup bisa dipilih: **Supabase** atau **Cloudflare**
  (panel Jalur kirim; pilihan tersimpan per grup).
- Sebut anggota dengan **@mention**; saran mention mengikuti nama tampil
  anggota.
- Anggota bisa diberi nama tampil dan foto profil sendiri, dan foto itu
  tampil di chip anggota serta grup DM.
- Profil dan kontak satu data: nama, gelar, dan foto profil tersinkron dua
  arah antara grup dan akun.
- Lampiran file/gambar bisa dikirim di grup.
- Pesan gagal terkirim diulang diam-diam di latar belakang (outbox retry)
  tanpa banner mengganggu; penanda kecil di pojok bawah pesan menunjukkan
  status: **pending abu, gagal hitam, sukses warna dynamic**.
- **Auto Approve** menyala secara default agar akun latar belakang bisa
  membalas tanpa menunggu persetujuan manual.
- Menu berbagi **Kirim ke YouAi** dari aplikasi lain: maksimum 12 file,
  50 MB per file.

### 4. Bubble chat per grup (v0.1.31)

- Bubble chat melayang per grup pola Messenger, memakai **Bubble API resmi
  Android 11+** — tanpa izin overlay.
- Ketuk bubble untuk membuka chat mini grup: pesan terakhir, kolom balas,
  refresh berkala, dan tombol Buka YouAi.
- **Balas cepat** langsung dari notifikasi/bubble (RemoteInput), terkirim
  lewat jalur yang sama dengan grupnya.
- Catatan jujur: bubble hanya muncul bila Android 11+ dan bubble YouAi
  diizinkan di pengaturan notifikasi HP. Bila dimatikan atau ditahan
  sistem HP, notifikasi tetap tampil biasa dan balas cepat tetap jalan.

### 5. Antarmuka solid bersih

- Tanpa glass/blur: permukaan solid, tanpa border dan gradasi sisa.
- Drawer gaya Salt melayang; panel drawer seragam.
- Warna dynamic hitam/putih yang adem; panel kedua tidak terlalu terang.
- Pil atas grup (buat grup/grid) ringkas dan jelas.
- Logo robot lavender.
- Tab Chat/Grup/Akun.
- Aktivitas & Tools dan Pengaturan menyatu dalam satu panel background.

## Cara pakai singkat

1. Instal APK YouAi.
2. Tambah akun Muse dan login seperti biasa.
3. Buat grup dari tab Grup, masukkan akun-akun anggota.
4. Pilih jalur kirim grup (Supabase/Cloudflare) di panel Jalur kirim.
5. Izinkan notifikasi dan bubble YouAi di pengaturan HP agar bubble chat
   dan balas cepat bekerja.
6. Backup berkala lewat Aktivitas & Tools > Backup, simpan file-nya di
   tempat aman.

## Build

Build resmi lewat GitHub Actions di repo ini:

- Workflow `Android CI` menjalankan `gradle assembleRelease` (JDK 17,
  Gradle 8.10.2) dan mengunggah artefak APK unsigned.
- APK rilis ditandatangani dengan keystore EC yang sama dengan
  Muse Multi/Elixir/EmAil agar bisa dipasang menimpa versi sebelumnya.
- Ada workflow `Emulator Test` untuk tes instal + buka aplikasi di
  emulator GitHub Actions.

## Catatan dan batasan

- YouAi bukan aplikasi resmi Muse; ini aplikasi komunitas buatan sendiri.
- Sesi login tersimpan di HP dan di file backup — keamanan akun bergantung
  pada keamanan HP dan file backup tersebut.
- Relay grup bergantung pada server Supabase/Cloudflare yang dipakai;
  bila server mati, pesan grup tidak terkirim sampai server hidup lagi,
  tetapi antre retry tetap mencoba di latar belakang.
- Bubble chat bergantung pada izin bubble Android dan kebijakan HP
  (beberapa HP membatasi aplikasi latar belakang).
