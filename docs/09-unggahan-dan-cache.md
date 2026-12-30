# Memilih, menjeda, dan melanjutkan unggahan

[Indeks pengujian](README.md) · [Akun dan profil](06-akses-google.md) · [Batas pengujian 1.2.0](10-regresi-1.2.md)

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

## Jeda, lanjutkan, atau batalkan

| Tindakan | Dampak |
| --- | --- |
| **Jeda** di kartu progres atau notifikasi | Status berubah menjadi **Menjeda pekerjaan…** hingga pekerja mencapai titik aman, kemudian **Dijeda**. Permintaan yang sudah menunggu balasan jaringan bisa memerlukan waktu. |
| **Lanjutkan** | Pekerjaan tetap menggunakan sesi yang sama selama sesi itu masih berlaku. Untuk unggahan yang terputus, aplikasi memeriksa sumber, tujuan, dan posisi byte terakhir yang diakui Drive. |
| **Batalkan pekerjaan** | Pekerjaan berakhir setelah konfirmasi di aplikasi. Berkas yang sudah terkirim tetap ada. Notifikasi juga menyediakan tindakan batal. |

Berkas dikirim bergantian dengan [protokol unggahan resumable Google Drive](https://developers.google.com/workspace/drive/api/guides/manage-uploads). Aplikasi membaca potongan hingga 8 MiB dan memeriksa permintaan jeda selama pembacaan dan penulisan. Posisi yang dipakai saat melanjutkan berasal dari jawaban server. Server dapat menerima hanya sebagian dari potongan terakhir. Pengecekan ulang berkas besar saat melanjutkan bisa memerlukan waktu sebelum progres bergerak. Jika sesi sudah kedaluwarsa, berkas tersebut mungkin perlu dikirim dari awal.

Selama dijeda, pekerjaan tetap aktif. Android dapat membatasi durasi layanan latar depan atau menghentikan proses. Jika ini terjadi, pilih lagi sumber, centang berkas yang sama, pilih tujuan yang sama, dan buat pratinjau baru. Sesi yang masih valid dapat digunakan kembali. Berkas yang sudah ada harus cocok ukuran dan checksum. Jika sumber atau tujuan berubah, periksa ulang sebelum mengirim.

## Cache dan navigasi

- **Beranda** menyimpan ringkasan pemakaian penyimpanan per profil. Riwayat pekerjaan lokal tetap diperbarui terpisah.
- **Drive** dan **pemilih tujuan** berbagi daftar isi setiap folder per profil. Membuka Drive saya hanya membaca tingkat teratas. Subfolder baru dibaca saat dibuka. Pencarian menyaring daftar lokal.
- Ketuk ulang tab **Drive** saat berada di dalam folder untuk kembali ke **Drive saya**. Berpindah dari tab lain mempertahankan lokasi terakhir. Tombol kembali biasa menghapus pencarian atau naik satu tingkat.
- Tekan **Muat ulang** untuk memperbarui kuota atau folder yang sedang dibuka. Tombol muat ulang Beranda, Drive, dan pemilih berbagi jeda lima detik. Membuka folder baru tetap bisa dilakukan. [Pembaruan nama dan foto Google](06-akses-google.md) memiliki aturan tersendiri.
- Buka **Alat → Pengaturan → Cache** untuk melihat jumlah ringkasan, daftar folder, dan item yang tersimpan, lalu tekan **Bersihkan cache**. Penghapusan berlaku untuk semua profil. Tombol tengah membawa Anda ke **Beranda**. Tombol **Tema** menampilkan pesan *Fitur belum tersedia*.

Cache ini hanya berada di memori. Saat aplikasi tidak lagi terlihat, cache dibersihkan, kecuali selama rotasi dan pemilihan berkas atau folder unggahan di Android. Menghapus cache tidak menghapus data akun, berkas, sesi unggah, atau riwayat. Aktivitas transfer tidak berhenti ketika pengguna meninggalkan layar.

Pratinjau dan pelaksanaan pekerjaan tetap memeriksa Drive secara langsung. Selama unggahan, aplikasi memeriksa konflik melalui pencarian nama di folder tujuan agar tidak perlu mengambil seluruh daftar saudara untuk setiap berkas. Ketika pekerjaan berakhir, cache akun terkait dibersihkan karena sebagian perubahan mungkin sudah diterapkan.
