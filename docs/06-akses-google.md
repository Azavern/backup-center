# Menghubungkan Drive di Backup Center

## Di HP

1. Buka **Akun → Tambah akun**. Ketuk ikon informasi untuk melihat rincian izin. Pilih **Lanjutkan dengan Google**.
2. Pilih alamat yang akan menyimpan cadangan. Periksa nama aplikasi dan hak akses yang diminta Google. Batalkan jika tidak sesuai.
3. Setelah Google memberikan izin, aplikasi membaca alamat email dari Drive. Akun pertama otomatis menjadi aktif dan utama. Jika sebelumnya sudah ada profil lain, tekan **Gunakan** pada profil yang ingin dipakai.
4. Buka **Drive** dan cocokkan foldernya. Periksa lagi nama akun, tujuan, dan daftar berkas saat membuka pratinjau unggahan. Tekan **Terapkan** hanya jika semuanya benar.

## Memakai proyek OAuth sendiri

1. Pada layar **Tambah akun**, ketuk ikon terminal untuk membuka **Opsi developer**.
2. Ketuk **Pilih credentials.json** untuk memilih konfigurasi klien OAuth. Ketuk **Pilih token.json** untuk memilih token yang diterbitkan untuk klien itu. Urutannya bebas. Masing-masing baris menampilkan statusnya sendiri. Ketuk ulang baris yang ingin diganti.
3. Isi nama akun dan atur **Jadikan akun utama** bila diperlukan. **Tambah akun** baru aktif setelah nama diisi dan dua dokumen berbeda dipilih. Aplikasi kemudian memeriksa isi berkas dan identitas akun. Jangan mengirim berkas akses ini ke orang lain.

Kedua jalur dapat digunakan dengan alamat email yang sama. Tiap profil memiliki pengenal internal yang tetap, riwayat, pengaturan, dan pasangan folder sendiri, meskipun keduanya membuka Drive yang sama.

## Memilih akun aktif

**Gunakan** mengganti akun aktif. Aplikasi mengingat pilihan ini saat dibuka kembali. **Favorit** pada kartu akun sama dengan **Jadikan akun utama** pada formulir login. Pilihan ini menentukan profil yang diprioritaskan bila akun aktif dihapus. Pastikan akun yang tampil di layar sesuai sebelum menjalankan pekerjaan.

## Mengatur nama dan foto di versi 1.2

