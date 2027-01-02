# Backup Center

Aplikasi Android untuk mengelola beberapa akun Google Drive. Minimum Android 12 (API 31). Proyek Gradle berada di root repo. Kode Node di `reference/gdrive-dailox/` hanya menjadi acuan perilaku dan tidak masuk APK.

[Halaman aplikasi](https://backup.sailox.my.id/) · [Kebijakan privasi](https://backup.sailox.my.id/privasi.html) · [Panduan unggah dan pemulihan](docs/09-unggahan-dan-cache.md) · [Persiapan verifikasi OAuth](docs/08-verifikasi-oauth.md)

Debug saat ini **0.8.0-debug**, kode 12. Varian rilis disiapkan sebagai **0.8.0-beta.1** sebelum versi stabil 1.0.0. Nomor 1.0.0 sampai 1.3.0 di laporan lama merujuk ke APK debug terdahulu. Baca [panduan tema dan operasi massal](docs/15-perubahan-0.5.md) dan [panduan kuota](docs/12-perkakas-dan-kuota.md).

## Akun

Di **Akun → Tambah akun**, pilih salah satu cara berikut. Keduanya bisa dipakai bersamaan, termasuk untuk alamat email yang sama.

- **Akun Google** membuka pemilih akun Google di perangkat. Periksa izin Drive, lalu lanjutkan bila setuju. Pengguna tidak perlu menyiapkan kunci API atau berkas JSON. Aplikasi menyimpan profil secara terenkripsi dan hanya menyimpan token akses Google di memori. Untuk memberikan izin lagi, pilih **Hubungkan ulang**. Selama masa pengujian, akun harus terdaftar sebagai penguji di proyek OAuth untuk APK yang dipakai.
- **Impor berkas** memakai OAuth milik pengguna sendiri. Pilih `credentials.json` dan `token.json` yang cocok. Gunakan klien berformat `installed` atau `web` dan token yang memiliki `refresh_token` dengan akses Drive. Simpan kedua berkas asli di tempat aman.

Aplikasi memverifikasi alamat email lewat Drive. Data akun yang disimpan di perangkat dilindungi dengan AES-GCM dan kunci Android Keystore. Lihat [izin, kuota, dan konfigurasi OAuth untuk APK sendiri](docs/06-akses-google.md).

Akun pertama menjadi akun aktif dan favorit. **Gunakan** memilih akun untuk bekerja. **Favorit** menentukan akun utama yang diprioritaskan jika akun aktif dihapus. Hapus akun hanya menghapus data aplikasi yang terkait dengan akun itu. Aplikasi tidak mencabut otorisasi di Google.

Pada layar tambah akun, tekan ikon informasi untuk membaca rincian akses Drive. Ikon terminal membuka **Opsi developer** dengan dua pemilih terpisah, **Pilih credentials.json** dan **Pilih token.json**. Pada kartu akun, pilih **Edit profil** untuk mengubah nama dan foto lokal, atau kembali ke tampilan bawaan. Profil Google dapat memperbarui data bawaannya setiap 24 jam. Bila Google meminta izin kembali, **Hubungkan ulang** menggantikan tombol edit. Lihat [panduan profil](docs/06-akses-google.md).

## Konfigurasi build

Verifikasi versi pada 28 Desember 2026 menggunakan [Google Maven](https://maven.google.com/), [Maven Central](https://repo.maven.apache.org/maven2/), [Gradle](https://services.gradle.org/distributions/gradle-9.6.1-bin.zip.sha256) dan [tabel kompatibilitas AGP](https://developer.android.com/build/releases/agp-9-3-0-release-notes). Target Android 17 menggunakan [SDK 37](https://developer.android.com/about/versions/17/setup-sdk). Gunakan JDK minimal 17 yang kompatibel dengan Gradle. Pengujian lokal memakai JBR 25 dari Android Studio.

| Komponen | Versi | Kegunaan |
| --- | --- | --- |
| Gradle Wrapper | 9.6.1 | Build konsisten, checksum distribusi dipin |
| Android Gradle Plugin | 9.3.3 | Kotlin bawaan, resource, APK, R8 |
| Kotlin Compose Compiler | 2.4.21 | Kompilasi antarmuka |
| Activity Compose | 1.13.0 | Satu Activity, pemilih dokumen, tombol kembali |
| Compose UI dan Foundation | 1.10.5 | Komponen dasar, daftar dan tata letak |
| Material 3 | 1.4.0 | Tema dan kontrol |
| Lifecycle | 2.10.0 | ViewModel dan observasi state sadar lifecycle |
| Coroutines Android | 1.11.0 | Pekerjaan di luar utas utama |
| Google Play services Auth | 22.0.0 | Otorisasi Drive lewat akun di perangkat |
| JUnit dan org.json | 4.13.2 dan 20250517 | Uji lokal JVM saja |

Versi dependensi dikunci di `gradle/libs.versions.toml`. Untuk regresi, kembalikan entri komponen terkait ke versi terakhir yang lulus build, uji, dan lint di riwayat Git. Untuk compiler, plugin Android atau Gradle, cocokkan dulu versi dalam tabel kompatibilitas dan checksum wrapper. Tidak ada pemroses anotasi atau SDK Drive tambahan. Versi Play services Auth diperiksa pada 29 Desember 2026 melalui [Google Maven](https://dl.google.com/dl/android/maven2/com/google/android/gms/play-services-auth/maven-metadata.xml) dan [daftar resmi Google Play services](https://developers.google.com/android/guides/setup). Jika layanan Google di perangkat tidak tersedia, gunakan **Impor berkas**.

Build debug menggunakan ID aplikasi berakhiran `.debug` sehingga dapat terpisah dari rilis. R8 memangkas kelas dan resource tak terpakai. DEX dikompresi di APK untuk mengurangi ukuran unduhan. Varian debug tetap dapat diperiksa dengan debugger sehingga optimasi penuh dan pengaburan kode hanya berjalan pada rilis.

## Pulihkan dari Drive

Buka **Alat → Pulihkan** untuk mengunduh ke folder di HP. Pilih Cerdas untuk menggabungkan isi satu folder, Manual untuk memilih berkas atau folder, atau Pasangan untuk membalik arah pasangan yang tersimpan. Tinjau hasil pemeriksaan sebelum menerapkan. Lihat [panduan dan batasan pemulihan](docs/20-pulihkan.md).

## Unggahan

Pilih satu atau beberapa berkas, atau pilih satu folder lalu tekan **Pilah isi** untuk mencentang bagian yang akan diunggah. Tentukan folder Drive tujuan. Buka pratinjau, periksa akun dan isi, lalu tekan **Terapkan**. Untuk mengirim bagian yang dikecualikan ke folder lain, tekan **Pilih sisanya** setelah pekerjaan selesai. Berkas bernama sama hanya diterima setelah ukuran dan checksum cocok. Aplikasi tidak menghapus sumber lokal.

**Unggah paralel** tersedia mulai 16 berkas yang masing-masing berukuran hingga 5 MB. Pilih 2–16 berkas aktif secara bersamaan. Batas awalnya 8. Ketuk ikon informasi untuk membaca rinciannya. Bila Drive membatasi permintaan, aplikasi menghentikan pekerjaan dan menampilkan waktu tunggu dari Google atau perkiraan aplikasi. Setiap berkas terlihat sendiri di Drive. Matikan opsi ini untuk memakai unggahan normal yang bisa dilanjutkan per bagian. Tekan **Jeda** atau **Lanjutkan** di kartu atau notifikasi.

Layanan latar depan menampilkan progres dan menyediakan pembatalan. Setelah koneksi terputus, berkas kecil yang belum selesai dikirim dengan multipart bisa dikirim ulang. Unggahan normal melanjutkan dari posisi yang diakui Drive. Jika sistem menghentikan proses, buka **Unggah → Catatan pemulihan unggahan → Tinjau dan lanjutkan**. Catatan terenkripsi dihapus otomatis setelah verifikasi tujuan berhasil. [Android membatasi durasi layanan sinkronisasi data](https://developer.android.com/develop/background-work/services/fgs/timeout). Izin notifikasi bersifat opsional. Riwayat memuat maksimal 20 pekerjaan per akun. Pada **Beranda → Riwayat**, pilih **Hapus sekarang** untuk membersihkan catatan lokal akun aktif setelah konfirmasi. **Hapus otomatis** dapat diatur ke 1, 7, 30 atau 90 hari. Bawaannya nonaktif. Umur dihitung dari waktu mulai pekerjaan. Saat menyimpan pilihan, membuka kembali aplikasi atau membaca dan memperbarui riwayat akun tersebut, catatan yang sudah mencapai batas usia dibersihkan. Tidak ada layanan tambahan yang menyala terus. Selama pekerjaan berjalan, kontrol penghapusan akun tersebut dikunci. Penghapusan tidak memengaruhi berkas, akses akun, pasangan sinkronisasi atau data untuk melanjutkan unggahan.

Operasi Drive memeriksa rantai folder dan menolak perubahan pada `Nihilism/BACKUP-CENTER/dailox`. Jika folder berubah sejak pratinjau, periksa kembali isinya. Pekerjaan yang berhenti di tengah jalan tidak membatalkan perubahan yang sudah berhasil.

## Perkakas Drive

Kuota Beranda dan isi folder yang sudah dibuka disimpan sementara di memori. Drive dan pemilih tujuan menggunakan daftar yang sama pada akun yang sama. Ketuk ulang **Drive** untuk kembali ke Drive saya. Gunakan ikon muat ulang di Beranda atau folder aktif untuk memperbarui data. Jeda antarketukan muat ulang adalah lima detik. **Alat → Pengaturan → Cache** membersihkan daftar dan kuota semua akun. **Tema** menyediakan pilihan satu gaya atau satu musim, animasi opsional, gambar latar pribadi, serta pemilih warna dengan masukan HEX opsional.

Semua tindakan menggunakan akun yang terlihat di judul layar. Telusuri folder dari Drive saya. Pencarian nama menyaring isi folder saat ini. Periksa item yang akan berubah dan item yang dilewati sebelum memilih **Terapkan**.

- **Ganti nama** menerima satu berkas atau folder. Untuk banyak item, pilih **Ganti teks** atau **Pola**, jenis item dan apakah subfolder ikut diproses. Urutan angka dan huruf bisa menggantikan nama, mendahului, menyela atau mengikuti nama lama.
- **Salin folder** menyalin isi folder dan melewati pintasan. Gunakan **Tautan sumber** dan **Tautan tujuan** untuk folder bersama. Akun aktif memerlukan izin menyalin di sumber dan menambah item di tujuan. Menjalankan ulang operasi melewati salinan yang sesuai. Nama ganda, perbedaan jenis dan asal salinan yang berbeda menghentikan operasi.
- **Rapikan berkas** mengelompokkan menurut jenis atau ekstensi dan dapat mengganti nama saat memindahkan. Pilihan **Judul film** mengenali pola seperti `[NEW] Alpha - Episode 01.mp4` dan `Alpha - Episode 12 [END].mp4`. Pilih folder tujuan berisi kelompok judul yang sudah ada. Nilai terbaik harus tunggal dan lebih besar dari ambang, dengan nilai bawaan 90.

Pada pratinjau **Ganti nama**, **Salin folder** dan **Rapikan berkas**, aktifkan **Mode paralel** mulai 16 berkas yang perlu diproses. Pilih 2–16 berkas aktif secara bersamaan. Satu aplikasi hanya menjalankan satu pekerjaan tulis Drive pada satu waktu, termasuk saat transfer dijeda. Lihat [cara aplikasi mencegah hasil ganda](docs/15-perubahan-0.5.md#pencegahan-duplikasi).

## Sinkronisasi dan ZIP

Di **Alat → Pengaturan folder**, pasangkan satu folder perangkat dengan tujuan Drive. Beri nama pasangan dan pilih kelompok Utama atau Lainnya. Memakai nama yang sama akan memperlihatkan pasangan yang akan diganti sebelum Anda mengonfirmasi. Melepas pasangan tidak menghapus berkas.

**Sinkronisasi** mengirim berkas langsung di bawah folder lokal dan membuat subfolder tingkat pertama tanpa menyalin isinya. Berkas Drive yang sudah tidak ada di perangkat dipertahankan. Pada sinkronisasi berikutnya, Anda bisa memilih paling banyak satu kandidat ganti nama yang cocok berdasarkan jenis, ukuran dan waktu modifikasi, serta telah diverifikasi isinya. Tanpa pilihan, nama lama tetap ada.

**Arsip berkala** menggunakan induk arsip akun atau tujuan yang dipilih saat itu. Pilih periode harian, mingguan, bulanan, triwulan (kuartal) atau semester. Pratinjau menampilkan ukuran ZIP dan ruang yang tersedia. ZIP di atas 5 GB memerlukan persetujuan tambahan dan ZIP di atas 15 GB ditolak. ZIP menyertakan folder akar dan folder kosong. Sediakan ruang untuk salinan tanpa kompresi selama proses berlangsung. Setelah pembuatan ZIP selesai, aplikasi menambahkan waktu UTC ke nama berkas lalu mengunggahnya. Arsip sementara dibersihkan saat pekerjaan berakhir.

## Build, uji, dan pasang

Pasang SDK Android 37, pastikan `JAVA_HOME` dan `ANDROID_HOME` mengarah ke instalasi lokal. Dari root repo di Windows, jalankan perintah berikut.

```powershell
.\gradlew.bat :app:clean assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gunakan build bersih untuk APK yang akan dibagikan. Pengemasan inkremental dapat meninggalkan ruang kosong di dalam arsip APK. Sebelum memasang pembaruan, tunggu sampai pekerjaan di versi lama selesai karena Android dapat menghentikan proses aplikasi saat instalasi.

Pada Linux atau macOS gunakan `./gradlew`. Tes JVM menggunakan data buatan, sistem berkas sementara, dan Drive simulasi. Jangan memasukkan kredensial pribadi ke pengujian. Untuk pengujian manual, pastikan perpindahan tab, tombol kembali, rotasi, dan kegagalan akses berkas tetap dapat dipulihkan.

Untuk rilis, buka proyek di Android Studio, pilih **Build → Generate Signed App Bundle or APK → APK**, pilih modul `app`, gunakan keystore pribadi di luar repo, lalu pilih varian **release**. Simpan keystore dan kata sandinya sendiri. Build `assembleRelease` tanpa konfigurasi penandatanganan hanya digunakan untuk mengukur ukuran. Data akun pada instalasi debug dan rilis terpisah.
