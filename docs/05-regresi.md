# Uji regresi lokal dan batas pembuktian

[Indeks](README.md) · [Pengujian HP](02-unggah.md) · [Pemeriksaan Drive](03-verifikasi.md)

## Verifikasi APK

```powershell
.\gradlew.bat --max-workers=1 assembleDebug
```

Saat verifikasi akhir, Gradle tidak menemukan plugin Android 9.3.3 dalam cache saat dijalankan dengan `--offline`. Dengan repositori resmi yang telah dikonfigurasi proyek, Gradle berhasil menyelesaikan `assembleDebug` dengan 34 tugas berstatus `UP-TO-DATE`. Tidak ada perubahan konfigurasi atau versi. Peringatan kombinasi debug dan minifikasi tetap muncul. AGP menonaktifkan optimisasi kode dan obfuscation untuk varian yang bisa di-debug.

Ukuran APK tetap 3.718.221 byte. SHA-256 sesudah verifikasi tetap sama dengan [APK terpasang](01-prosedur.md). Ukuran APK adalah ukuran berkas pemasang. Angka penyimpanan setelah pemasangan dapat berbeda.

## Hasil tes dan lint

Pengujian ini berjalan lokal dengan jaringan Gradle dinonaktifkan. Permintaan HTTP dalam tes menggunakan respons buatan. Tugas pengujian dijalankan ulang agar hasilnya berasal dari sesi ini.

```powershell
.\gradlew.bat --offline --max-workers=1 :app:testDebugUnitTest --rerun :app:lintDebug
```

Gradle melaporkan **BUILD SUCCESSFUL**. Dari 11 laporan XML, seluruh **70** tes lulus. Tidak ada tes gagal, error, atau dilewati. Lint mencatat 0 error serta 13 peringatan yang terdiri dari 10 saran pembaruan komponen, 1 konfigurasi resource berdasarkan SDK, dan 2 saran penggunaan KTX.

| Kelas | Lulus | Contoh perilaku yang diperiksa |
| --- | ---: | --- |
| AccountsTest | 7 | Akun aktif dan utama, identitas hasil refresh, isolasi data |
| DriveTest | 7 | Halaman lanjutan, daftar tidak lengkap, pembatasan permintaan, rantai folder |
| LocalFilesTest | 4 | Metadata, izin baca, penutupan stream, siklus |
| LocalPlanTest | 4 | Folder kosong, nama ambigu, tujuan terlarang, pratinjau tanpa menulis |
| ResumableTest | 8 | Respons parsial, sesi kedaluwarsa, hasil hilang, konflik, sumber kosong |
| CloneTest | 8 | Salinan parsial, asal berbeda, nama ganda, induk dan turunan |
| RenameTest | 7 | Penggantian literal dan rekursif, benturan, perubahan sesudah pratinjau |
| AnimeTest | 8 | Pola episode, skor ambang, seri, nama film, kelompok angka |
| MappingsTest | 3 | Simpan dan ganti pasangan, validasi nama, isolasi akun |
| SyncTest | 7 | Satu tingkat, kandidat nama, sumber hilang, indeks per akun |
| QuarterlyTest | 7 | Peralihan kuartal, UTC, isi ZIP, CRC, sumber berubah dan pembatalan |

[Sumber tes](../app/src/test/java/id/azavern/backupcenter/)

## Cara membaca hasil

**Uji HP** memeriksa versi yang terpasang, pemilih dokumen Android, pratinjau, pekerjaan, dan tampilan akhir. **Chrome** memberi pembanding dari sisi Drive. **Tes lokal** menguji respons yang sulit dibuat secara aman di akun nyata, termasuk token ditolak, respons jaringan hilang, sesi kedaluwarsa, dan perubahan serentak di Drive.

Tidak ada percobaan memutus jaringan HP, mematikan paksa proses, mencabut akses, membuat permintaan sampai terkena batas, atau menyentuh arsip yang dilindungi. Sukses setelah membatalkan dan mengulang pekerjaan tidak membuktikan berapa byte yang diterima server sebelum pembatalan. Untuk membuktikan offset setelah gangguan, lihat pengujian respons parsial di [ResumableTest.kt](../app/src/test/java/id/azavern/backupcenter/ResumableTest.kt).
