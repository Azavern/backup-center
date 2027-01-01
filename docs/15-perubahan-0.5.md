# Backup Center 0.5.0-debug

[Indeks](README.md) · [Panduan perkakas](12-perkakas-dan-kuota.md) · [Pemulihan unggahan](09-unggahan-dan-cache.md)

## Navigasi

Geser ke kiri untuk maju dari **Beranda → Drive → Unggah → Alat → Akun** dan ke kanan untuk kembali. Geser pendek yang tidak melewati ambang akan kembali ke halaman asal. Ketuk **Drive** saat menelusuri subfolder untuk langsung kembali ke tingkat teratas.

Di **Pengaturan**, geser hanya berpindah antara **Cache** dan **Tema**. Ketuk **Beranda** di tengah bilah, panah kembali di atas, atau tekan Back Android untuk pulang. Halaman detail dan pratinjau tetap di tempat saat digeser ke samping.

Latar belakang sekarang menyambung sampai tepi layar. Isi yang masih dapat digulir memudar di tepi atas atau bawah. Saat sudah mencapai awal atau akhir daftar, isi pada sisi itu terlihat utuh.

## Rapikan berkas

1. Buka **Alat → Rapikan berkas**. Pilih dua folder terpisah.
2. Pilih **Jenis**, **Ekstensi**, atau **Judul film** (sebelumnya **Judul anime**). Bila perlu, aktifkan **Ganti nama saat memindahkan**.
3. Periksa hasil di **Pratinjau**. Untuk sedikitnya 16 berkas yang siap dipindah, aktifkan **Mode paralel** dan pilih batas 2 sampai 8 per detik.
4. Tekan **Terapkan**. Angka progres mencakup pembuatan folder yang diperlukan.

Urutan nama mengikuti pratinjau. Misalnya, jika pekerjaan untuk video ketiga selesai lebih dulu, video itu tetap memakai nomor ketiga. Aplikasi menentukan tujuannya dari nama asli. Perubahan nama dan lokasi dikirim bersama untuk tiap berkas.

**Batas laju** berlaku untuk jumlah operasi berkas aktif dan laju memulai kiriman. Membaca metadata, memeriksa izin, dan memeriksa tujuan bisa memerlukan permintaan tambahan. Folder, pintasan dan item yang dilewati tidak dihitung untuk memenuhi ambang. Khusus Unggah, hanya berkas di bawah 1.000.000 byte yang memenuhi syarat.

## Pencegahan duplikasi

Satu proses aplikasi memegang satu giliran tulis ke Drive. Selama transfer berlangsung atau dijeda, operasi tulis lain perlu menunggu sampai pekerjaan sebelumnya selesai atau dibatalkan, sekalipun pengguna beralih profil.

| Fitur | Pemeriksaan |
| --- | --- |
| Unggah | Pilihan dengan sumber ganda atau nama bentrok ditolak. Satu ID kiriman kecil hanya boleh digunakan untuk satu berkas dalam catatan pemulihan. Setelah gangguan, isi tujuan dan ID diperiksa lagi. |
| Ganti nama | Nama hasil tidak boleh bertabrakan dalam folder yang sama. ID berulang ditolak dan anak diproses sebelum nama induknya berubah. |
| Salin folder | Folder dibuat sebelum isinya. Salinan yang sesuai dilewati. Jika salinan bertanda asal yang sama ditemukan dengan nama berbeda di folder tujuan, proses dihentikan untuk diperiksa. |
| Rapikan berkas | Nama tujuan dipesan saat pratinjau. Folder baru dibuat sekali, terpisah dari pemindahan berkas. Aplikasi memeriksa ulang sumber, jalur dan benturan nama sebelum menulis. |

Jika Drive menolak permintaan, antrean menghentikan pekerjaan baru. Permintaan yang sudah terkirim dapat tetap berhasil. Periksa hasil lalu buat pratinjau baru. Pengunci aplikasi tidak mengendalikan perubahan dari perangkat lain atau pengguna lain yang mengedit folder pada saat bersamaan.

## Tema

Buka **Alat → Pengaturan → Tema**. Daftar **Pilihan tema** memuat enam gaya dan empat musim. Memilih satu opsi menggantikan opsi sebelumnya. Jika versi lama menyimpan gaya dan musim sekaligus, pembaruan memakai musim karena pilihan itu sebelumnya menentukan warna utama.

**Animasi tema** mati secara bawaan. Saat aktif, gerakan berhenti ketika layar aplikasi tidak aktif atau sistem mematikan animasi. Glassmorphism memakai gradasi cahaya bergerak. Setiap musim punya suasana sendiri.

| Musim | Gerak |
| --- | --- |
| Winter | Butiran salju putih dan kristal turun |
| Spring | Kelopak sakura melayang jatuh |
| Summer | Awan bergerak dan ombak kecil berlapis |
| Fall | Daun merah kecokelatan berputar turun |

Gambar pribadi tetap bisa digunakan di semua pilihan. Lapisan hitam bawaan 30% tetap dapat diatur. Di bagian **Warna aksen**, matikan pilihan warna sistem, lalu ketuk **Pilih warna sendiri**. Geser rona dan sentuh bidang warna untuk mengatur kepekatan dan kecerahan. Bandingkan warna awal dengan pilihan baru sebelum menekan **Terapkan**. Tombol **Masukkan kode HEX** menerima enam digit dengan atau tanpa tanda pagar. **Batal** mempertahankan warna sebelumnya.

## Hasil pengujian kode 9

- Build bersih, `assembleDebug`, `testDebugUnitTest`, dan `lintDebug` berhasil. Seluruh 193 tes JVM lulus. Lint mencatat 14 peringatan dan nol error.
- Simulasi dengan empat pekerja memindahkan 16 berkas ke dua folder. Hanya dua folder dibuat. Uji juga memastikan nomor hasil sesuai pratinjau, penolakan 429 menghentikan antrean, dan pemanggilan ulang tidak menggandakan hasil.
- Uji lain mencakup dua pekerjaan yang bersaing untuk menulis, pemulihan ID kiriman, salinan berganti nama, migrasi pilihan lama, kesinambungan lintasan animasi, dan 729 kombinasi warna RGB.
- APK debug bertanda tangan dengan gestur berukuran 4.811.508 byte atau 4,59 MiB. Nama paket `id.azavern.backupcenter.debug`. Versi rilis tetap 1.0.0.
- [Uji di HP dan Drive](16-uji-0.5.md) memeriksa gerak semua tema serta nama, lokasi dan ukuran 18 berkas sesudah dirapikan.
