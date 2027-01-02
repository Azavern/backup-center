# Memilih, menjeda, dan melanjutkan unggahan

[Indeks pengujian](README.md) · [Akun dan profil](06-akses-google.md) · [Pengujian 1.2](10-regresi-1.2.md) · [Pengujian 1.3](11-unggahan-paralel.md)

## Membagi 18 video ke dua tujuan

1. Di **Unggah**, periksa akun aktif. Tekan **Pilih folder** dan izinkan akses ke folder yang berisi 18 video.
2. Buka **Pilah isi**. Pada awalnya semua isi dicentang. Hilangkan tanda centang pada dua video, lalu tekan **Selesai · 16 dari 18 dipilih**.
3. Pilih tujuan pertama di Drive. Buka **Pratinjau** untuk memeriksa daftar dan jalur berkas, lalu tekan **Terapkan**. Tunggu sampai pekerjaan berstatus **Selesai**.
4. Di layar yang sama tekan **Pilih sisanya (2)**. Centang akan dibalik dan tujuan lama dikosongkan. Pilih tujuan kedua, periksa kembali pratinjau dan terapkan.

**Pilih sisanya** membalik centang, tanpa membaca status pengiriman per berkas. Jika unggahan pertama gagal atau dibatalkan, selesaikan dulu kelompok pertama. Pilihan dipertahankan selama berada di sesi dan akun yang sama. Setelah beralih akun atau proses Android berakhir, pilih kembali sumber yang diperlukan.

### Bentuk folder di Drive

| Pilihan di HP | Hasil di dalam tujuan Drive |
| --- | --- |
| Satu atau beberapa berkas dari **Pilih berkas** | Berkas langsung di dalam tujuan, tanpa folder pembungkus. Di pemilih Android, tekan lama satu berkas untuk mulai memilih banyak jika didukung penyedia. |
| Folder berisi video, dua video dikecualikan | Folder sumber tetap dibuat atau digunakan kembali. Hanya video yang dicentang masuk ke dalamnya. |
| Folder dengan subfolder | Jalur dari folder sumber ke setiap item yang dipilih dipertahankan. Subfolder yang semua isinya dikecualikan tidak dibuat. |
| Folder yang sejak awal kosong | Folder kosong bisa dipilih dan dibuat di Drive. |

Ketukan pada satu baris folder berlaku untuk semua isinya. Tanda sebagian berarti ada isi yang dikecualikan. Gunakan **Kosongkan** untuk melepas semua centang, lalu centang item tertentu. Pratinjau dinonaktifkan jika tidak ada pilihan. Aplikasi membaca daftar dari penyedia dokumen Android. Mengubah centang tidak mengirim permintaan ke Google Drive.

## Memilih cara mengirim

