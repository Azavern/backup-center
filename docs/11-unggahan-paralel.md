# Unggahan kecil dan pemulihan di versi 1.3

[Indeks](README.md) · [Panduan penggunaan](09-unggahan-dan-cache.md) · [Akun dan profil](06-akses-google.md)

> Dokumen ini mencatat hasil **1.3.0 debug, kode 6**. Batas pekerja dan cara menangani penolakan Google berubah di [0.3.0-debug, kode 7](12-perkakas-dan-kuota.md). Waktu uji 80 foto berasal dari kode 6.

## Batas laju per pekerjaan

Aplikasi menjalankan satu pekerjaan pada satu waktu. Ketika paralel aktif dan pilihan mencakup sedikitnya dua berkas di bawah 1.000.000 byte, jalur multipart menangani berkas kecil. Aplikasi mengirimkan satu berkas beserta metadata per POST. Semua berkas tetap terlihat sendiri di folder tujuan. [Panduan unggahan Google Drive](https://developers.google.com/workspace/drive/api/guides/manage-uploads) menjelaskan bahwa kiriman multipart yang terputus dapat memerlukan pengiriman ulang seluruh berkas.

| Tahap | Berkas aktif maksimum | Jarak minimal antarawal POST |
| --- | ---: | ---: |
| Awal | 2 | 500 ms |
| Setelah 8 keberhasilan pada tahap awal | 3 | 250 ms |
| Setelah 8 keberhasilan berikutnya | 4 | 125 ms |
| Saat menerima pembatasan laju | 1 | 1.000 ms sesudah masa tunggu |

Aplikasi membatasi waktu mulai pekerjaan kecil dan POST secara terpisah. Hak kirim tidak menumpuk saat antrean kosong atau dijeda. Permintaan ulang setelah pembaruan otorisasi juga memakai jatah POST. Kecepatan selesai bergantung pada latensi, ukuran berkas, jaringan, penyedia dokumen di HP dan respons Drive. Batas ini berlaku di satu perangkat. Perangkat lain yang memakai proyek OAuth yang sama turut menggunakan kuota proyek.

Pembatasan 429 atau 403 dengan alasan `rateLimitExceeded` atau `userRateLimitExceeded` menurunkan laju antrean. Waktu tunggu meningkat secara eksponensial dan mendapat tambahan acak. Jika nilai `Retry-After` lebih lama, antrean menunggunya. Saat terhubung, tugas mencoba ulang hingga empat kali untuk gangguan sementara. Penolakan izin biasa menghentikan pekerjaan. Jika perangkat luring, aplikasi menunggu kembalinya jaringan.

## Contoh menghitung kuota

Google menetapkan [kuota Drive API](https://developers.google.com/workspace/drive/api/guides/quotas) dalam unit per menit, yaitu 325.000 per pengguna per proyek dan 1.000.000 per proyek. Google juga dapat membatasi permintaan lewat pemeriksaan tambahan pada layanan Drive. Angka di bawah adalah perkiraan dari kode, tanpa pengujian beban pada akun asli.

Misalkan semua berkas baru berada di satu folder langsung di bawah Drive saya. Tiap berkas kecil memerlukan dua pembacaan metadata untuk memastikan jalur, satu pencarian nama dan satu pembuatan berkas. Untuk kelompok 100 berkas, satu permintaan menyiapkan 100 ID. Dengan biaya metode yang dipublikasikan, hitungannya menjadi `2 × 5 + 100 + 50 + 5/100 = 160,05` unit per berkas. Pada laju delapan berkas per detik selama satu menit, komponen ini memakai sekitar **76.824 unit**. Pratinjau, pemindaian akhir, folder tambahan, percobaan ulang, respons yang kurang lengkap, serta aktivitas lain menambah penggunaan.

Untuk 15.000 berkas kecil pada contoh tadi, jalur utama memerlukan sekitar 60.150 permintaan HTTP dibandingkan sekitar 135.000 pada jalur resumable versi 1.2.1. Perhitungan mengasumsikan setiap unggahan normal selesai dalam satu PUT. Waktu minimum teoretis 31 menit 15 detik pada delapan berkas per detik belum memperhitungkan waktu persiapan, kenaikan laju, latensi, maupun verifikasi. Kuota yang tersedia tidak menjamin bebas pembatasan.

## Catatan pemulihan

- Sebelum mengirim data, aplikasi menyimpan pilihan awal dan mode di penyimpanan privat terenkripsi. Setiap pekerjaan terikat ke profil dan ID folder tujuan. Catatan memuat referensi dokumen Android, nama, ukuran, waktu perubahan dan susunan folder. Isi berkas tidak disalin ke catatan.
- Aplikasi menyimpan [ID Drive yang disiapkan sebelum pengiriman](https://developers.google.com/workspace/drive/api/guides/create-file) untuk berkas kecil baru. Jika balasan hilang, percobaan berikutnya memeriksa hasil di Drive dengan ID yang sama. Aplikasi tidak menimpa berkas yang kebetulan bernama sama.
- Setelah setiap item diperiksa, status item diperbarui dalam kelompok penyimpanan 64 item agar satu perubahan tidak perlu menulis ulang seluruh daftar. Satu halaman pilihan awal memuat maksimal 256 item.
- Progres byte dapat mencapai 100% sebelum pemeriksaan akhir. Aplikasi membaca kembali pilihan awal dan daftar Drive langsung di setiap folder terkait. Aplikasi mencocokkan identitas, nama, jenis, folder induk, ukuran dan checksum sesuai jenis item. Berkas yang tidak dipilih tidak ikut dikirim. Item lain di Drive tidak dihapus.
- Saat dijeda, dibatalkan, koneksi gagal, proses Android dihentikan atau hasil pemeriksaan tidak cocok, catatan pekerjaan yang tersimpan tetap tersedia. Pengguna bisa memeriksa pratinjau lagi. Penghapusan manual memerlukan konfirmasi terpisah dan dikunci selama pekerjaan berlangsung. Penghapusan otomatis dilakukan setelah verifikasi berhasil.

## Uji otomatis

Semua 135 tes JVM dalam 19 kelas lulus tanpa pengecualian atau tes yang dilewati. Di antaranya ada 25 tes baru.

| Kelas | Jumlah | Contoh cakupan |
| --- | ---: | --- |
| SmallUploadQueueTest | 9 | Jarak antarpermintaan saat berganti folder, dua sampai empat pekerja, jeda, pembatalan, koneksi putus, dan pembatasan yang memengaruhi semua pekerja. |
| SmallUploadTest | 9 | Isi multipart, batas ukuran, pembaruan otorisasi, respons hilang, konflik nama, checksum, dan pembangkitan ID. |
| UploadJournalTest | 5 | Penulisan serentak, pemulihan saat proses dimulai kembali, 257 item lintas halaman, pemisahan profil dan kegagalan saat menulis atau menghapus. |
| UploadRunTest | 2 | Dua berkas mencapai 100% tetapi nilai pemeriksaan pemindaian akhir berbeda. Catatan tetap ada. Pada percobaan berikutnya, perubahan sumber ditolak. Setelah sumber dan tujuan sesuai kembali, verifikasi selesai tanpa POST tambahan dan semua catatan pekerjaan hilang. Pemeriksaan lain mencakup folder kosong, perubahan ID dan berkas di luar pilihan. |

Tes JVM menggunakan data contoh dan respons layanan tiruan. Uji batas laju memakai jam simulasi.

## APK debug dan perangkat

- Versi 1.3.0 (kode 6) berhasil dibangun, diverifikasi dengan skema tanda tangan v2, lalu dipasang sebagai pembaruan pada Redmi Note 11. Waktu instalasi pertama tetap sama. Ukuran APK 4.355.679 byte (4,36 MB atau 4,15 MiB).
- SHA-256 APK adalah `41e1cb4f934e8e92006534125e8484ed0b3678c79c41d5e51137fd1751f0c03e`.
- Build terakhir menjalankan `assembleDebug`, `testDebugUnitTest` dan `lintDebug` dalam mode Gradle offline. Lint menghasilkan 0 kesalahan dan 5 peringatan. Dua saran ejaan memakai bahasa Inggris untuk kata “paralel”, dua saran bentuk jamak terkait teks hitungan bahasa Indonesia, dan satu peringatan terkait penanda versi ikon. Pemeriksaan versi dependensi daring tidak dijalankan pada build ini.

## Uji unggahan nyata di HP

Pemilik perangkat meminta satu uji berisi 80 tangkapan layar. Pengujian memakai salinan dalam folder baru `DCIM/ss-testing-paralel-upload`. Semua salinan dibandingkan byte demi byte dengan sumber di perangkat. Totalnya 24.733.332 byte (23,59 MiB), dengan ukuran per berkas antara 27.058 dan 747.671 byte. Sumber tidak dipindahkan. Isi gambar, nama berkas, alamat akun, dan ID Drive tidak dimasukkan ke laporan publik.

Folder tujuan aplikasi dipilih di `Drive Saya/<induk uji>/BCQA-1229`. Pratinjau menyebut mode paralel dan pembuatan satu subfolder `ss-testing-paralel-upload`. Seluruh 80 dari 80 gambar dipilih. Satu pekerjaan dijalankan dan tidak ada pekerjaan pembanding yang mengirim ulang foto.

| Waktu relatif terhadap ketukan Terapkan | Pengamatan di HP |
| --- | --- |
| 14 detik | Progres masih menunjukkan 0 byte dari 23,59 MiB. |
| 23 detik | Sekitar 909 KiB tercatat. |
| 59 detik | 6,86 MiB tercatat. |
| 75 detik | 11,84 MiB tercatat. |
| 103 detik | 17,97 MiB tercatat. |
| 127 detik | 22,78 MiB tercatat. |
| 132 detik | Aplikasi masih menyelesaikan pekerjaan. |
| 138 detik | Status **Selesai** terlihat. Kartu pemulihan tidak lagi tampil dan layanan transfer berhenti. |

Waktu diukur dengan mengamati layar secara berkala. Hasil selesai muncul antara pengamatan detik ke-132 dan ke-138. Dengan memakai waktu pengamatan terakhir, rata-rata keseluruhan sekitar **0,58 gambar/detik** atau **1,43 Mbit/detik** untuk muatan berkas. Empat thread pekerja terlihat di proses aplikasi selama pengujian. Jumlah thread tidak menunjukkan jumlah koneksi yang sedang mengirim pada setiap saat. Pengukuran ini tidak memisahkan waktu untuk penyedia dokumen Android, jaringan, Drive dan penyimpanan lokal.

Aplikasi memeriksa hasil pengiriman setiap berkas, lalu memindai ulang folder tujuan secara langsung. Status selesai hanya diterbitkan setelah verifikasi seluruh item dan penghapusan catatan pemulihan. Jumlah berkas penyimpanan terenkripsi dalam aplikasi berkurang dari sembilan sewaktu proses berjalan menjadi lima setelah selesai. Selisih empat sesuai dengan satu indeks, satu halaman pilihan dan dua halaman progres untuk 81 item termasuk folder. Isi penyimpanan terenkripsi tidak dibaca dalam pemeriksaan jumlah ini.

Setelah layanan berhenti, tab **Drive** menampilkan enam folder awal di tingkat teratas. Saya membuka kembali folder uji melalui induk yang sama dan mencocokkan daftar nama di aplikasi dengan salinan di HP. **80 dari 80 nama cocok**. Pencocokan dilakukan tanpa membuka foto atau mencantumkan namanya dalam laporan. Verifikasi checksum dilakukan oleh aplikasi dengan metadata Google Drive. Pengujian ini tidak mengunduh ulang foto dan tidak menguji jeda atau pembatalan pada koleksi pribadi.

Tidak ada kegagalan yang terlihat saat pengujian. Aplikasi tidak mencatat respons HTTP satu per satu, sehingga keberhasilan pekerjaan tidak membuktikan bahwa tidak pernah ada pembatasan sementara. Hasil ini juga tidak menentukan penyebab dominan waktu tunggu. Untuk membandingkan kinerja dua mode diperlukan pengujian terkontrol dengan kondisi jaringan dan berkas yang sama.