Pada otorisasi pertama melalui Google, aplikasi meminta [nama tampilan dan tautan foto jika tersedia](https://developers.google.com/workspace/drive/api/reference/rest/v3/User) dari Drive. Profil Google versi lama menerima data tersebut ketika otorisasi berikutnya berhasil. Jika foto tidak bisa diambil, kartu tetap bisa menampilkan inisial. Berpindah tab atau memuat ulang Beranda tidak mengunduh ulang foto.

1. Buka **Akun → Edit profil**. Ubah nama tampilan atau pilih **Ganti foto**. Foto dipotong di tengah menjadi gambar persegi dengan sisi maksimal 160 piksel.
2. Tekan **Simpan perubahan**. Hanya tampilan lokal yang berubah. Email, akun aktif, riwayat, sesi unggahan dan pengaturan folder tetap terhubung ke profil yang sama.
3. Untuk membatalkan personalisasi, pilih **Kembalikan nama dan foto bawaan**, lalu simpan. Profil impor kembali ke nama awal dan inisial. Profil Google kembali ke data bawaan yang terakhir tersimpan.
4. **Perbarui dari Google** mengambil data bawaan baru. Perubahan pribadi yang sudah disimpan tetap dipakai. Selesaikan atau batalkan perubahan yang belum disimpan sebelum memperbarui data Google.

Jika Google menyatakan izin perlu diperbarui, **Hubungkan ulang** muncul di posisi **Edit profil**. Hubungkan akun yang sama untuk membuka kembali editor. Kegagalan koneksi sementara tidak menandai profil sebagai terputus.

### Batas 24 jam

Waktu permintaan tersimpan dalam data profil yang dienkripsi. Aplikasi mengacu pada waktu respons HTTPS Google dan [waktu monotonik Android](https://developer.android.com/reference/android/os/SystemClock), termasuk saat perangkat tidur. Mengubah tanggal atau zona waktu di HP tidak mempercepat jadwal. Setelah proses baru dimulai, aplikasi perlu memperoleh waktu Google lagi. Jika belum tersedia, muat ulang Beranda saat tersambung ke internet.

Pengambilan awal dan setiap percobaan pembaruan profil menggunakan jatah 24 jam. Permintaan profil yang sudah dimulai tetap dihitung jika koneksi kemudian gagal. Menekan tombol secara bersamaan atau menghubungkan ulang profil yang sama tidak mempercepat jadwal. Pembatasan berlaku per profil lokal. Penghapusan profil, penghapusan data aplikasi atau modifikasi APK dapat menghilangkan perlindungan lokal ini.

## Di mana cadangan disimpan?

Unggahan masuk sebagai berkas dan folder biasa di tujuan yang dipilih. Buka lokasi tersebut di aplikasi Drive atau melalui web. Aplikasi tidak menggunakan [folder data aplikasi tersembunyi](https://developers.google.com/workspace/drive/api/guides/appdata).

Untuk unggahan ke Drive Saya, [ruang penyimpanan terpakai di akun pengunggah](https://support.google.com/drive/answer/2424368?hl=id), termasuk ketika pemilik folder berbeda. Pemilik proyek Google Cloud tidak otomatis menerima salinan atau memberi akses ke Drive pribadinya.

Proyek OAuth memiliki [kuota permintaan API](https://developers.google.com/workspace/drive/api/guides/quotas) yang dipakai bersama oleh pemakai proyek itu, dengan batas tambahan per pengguna. Standard Tier dapat berjalan tanpa akun penagihan. Permintaan di atas batas dapat ditolak sementara. Menggunakan proyek OAuth sendiri lewat impor berarti menggunakan kuota API proyek tersebut.

## Apa yang diizinkan?

Backup Center meminta satu cakupan, `https://www.googleapis.com/auth/drive`. Izin ini mencakup melihat, membuat, mengubah, dan menghapus semua berkas Drive yang bisa diakses akun. Aplikasi membutuhkan akses ke folder lama untuk penelusuran, salin rekursif, ganti nama, dan pemindahan. Periksa hak akses ini sebelum menyetujui.

Google menggolongkannya sebagai [cakupan terbatas](https://developers.google.com/workspace/drive/api/guides/api-specific-auth). Izin yang lebih sempit seperti `drive.file` membatasi akses pada berkas yang dibuat atau dibuka dengan aplikasi dan berkas yang dipilih secara khusus. Izin itu tidak mencakup seluruh pohon Drive lama secara otomatis.

## Jika Google meminta izin kembali

- Pada proyek **External → Testing**, pemilik perlu menambahkan alamat penguji di **Audience**. Google membatasi daftar hingga 100 penguji dan [izin Drive pada tahap ini kedaluwarsa setelah tujuh hari](https://support.google.com/cloud/answer/15549945?hl=en).
- Buka **Akun → Hubungkan ulang** pada profil Google yang sama. Penggantian alamat saat menyambung ulang ditolak untuk melindungi tujuan lama. Tambahkan profil baru jika memang ingin berganti alamat.
- Google Play services menangani otorisasi akun perangkat. Backup Center menyimpan identitas, metode, nama, gambar mini profil jika ada dan waktu pembaruan dalam penyimpanan privat terenkripsi. Token akses ada di memori proses. Setelah aplikasi dimulai ulang, layanan Google diminta menyediakan token lagi. Alamat dari Drive diperiksa sebelum token digunakan untuk profil itu.
- Profil impor mempertahankan data yang dibutuhkan untuk pembaruan token dalam penyimpanan terenkripsi aplikasi. Jika Google menolak pembaruan, periksa izin dan kecocokan berkas dengan proyek asal.
- Menghapus profil membersihkan data lokal yang terkait. Untuk mencabut izin di sisi Google, periksa [koneksi akun Google](https://myaccount.google.com/connections).

## Mendaftarkan APK dengan sertifikat sendiri

Aktifkan Drive API pada proyek Google Cloud yang dipilih. Atur nama aplikasi dan kontak di Google Auth Platform, gunakan **Testing**, tambahkan akun penguji, lalu deklarasikan izin Drive di **Data Access**. Buat klien OAuth bertipe **Android** di **Clients**. [Google mencocokkan nama paket dan SHA-1 sertifikat penandatangan](https://developer.android.com/identity/authorization).

| Varian | Nama paket | SHA-1 yang dipakai |
| --- | --- | --- |
| Debug | `id.azavern.backupcenter.debug` | Sertifikat debug yang dipakai membangun APK tersebut |
| Release | `id.azavern.backupcenter` | Sertifikat penandatangan APK rilis yang diterima pengguna |

Gunakan `apksigner verify --print-certs` pada APK yang sudah ditandatangani. Jika memakai Play App Signing, gunakan sertifikat penandatangan aplikasi di Play Console untuk APK dari Play. Jangan unggah keystore, kata sandi, atau berkas token ke repositori. APK dari komputer lain mungkin memakai sertifikat debug berbeda.

Mode Testing sesuai untuk uji terbatas. Sebelum distribusi umum, tinjau [persyaratan verifikasi cakupan terbatas](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification), kebijakan privasi, dan persyaratan keamanan Google. Pendaftaran klien debug tidak berarti aplikasi telah diverifikasi untuk publik.
