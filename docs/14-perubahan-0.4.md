# Backup Center 0.4.0-debug

[Indeks](README.md) · [Pemulihan unggahan](09-unggahan-dan-cache.md) · [Kuota Drive](12-perkakas-dan-kuota.md)

## Menghapus teks berulang

1. Buka **Alat → Ganti nama → Ganti teks**.
2. Pilih folder sumber, sasaran **Berkas**, dan aktifkan subfolder bila diperlukan.
3. Masukkan `Salinan ` beserta spasi terakhir. Biarkan pengganti kosong.
4. Buka **Pratinjau** dan periksa hasilnya. Penggantian berlaku pada setiap kecocokan persis di seluruh nama, termasuk di tengah. Huruf besar dan kecil dibedakan.
5. Bila tersedia, pilih mode paralel dan batas laju. Tekan **Terapkan** satu kali.

Selama pemeriksaan awal, dialog menunjukkan waktu berjalan. Saat Drive mengonfirmasi perubahan, angka selesai dan nama terakhir ikut berubah. Folder yang dilewati tetap tercantum di hasil. Bila ada kesalahan, periksa jumlah yang sudah selesai sebelum membuat pratinjau baru. Perubahan yang sudah berhasil tetap berlaku.

Pesan sukses tampil sekitar setengah detik setelah animasi masuk, lalu memudar dalam 100 milidetik. Peringatan, konfirmasi, dan kesalahan perlu ditanggapi. Rincian izin, batas ruang, dan dampak penghapusan tetap dapat dibaca sebelum pengguna meneruskan tindakan.

## Mode paralel

| Operasi | Letak kontrol | Minimal 16 berkas yang dihitung |
| --- | --- | --- |
| Unggah | Tab Unggah | Berkas terpilih, masing-masing di bawah 1.000.000 byte |
| Ganti nama | Pratinjau massal | Berkas yang namanya benar-benar berubah |
| Salin folder | Pratinjau | Berkas yang perlu disalin, di luar pintasan dan salinan yang sudah ada |

Pilih 2 hingga 8 per detik. Pilihan 3 misalnya, membuka hingga tiga pekerjaan berkas sekaligus dan memberi jarak setidaknya 334 milidetik antarawal kiriman. Pemeriksaan metadata dan izin bisa membutuhkan beberapa permintaan tambahan per berkas. Laju selesai bergantung pada waktu respons dan koneksi.

- Unggah kecil mulai bertahap dan mengikuti batas yang dipilih. Berkas besar tetap memakai sesi yang dapat dilanjutkan. Catatan pemulihan menyimpan laju hingga verifikasi akhir berhasil. Catatan lama berisi kurang dari 16 berkas kecil dengan ID cadangan tetap bisa dilanjutkan satu per satu.
- Ganti nama dan salin folder dimulai secara berurutan kecuali mode paralel diaktifkan. Anak folder diganti namanya sebelum induk. Folder tujuan dibuat lebih dahulu sebelum isinya disalin. Langkah folder menunggu pekerjaan berkas sebelumnya selesai.
- Ketika Drive menolak permintaan, antrean menghentikan pekerjaan baru. Permintaan yang sudah dikirim mungkin sudah berhasil. Periksa hasil dan petunjuk kapan bisa mencoba kembali.

## Tema

Buka **Alat → Pengaturan → Tema**. Pilih Bawaan, Modern Minimalist, Neo-Brutalism, Glassmorphism, Neumorphism, atau Skeuomorphism. Setiap gaya tersedia tanpa musim atau dengan Winter, Spring, Summer, dan Fall. Pilih mode sistem, terang, gelap, atau AMOLED.

Warna sistem atau aksen khusus mengesampingkan palet otomatis. Matikan warna sistem dan gunakan **Gunakan warna tema** untuk kembali ke palet. Warna tampilan dapat disesuaikan demi kontras. Gambar pilihan menggantikan motif musim. AMOLED mempertahankan latar hitam jika tidak ada gambar.

Gambar hingga 16 MB disalin ke penyimpanan privat dan diperkecil untuk menghemat memori. Lapisan hitam bawaan 30% dapat dimatikan atau diubah. Menghapus latar tidak menghapus berkas sumber.

## Akun dan versi

**Akun Google** menggunakan login langsung. **Akun API** memakai dua berkas melalui Opsi developer. APK debug memakai kode 8. Nama versi rilis tetap 1.0.0.

## Uji kode 8 pada 31 Desember 2026

- Build bersih `assembleDebug`, `testDebugUnitTest` dan `lintDebug` berhasil. Sebanyak 174 tes JVM lulus tanpa tes dilewatkan. Lint melaporkan 14 peringatan dan nol error. Sebelas peringatan menyangkut ejaan atau bentuk jamak Bahasa Indonesia. Sisanya menyangkut folder lama ikon, perkiraan ruang, dan saran ekstensi penyimpanan preferensi. Pemeriksaan tidak dinonaktifkan.
- APK debug akhir 4.695.812 byte, sekitar 4,48 MiB. Ikon terkompresi 38.516 byte. Tanda tangan APK diverifikasi, instalasi diperbarui lewat USB, waktu instalasi awal tetap sama, dan SHA-256 APK di perangkat sesuai dengan hasil build.
- Simulasi lokal memeriksa perubahan nama 182 berkas, urutan penyalinan 182 berkas ke enam subfolder, bentrok nama, syarat 15 dan 16 berkas, batas laju 2 hingga 8, pemulihan laju dari catatan, dan penghentian akibat penolakan layanan. Tes ini tidak mengirim permintaan ke Drive.
- Pada build uji pertama kode 8, HP menampilkan semua gaya, keempat musim, serta tema kaca dengan Winter dalam dua orientasi. Pemilihan aksen khusus lalu pengembalian ke warna tema berhasil. Pilihan tampilan dikembalikan ke bawaan.
- Folder uji berisi 80 berkas kecil memunculkan tujuh pilihan laju. Setelah memilih 3/detik dan memutar layar, jumlah berkas dan laju tetap sama. Tidak ada unggahan ulang.
- Pada build berikutnya, kolom pencarian mempertahankan spasi di akhir `Salinan `. Jendela **Menyiapkan pratinjau** sudah terlihat pada tangkapan layar awal. Saat memilih akar Drive, peringatan tetap terbuka setelah menekan Kembali dan dapat ditutup dengan **Tutup**. Temuan ini memicu pencegahan lebih awal di pemilih folder. Pada APK akhir, tombol di akar Drive berlabel **Buka subfolder dahulu** dan tidak dapat ditekan.
- Salinan sementara ikon aplikasi berhasil dipasang sebagai gambar latar. Lapisan bawaan 30% terlihat lebih gelap, bisa dimatikan, dan kembali ke 30% saat diaktifkan lagi. Setelah pengujian, latar uji dihapus melalui dialog konfirmasi. Hanya salinan sementara untuk pengujian yang dihapus dari folder unduhan.
- Hasil di HP tidak mengukur throughput aktual Google Drive. Tidak ada operasi tulis, hapus, salin, atau ganti nama di Drive selama pengujian kode 8.
