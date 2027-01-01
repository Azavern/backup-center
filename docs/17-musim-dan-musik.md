# Musik dan musim otomatis · 0.6.0-debug

[Indeks](README.md) · [Tema dan navigasi](15-perubahan-0.5.md)

## Ikon tema

Pilihan aktif dan daftar tema memakai ikon yang sama. Keenam gaya memiliki tanda berbeda, dari palet warna hingga kenop putar. Musim memakai kristal salju, bunga, matahari di atas ombak dan daun. Ikon mengikuti warna masing-masing tema meski aplikasi memakai warna aksen kustom.

## Memilih musik

Buka **Alat → Pengaturan → Tema → Musik latar**. Ada tiga pilihan.

- **Mati** adalah pilihan awal.
- **Musim** memutar lagu untuk musim yang sedang tampil. Jika memilih gaya seperti Glassmorphism, lagu netral diputar.
- **Netral** mempertahankan satu lagu meski musim atau gaya berubah.

| Tema | Awalan sumber | Lagu |
| --- | --- | --- |
| Winter | `winter-` | Breath on the Windowpane |
| Spring | `spring-` | Where Water Meets Root |
| Summer | `summer-` | Saltwater Afternoon |
| Fall | `autumn-` | Before the First Frost |
| Netral | `general-` | From Frost to Firelight |

Mulai versi 0.7, [volume musik](18-navigasi-dan-volume.md) dapat diatur terpisah dari volume media HP.

Lagu diulang dari berkas lokal. Pemutar hanya aktif selama aplikasi berada di depan. Saat aktivitas dijeda, pemutar melepas sumber daya dan menyimpan posisi di memori. Jika lagu yang sama dilanjutkan dalam sesi itu, pemutar kembali ke posisi tersebut. Animasi dan musik memiliki pengaturan terpisah.

## Mengikuti tanggal

Aktifkan **Musim otomatis** untuk memakai tanggal lokal HP. Tahan baris sakelar **2 detik** untuk membuka pilihan jadwal. Memilih jadwal hanya mengubah kalender. Ketuk sakelar seperti biasa untuk mengaktifkan atau mematikan pergantian otomatis.

| Musim | Ikut Iklim Asli (bawaan) | Ikut Industri Anime |
| --- | --- | --- |
| Winter | 1 Desember – 28 atau 29 Februari | 1 Januari – 31 Maret |
| Spring | 1 Maret – 31 Mei | 1 April – 30 Juni |
| Summer | 1 Juni – 31 Agustus | 1 Juli – 30 September |
| Fall | 1 September – 30 November | 1 Oktober – 31 Desember |

Mematikan sakelar mengembalikan tema manual terakhir. Memilih tema dari daftar langsung menonaktifkan pergantian otomatis. Gambar latar, warna kustom, mode tampilan dan pilihan animasi tetap tersimpan.

## Perubahan istilah

Di **Rapikan berkas**, pilih **Judul film**. Pencocokan masih memakai pola episode dan ambang kemiripan. Folder seperti `Film A` mendapat prioritas. Jika folder itu belum ada, koleksi lama seperti `Anime A` tetap dikenali. Periksa nama folder sebenarnya di pratinjau. Tidak ada penggantian nama otomatis pada koleksi lama.

## Ukuran audio

Lima MP3 asli tetap berada di folder lokal yang diabaikan Git. Hanya lima salinan Ogg Opus stereo yang masuk ke `app/src/main/res/raw/`. Jumlahnya turun dari 21.463.222 menjadi 3.684.889 byte, berkurang 82,8%. Konversi ini lossy. Durasi setiap lagu dipertahankan dan seluruh berkas hasilnya sudah diuji dekode. Pengaturan konversi memakai libopus 32 kbps dengan VBR terbatas pada 48 kHz.

Aplikasi menggunakan pemutar Android dan [format audio bawaan](https://developer.android.com/media/platform/supported-formats), serta mengikuti [fokus audio Android](https://developer.android.com/media/optimize/audio-focus). Tidak ada unduhan lagu, izin baru, atau dependensi pemutar tambahan.

## Hasil uji 1 Januari 2027

Build bersih, `assembleDebug`, `testDebugUnitTest` dan `lintDebug` berhasil. Seluruh 197 tes unit lulus. Lint mencatat 14 peringatan dan nol error. Uji kalender memeriksa setiap hari pada 2027 dan 2028 untuk kedua jadwal, termasuk 29 Februari. Tanggal HP tidak diubah.

| Pemeriksaan pada Redmi Note 11 | Hasil |
| --- | --- |
| Judul film | Formulir menampilkan Judul film, Film Movie dan Film 0-9. Tidak ada perubahan di Drive selama pengujian. |
| Musim otomatis | Tahan 1,15 detik berfungsi seperti ketukan. Tahan 2,2 detik membuka dialog kedua jadwal. Pilihan tersimpan dan jadwal awal bisa dipulihkan. |
| Musik | Android melaporkan tepat satu pemutar aktif untuk Winter, Spring, Summer, Fall dan Netral. Saat aplikasi ditinggalkan, jumlah pemutar aktif turun ke nol dan kembali ke satu saat dibuka. Mati menghentikan pemutar. |
| Ikon | Semua ikon muncul pada daftar di mode terang dan gelap. Ikon Winter tampil pada pilihan aktif. |
| Pembaruan | APK akhir terpasang melalui ADB tanpa menghapus data. Mode Netral dan Mati diperiksa lagi sesudah perubahan ikon. Pengaturan lama cocok dengan catatan awal sesi. |

APK debug kode 10 berukuran 8.539.169 byte (8,14 MiB). Seluruh lima Ogg di dalamnya identik dengan aset terkompresi dan tidak ada MP3 yang ikut terkemas. SHA-256 APK di perangkat sama dengan hasil build, `1efebc2ac042134236f118e92ad62f607318239b646495bbf0097670b1e2e2a8`.

Pengujian pemutar memakai status audio Android. Kualitas suara secara subjektif, interupsi oleh panggilan, putaran penuh tiap lagu dan perubahan musim saat melewati tengah malam di HP belum diuji.
