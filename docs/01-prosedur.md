# Persiapan dan cara mengulang uji

[Indeks](README.md) · [Skenario unggah](02-unggah.md) · [Verifikasi Drive](03-verifikasi.md)

## Lingkungan

| Komponen | Nilai yang dipakai |
| --- | --- |
| Tanggal perangkat | 29 Desember 2026, UTC+8 |
| HP | Redmi Note 11, Android 12, API 31, USB |
| Aplikasi | Backup Center 1.0.0 debug, commit `07e5d8a` |
| SHA-256 APK | `5f0f6cf4db308e059b6481dac291b81def8d2bca982a006e1e2849dee5325cdd` |
| Pembanding | Drive Saya di Chrome pada profil yang sama dengan akun aktif di HP |
| Sumber lokal | `Download/BC-Lokal-1229` di HP |
| Ruang uji Drive | `Drive Saya/<induk uji>/BCQA-1229` |

Saya mencocokkan SHA-256 APK yang terpasang dengan berkas hasil build sebelum mulai. Pengujian mengikuti izin pemilik untuk memakai akun nyata pada sesi ini. Gunakan akun uji dan tujuan yang Anda kuasai jika mengulangnya. Pengujian otomatis biasa di repo tetap menggunakan data simulasi.

## Batas pengujian

Pada awal sesi, Drive Saya memuat enam folder. Saya memilih satu folder yang sudah ada, kosong dan tanpa ikon berbagi di Chrome. Pemilih tujuan Android juga menampilkan folder itu kosong. Saya menyebutnya **induk uji** di laporan publik. Satu-satunya unggahan langsung ke induk uji adalah folder pembungkus `BCQA-1229`. Semua percobaan lain memakai tujuan di dalamnya.

Jangan tekan **Pilih folder ini** saat judul pemilih masih **Drive saya**. Periksa nama folder yang sedang dibuka. Di pratinjau, cocokkan akun aktif, tujuan, nama sumber, jumlah berkas, dan ukuran. Kembali jika ada satu saja yang berbeda.

Tidak ada unggahan 100 MB atau sesi paralel. [Transfers.kt](../app/src/main/java/id/azavern/backupcenter/Transfers.kt) membatasi aplikasi pada satu pekerjaan aktif. [Operations.kt](../app/src/main/java/id/azavern/backupcenter/Operations.kt) menelusuri isi folder berurutan. [ResumableSession.kt](../app/src/main/java/id/azavern/backupcenter/ResumableSession.kt) mengirim potongan hingga 8 MiB. Berkas sepanjang 8 MiB + 10 byte sudah melewati batas satu potongan.

## Langkah dasar

1. Buka **Beranda**, pastikan akun aktif benar dan ringkasan penyimpanan termuat.
2. Ketuk **Unggah**. Judul halaman pada versi ini masih **Upload**.
3. Pilih **Pilih berkas** untuk satu berkas atau **Pilih folder** untuk mengikutsertakan nama folder dan seluruh turunannya. Pada dialog Android, izinkan hanya folder sumber uji.
4. Ketuk **Tujuan di Drive**, buka setiap tingkat folder tujuan, lalu ketuk **Pilih folder ini**.
5. Ketuk **Pratinjau**. Periksa daftar operasi. Untuk percobaan tanpa perubahan, tekan Kembali di sini.
6. Untuk percobaan yang harus ditulis, ketuk **Terapkan** sekali, tunggu hasil akhir, lalu periksa **Riwayat**. Catat pesan jika gagal. Jangan langsung mengulang pekerjaan yang belum selesai.
7. Buka folder tujuan yang sama di Chrome. Muat ulang, periksa nama, ukuran, struktur, dan jumlah salinan. Bandingkan isi berkas dengan sumber jika tersedia.

Gunakan nama ruang uji baru ketika mengulang dari nol. Mengulang di folder lama sengaja memicu pemeriksaan isi dan benturan nama sehingga hasilnya berbeda dari unggahan pertama.

## Persiapan berkas di HP

Gunakan berkas buatan sendiri. Letakkan berkas tunggal, folder kosong dan pohon sumber dalam direktori terpisah di Download, sesuai [matriks uji](02-unggah.md). Untuk mengulang kasus berkas biner, isi sumber dapat dibuat dengan ekspresi Python `bytes(range(256)) * 32768 + b"BCQA-1229\n"`. Untuk uji isi berbeda tetapi panjang sama, ubah satu angka ASCII sambil mempertahankan akhir baris LF.

Periksa pohon di **HP** sebelum menguji folder kosong. Saat menyalin `09-Alat` lewat USB dengan `adb push`, hanya cabang yang berisi berkas yang sampai di HP. Pratinjau pertama karena itu hanya memuat dua folder. Saya kembali tanpa menerapkan, membuat cabang kosong di HP, lalu memeriksa tujuh folder dan satu berkas pada pratinjau baru. Ini menjelaskan cara membedakan sumber yang belum lengkap dari kegagalan unggah.
