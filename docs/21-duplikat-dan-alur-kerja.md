# Duplikat, pintasan, dan kerja paralel

[Indeks dokumentasi](README.md) · [Pertanyaan dan keputusan lengkap](19-keputusan-implementasi.md)

## Periksa duplikat

Di Unggah, ketuk ikon dua lembar di samping ikon info pada baris Dari perangkat. Di Pulihkan, Sinkronisasi, Salin folder, Ganti nama, dan Rapikan berkas, ikon tersebut berada di judul layar. Setelan disimpan per akun dan per fitur.

- **Rekomendasi** memilih pemeriksaan yang sesuai tugas. Unggah dan Pulihkan memeriksa isi pada jalur tujuan. Salin folder memeriksa asal salinan serta checksum yang dapat dibandingkan. Ganti nama dan Rapikan memeriksa benturan nama akhir.
- **Kustom** menandai kandidat jika semua kriteria yang aktif cocok. Pilih nama lengkap, ukuran, tanggal perubahan, dan checksum isi. Tanggal dibandingkan per hari pada zona waktu perangkat. Nilai yang tidak tersedia tidak dianggap cocok. Pratinjau menampilkan kandidat agar pengguna dapat meninjau, kembali, dan menyesuaikan pilihan.
- Aturan kustom tidak mengubah pemeriksaan wajib sebelum penulisan. Berkas yang berbeda, konflik nama akhir, tujuan yang ambigu, dan hasil yang tidak terverifikasi tetap ditangani terpisah. Memeriksa checksum kandidat lokal menambah pembacaan, sehingga gunakan mode kustom sesuai kebutuhan.

## Salin folder dengan nama kembar

Jika beberapa berkas di folder sumber memiliki nama sama, dialog meminta pilihan untuk menyertakan semuanya atau mengecualikan tambahan. Menyertakan semuanya memberi nomor sebelum ekstensi pada nama tambahan. Pilihan kecualikan mengutamakan berkas dengan salinan yang sudah tercatat pada nama tersebut, lalu memilih secara tetap berdasarkan ID Drive. Pratinjau menunjukkan item yang dilewati dan nama tujuan. Perbedaan checksum, terutama pada ukuran yang sama, terlihat sebagai konflik. Dua folder sumber senama tetap perlu dibedakan.

## Ganti teks cocok dengan nomor urut

Buka **Ganti nama → Pola → Ganti teks cocok**. Isi teks `-0`, pilih **Akhir nama**, angka awal 1, dan panjang 2. Tambahkan label `-` agar `Episode-0.mp4` berubah menjadi `Episode-01.mp4`. Hanya nama yang cocok mendapat urutan. Pencocokan bekerja pada nama sebelum ekstensi. Validasi pratinjau menunjukkan perubahan dan menolak tabrakan.

## Pintasan, cache, dan Akun

Ketuk pintasan folder untuk masuk ke folder aslinya. Tombol kembali membawa pengguna ke lokasi pintasan. Rute yang hanya bisa dibuka dengan kunci tautan bisa ditelusuri. Untuk menyalin ke atau dari folder berizin kunci, gunakan masukan tautan di Salin folder.

Cache Beranda dan Drive tetap hidup saat aplikasi berada di latar selama proses dan layar masih disimpan Android. Penyegaran manual, perubahan akses atau pekerjaan tulis membuat data terkait perlu diperiksa ulang. Tombol **Tambah akun** tetap terlihat ketika daftar akun digulir. Ikon panah atas atau mengetuk lagi tab Akun menggulir daftar ke awal.

## Batas paralel

Pilihan 2–16 menyatakan jumlah berkas aktif secara bersamaan. Bawaan 8. Ambang minimal tetap 16 berkas yang memenuhi syarat. Kiriman multipart mendukung hingga 5.000.000 byte per berkas dan memakai buffer tetap. Berkas lebih besar memakai resumable. Catatan yang dibuat sebelum pembaruan mempertahankan batas multipart lamanya agar sesi belum selesai tetap bisa dilanjutkan.

Ganti nama, Salin folder, dan Rapikan berkas memakai batas serentak yang sama. Folder dan langkah yang saling bergantung tetap dijalankan berurutan. Tiada jeda buatan di antara tindakan yang berhasil. Jeda pengguna, gangguan koneksi, dan pembatasan layanan tetap direspons. Tanggapan 429 menghentikan pemberian pekerjaan baru. Permintaan yang sudah berjalan bisa selesai sebelum produksi pekerjaan berikutnya diizinkan.

Untuk membandingkan waktu 15.617 tangkapan layar, gunakan pengaturan paralel, ukuran total, jaringan, serta jumlah penolakan yang sama. Catat waktu pratinjau, transfer, dan pemeriksaan akhir secara terpisah. Dokumentasi uji JVM tidak mengukur kecepatan Drive di HP.

## Hasil uji 2 Januari 2027

- `assembleDebug`, `testDebugUnitTest` dan `lintDebug` lulus. 261 tes JVM lulus. Lint mencatat 0 kesalahan dan 24 peringatan.
- APK debug kode 12 berukuran 8.680.299 byte atau 8,28 MiB. Tanda tangan APK skema v2 valid.
- Pembaruan melalui USB berhasil. Di HP, **Tambah akun** tetap di posisi awal ketika daftar digulir. Panah dan ketukan ulang tab **Akun** mengembalikan daftar ke awal. Dialog duplikat menampilkan empat sakelar dan opsi Rekomendasi. Tiga mode Pulihkan terlihat.
- Drive tetap terbuka saat berpindah ke layar utama Android, menunggu sekitar 0,35 detik, dan kembali ke proses yang sama. Pemeriksaan ini hanya mencakup navigasi serta tampilan.
- Skenario Cloner, Renamer, dan pintasan diperiksa di tes JVM. Uji transfer nyata dan pengukuran ulang 15.617 berkas belum dijalankan. Tidak ada berkas pengguna di Drive yang ditulis selama uji HP.

[Pengiriman multipart Google Drive](https://developers.google.com/workspace/drive/api/guides/manage-uploads) · [Batas layanan Drive API](https://developers.google.com/workspace/drive/api/guides/limits)
