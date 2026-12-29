# Uji pembaruan 1.1.0 dan 1.1.1

**29 Desember 2026 · Redmi Note 11 · Android 12 · USB**

## Pembaruan di atas versi lama

APK debug dipasang dengan `adb -d install -r` di atas versi 1.0.0. Waktu pemasangan pertama tetap sama. Aplikasi menampilkan tiga profil impor lama, tanda aktif dan utama pada profil yang semula dipilih, serta riwayat termasuk pekerjaan selesai, gagal, dan dibatalkan.

| Langkah di HP | Hasil |
| --- | --- |
| Beranda → Riwayat | Arsip, sinkronisasi, dan unggahan lama terbaca. Batas 20 pekerjaan per profil ditampilkan. |
| Hapus otomatis | Terlihat pilihan Nonaktif, 1, 7, 30 dan 90 hari. Memilih 7 hari mengaktifkan Simpan. Setelah Batal, pilihan tetap Nonaktif. |
| Hapus sekarang | Dialog menyebut nama profil dan menjelaskan dampak penghapusan. Setelah Batal, catatan lama masih terlihat. |
| Akun → Tambah akun → Impor berkas | Kolom nama, kedua pemilih JSON dan pilihan akun utama tersedia. |
| Rotasi saat mengisi akun | Pilihan impor bertahan saat beralih ke lanskap. Tombol Google bisa dijangkau dengan menggulir. Setelah kembali ke potret, tombol membuka pemilih akun Google di perangkat. Setelan rotasi dikembalikan seperti semula. |

### Membandingkan kedua cara masuk

Setelah pengguna menyelesaikan persetujuan di HP, profil **Akun Google** muncul dengan tombol **Hubungkan ulang**. Profil **Impor berkas** tetap menampilkan status token. Kedua profil menggunakan alamat yang sama pada pengujian pertama. Setelah menekan **Gunakan** pada profil Google, halaman Drive menampilkan keenam folder awal. Pemeriksaan ini hanya membaca daftar di Drive Saya. Tidak ada unggahan atau perubahan berkas.

Pada pengujian kedua, pemilik memberi izin melalui akun Google lain yang juga terdaftar sebagai penguji. Memilih profil itu mengganti nama akun aktif dan daftar Drive. Keenam nama folder dari akun pertama tidak terlihat di daftar yang tampil. Beranda memuat kuota akun kedua serta status **Belum ada pekerjaan**. Setelah kembali ke profil impor semula, penanda **Aktif** dan **Utama** terlihat bersama dan catatan arsip terakhir muncul kembali. Kedua profil Google tetap tersedia di HP. Pemeriksaan akun kedua tidak membuka isi file dan tidak membandingkannya dengan salinan unduhan.

### Cara kerja pembersihan

Maksimal 20 pekerjaan disimpan per profil. Dengan penghapusan otomatis nonaktif, catatan lama dapat bertahan selama belum tergeser pekerjaan baru. Mengaktifkan batas umur langsung membersihkan catatan yang telah mencapai usia pilihan. Satu hari dihitung sebagai 24 jam dari waktu mulai pekerjaan.

Pemeriksaan berikutnya terjadi ketika profil digunakan, aplikasi dibuka kembali, atau riwayat dibaca dan diperbarui. Aplikasi tidak memasang alarm untuk menghapus tepat pada jam kedaluwarsa. Selama ada pekerjaan yang berjalan di profil tersebut, kontrol hapus disembunyikan.

**Hapus sekarang** mempertahankan pilihan penghapusan otomatis. Pembersihan hanya menyentuh catatan lokal. Berkas sumber, isi Drive, kredensial, pengaturan folder, dan sesi untuk melanjutkan unggahan tetap ada. Penghapusan sungguhan dan batas waktu diuji dengan data sementara di JVM agar riwayat di HP tetap utuh.

## Ukuran unduhan dan penyimpanan

| Hasil build | Byte | MB desimal |
| --- | ---: | ---: |
| Debug 1.0.0 | 3.718.221 | 3,72 |
| Debug 1.1.0 | 4.012.351 | 4,01 |
| Release 1.1.0 tanpa tanda tangan, hanya untuk pengukuran | 1.445.968 | 1,45 |

