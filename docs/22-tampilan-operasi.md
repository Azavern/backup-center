# Tampilan operasi sebelum beta

[Indeks dokumentasi](README.md)

Audit dilakukan dari kode Compose, termasuk keadaan yang baru terlihat setelah menekan **Terapkan**.

| Layar | Perubahan |
| --- | --- |
| Unggah | Pilihan sumber, tujuan, dan mode paralel diringkas. Tombol Pratinjau tetap terlihat. Ikon info dan Periksa duplikat berada di baris Dari perangkat. |
| Pratinjau | Tujuan mendapat satu kartu ringkasan. Tindakan dan item yang dilewati punya kelompok tersendiri. Ketuk satu baris untuk membaca jalur lengkap, nama baru, atau kandidat duplikat. Rencana kosong tampil langsung tanpa dialog error. |
| Progres transfer | Satu bilah menunjukkan progres total. Nama berkas aktif tetap terlihat. Ikon info memuat progres per berkas, waktu, dan status notifikasi. |
| Hasil perkakas | Status, jumlah tindakan, dan tombol Selesai terlihat lebih dulu. Daftar item yang dilewati dibuka bila diperlukan. Penyebab kegagalan dapat dibuka kembali. |
| Riwayat | Daftar menunjukkan jenis, status, dan waktu. Ketuk catatan untuk membaca pesan kegagalan lengkap. |
| Arsip | Ukuran ZIP dan ruang kosong terlihat berdampingan. Batas ukuran rinci berada di Rincian. Ruang yang tidak cukup dan persetujuan ZIP besar tetap terlihat di pratinjau. |

Alur persetujuan, pemeriksaan benturan, kontrol jeda atau batal, serta batas arsip tetap memakai aturan sebelumnya. Tampilan baru menggunakan komponen dan warna tema Compose yang sudah ada. Perubahan ini tidak memerlukan pustaka tambahan.

## Verifikasi

Build bersih `assembleDebug` dan semua 261 tes JVM lulus. `lintDebug` lulus pada revisi sumber yang sama. APK debug berukuran 8,33 MiB dan tanda tangan skema v2 valid.

Di Redmi Note 11, form Unggah tampil dengan tombol Pratinjau yang tetap terlihat dan petunjuk pemilih di dialog terpisah. Mode Ganti nama dan contoh Pola juga terlihat. Percobaan pertama Pulihkan terhenti di pemilih folder ketika HP restart.

Sesudah HP menyala kembali, saya memilih dua berkas contoh dari folder uji Drive. Pratinjau mengenali satu berkas yang sudah identik dan mengusulkan satu unduhan berukuran 29 byte beserta subfoldernya. Filter Dilewati menampilkan berkas identik dan rincian per item dapat dibuka. Hasil nyata menunjukkan **Pemulihan · Selesai**, dua berkas lokal sesuai struktur, dan tombol Rincian dapat dibuka. Entri Pemulihan di Riwayat juga membuka rincian waktunya. Isi Drive tidak diubah.

Saat diuji, kartu pratinjau menampilkan hitungan berkas yang belum bisa dipulihkan dengan label yang sama seperti filter Dilewati. Label ringkasan itu disederhanakan menjadi hitungan Identik untuk menghindari dua angka yang tampak bertentangan.

Penyesuaian terakhir pada letak ikon Unggah dan rincian pratinjau diverifikasi lewat build lokal. Tampilan hasil setelah perkakas menulis ke Drive dan rotasi layar belum diuji pada revisi ini.
