# Uji unggah di HP

[Indeks](README.md) · [Cara mengulang](01-prosedur.md) · [Hasil di Drive](03-verifikasi.md) · [Bukti](bukti/README.md)

**Pilih berkas** mengirim satu berkas ke tujuan yang dipilih. **Pilih folder** membuat kembali folder terpilih beserta turunannya. Perbedaan ini tampak saat membandingkan U07 dan U08.

## Catatan sesi

Semua tujuan di tabel relatif terhadap `BCQA-1229`, kecuali U01 yang membuat folder tersebut di dalam induk uji. Waktu setempat berasal dari saat menekan **Terapkan** hingga status teramati di HP. Pengambilan sampel antarmuka memerlukan beberapa detik. Angkanya mencakup validasi, operasi folder, jaringan dan jeda pengamatan. Jangan gunakan sebagai tolok ukur kecepatan internet.

| ID | Pilihan dan tujuan | Waktu setempat | Pengamatan |
| --- | --- | --- | --- |
| U01 | Folder `BCQA-1229` ke induk uji | 00.05.54–00.06.50 | Selesai. Pratinjau berisi 5 folder dan 2 berkas. Progres sempat menunjukkan 24 dari 72 B. Spasi, aksen di `kopi édisi.csv` dan folder kosong dipertahankan. |
| U02 | `01-Catatan.txt`, 36 B | 00.08.16–00.08.32 | Selesai. Teks asli berakhir dengan `bukti 17` dan satu LF. |
| U03 | Ulangi U02 tanpa perubahan | 00.08.42–00.08.53 | Pratinjau menyebut pemeriksaan isi. Status Selesai. Hanya satu salinan terlihat. |
| U04 | Nama sama, panjang menjadi 53 B | 00.09.20–00.09.40 | Ditolak saat pratinjau. Tidak memulai pekerjaan. |
| U05 | Nama dan panjang sama, ubah `17` menjadi `18` | 00.09.49–00.10.00 | Gagal saat diterapkan sesuai harapan. Di Chrome satu salinan 36 B tetap berisi `bukti 17`. Sumber uji lokal dikembalikan. |
| U06 | Folder `02-Kosong` | 00.10.30–00.10.41 | Selesai. Folder bisa dibuka di Drive dan kosong. |
| U07 | Berkas `03-Sumber/Dalam/03-Dalam.txt` ke `Kotak` | 00.11.47–00.12.03 | Selesai. Hanya berkas terpilih 55 B yang masuk. Folder asal dan `03-Tetangga.txt` 30 B tidak ikut. |
| U08 | Folder `04-Mix` | 00.12.54–00.13.34 | Selesai. Progres sempat 36 dari 65 B. Ada satu berkas langsung dan satu di dalam `Sub`. |
| U09 | Batalkan `06-DuaBagian.bin` saat berjalan | 00.14.05–00.14.19 | Ketuk Batalkan pekerjaan pukul 00.14.10, konfirmasi 00.14.14. Status Dibatalkan. |
| U10 | Ulangi dari pratinjau baru, lalu tekan Home | 00.14.28–00.14.50 | Selesai. Layanan transfer teramati aktif di latar. Di Drive hanya satu berkas biner. |
| U11 | Kembali dari pratinjau `08-Batal.txt`, 31 B | 00.15.23 | Tidak diterapkan. Tidak ada unggahan baru untuk berkas ini. |
| U12 | Buat pratinjau baru, ubah berkas lokal, lalu terapkan | 00.15.37 | Gagal sesuai harapan. Aplikasi meminta pratinjau ulang. Berkas tidak muncul di tujuan. Sumber uji lokal dikembalikan. |
| U13 | `07-Nol.txt`, 0 B | 00.15.55–00.16.11 | Dari pratinjau hingga Selesai. HP menampilkan 0 B, daftar Chrome menampilkan tanda pisah. |
| U14 | Folder `09-Alat` untuk pengujian alat | 16.05.46–16.07.17 | Selesai. Tujuh folder dan satu berkas 37 B. Progres byte sudah penuh ketika aplikasi masih membuat folder terakhir. |

## Makna status dan cara menindaklanjutinya

- **Selesai** dapat berarti isi identik sudah ada. Sebelum mengulang, periksa tujuan. Di U03, pratinjau menyatakan bahwa pemeriksaan isi akan dilakukan saat penerapan. Jumlah salinan tetap satu.
- **Ukuran cocok belum cukup.** [LocalPlan.kt](../app/src/main/java/id/azavern/backupcenter/LocalPlan.kt) menyaring konflik saat membuat rencana. [Resumable.kt](../app/src/main/java/id/azavern/backupcenter/Resumable.kt) membandingkan SHA-256 berkas yang sudah ada jika tersedia dan memakai MD5 sebagai cadangan. Pada U05, pesan di HP menyebut isi berbeda atau tidak dapat diverifikasi. U04 dan U05 menjelaskan mengapa sebagian benturan baru terlihat sesudah menekan Terapkan.
- **Sumber berubah.** U12 menambahkan satu baris setelah pratinjau. Aplikasi meminta pengguna memeriksa ulang sumber atau tujuan. Buat pratinjau baru setelah memastikan versi yang benar. Jangan mengandalkan daftar lama.
- **Progres byte dan penyelesaian pekerjaan berbeda.** Di U14, layar menunjukkan 37 dari 37 B ketika `Salinan` dan `Sinkron` masih diproses. Tunggu status akhir sebelum keluar atau mengulangi operasi.

## Batas pembuktian untuk berkas besar

U09 dan U10 memakai 8.388.618 byte. Saat uji ulang, tombol Home ditekan pukul 00.14.36. Android melaporkan `TransferService` dengan `isForeground=true`. Setelah aplikasi dibuka kembali, hasilnya Selesai. Pengujian ini membuktikan pembatalan, percobaan ulang dan keberhasilan saat tampilan aplikasi ditinggalkan. Tidak ada rekaman jumlah permintaan HTTP, posisi byte setelah pembatalan, atau bukti bahwa pekerjaan baru memakai sesi lama. [Tes lokal](05-regresi.md) memeriksa perilaku protokol secara terpisah.