Ukuran APK debug bertambah 294.130 byte. SHA-256 APK debug yang diuji adalah `187cc87807d31bbc3d4fc9615d4493f9e4746ee94d498ebd3d980f8d820ab83f`. Hanya APK debug yang disediakan. Rilis perlu ditandatangani oleh pemilik aplikasi.

Hasil **Info aplikasi → Penyimpanan** pada HP yang sama, mengikuti angka dan satuan yang ditampilkan MIUI.

| Waktu pengukuran | Total | Ukuran aplikasi | Data pengguna | Cache |
| --- | ---: | ---: | ---: | ---: |
| 1.0.0 sebelum pembaruan | 12,20 MB | 12,17 MB | 28,67 KB | 0 B |
| 1.1.0 sesudah uji dua akun Google | 4,32 MB | 4,03 MB | 295 KB | 262 KB |

Gunakan baris Total dari sistem. Cache sudah tercakup dalam data pengguna pada tampilan ini. Nilai 12,20 MB sebelumnya terutama berasal dari ukuran aplikasi. [Android menghitung APK, hasil kompilasi yang dioptimalkan, dan pustaka yang diekstrak](https://developer.android.com/reference/android/app/usage/StorageStats#getAppBytes()) dalam ukuran aplikasi. Angka ini dapat berubah setelah aplikasi dipakai. Layar MIUI tidak memisahkan ukuran tiap komponen tersebut.

## Verifikasi lokal

- `assembleDebug`, `testDebugUnitTest`, `lintDebug` dan `assembleRelease` berhasil. Sebanyak **81 tes** lulus, tanpa tes yang dilewati. Lint melaporkan 0 kesalahan dan 13 peringatan, terdiri atas 10 saran pembaruan, 2 saran ekstensi Kotlin serta 1 folder resource dengan penanda versi yang tidak diperlukan.
- Enam tes riwayat mencakup pembacaan format lama, batas jumlah dan umur, pemisahan profil, data rusak, pekerjaan terputus, dan perlindungan sesi unggah.
- Lima tes akun tambahan mencakup alamat yang dipakai lewat kedua metode, pembuatan ulang proses, pergantian token, penolakan izin, dan perlindungan terhadap alamat yang berbeda. Google dan Drive disimulasikan pada pengujian JVM.
- Varian debug tetap bisa diperiksa dengan debugger sehingga optimasi penuh R8 diterapkan pada release. Build juga mencatat pustaka grafis AndroidX dikemas apa adanya.

Untuk prosedur otorisasi, lihat [panduan akses Google](06-akses-google.md). [Pengujian unggahan](02-unggah.md) dan [verifikasi isi berkas](03-verifikasi.md) sebelumnya dilakukan pada versi 1.0.0 melalui akun impor.

## Pemeriksaan lokal 1.1.1

Pada 30 Desember 2026, tautan **Kebijakan privasi** ditambahkan ke pilihan **Akun Google**, **Hubungkan ulang** dan **Impor berkas**. Halaman dibuka di peramban ketika pengguna menekan tautan.

| Pemeriksaan | Hasil |
| --- | --- |
| Build bersih, tes JVM, dan lint debug | Berhasil. Seluruh 81 tes lulus. Lint melaporkan 0 kesalahan dan 13 peringatan dengan kategori yang sama seperti versi 1.1.0. |
| APK debug | 4.012.667 byte (4,01 MB), naik 316 byte dari versi 1.1.0. Integritas ZIP dan tanda tangan APK lolos pemeriksaan. |
| Isi paket | Ditemukan URL kebijakan privasi, label kedua metode, dan cakupan Drive. Pemeriksaan pola tidak menemukan berkas kredensial, kunci privat, kunci API Google, alamat Gmail, atau token OAuth yang tertanam. Pemeriksaan ini tidak menjamin ketiadaan seluruh bentuk rahasia. |
| Situs publik | HTTPS memberi respons 200 untuk halaman aplikasi, kebijakan privasi, ikon dan CSS. Isi keempat berkas cocok dengan sumber. HTTP mengalihkan ke HTTPS dengan status 308. Halaman yang tidak tersedia memberi respons 404. |

SHA-256 APK yang diperiksa adalah `05cb9b07d487192e517770ace350ee21b31ef9a6d657199721c63b1c418d78db`. Pengujian dua akun di HP di atas dilakukan pada versi 1.1.0. Pemeriksaan paket 1.1.1 tidak membuktikan alur masuk dengan sertifikat rilis.
