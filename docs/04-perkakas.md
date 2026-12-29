# Pencarian, alat Drive, sinkronisasi dan arsip

[Indeks](README.md) · [Hasil di Drive](03-verifikasi.md) · [Bukti HP](bukti/README.md)

## Memilih cara pencadangan

| Kebutuhan | Pilihan | Hasil yang teramati |
| --- | --- | --- |
| Mengirim satu berkas tanpa folder induknya | Unggah → Pilih berkas | `Kotak` hanya menerima `03-Dalam.txt`. |
| Menjaga pohon folder agar dapat ditelusuri di Drive | Unggah → Pilih folder | Nama `04-Mix`, berkas langsung, subfolder dan isinya ikut. Folder kosong juga dipertahankan. |
| Menyalin entri langsung dari folder lokal | Alat → Sinkronisasi | `05-Langsung.txt` dan folder `Anak` muncul. Isi `Anak` tidak ikut. |
| Menyimpan seluruh pohon dalam satu berkas | Alat → Arsip triwulanan | ZIP menyimpan kedua tingkat dan berkasnya. Perlu ruang lokal untuk membentuk arsip. |

## Pencarian dan riwayat

Saat aplikasi dibuka kembali pukul 16.02, riwayat sesi lewat tengah malam masih memuat unggahan berhasil, dibatalkan, dan gagal. Di tab **Drive**, pencarian `catatan` dalam `BCQA-1229` menyisakan satu hasil `01-Catatan.txt` berukuran 36 B. Huruf kapital di nama berkas tidak menghalangi pencocokan ini. Kembali menghapus filter dan menampilkan lagi isi folder. Pencarian lintas subfolder tidak diuji.

Sesudah seluruh pekerjaan, dua baris teratas di **Unggah → Riwayat** adalah Arsip triwulanan dan Sinkronisasi. Keduanya berstatus Selesai. Baris Gagal untuk sumber yang diubah setelah pratinjau dan Dibatalkan untuk percobaan pertama berkas biner masih terlihat.

## Alat yang mengubah isi Drive

Semua lokasi berikut berada di dalam `BCQA-1229`. Untuk setiap operasi, saya memeriksa sumber dan tujuan, membaca **Pratinjau**, menekan **Terapkan** sekali, lalu mencocokkan jumlah perubahan dengan Chrome. Ketiga operasi melaporkan **Perubahan berhasil · 1**.

| Alat | Langkah uji | Bukti di Chrome |
| --- | --- | --- |
| Salin folder | Pilih sumber `Kotak` dan tujuan `09-Alat/Salinan`. Pratinjau memuat satu berkas. | `03-Dalam.txt` 55 B muncul langsung di Salinan, tanpa lapisan Kotak. |
| Ganti nama | Pilih **Satu nama** dan berkas hasil salin. Isi `Nama-Baru.txt`. | Nama baru muncul di Salinan. Berkas di Kotak tetap bernama `03-Dalam.txt`. Keduanya identik sampai byte terakhir. |
| Rapikan anime | Pilih sumber `09-Alat/Masuk` dan tujuan `09-Alat/Katalog`. Gunakan nilai bawaan. Pratinjau mengarah ke `Anime B/Biru`. | `Biru - Episode 01.txt` 37 B berpindah ke dalam `Katalog/Anime B/Biru`. Masuk menjadi kosong. |

Contoh episode berupa berkas teks buatan. Pengujian ini memeriksa pencocokan nama dan lokasi. Kecocokan seri yang ambigu dan nilai tepat di ambang diperiksa dalam [tes JVM](05-regresi.md).

## Sinkronisasi satu tingkat

Sumber lokal `05-Sinkron` memuat `05-Langsung.txt` 25 B dan `Anak/05-Lebih-dalam.txt` 27 B. Kedua berkas sengaja berbeda agar mudah membedakan hasil sinkronisasi dan isi arsip.

1. Saya memeriksa **Alat → Pengaturan folder**. Daftar pasangan awal kosong. Saya menambahkan pasangan `BCQA1229` di kelompok **Utama** dengan sumber lokal tersebut dan tujuan Drive `09-Alat/Sinkron`.
2. Pada **Alat → Sinkronisasi**, pratinjau menampilkan satu unggahan 25 B dan pembuatan folder Anak. Pekerjaan dimulai pukul 16.13.27 dan teramati selesai pukul 16.14.04.
3. Saya memilih **Lepas pasangan** hanya untuk `BCQA1229`, memeriksa rutenya, lalu mengonfirmasi. Daftar pasangan kembali kosong. Pengaturan induk arsip tidak diubah.
4. Chrome memperlihatkan folder Anak kosong dan berkas langsung 25 B sesudah pelepasan pasangan. Kedua berkas sumber di HP masih utuh.

[Sync.kt](../app/src/main/java/id/azavern/backupcenter/Sync.kt) memindai sumber dengan `deep = false`. Pilih unggah folder atau arsip jika isi subfolder juga perlu dicadangkan. Pengujian nyata ini mencakup pembuatan awal. Deteksi ganti nama antarputaran dan perlakuan saat sumber hilang diperiksa lewat tes lokal.

## Arsip triwulanan dengan sumber yang sama

Saya memilih **Alat → Arsip triwulanan**, sumber `05-Sinkron` dan tujuan `09-Alat`. Pratinjau memuat dua folder dan dua berkas. Pekerjaan dimulai pukul 16.18.47 dan teramati selesai pukul 16.19.30. Aplikasi membuat `Fall 2026` untuk kuartal keempat dan satu berkas `05-Sinkron-2026-12-29T08-18-50-216Z.zip`. Waktu pada nama menunjukkan saat ZIP selesai dibentuk dalam UTC. Pukul 08.18 UTC setara dengan 16.18 di HP.

| Entri ZIP | Jenis | Ukuran isi |
| --- | --- | ---: |
| `05-Sinkron/` | Folder | 0 B |
| `05-Sinkron/05-Langsung.txt` | Berkas | 25 B |
| `05-Sinkron/Anak/` | Folder | 0 B |
| `05-Sinkron/Anak/05-Lebih-dalam.txt` | Berkas | 27 B |

**Mengapa ukuran berubah dari 52 B menjadi 552 B?** Pratinjau menjumlahkan isi berkas. Tampilan transfer dan Chrome menunjukkan ZIP lengkap, termasuk nama entri, header dan direktori pusat. Keempat entri memakai metode tanpa kompresi. CRC valid dan kedua isi cocok dengan sumber. Lihat [implementasi pengarsipan](../app/src/main/java/id/azavern/backupcenter/Quarterly.kt) dan [hasil per berkas](03-verifikasi.md).
