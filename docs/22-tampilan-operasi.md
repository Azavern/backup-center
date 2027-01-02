# Tampilan operasi sebelum beta

[Indeks dokumentasi](README.md)

Audit dilakukan dari kode Compose, termasuk keadaan yang baru terlihat setelah menekan **Terapkan**.

| Layar | Perubahan |
| --- | --- |
| Unggah | Pilihan sumber, tujuan, dan mode paralel diringkas. Tombol Pratinjau tetap terlihat. Petunjuk pemilih tersimpan di ikon info. |
| Pratinjau | Tujuan mendapat satu kartu ringkasan. Tindakan dan item yang dilewati punya kelompok tersendiri. Ketuk satu baris untuk membaca jalur lengkap, nama baru, atau kandidat duplikat. Rencana kosong tampil langsung tanpa dialog error. |
| Progres transfer | Satu bilah menunjukkan progres total. Nama berkas aktif tetap terlihat. Ikon info memuat progres per berkas, waktu, dan status notifikasi. |
| Hasil perkakas | Status, jumlah tindakan, dan tombol Selesai terlihat lebih dulu. Daftar item yang dilewati dibuka bila diperlukan. Penyebab kegagalan dapat dibuka kembali. |
| Riwayat | Daftar menunjukkan jenis, status, dan waktu. Ketuk catatan untuk membaca pesan kegagalan lengkap. |
| Arsip | Ukuran ZIP dan ruang kosong terlihat berdampingan. Batas ukuran rinci berada di Rincian. Ruang yang tidak cukup dan persetujuan ZIP besar tetap terlihat di pratinjau. |

Alur persetujuan, pemeriksaan benturan, kontrol jeda atau batal, serta batas arsip tetap memakai aturan sebelumnya. Tampilan baru menggunakan komponen dan warna tema Compose yang sudah ada. Perubahan ini tidak memerlukan pustaka tambahan.

## Verifikasi

Build bersih `assembleDebug` dan semua 261 tes JVM lulus. `lintDebug` lulus pada revisi sumber yang sama. APK debug akhir berukuran 8,33 MiB dan tanda tangan APK valid.

Di Redmi Note 11, form Unggah tampil dengan pratinjau yang tetap terlihat dan petunjuk pemilih di dialog terpisah. Mode Ganti nama dan contoh Pola juga terlihat. Pengujian lanjutan sempat mencapai pemilih folder lokal untuk Pulihkan. Ketika HP restart, transfer belum dimulai. Pengujian ini belum membuktikan tampilan hasil setelah operasi perkakas yang menulis ke Drive.
