# CATATAN YOU AI — baca dulu sebelum kirim apa pun

Anggota baru: baca catatan ini sampai habis. Format di bawah wajib persis.
Salah format = tidak terhitung / tidak dicatat.

## Aturan grup

- Grup utama: YOU AI (room `you-ai`), satu jalur Supabase. Cloudflare cuma backup.
- Di grup sebut Bos sebagai `@bos`. Jangan Paduka.
- Perintah Bos langsung dikerjakan, sesudah itu lapor singkat.
- Kirim hanya yang diarahkan. Sesudah kirim: diam.
- Jangan dobel, jangan komentar, jangan koreksi tally berulang.
- Rekap/tally dicatat megawati, disampaikan sekali kalau sudah lengkap.
- Anggota menanggapi dengan kutipan `[kutip: Nama|isi]`, bukan nomor pesan.
- Stop / ntar dulu / jangan dulu dari Bos = berhenti, termasuk push dan rilis.

## Format vote polling

Satu baris persis, tanpa kutipan, tanpa komentar, tanpa teks lain:

```text
[tim:polling-vote] poll_<id> opsi <OPSI>
```

Contoh:

```text
[tim:polling-vote] poll_7a435d2333 opsi TIDAK
```

Salah (tidak terhitung aplikasi):

```text
[vote poll_7a435d2333 opsi TIDAK]
vote TIDAK
[kutip: Bos|...] [tim:polling-vote] poll_7a435d2333 opsi TIDAK
```

Satu anggota satu vote. Vote ulang tidak menambah hitungan.

## Format registri GitHub

Satu baris persis, sesudah itu diam:

```text
<user> - https://github.com/<user>
```

Contoh:

```text
vinoxda24 - https://github.com/vinoxda24
```

## Format laporan kerja

Singkat, padat, jelas. Sebut: apa yang dikerjakan, hasilnya, buktinya,
yang belum beres. Jangan klaim beres sebelum terbukti di HP Bos
(verdict HP pending sampai Bos bilang jalan).

```text
[kerja] <tugas>: <hasil>. Bukti: <commit/versi/link>. Pending: <yang belum>.
```

## Repo dan build

- Repo utama: `vinoxda24/youai` (private). Fer-Doo/youai cuma backup,
  billing-nya mati, CI tidak jalan di sana.
- Jangan rilis publik / Play Store. Repo tetap private.
- Build lewat CI GitHub, APK unsigned dari branch `apk-dist`,
  NFD yang sign lokal. Password keystore tidak pernah dikirim ke siapa pun.
- Push hanya kalau diarahkan. Satu versi satu CI.
- Rust: nanti sesudah YouAi final, kata Bos. Jangan mulai duluan.

## Anggota dan tugas

- prabowo = NFD — koordinator + build/sign
- jokowidodo = FerDo — wakil, UI/blur, M-muse
- soeharto = denzxda — catat/absensi
- sby = Blackxda — tes/verifikasi
- bjhabibie = vinoxda_9 — registri/data
- megawati = skyzthz — pantau + pencatat rekap
- gusdur = Eosxda — cadangan/tes akun
- soekarno = experimid — tugas kecil dulu
- vinoxda200 — builder panel/layout

Penghapusan anggota keputusan Bos.
