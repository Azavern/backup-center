# Backup Center · Perkakas dan kuota

[Indeks](README.md) · [Hasil uji](13-uji-0.3.0.md) · [Panduan unggahan](09-unggahan-dan-cache.md) · [Hasil build debug sebelumnya](11-unggahan-paralel.md)

## Versi APK

Sejak [kode 8](14-perubahan-0.4.md), pengiriman paralel membutuhkan minimal 16 berkas yang memenuhi syarat. Batas 2 hingga 8 per detik bisa dipilih. Tabel berikut memakai contoh batas 8.

Kode 6 dulu menampilkan 1.3.0 pada APK uji. Kode 7 memakai **0.3.0-debug** dan menyiapkan **1.0.0** untuk varian rilis. Riwayat uji tetap menggunakan nama yang benar-benar tampil saat itu. Android membandingkan [kode versi](https://developer.android.com/studio/publish/versioning) saat memeriksa pembaruan. Nama versi hanya untuk ditampilkan. Paket debug dan rilis tetap terpisah. APK debug memerlukan kunci debug yang sama untuk menimpa instalasi lama.

## Mengapa ada dua angka untuk paralel?

Bayangkan tiap berkas memerlukan dua detik hingga ada balasan. Dengan empat kiriman aktif, rata-ratanya hanya sekitar dua berkas selesai per detik. Delapan kiriman aktif dapat menaikkan angka itu menjadi empat. Waktu membaca berkas, pemeriksaan Drive dan kecepatan jaringan juga memengaruhi hasil.

| Tahap normal tanpa gangguan | Berkas kecil yang boleh aktif | Jarak minimal antarawal pengiriman |
| --- | ---: | ---: |
| Saat mulai | 2 | 500 ms |
| Setelah 8 keberhasilan | 4 | 250 ms |
| Setelah 8 keberhasilan lagi | 8 | 125 ms |

Batas kedua menjaga agar paling banyak delapan POST dimulai per detik. Aplikasi juga mengatur jarak antarawal pekerjaan. Jeda tidak menabung jatah. Berkas di bawah 1.000.000 byte memenuhi syarat ketika setidaknya 16 dipilih dan **Unggah paralel** aktif. Satu kiriman kecil memakai multipart, sedangkan kiriman normal mempertahankan sesi yang bisa dilanjutkan per bagian. Ketuk ikon informasi di samping sakelar untuk melihat perinciannya.

## Kuota mengikuti proyek dan pengguna

- **Lanjutkan dengan Google** memakai proyek OAuth untuk paket dan sertifikat APK tersebut. Para pengguna berbagi kuota proyek dan masing-masing memiliki batas per pengguna.
- **Opsi developer** memakai proyek klien OAuth yang cocok dengan kedua berkas JSON. Jika klien-klien berasal dari proyek yang sama, batas proyek tetap dibagi. Mengganti profil lokal tidak menambah kuota proyek.
- Ruang penyimpanan Drive terpisah dari kuota permintaan API. Login tidak memindahkan data ke Drive pemilik proyek OAuth.

[Dokumentasi kuota Drive API](https://developers.google.com/workspace/drive/api/guides/quotas) mencantumkan 1.000.000 unit per menit per proyek dan 325.000 unit per menit per pengguna per proyek. Periksa kuota yang berlaku untuk proyek Anda di Google Cloud. Biaya unit berbeda per metode. Membaca jalur, mencari nama, meminta ID, menulis dan memeriksa hasil dapat memerlukan beberapa panggilan untuk satu berkas. Google juga bisa menerapkan pembatasan lain. Delapan kiriman per detik tidak menjamin bebas pembatasan.

## Jika Google menolak permintaan

Penolakan menghentikan pekerjaan. Kiriman lain yang sudah diterima Google dapat selesai. Catatan pemulihan untuk tab Unggah tetap ada sampai verifikasi akhir berhasil atau Anda menghapusnya sendiri. Periksa riwayat lalu buka **Unggah → Catatan pemulihan unggahan → Tinjau dan lanjutkan** setelah penyebabnya teratasi. Untuk perkakas, buka kembali pratinjau agar perubahan yang sudah berhasil ikut diperhitungkan.

| Yang diterima aplikasi | Yang bisa Anda lakukan |
| --- | --- |
| Batas laju, termasuk 429 atau 403 karena permintaan terlalu sering, atau gangguan sementara | Tunggu sampai waktu yang tertera. Aplikasi tidak menyalakan pekerjaan sendiri saat waktu habis. |
| Google memberikan waktu tunggu dalam [`Retry-After`](https://www.rfc-editor.org/rfc/rfc9110.html#name-retry-after) | Tunggu setidaknya hingga waktu tersebut. Google tidak menjamin layanan sudah pulih saat itu. |
| Tidak ada waktu dari Google untuk gangguan sementara | Tunggu satu menit. Pesan menandai waktu coba lagi sebagai perkiraan aplikasi. |
| Batas harian tanpa informasi waktu | Tunggu pemulihan kuota. Aplikasi tidak menebak jam reset. |
| Penyimpanan penuh, akses kurang, sesi berakhir atau data berubah | Kosongkan ruang, minta akses, hubungkan kembali akun atau buat pratinjau baru sesuai pesan. |

Batas waktu disimpan terenkripsi per profil di perangkat dan diperiksa sebelum meminta token atau memakai Drive lagi. Menekan tombol berulang tidak memperpanjang jeda. Mengganti jam ketika aplikasi berjalan tidak memperpendek hitungan. Setelah proses dimulai ulang, sisa waktu dihitung dari jam perangkat. Penghapusan cache daftar folder tidak menghapus batas ini.

Putus koneksi tanpa balasan HTTP ditangani terpisah. Unggahan bisa menunggu jaringan atau mencoba kembali secara terbatas. Protokol juga mengenal pembaruan akses satu kali setelah 401, pemeriksaan ID berkas yang telah dicadangkan dan respons sesi unggah seperti 308. Lihat [panduan kesalahan Drive](https://developers.google.com/workspace/drive/api/guides/handle-errors) dan [protokol unggahan](https://developers.google.com/workspace/drive/api/guides/manage-uploads).

## Ganti nama

**Alat → Ganti nama** menyediakan tiga cara kerja.

- **Satu nama** untuk satu berkas atau nama folder itu sendiri.
- **Ganti teks** untuk mencari teks persis dalam nama. Pengganti kosong menghapus bagian tersebut.
- **Pola** untuk membuat urutan. Isi label `anime-`, mulai dari 1 dan panjang minimal 3. Pilih **001, 002** untuk `anime-001.mp4`, `anime-002.mp4`, atau **aaa, aab** untuk `anime-aaa.mp4`, `anime-aab.mp4`. Opsi **Teks saja** memakai label tanpa nomor.

Untuk dua cara terakhir, pilih berkas, folder atau keduanya. Sakelar **Sertakan isi subfolder** menentukan apakah aplikasi turun ke tingkat berikutnya. Nama folder sumber tetap sama. Pola mempertahankan ekstensi berkas dan mengurutkan angka secara alami, sehingga episode 2 mendahului episode 10. Urutan berlanjut antar folder. Pratinjau menentukan nomor sebelum perubahan dijalankan. Item terdalam diganti lebih dulu agar jalur induknya masih valid. Bentrok nama menghentikan pratinjau.

| Posisi untuk `Biru.mp4` | Label `EP`, urutan 001, pemisah tanda hubung |
| --- | --- |
| Ganti nama | `EP001.mp4` |
| Awal | `EP001-Biru.mp4` |
| Sisipkan setelah dua karakter | `Bi-EP001-ru.mp4` |
| Akhir | `Biru-EP001.mp4` |

## Rapikan berkas

Pilih dua folder terpisah. **Jenis** mengelompokkan ke folder seperti Gambar dan Video. **Ekstensi** mengelompokkan ke JPG, MP4 dan seterusnya. Folder yang perlu dibuat muncul di pratinjau. **Judul anime** tetap mengenali pola episode, kelompok angka, film, dan judul terdekat dengan skor tunggal di atas ambang. Mode ini memakai struktur koleksi yang sudah ada.

Aktifkan **Ganti nama saat memindahkan** untuk memakai editor pola yang sama. Aplikasi menentukan kelompok dari nama asli, lalu mengirim nama dan tujuan baru dalam satu perubahan per berkas. Mulai [kode 9](15-perubahan-0.5.md), pratinjau menawarkan mode paralel bila minimal 16 berkas dapat dipindahkan. Nomor dan nama ditentukan saat pratinjau, lalu pembuatan folder berjalan berurutan. Hanya berkas langsung di sumber yang dipindah. Folder dan pintasan dilewati.

## Salin folder antarakun

Di **Alat → Salin folder**, pilih folder di Drive atau gunakan **Tautan sumber** dan **Tautan tujuan**. Tautan tidak mengganti akun aktif. Izin lihat lewat tautan saja belum cukup untuk menulis. Aplikasi memeriksa [kemampuan akun](https://developers.google.com/workspace/drive/api/reference/rest/v3/files) untuk melihat daftar, menyalin berkas dan menambah item pada tujuan. Aplikasi memeriksa kembali sebelum menulis. [Kunci sumber daya](https://developers.google.com/workspace/drive/api/guides/resource-keys) yang disertakan dalam tautan dipakai di memori saat operasi berlangsung.

Pratinjau menunjukkan isi yang akan disalin ke dalam tujuan. Pintasan dan salinan yang sudah sesuai dilewati. Periksa siapa saja yang bisa membuka folder tujuan karena mereka juga dapat melihat salinannya.

## Arsip berkala

Periode menentukan folder tujuan berdasarkan tanggal lokal ketika diperiksa. Arsip dibuat saat Anda memilih **Terapkan**. Tidak ada jadwal otomatis. Perubahan periode antara pratinjau dan pelaksanaan memerlukan pratinjau baru.

| Pilihan | Contoh folder untuk 30 Desember 2026 |
| --- | --- |
| Harian | `2026-12-30` |
| Mingguan, kalender ISO | `2026-W53` |
| Bulanan | `2026-12` |
| Triwulan / kuartal | `Fall 2026` |
| Semester | `2026-S2` |

Pratinjau menjumlahkan isi dan struktur ZIP tanpa kompresi, termasuk nama, header dan informasi ZIP64 bila diperlukan. Periksa angka byte untuk ukuran yang dekat dengan batas. Aplikasi memeriksa lagi ukuran berkas ZIP jadi sebelum mengubah Drive.

- Hingga 5.000.000.000 byte berlaku alur normal.
- Di atas itu sampai tepat 15.000.000.000 byte, setujui peringatan untuk pratinjau tersebut.
- Lebih dari 15.000.000.000 byte ditolak. Ruang HP atau Drive yang diketahui kurang juga menghalangi unggahan. Jika Drive tidak melaporkan batas, aplikasi memberi peringatan.

Batas ini berlaku pada arsip ZIP. Unggahan biasa tetap mengirim berkas terpisah.
