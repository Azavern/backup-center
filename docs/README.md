# Backup Center · Hasil uji Android dan Google Drive

**29 Desember 2026 – 1 Januari 2027 · Redmi Note 11 · Android 12 dan pengujian lokal**

**0.8.0-debug · kode 12** menambahkan [Pulihkan dari Drive ke HP](20-pulihkan.md). Baca [duplikat, pintasan, dan kerja paralel](21-duplikat-dan-alur-kerja.md), [tampilan pratinjau dan hasil](22-tampilan-operasi.md), serta [pertanyaan dan jawaban lengkap untuk keputusan implementasi](19-keputusan-implementasi.md).

**0.7.0-debug · kode 11** menambahkan [volume musik, pintasan Pengaturan dan layar pembuka](18-navigasi-dan-volume.md).

**0.6.0-debug · kode 10** menambahkan [musik latar, jadwal musim dan istilah film](17-musim-dan-musik.md).

**0.5.0-debug · kode 9** menambahkan [gestur, Rapikan berkas paralel, animasi dan pemilih warna](15-perubahan-0.5.md). [Hasil uji HP dan Drive](16-uji-0.5.md) mencakup sepuluh tema dan pemindahan 18 berkas ke tiga subfolder.

**0.4.0-debug · kode 8** menambahkan [progres langsung, operasi paralel dan tema](14-perubahan-0.4.md).

**0.3.0-debug · kode 7** menggunakan [penomoran baru, pembatasan permintaan dan perkakas yang diperbarui](12-perkakas-dan-kuota.md). [Hasil uji kode 7](13-uji-0.3.0.md) merangkum pengujian lokal dan di HP. Target stabil pertama adalah **1.0.0**, setelah beta versi 0. Versi di bawah adalah nama build debug saat pengujian berlangsung.

Versi **1.3.0** menambahkan [unggahan paralel dan pemulihan](09-unggahan-dan-cache.md#memilih-cara-mengirim). Lihat [pengujian dan perkiraan penggunaan kuota Drive](11-unggahan-paralel.md).

Versi **1.2.1** menampilkan dua pemilih JSON langsung di [Opsi developer](06-akses-google.md#memakai-proyek-oauth-sendiri). Versi **1.2.0** memperbarui profil dan alur masuk, menambahkan [jeda unggahan, pemilahan isi folder dan cache](09-unggahan-dan-cache.md), serta menyediakan halaman pengaturan. [Hasil pengujian 1.2](10-regresi-1.2.md) memisahkan simulasi JVM dari pengujian pada perangkat.

Versi **1.1.1** menambahkan tautan **Kebijakan privasi** pada kedua cara menghubungkan akun. Lihat [pemeriksaan APK dan situs](07-pembaruan.md#pemeriksaan-lokal-111) serta [status proyek rilis dan penggantian pemilik Search Console](08-verifikasi-oauth.md).

Untuk versi **1.1.0**, lihat [panduan akun Google dan impor berkas](06-akses-google.md) dan [hasil uji pembaruan, riwayat, dan ukuran aplikasi](07-pembaruan.md).

Untuk rilis, lihat [persiapan verifikasi OAuth dan panduan demo](08-verifikasi-oauth.md). [Situs aplikasi](https://backup.sailox.my.id/) dan [kebijakan privasi](https://backup.sailox.my.id/privasi.html) dapat dibuka tanpa akun.

## Uji unggahan versi 1.0.0 debug

Keempat cara unggah yang diminta berhasil di HP. Setelah mengunduh ulang folder uji melalui Chrome, saya mencocokkan seluruh 11 berkas biasa dan dua berkas di dalam ZIP dengan sumbernya. Semuanya identik. **Drive Saya tetap memuat enam folder awal**. Seluruh hasil pengujian berada dalam satu subfolder `BCQA-1229` di bawah folder yang sudah ada.

| Skenario utama | Hasil yang terlihat di Drive |
| --- | --- |
| Unggah satu berkas | `01-Catatan.txt` 36 B. Mengulang unggahan identik menghasilkan satu salinan. |
| Ambil satu berkas di dalam folder | `Kotak/03-Dalam.txt` 55 B. Berkas di sebelahnya dan folder asal tidak ikut. |
| Unggah folder kosong | `02-Kosong` dapat dibuka dan tidak memiliki isi. |
| Unggah folder beserta seluruh isinya | `04-Mix` dan `Paket` mempertahankan susunan folder, isi, spasi, karakter beraksen, dan subfolder kosong. |

## Panduan membaca

| Hal yang ingin diperiksa | Dokumen |
| --- | --- |
| Perangkat, versi APK, penyiapan data dan batas penggunaan akun | [01 · Prosedur uji](01-prosedur.md) |
| Waktu, input, hasil dan arti status untuk 14 skenario | [02 · Catatan unggah](02-unggah.md) |
| Struktur akhir, ukuran, pemeriksaan duplikat dan SHA-256 | [03 · Verifikasi Chrome dan unduhan](03-verifikasi.md) |
| Pencarian, riwayat, salin, ganti nama, pengelompokan, sinkronisasi dan ZIP | [04 · Alat dan pencadangan](04-perkakas.md) |
| Build, lint, 70 tes JVM dan kondisi yang hanya disimulasikan | [05 · Regresi lokal](05-regresi.md) |
| Daftar 45 tangkapan layar beserta lokasi galeri privat | [Bukti perangkat](bukti/README.md) |

## Tiga hal yang perlu diperhatikan saat memakai aplikasi

1. **Sinkronisasi hanya satu tingkat.** Subfolder dibuat dalam keadaan kosong. Pilih unggah folder atau arsip triwulanan untuk menyertakan isi di tingkat berikutnya.
2. **Tunggu status Selesai.** Jumlah byte bisa sudah penuh ketika aplikasi masih membuat folder. Untuk arsip, ukuran pratinjau menunjukkan isi berkas dan ukuran transfer mencakup struktur ZIP.
3. **Status Gagal dapat muncul ketika aplikasi melindungi data.** Dua versi dengan nama dan panjang sama tetapi isi berbeda ditolak saat diterapkan. Sumber yang berubah sesudah pratinjau juga ditolak. Keduanya merupakan hasil yang diharapkan dalam pengujian ini.

## Cakupan pengujian versi 1.0.0

Semua pekerjaan di HP dijalankan bergantian pada satu akun. Berkas terbesar 8 MiB + 10 byte. Pengujian ini tidak mencakup unggahan 100 MB, pemutusan jaringan secara paksa, pergantian akun nyata, atau semua kombinasi perangkat dan orientasi. Tidak ada perubahan pada kode aplikasi. Pasangan sinkronisasi sementara sudah dilepas. Data uji tetap tersedia di HP dan Drive untuk pemeriksaan ulang.