Di tab **Unggah**, opsi **Unggah paralel** aktif secara bawaan saat pilihan memenuhi syarat. Pilih 2–16 berkas aktif bersamaan. Pilihan awalnya 8. Ikon informasi membuka rinciannya. Selama koneksi dan Drive menerima permintaan, pekerja mengambil berkas berikutnya segera setelah selesai. Jika Drive membatasi permintaan, baca [petunjuk waktu tunggu dan pemulihan](12-perkakas-dan-kuota.md#jika-google-menolak-permintaan). Pratinjau menyebut mode yang akan digunakan. Pengaturan ini hanya berlaku untuk pekerjaan di tab Unggah.

| Pilihan | Cara mengirim |
| --- | --- |
| Paralel aktif dan ada sedikitnya 16 berkas masing-masing hingga 5.000.000 byte | Berkas kecil dalam kelompok yang sama dikirim sendiri-sendiri dengan multipart. Setiap kiriman memuat nama, tujuan dan isi satu berkas. Jika koneksi terputus, berkas kecil yang belum selesai bisa dikirim ulang dari awal. |
| Berkas di atas 5.000.000 byte, kurang dari 16 berkas kecil, atau paralel dimatikan | Unggahan normal dengan sesi yang bisa dilanjutkan per bagian. |
| Campuran berkas dan subfolder | Kelompok kecil diselesaikan sebelum beralih ke berkas besar atau subfolder. Folder kosong yang dipilih ikut diperiksa. Berkas tetap dapat dibuka satu per satu di Drive. |

## Jeda, lanjutkan, atau batalkan

| Tindakan | Dampak |
| --- | --- |
| **Jeda** di kartu progres atau notifikasi | Status berubah menjadi **Menjeda pekerjaan…** hingga pekerja mencapai titik aman, kemudian **Dijeda**. Permintaan yang sudah menunggu balasan jaringan bisa memerlukan waktu. |
| **Lanjutkan** | Pekerjaan tetap menggunakan sesi yang sama selama sesi itu masih berlaku. Untuk unggahan yang terputus, aplikasi memeriksa sumber, tujuan, dan posisi byte terakhir yang diakui Drive. |
| **Batalkan pekerjaan** | Pekerjaan berakhir setelah konfirmasi di aplikasi. Berkas yang sudah terkirim tetap ada. Notifikasi juga menyediakan tindakan batal. |

Dalam mode paralel, jeda menghentikan penjadwalan baru dan menunggu kiriman kecil yang sudah berjalan. Dalam mode normal, berkas dikirim bergantian dengan [protokol unggahan resumable Google Drive](https://developers.google.com/workspace/drive/api/guides/manage-uploads). Aplikasi membaca potongan hingga 8 MiB dan memeriksa permintaan jeda selama pembacaan dan penulisan. Posisi yang dipakai saat melanjutkan berasal dari jawaban server. Server dapat menerima hanya sebagian dari potongan terakhir. Pengecekan ulang berkas besar saat melanjutkan bisa memerlukan waktu sebelum progres bergerak. Jika sesi sudah kedaluwarsa, berkas tersebut mungkin perlu dikirim dari awal.

Selama dijeda, pekerjaan tetap aktif. Android dapat membatasi durasi layanan latar depan atau menghentikan proses.

## Melanjutkan setelah aplikasi berhenti

1. Pilih profil yang sama dan buka **Unggah**. Di **Catatan pemulihan unggahan**, cocokkan tujuan, waktu dan jumlah berkas serta folder. Tautan ke halaman ini juga tersedia di **Alat → Pengaturan**.
2. Pilih **Tinjau dan lanjutkan**. Aplikasi membaca pilihan awal dengan izin Android yang masih tersedia. Berkas yang sebelumnya dikecualikan tetap dikecualikan. Jika izin baca hilang, pilih ulang sumber untuk memberi izin. Bila lokasi atau isi sumber berubah, periksa sebelum membuat pekerjaan baru.
3. Periksa pratinjau, lalu tekan **Terapkan**. Mode mengikuti pekerjaan semula. Item yang sudah tercatat dan masih cocok dilewati. Jika seluruh item tercatat tetapi pemeriksaan akhir sempat gagal, langkah ini mengulangi pemeriksaan.
4. Tunggu sampai muncul **Selesai**. Angka 100% hanya menunjukkan jumlah byte. Aplikasi membaca kembali daftar tujuan di Drive dan membandingkan setiap item terpilih, termasuk subfolder dan folder kosong. Isi tujuan yang tidak terkait dibiarkan utuh.

Catatan pemulihan terenkripsi disimpan terpisah dari cache dan riwayat. Catatan dihapus otomatis setelah pemeriksaan akhir berhasil. Saat pekerjaan berjalan atau dijeda, penghapusan dikunci. Untuk membuang pekerjaan yang telah berhenti, tekan **Hapus catatan**, baca peringatan, dan pilih **Hapus permanen**. Pilihan sumber, progres dan sesi khusus pekerjaan itu akan hilang. Berkas di HP dan Drive tetap ada. Untuk pekerjaan yang dibuat sebelum kode 6 (1.3.0 debug lama), pilih ulang sumber dan tujuan awal karena versi lama belum menyimpan daftar pilihan.

## Cache dan navigasi

- **Beranda** menyimpan ringkasan pemakaian penyimpanan per profil. Riwayat pekerjaan lokal tetap diperbarui terpisah.
- **Drive** dan **pemilih tujuan** berbagi daftar isi setiap folder per profil. Membuka Drive saya hanya membaca tingkat teratas. Subfolder baru dibaca saat dibuka. Pencarian menyaring daftar lokal.
- Ketuk ulang tab **Drive** saat berada di dalam folder untuk kembali ke **Drive saya**. Berpindah dari tab lain mempertahankan lokasi terakhir. Tombol kembali biasa menghapus pencarian atau naik satu tingkat.
- Tekan **Muat ulang** untuk memperbarui kuota atau folder yang sedang dibuka. Tombol muat ulang Beranda, Drive, dan pemilih berbagi jeda lima detik. Membuka folder baru tetap bisa dilakukan. [Pembaruan nama dan foto Google](06-akses-google.md) memiliki aturan tersendiri.
- Buka **Alat → Pengaturan → Cache** untuk melihat jumlah ringkasan, daftar folder, dan item yang tersimpan, lalu tekan **Bersihkan cache**. Penghapusan berlaku untuk semua profil. Tombol tengah membawa Anda ke **Beranda**. Tombol **Tema** membuka [pengaturan tampilan](15-perubahan-0.5.md#tema).

Cache ini hanya berada di memori. Sejak kode 12, berpindah aplikasi, mengunci layar, rotasi, dan membuka pemilih berkas tidak membuang cache selama sesi masih hidup. Menutup tugas atau penghentian proses oleh Android mengakhiri sesi. Menghapus cache tidak menghapus data akun, berkas, sesi unggah, atau riwayat. Aktivitas transfer tidak berhenti ketika pengguna meninggalkan layar.

Pratinjau dan pelaksanaan pekerjaan tetap memeriksa Drive secara langsung. Selama unggahan, aplikasi memeriksa konflik melalui pencarian nama di folder tujuan agar tidak perlu mengambil seluruh daftar saudara untuk setiap berkas. Ketika pekerjaan tulis Drive berakhir, cache akun terkait dibersihkan karena sebagian perubahan mungkin sudah diterapkan. Pulihkan hanya membaca Drive sehingga daftar folder dan kuota tetap tersedia.
