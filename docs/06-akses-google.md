# Menghubungkan Drive di Backup Center 1.1

## Di HP

1. Buka **Akun → Tambah akun → Akun Google**. Pilih **Lanjutkan dengan Google**.
2. Pilih alamat yang akan menyimpan cadangan. Periksa nama aplikasi dan hak akses yang diminta Google. Batalkan jika tidak sesuai.
3. Setelah Google memberikan izin, aplikasi membaca alamat email dari Drive. Akun pertama otomatis menjadi aktif dan utama. Jika sebelumnya sudah ada profil lain, tekan **Gunakan** pada profil yang ingin dipakai.
4. Buka **Drive** dan cocokkan foldernya. Periksa lagi nama akun, tujuan, dan daftar berkas saat membuka pratinjau unggahan. Tekan **Terapkan** hanya jika semuanya benar.

Pilihan **Impor berkas** tetap tersedia setiap kali menambah akun. Gunakan opsi ini untuk pasangan kredensial dan token proyek OAuth sendiri. Kedua jalur dapat digunakan dengan alamat email yang sama. Nama profil baru mendapat akhiran angka jika nama tersebut sudah terpakai. Tiap profil menyimpan riwayat, pengaturan, dan pasangan folder sendiri, meskipun keduanya membuka Drive yang sama.

**Gunakan** mengganti akun aktif. Aplikasi mengingat pilihan ini saat dibuka kembali. **Jadikan akun utama** menetapkan profil yang diprioritaskan bila akun aktif dihapus. Pastikan akun yang tampil di layar sesuai sebelum menjalankan pekerjaan.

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
- Google Play services menangani otorisasi akun perangkat. Backup Center hanya menyimpan nama profil, metode, dan alamat email untuk jalur ini. Token akses ada di memori proses. Setelah aplikasi dimulai ulang, layanan Google diminta menyediakan token lagi. Alamat dari Drive diperiksa sebelum token digunakan untuk profil itu.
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
