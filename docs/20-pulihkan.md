# Pulihkan dari Drive ke HP

[Indeks uji](README.md) · [Keputusan teknis lengkap](19-keputusan-implementasi.md)

## Memulai di HP baru

1. Masuk ke akun yang menyimpan cadangan. Periksa nama akun aktif di judul layar.
2. Buka **Alat → Pulihkan** dan pilih mode. Pasangan lama tersimpan di perangkat asal. Pada HP baru gunakan Cerdas atau Manual tanpa perlu membuat pasangan.
3. Pilih sumber di Drive dan subfolder tujuan melalui pemilih Android. Berikan izin baca dan tulis pada folder tujuan. Penyimpanan lokal melalui penyedia sistem Android didukung. Akar penyimpanan dan penyedia cloud lain ditolak.
4. Buka pratinjau. Periksa pilihan, jumlah berkas, folder, ukuran unduhan, konflik dan alasan item dilewati. Tekan **Terapkan**. Pantau, jeda, lanjutkan atau batalkan dari kartu transfer di **Unggah** atau notifikasi.
5. Setelah selesai, buka folder HP yang dipilih. Pemulihan hanya membaca Drive. Tidak ada perubahan pada folder asal.

| Mode | Pilihan di Drive | Tujuan di HP | Contoh hasil |
| --- | --- | --- | --- |
| Cerdas | Satu folder bernama Liburan | Galeri | Galeri/Pantai/foto.jpg |
| Manual | Folder Liburan dan berkas catatan.txt | Galeri | Galeri/Liburan/Pantai/foto.jpg dan Galeri/catatan.txt |
| Pasangan | Folder Liburan dari pasangan | Galeri dari pasangan yang sama | Galeri/Pantai/foto.jpg |

## Perlindungan data

Folder kosong dipertahankan. Pemulihan menolak cabang tumpang tindih, melewati benturan nama dan tidak menimpa berkas lokal. Perbandingan nama mendeteksi perbedaan kapitalisasi dan bentuk Unicode yang setara. Hanya berkas berukuran sama dengan checksum cocok yang dinyatakan identik. SHA-256 diutamakan, MD5 digunakan bila hanya itu yang tersedia. Berkas tanpa ukuran, checksum atau izin unduh, dokumen Google yang membutuhkan ekspor, pintasan dan nama yang tidak didukung dilewati. ZIP tetap berupa arsip.

Sebelum mulai, aplikasi membaca ulang Drive dan folder HP. Perubahan rencana membutuhkan pratinjau baru. Saat ruang tersedia dapat dibaca, aplikasi membandingkannya dengan jumlah byte baru. Setiap berkas ditulis bertahap ke berkas sementara di folder tujuan dan dibaca ulang untuk memeriksa isinya sebelum diberi nama akhir. Hindari mengedit tujuan bersamaan dari aplikasi lain. Penyedia dokumen Android tidak menjamin transaksi serentak antaraplikasi. Aplikasi menolak hasil dengan nama yang berubah.

## Jika proses terputus

- Jeda biasa menutup sambungan unduhan dan melanjutkan dari posisi terakhir setelah Drive mengonfirmasi rentangnya.
- Koneksi putus dapat menyebabkan satu berkas diulang. Setelah aplikasi dihentikan paksa, periksa ruang kosong dan kemungkinan sisa berkas sementara berbentuk `BC-…part.bin`. Aplikasi tidak menghapus berkas lama berdasarkan awalan namanya.
- Pilih **Alat → Pulihkan → Tinjau kembali** di profil yang sama. Periksa kembali folder HP dan buka pratinjau. Hanya tindakan yang masih diperlukan yang dijalankan setelah persetujuan. Jika seluruh isi sudah selesai tetapi catatan tertinggal, gunakan **Verifikasi dan selesaikan**.
- Catatan pekerjaan dienkripsi per profil sebelum penulisan pertama dan dihapus setelah pekerjaan yang disetujui berhasil. **Hapus catatan** memerlukan konfirmasi, tanpa menghapus berkas di Drive atau HP.

## Bukti dan batas pengujian

Pada 2 Januari 2027, 236 tes JVM lulus, termasuk 37 tes baru untuk pemulihan. Koneksi Drive serta penyedia dokumen dalam pengujian ini merupakan simulasi.

| Kelompok | Jumlah | Contoh kasus |
| --- | ---: | --- |
| DriveDownloadTest | 12 | 401, 403, 429, jaringan putus, jeda, respons rentang salah |
| RestorePlannerTest | 9 | folder kosong, benturan, checksum, izin, ruang |
| RestoreStorageTest | 10 | batas folder, konflik saat publikasi, kegagalan menulis |
| RestoreRunTest | 6 | proses terputus, catatan lintas profil, pasangan berubah, pemeriksaan ulang |

Uji fisik dasar tercatat di bawah. Uji jeda jaringan, rotasi dan restart saat transfer masih perlu dilakukan dengan berkas buatan yang cukup besar. Pada folder sangat padat, pemeriksaan ulang nama lokal per berkas bisa memperpanjang waktu pemulihan. Angka JVM tidak mengukur kecepatan Drive di HP.

## Uji langsung di Redmi Note 11

Pada 2 Januari 2027, APK `0.8.0-debug` kode 12 memulihkan folder contoh `04-Mix` di dalam `BCQA-1229`. Sumber sudah ada di Drive, sehingga pengujian ini tidak mengubah isi Drive. Mode **Cerdas** menyalin isi langsung ke subfolder uji baru `Download/BCQA-Restore-270102` melalui pemilih folder Android.

| Pemeriksaan | Hasil |
| --- | --- |
| Pratinjau awal | Dua berkas, satu subfolder, 65 byte. |
| Pemulihan | Status **Selesai**. `04-Akar.txt` 36 byte, `Sub/04-Unggah.txt` 29 byte. |
| Pratinjau ulang ke lokasi yang sama | **Identik 2**, nol unduhan, tombol **Terapkan** nonaktif. |
| Pemeriksaan direktori lewat ADB | Tetap dua berkas. Kedua berkas hasil uji dibiarkan di subfolder uji untuk diperiksa. |

Penyamaan isi pada pratinjau ulang memeriksa ukuran dan checksum. Kasus lanjut ulang setelah proses mati, kontrol jeda saat transfer, dan ketiga mode telah tercakup pada pengujian lokal sesuai matriks di atas. Uji langsung ini berfokus pada alur Cerdas dan pemeriksaan duplikat.

Selama navigasi ke data uji, pencarian pada Drive Saya tidak menemukan nama folder yang berada di dalam subfolder. Kolom yang ada menyaring folder aktif. Pencarian seluruh Drive tetap tercatat sebagai pekerjaan lanjutan.
