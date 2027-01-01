# Volume dan navigasi · 0.7.0-debug

[Indeks](README.md) · [Musik dan jadwal musim](17-musim-dan-musik.md)

## Volume musik

Buka **Pengaturan → Tema → Musik latar**. Geser **Volume musik** antara 0% dan 100%. Nilai awal 25% mempertahankan tingkat suara versi sebelumnya. Pengaturan tetap tersedia saat musik mati sehingga volume bisa ditentukan sebelum lagu diputar.

- **0%** membisukan lagu sambil mempertahankan posisi putar yang terus berjalan. Pilihan **Mati** menghentikan pemutar dan melepas fokus audio.
- **100%** memakai tingkat penuh yang diizinkan volume media HP. Bila media HP dibisukan, aplikasi juga tidak bersuara.
- Penyesuaian berlaku langsung pada kedua kanal [pemutar Android](https://developer.android.com/reference/android/media/MediaPlayer#setVolume(float,%20float)). Nilainya disimpan di perangkat dan berlaku untuk semua lagu.

Nama opsi jadwal sudah diperbaiki menjadi **Ikut Iklim Asli**. Tahan **Musim otomatis** dua detik untuk membukanya. Pilihan jadwal yang tersimpan tetap berlaku.

## Pintasan Pengaturan

Ketuk roda gigi di sisi kanan judul **Drive**, **Unggah**, atau **Akun** untuk langsung membuka Pengaturan. Ikon memakai bentuk yang sama dalam dua warna, putih pada latar gelap dan hitam pada latar terang. Beranda mempertahankan tombol muat ulang. Pengaturan di halaman Alat tetap bisa diakses dari baris pertama.

## Layar pembuka

Saat aplikasi dibuka dari awal, [layar pembuka Android](https://developer.android.com/develop/ui/views/launch/splash-screen) menampilkan logo Backup Center. Aplikasi mulai membaca akun, riwayat dan kuota sambil layar pembuka tampil. Android dan aplikasi memakai logo yang sama agar perangkat yang hanya menggambar latar polos saat mulai tetap menampilkan logo. Keduanya berbagi satu batas waktu sekitar 1,5 detik sejak pembuatan aktivitas. Waktu sistem menyiapkan proses dan menggambar tampilan pertama bisa menambah total waktu buka.

Jika Drive masih memuat data, indikator muat bisa terlihat di Beranda. Perpindahan tab, kembali ke aplikasi yang masih terbuka dan rotasi layar tidak menjalankan ulang jeda pembuka.

## Uji perangkat

Redmi Note 11, Android 12, APK debug. Pemeriksaan menggunakan ADB lewat USB dan mempertahankan data aplikasi.

- Saat musik aktif, slider diuji di 25%, 44%, 50% dan 0%, lalu dikembalikan ke 25%. Sesi pemutar tetap sama ketika volume diubah. Selama uji slider, volume media sistem tetap 10 dari 15. Setelah aplikasi dibuka ulang, nilai 25% terbaca kembali.
- Menahan **Musim otomatis** menampilkan **Ikut Iklim Asli**. Membuka pilihan dan kembali tidak mengganti jadwal.
- Roda gigi putih terlihat pada ketiga tab yang diminta. Varian hitam diperiksa pada **Unggah** dengan mode terang. Pemeriksaan juga memastikan posisi tombol di samping judul serta ketiadaannya di Beranda dan Alat.
- Pada APK akhir, logo terlihat pada tangkapan layar sekitar 1,56 detik setelah perintah peluncuran dan kartu penyimpanan sudah berisi data saat diperiksa pada detik 3,01. Keduanya waktu pengambilan sampel. Dalam satu uji versi antara, indikator pemuatan sempat terlihat sebelum kuota muncul.

## Geseran horizontal

Sebelumnya, halaman tujuan bisa baru dibuat saat digeser. Setelah tab berubah, komponen yang menerima seluruh status aplikasi ikut memproses perubahan meskipun isinya sama. Perilaku ini juga terjadi ketika animasi tema dimatikan.

Aplikasi kini menyiapkan tampilan lima tab utama secara bertahap saat pager diam. Pengaturan melakukan hal yang sama untuk dua halamannya. Daftar panjang tetap menyusun baris sesuai area layar. Aplikasi menyimpan lebih banyak komponen antarmuka di memori selama navigasi. Menyiapkan tampilan tidak memulai pembacaan folder Drive. Permintaan data tetap mengikuti pilihan pengguna dan cache sesi.

Perubahan tab memperbarui judul dan bilah navigasi. Isi halaman mengamati data yang dipakainya, sehingga perubahan tab saja tidak memicu pembaruan isi. Uji unit memeriksa bahwa data tampilan tetap sama ketika hanya tab yang berubah dan ikut berubah jika kuota, isi Drive, pilihan paralel atau konfirmasi pembatalan berubah.

### Cara mengukur

Gunakan **Redmi Note 11** dengan aplikasi debug di layar depan. Pertahankan akun, ukuran layar, tema Winter dan mode musik. Jalankan dua rangkaian, masing-masing dengan animasi tema mati dan aktif.

1. Buka dari proses baru. Tunggu Beranda siap.
2. Nolkan penghitung `dumpsys gfxinfo` untuk paket debug, lalu geser empat kali dari Beranda ke Akun. Tiap geseran menempuh 690 piksel dalam 320 ms dengan jeda 880 ms antarperintah.
3. Simpan statistik, periksa judul, lalu ulangi dengan arah sebaliknya.
4. Ukur lagi delapan geseran pulang-pergi tanpa memulai ulang aplikasi.

Angka mencakup animasi navigasi dan frame selama jeda. Bandingkan versi dengan pengaturan animasi yang sama. Jumlah frame dapat berbeda antarpercobaan. P95 sebesar 46 ms berarti 95% frame selesai dalam 46 ms atau kurang. P99 memakai ambang 99%. Pengujian ini tidak mengukur kecepatan internet atau performa APK rilis.

### Hasil pada HP

Pembanding memakai build 0.7.0-debug sebelum pengoptimalan pager. Kedua versi menggunakan aplikasi dan HP yang sama. Kode navigasi AViPlayer ditinjau sebagai referensi saja. Tidak ada angka performa AViPlayer dalam uji ini.

| Animasi | Rute | P95 sebelum → akhir | P99 sebelum → akhir | Frame terlambat sebelum → akhir |
| --- | --- | ---: | ---: | ---: |
| Mati | Beranda → Akun | 109 → 57 ms | 300 → 200 ms | 37/191 → 70/215 |
| Mati | Akun → Beranda | 93 → 32 ms | 200 → 81 ms | 24/154 → 17/186 |
| Mati | Pulang-pergi | 61 → 46 ms | 150 → 73 ms | 38/318 → 54/374 |
| Aktif | Beranda → Akun | 150 → 44 ms | 250 → 150 ms | 68/223 → 34/312 |
| Aktif | Akun → Beranda | 77 → 32 ms | 200 → 77 ms | 128/259 → 14/339 |
| Aktif | Pulang-pergi | 61 → 42 ms | 150 → 77 ms | 60/539 → 139/655 |

Waktu P95 dan P99 turun di keenam lintasan. Dengan animasi aktif, proporsi frame terlambat pada gabungan tiga lintasan turun dari 25,1% ke 14,3%. Dengan animasi mati, proporsinya naik dari 14,9% ke 18,2%. Jeda panjang berkurang, tetapi sentakan masih mungkin terjadi. Jangan menyimpulkan bahwa menyalakan animasi selalu lebih cepat karena jumlah frame saat jeda ikut berubah.

Setiap lintasan di tabel berasal dari satu rangkaian lengkap per kondisi. Dalam percobaan awal, empat geseran pernah berhenti di Alat pada build pembanding dan versi antara. Percobaan yang tidak mencapai tujuan itu tidak dimasukkan ke tabel perbandingan rute. Pada APK akhir, pemeriksaan judul di akhir setiap lintasan sesuai tujuan. Pengujian ini tidak mencakup rotasi, proses unggah bersamaan atau semua perangkat Android.

## Build dan pemasangan

- **0.7.0-debug**, kode 11. Versi rilis tetap 1.0.0. APK debug 8.556.674 byte atau 8,16 MiB.
- Build bersih, `assembleDebug`, `testDebugUnitTest` dan `lintDebug` berhasil. Semua 199 tes JVM lulus. Lint mencatat 0 error dan 24 peringatan, termasuk 10 saran pembaruan alat dan dependensi. Versi dependensi tetap.
- Tanda tangan APK valid. Pemasangan ulang lewat USB mempertahankan waktu instalasi pertama. SHA-256 APK yang terpasang sama dengan hasil build lokal, `6aeafec2774066981b3ff816e45cbca9667e85dd6d868454c9b456f67a1b4502`.
