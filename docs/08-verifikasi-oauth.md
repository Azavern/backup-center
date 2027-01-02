# Persiapan verifikasi OAuth Backup Center

## Kapan orang lain bisa masuk?

| Tahap | Pengalaman pengguna |
| --- | --- |
| External · Testing | Akun harus tercantum sebagai penguji. Untuk izin Drive, pengguna perlu memberi izin lagi setelah tujuh hari. |
| External · In production, izin Drive belum disetujui | Daftar penguji dan kedaluwarsa khusus pengujian tidak lagi berlaku. Peringatan aplikasi belum diverifikasi dan batas pengguna untuk izin yang belum disetujui masih dapat berlaku. |
| Verifikasi merek dan izin Drive disetujui | Permintaan yang hanya menggunakan izin yang disetujui dapat dilakukan tanpa peringatan aplikasi belum diverifikasi. Google tetap meminta persetujuan akses dan bisa meminta otorisasi ulang jika akses dicabut. |

Lihat [status publikasi dan batas pengguna OAuth](https://support.google.com/cloud/answer/15549945?hl=en). Penerbitan APK dan persetujuan OAuth adalah dua proses terpisah.

## Status pada 30 Desember 2026

Proyek rilis berstatus **External · In production**. Drive API aktif tanpa akun penagihan. Google Search Console mengonfirmasi kepemilikan domain. Daftar izin proyek memuat satu izin terbatas, yaitu `drive`. Layar Audience menunjukkan batas 100 pengguna untuk izin yang belum disetujui. Batas ini berlaku sepanjang umur proyek, bukan per hari.

APK debug tetap terhubung ke proyek **Testing**. Mengubah status proyek rilis tidak mengubah masa berlaku izin akun pada APK debug. Untuk menguji login produksi, klien Android perlu didaftarkan menggunakan sertifikat rilis. Pengguna yang memilih **Impor berkas** tetap menggunakan proyek yang menerbitkan kredensial masing-masing.

## Status pada 2 Januari 2027

Google memverifikasi merek **Backup Center** di proyek **Backup Center Production**. Merek diterbitkan dengan persetujuan pemilik dan layar Branding mengonfirmasi bahwa merek ditampilkan kepada pengguna.

Di **Verification Center**, tombol **Prepare for verification** sudah membuka formulir akses data. Izin `https://www.googleapis.com/auth/drive` masih belum diverifikasi. Google meminta alasan pemakaian izin, tujuan penggunaan data dan tautan demo YouTube. Video harus memperlihatkan klien OAuth yang terdaftar pada proyek. Saat diperiksa, proyek produksi belum memiliki klien OAuth Android. Daftarkan paket `id.azavern.backupcenter` menggunakan SHA-1 sertifikat rilis pemilik. Sidik jari publik ini bisa diambil dari keystore sebelum membuat APK.

Halaman aplikasi dan kebijakan privasi publik merespons melalui HTTPS. Konten privasi yang tayang masih lebih lama daripada versi di repo yang menjelaskan Pulihkan. Cocokkan kebijakan privat yang dipublikasikan dengan fitur APK yang akan ditunjukkan sebelum mengirim pengajuan izin Drive.

## Pembaruan logo pada 3 Januari 2027

Pemilik menambahkan logo dan memverifikasi ulang draf merek. Versi berlogo kemudian diterbitkan. Google Auth Platform mengonfirmasi merek baru sudah ditampilkan kepada pengguna. Pada saat yang sama, menu **Clients** masih kosong dan **Verification Center** menunjukkan izin Drive masih belum diverifikasi.

## Yang perlu disiapkan

1. Ikuti [kebijakan pemisahan proyek Google](https://developers.google.com/identity/protocols/oauth2/policies). Pertahankan klien debug di proyek pengujian. Untuk produksi, gunakan proyek rilis dengan Drive API aktif dan klien Android untuk paket `id.azavern.backupcenter`.
2. Daftarkan SHA-1 sertifikat publik penandatangan rilis. Pemilik bisa membaca sidik sertifikat dari keystore sebelum membuat APK. Keystore dan kata sandi tetap berada pada pemilik. Periksa kecocokannya lagi ketika [APK sudah ditandatangani](06-akses-google.md).
3. Pastikan [halaman aplikasi](https://backup.sailox.my.id/) dan [kebijakan privasi](https://backup.sailox.my.id/privasi.html) bisa dibuka tanpa masuk. Verifikasi kepemilikan domain di Search Console menggunakan akun yang terkait dengan proyek. Cocokkan URL kebijakan privasi pada halaman aplikasi dan Branding. Periksa alamat dukungan yang akan dilihat pengguna.
4. Di **Data Access**, deklarasikan hanya `https://www.googleapis.com/auth/drive`. Periksa nama aplikasi, kontak, dan domain sebelum menerbitkan proyek di **Audience**. Ajukan [verifikasi merek](https://developers.google.com/identity/verification/authentication-verification) di **Branding**. Setelah merek disetujui, pilih **Publish branding**. Baru setelah itu **Verification Center** membuka pengajuan izin Drive.
5. Uji klien rilis dengan paket dan sertifikat yang sesuai. Rekam alur persetujuan dan pemakaian izin pada aplikasi yang diajukan. Ikuti [persyaratan video demonstrasi Google](https://support.google.com/cloud/answer/13464321?hl=en) dan [panduan izin terbatas](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification). Tunggu persetujuan Google sebelum menyatakan peringatan sudah hilang.

## Sertifikat untuk distribusi APK langsung

Pemilik keystore dapat [membaca SHA-1 sertifikat publik](https://developers.google.com/android/guides/client-auth) dari terminal yang memiliki JDK. Dari lokasi keystore di luar repo, ganti nama berkas dan alias pada contoh ini.

```powershell
keytool -list -v -keystore "rilis.jks" -alias "rilis"
```

Ketik kata sandi saat diminta di terminal. Untuk pendaftaran, cukup salin nilai **SHA1** berisi 20 pasang digit heksadesimal. Jangan membagikan hasil lengkap perintah tersebut. Setelah membuat APK bertanda tangan, cocokkan nilai ini dengan keluaran `apksigner verify --print-certs`. Jika rilis didistribusikan langsung, gunakan sertifikat APK yang dipasang pengguna.

## Mengganti pemilik Search Console

Verifikasi domain memberi hak mengelola properti domain beserta subdomain di Search Console. Akun tersebut tidak memperoleh akses ke registrar, Cloudflare, atau VPS melalui proses ini.

1. Tambahkan dan verifikasi akun pengganti menggunakan TXT terpisah. Pertahankan catatan lama sampai verifikasi akun baru berhasil.
2. Pastikan setidaknya satu pemilik terverifikasi juga menjadi Owner atau Editor proyek Google Cloud sesuai [persyaratan verifikasi merek](https://developers.google.com/identity/verification/authentication-verification). Periksa email dukungan dan kontak pengembang secara terpisah.
3. Dari akun pengganti, buka **Setelan → Pengguna dan izin**. Cabut akses akun lama bila diperlukan. Periksa daftar token kepemilikan yang sudah tidak dipakai dan layanan lain yang mungkin bergantung padanya.
4. Setelah memastikan aman, hapus hanya bukti verifikasi akun lama agar akun itu tidak dapat memverifikasi ulang. Pertahankan bukti akun pengganti. [Panduan Search Console](https://support.google.com/webmasters/answer/7687615?hl=id) menjelaskan perbedaan antara mencabut akses dan menghapus bukti kepemilikan.

## Pemeriksaan situs

Situs hanya menyajikan dua halaman, ikon, dan lembar gaya. Aplikasi Android berkomunikasi langsung dengan Google untuk otorisasi, pembacaan Drive, dan unggahan. Server situs tidak menangani token atau menerima cadangan.

Untuk memeriksa pembaruan, cocokkan isi respons HTTPS dengan empat berkas `index.html`, `privasi.html`, `backup-center.css`, dan `backup-center.svg` di `docs/`. Periksa juga pengalihan HTTP ke HTTPS, hasil 404 untuk halaman yang tidak tersedia, dan tautan kebijakan privasi dari halaman utama.

## Draf alasan izin untuk peninjau Google

> Backup Center is an Android app for backing up local folders to Google Drive, restoring selected backups to Android, and organizing existing Drive files. Users choose the source and destination and review operations before applying changes. The app checks existing folders and file contents to avoid duplicate transfers. It also copies existing folder trees, renames files, and moves them into existing folders. The drive.file scope cannot list and manage all pre-existing descendants of a chosen backup folder, including files created outside the app. The Android app calls Google Drive directly. The developer-operated website serves the app information and privacy policy and receives no Drive files or OAuth tokens.

## Urutan rekaman demo

Gunakan akun demonstrasi dengan data buatan. Hindari menampilkan daftar akun pribadi, token, kata sandi, dan berkas kredensial. Pertahankan nama aplikasi dan cakupan izin agar bisa diperiksa peninjau.

1. Tampilkan **Akun → Tambah akun**, buka ikon informasi untuk menjelaskan izinnya, lalu pilih **Lanjutkan dengan Google**. Buka persetujuan Google dalam bahasa Inggris dan tunjukkan seluruh alur pemberian izin.
2. Tunjukkan folder yang sudah ada di Drive sebelum aplikasi digunakan. Pilih folder tersebut dari aplikasi dan buka subfolder yang sudah berisi berkas.
3. Pilih satu folder lokal berisi data contoh, buka pratinjau, konfirmasikan tujuan, jalankan unggahan, lalu periksa hasilnya di Drive. Pulihkan folder contoh tersebut ke tujuan lokal yang kosong dan buka dua hasilnya. Jalankan pekerjaan satu per satu.
4. Peragakan penyalinan folder bertingkat, penggantian nama, dan pemindahan pada data contoh di dalam folder uji. Tunjukkan kondisi awal, pratinjau, dan hasilnya.
5. Tunjukkan cara membersihkan riwayat, menghapus profil lokal, dan menemukan pengaturan pencabutan izin di akun Google. Jelaskan bahwa menghapus profil lokal tidak menghapus cadangan di Drive.
