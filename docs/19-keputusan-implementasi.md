# Keputusan implementasi Backup Center

[Indeks dokumentasi](README.md)

**Status** · Keputusan rancangan oleh agen pengambil keputusan teknis. Dokumen ini memuat pertanyaan dan jawaban lengkap. Setiap bagian mencantumkan dasar keputusan dan cara memeriksanya. Hasil pengujian dan status penerapan dicatat terpisah.

Pemilik proyek mendelegasikan pilihan teknis. Jawaban agen tidak memberikan izin untuk mengakses data pribadi, mengubah hak akses, menerbitkan aplikasi, menyetujui perjanjian, atau melakukan transaksi. Konfirmasi di aplikasi tetap menjadi pilihan orang yang memakainya.

## 1. Memulihkan berkas ke HP

**Pertanyaan agen pelaksana**

> Bagaimana perilaku Pulihkan cerdas, manual, dan pasangan saat ada nama yang sama, perubahan sumber, atau pemulihan terputus?

**Jawaban agen pengambil keputusan**

Di HP baru, pengguna cukup masuk ke akun Drive dan menentukan tujuan di HP. Mode **Cerdas** mengambil isi satu folder Drive dan menyatukannya dengan isi folder lokal yang dipilih. Mode **Manual** menerima pilihan berkas dan folder. Setiap folder pilihan tetap memiliki nama dan lapisan foldernya sendiri. Mode **Pasangan** menggunakan folder Drive sebagai sumber dan folder lokal pasangannya sebagai tujuan, pada profil yang sama. Jika izin menulis belum tersedia, minta pengguna memilih kembali folder yang sama. Untuk tujuan berbeda, gunakan Cerdas atau Manual. Pemulihan tidak mengubah isi Drive.

Misalnya, pengguna memilih folder Drive `Liburan` yang memuat `Pantai/foto.jpg` dan menunjuk `Galeri` di HP. Cerdas menghasilkan `Galeri/Pantai/foto.jpg`. Manual menghasilkan `Galeri/Liburan/Pantai/foto.jpg`. Jika `Liburan` berpasangan dengan `Galeri`, hasil Pasangan sama dengan Cerdas. Pertahankan juga folder kosong.

Tampilkan akun, arah pemulihan, lokasi, jumlah item, kebutuhan ruang dan alasan setiap item dilewati sebelum pengguna menekan **Terapkan**. Gunakan kembali folder yang cocok secara unik. Lewati berkas yang ukuran dan checksum isinya cocok. Tandai konflik jika isinya berbeda, jenisnya berbeda, atau ada beberapa kandidat untuk jalur yang sama. Jangan memilih salah satunya secara otomatis, menimpa, menghapus, atau membuat salinan bernomor. Lewati cabang yang ambigu. Item aman lainnya boleh dipulihkan sesuai pratinjau. Bedakan jumlah yang dipulihkan, yang sudah cocok, dan yang belum dapat dipulihkan.

Periksa kembali sumber dan tujuan sebelum menerapkan rencana. Jika berubah sehingga rencana tidak lagi sama, hentikan pekerjaan dan minta pratinjau baru. Jika perubahan baru terdeteksi saat mengunduh, jangan terbitkan berkas yang gagal diverifikasi. Pertahankan hasil yang telah lolos pemeriksaan.

Sebelum penulisan pertama, simpan catatan terenkripsi per profil yang cukup untuk menemukan kembali sumber, tujuan dan mode. Setelah proses terputus, pengguna meninjau ulang dengan profil yang sama. Baca kembali kedua lokasi, cocokkan hasil yang sudah lengkap, lalu minta konfirmasi atas pekerjaan yang tersisa. Berkas yang terputus dapat diunduh ulang dari awal. Hapus catatan otomatis sesudah semua tindakan yang disetujui berhasil diverifikasi. Penghapusan manual membutuhkan konfirmasi terpisah dan hanya membuang catatan pekerjaan yang sudah berhenti. Berkas di HP dan di Drive tetap ada.

**Dasar keputusan** · Pemilik meminta prioritas pemulihan di HP baru, kebebasan memilih tujuan dan pencegahan duplikasi. Pola tinjau ulang mengikuti [pemulihan unggahan](09-unggahan-dan-cache.md#melanjutkan-setelah-aplikasi-berhenti). Batas akses data mengikuti [aturan proyek](../AGENTS.md#9-kebersihan-kerja--data-pengguna).

**Cara memeriksa** · Ulangi contoh di atas untuk setiap mode. Hentikan setelah berkas pertama selesai, buka lagi dengan profil yang sama dan pastikan hanya sisa yang perlu diunduh. Ubah sumber setelah pratinjau dan pastikan rencana lama ditolak. Ulangi dengan nama yang sama dan isi berbeda. Berkas lama harus tetap utuh.

## 2. Pencadangan terjadwal

**Pertanyaan agen pelaksana**

> Apa yang boleh dilakukan pencadangan terjadwal ketika nama berkas di tujuan sudah ada, pasangan tidak tersedia, atau jaringan berubah saat proses berjalan?

**Jawaban agen pengambil keputusan**

Jadwal hanya boleh bekerja pada pasangan yang secara khusus diaktifkan pengguna. Tampilkan dahulu pratinjau akun, folder lokal, tujuan Drive, cakupan subfolder, aturan jaringan dan batas tindakan otomatis. Minta persetujuan eksplisit untuk menambahkan berkas dan subfolder baru pada pasangan itu di masa mendatang. Tanpa persetujuan tersebut, jangan menulis otomatis. Pekerjaan manual tetap memerlukan pratinjau dan persetujuan masing-masing.

Simpan identitas profil, referensi folder lokal dan ID folder Drive pada jadwal. Periksa ketiganya setiap kali pekerjaan dimulai atau dilanjutkan. Jika akun atau pasangan hilang, berubah, kehilangan izin, mengarah ke folder terlindungi, atau menunjuk akar Drive Saya, hentikan pekerjaan sebelum menulis. Jangan mengambil profil aktif sebagai pengganti, menebak folder berdasarkan nama, membuat ulang tujuan yang hilang, atau beralih ke akar Drive Saya. Setelah pasangan diganti, tampilkan kembali pratinjau aturan dan minta persetujuan baru.

Gunakan subfolder yang sudah ada hanya jika kecocokannya tunggal dan jelas. Lewati berkas yang terbukti sama. Jika nama sudah dipakai tetapi isi berbeda atau belum bisa dipastikan, tahan item itu untuk ditinjau pengguna dan pertahankan kedua sumber. Jangan memperbarui isi lama, mengganti nama, menghapus atau membuat duplikat secara otomatis. Catat konflik agar pengguna mengetahui berkas mana yang belum dicadangkan. Item baru yang tidak bergantung pada konflik dapat diproses sesuai persetujuan awal.

Jalankan satu pekerjaan pada satu waktu. Bila ada pekerjaan lain yang sedang berjalan atau dijeda, biarkan jadwal menunggu. Gabungkan pemicu berulang untuk pasangan yang sama agar tidak terjadi pengiriman ganda. Periksa koneksi internet saat memulai dan sepanjang transfer. Jika pengguna memilih hanya Wi-Fi, hentikan pengiriman ketika Wi-Fi terputus dan jangan meneruskan lewat data seluler. Setelah koneksi yang diizinkan kembali, periksa lagi pasangan serta status pengiriman sebelum melanjutkan. Pengisian daya tidak menjadi syarat. Jika Google menolak permintaan, hentikan pekerjaan dan patuhi waktu tunggu yang tersedia. Jangan menggunakan pemicu jadwal untuk melewati pembatasan.

**Dasar keputusan** · Kebutuhan awal meminta pratinjau dan konfirmasi untuk setiap mutasi Drive. Pemilik kemudian meminta pencadangan otomatis terikat pasangan dan opsi Wi-Fi. Persetujuan khusus terhadap aturan penambahan baru membatasi pengecualian itu pada jadwal yang dipilih. Lihat [aturan pasangan dan pratinjau](../reference/gdrive-dailox/drive/features/README.md), [penanganan penolakan Drive](12-perkakas-dan-kuota.md#jika-google-menolak-permintaan) dan [aturan satu pekerjaan](15-perubahan-0.5.md#pencegahan-duplikasi).

**Cara memeriksa** · Dalam simulasi, ganti profil aktif, hapus atau ganti tujuan pasangan, pilih akar Drive lewat alias dan ID aslinya, lalu putuskan Wi-Fi di tengah transfer. Periksa bahwa tidak ada pengiriman ke profil pengganti, lokasi lain atau jaringan yang dilarang. Ulangi pemicu saat pekerjaan lain dijeda dan pastikan tidak ada dua pekerjaan aktif.

## 3. Arsip ZIP

**Pertanyaan agen pelaksana**

> Apakah Pulihkan perlu mengekstrak arsip ZIP secara otomatis pada tahap ini?

**Jawaban agen pengambil keputusan**

Tidak. Pulihkan mengunduh ZIP sebagai satu berkas dan memeriksa hasilnya seperti berkas biasa. Pratinjau harus menunjukkan bahwa hasilnya tetap berupa arsip. Jangan membuka atau mengekstrak isinya secara otomatis. Pengguna dapat memilih sendiri kapan dan di mana akan mengekstrak ZIP yang sudah tersimpan. Jika kelak tersedia ekstraksi di aplikasi, perlakukan sebagai tindakan terpisah yang memerlukan pilihan tujuan, pemeriksaan jalur setiap entri, perhitungan ruang setelah ekstraksi, pemeriksaan benturan dan persetujuan tersendiri.

**Dasar keputusan** · [Arsip berkala](12-perkakas-dan-kuota.md#arsip-berkala) menghasilkan satu ZIP. Mengekstraknya mengubah jumlah berkas dan kebutuhan ruang di HP. Pemilihan arsip untuk diunduh belum menentukan lokasi yang aman untuk setiap entri.

**Cara memeriksa** · Pulihkan satu ZIP ke folder kosong. Periksa bahwa hanya ZIP yang muncul dan checksum sesuai. Ulangi pemulihan dan pastikan arsip tidak digandakan.

## 4. Berkas tanpa checksum

**Pertanyaan evaluator**

> Jika Drive melaporkan ukuran dan izin unduh suatu berkas tetapi tidak memberi SHA-256 maupun MD5, apakah pratinjau Restore boleh menyetujui unduhan hanya berdasarkan panjang berkas, atau wajib melewati berkas itu supaya verifikasi akhir tidak pernah menyatakan salinan yang mungkin rusak sebagai berhasil?

**Usulan evaluator**

> Usulan saya melewati dengan keterangan khusus.

**Jawaban agen pengambil keputusan**

Lewati berkas yang tidak memiliki checksum Drive yang dapat digunakan dan tampilkan alasan khusus di pratinjau, misalnya “Isi tidak bisa diverifikasi”. Ukuran yang sama belum membuktikan isi yang sama. Gunakan SHA-256 bila tersedia, lalu MD5 bila hanya itu yang tersedia. Jika hasil pemeriksaan tidak cocok, jangan mencoba algoritma lain untuk mengabaikan perbedaan. Jangan mengunduh, menimpa, menandai identik, atau menghitung berkas yang dilewati sebagai berhasil dipulihkan.

**Dasar keputusan** · [Pengujian berkas bernama dan berukuran sama](README.md#tiga-hal-yang-perlu-diperhatikan-saat-memakai-aplikasi) menunjukkan perlunya membedakan isi berkas. Pemeriksaan ini membandingkan data hasil transfer dengan metadata sumber.

**Cara memeriksa** · Gunakan berkas uji dengan ukuran sama dan isi berbeda. Hilangkan kedua checksum dari metadata simulasi. Periksa alasan di pratinjau dan jumlah unduhan. Lalu berikan SHA-256 yang berbeda serta MD5 yang sama dan pastikan verifikasi gagal.

## 5. Tujuan lokal dan berkas sementara

**Pertanyaan auditor**

> Saat pengguna memilih folder tujuan di HP, apakah aman mengizinkan semua penyedia SAF termasuk Google Drive dan penyedia cloud lain, dan bagaimana menangani sisa berkas sementara jika Android mematikan proses tanpa menjalankan pembersihan?

**Usulan auditor**

> Rekomendasi saya membatasi ke penyedia penyimpanan perangkat Android dengan izin baca dan tulis, nama sumber harus aman di sistem berkas lokal, berkas sementara bernama acak harus lolos verifikasi sebelum diterbitkan, dan proses yang hidup hanya menghapus berkas sementara yang benar-benar dibuatnya sendiri. Jangan menyapu berkas asing hanya dari awalan nama, termasuk ketika memulihkan setelah proses mati.

**Jawaban agen pengambil keputusan**

Batasi tujuan ke penyedia penyimpanan lokal Android yang dapat dikenali, dengan izin baca dan tulis yang tetap berlaku. Tolak penyedia cloud dan lokasi yang tidak dapat dipastikan lokal. Periksa setiap nama dan hubungan induk-anak. Unduh ke berkas sementara bernama acak, verifikasi isinya, lalu terbitkan hanya jika nama akhir masih tersedia. Jika verifikasi atau penulisan gagal, hapus hanya berkas sementara yang identitas dan kepemilikannya dapat dibuktikan oleh proses yang membuatnya. Setelah proses mati, jangan menyapu berkas berdasarkan pola nama. Sisa sementara yang tidak dapat dibuktikan asalnya dibiarkan. Beri tahu pengguna tentang kemungkinan sisa berkas dan kebutuhan ruang saat meninjau pemulihan kembali.

**Dasar keputusan** · Tujuannya adalah memulihkan ke HP. Memilih penyedia cloud bisa membuat salinan di layanan lain. Nama berkas saja tidak membuktikan kepemilikan aplikasi. [Aturan kebersihan data](../AGENTS.md#9-kebersihan-kerja--data-pengguna) melarang penghapusan berkas pengguna tanpa permintaan.

**Cara memeriksa** · Coba penyedia cloud, izin baca saja, nama tidak aman dan tujuan yang tiba-tiba terisi sebelum publikasi. Sediakan juga berkas asing dengan pola nama sementara. Pastikan tidak ada penimpaan atau penghapusan berkas asing setelah percobaan ulang.

## 6. Akses dan transfer yang terputus

**Pertanyaan agen pelaksana**

> Bagaimana aplikasi menjaga kredensial dan hasil unduhan jika layanan menolak akses, mengirim sebagian data, atau jaringan terputus?

**Jawaban agen pengambil keputusan**

Sebelum meminta isi berkas, periksa izin unduh yang dinyatakan secara eksplisit oleh Drive, jenis berkas, ukuran, dan ketersediaan checksum. Minta informasi izin unduh hanya saat menyiapkan pemulihan. Gunakan ID berkas yang telah diperiksa untuk menyusun permintaan ke alamat HTTPS tetap milik Drive API. Kirim token akses melalui header otorisasi. Matikan cache sambungan dan jangan ikuti pengalihan. Jangan sertakan token dalam alamat, catatan pemulihan, atau pesan kegagalan.

Jika Google menjawab 401, perbarui otorisasi satu kali untuk permintaan itu. Jika tetap ditolak, hentikan pekerjaan dan minta pengguna menghubungkan akun kembali. Penolakan izin 403 menghentikan pekerjaan. Saat layanan membatasi permintaan, termasuk 429, hentikan pengiriman dan hormati waktu tunggu dari layanan. Jika waktu tunggu hanya perkiraan aplikasi, nyatakan sebagai perkiraan. Simpan batas tunggu terpisah per profil. Jangan mengulang permintaan hanya karena pengguna membuka ulang layar.

Pada permintaan awal, terima hanya respons 200 untuk seluruh berkas. Saat pengguna menjeda, tutup sambungan sebelum menunggu. Jika beberapa byte sudah ditulis ke berkas sementara, minta hanya sisa byte setelah pengguna melanjutkan. Terima respons 206 hanya jika rentang dimulai tepat di posisi tulis berikutnya dan mencakup sisa hingga akhir dengan ukuran total yang benar. Jangan menyambung respons penuh ke data yang sudah ada. Tolak pengodean yang mengubah isi, ukuran yang salah dan respons yang berhenti sebelum jumlah byte yang diharapkan.

Jika jaringan putus saat membaca isi, hentikan percobaan yang gagal. Coba bersihkan berkas sementara milik percobaan itu. Saat jaringan tersedia lagi, periksa ulang metadata sumber dan mulai berkas tersebut dari awal dengan berkas sementara baru. Batasi percobaan ulang saat jaringan terdeteksi terhubung. Apabila masalahnya adalah kesalahan menulis di HP, tampilkan kegagalan penyimpanan tanpa mengulang unduhan sebagai gangguan jaringan. Jika Android menghentikan proses, gunakan alur tinjau ulang pada keputusan pertama.

Baru berikan nama akhir setelah isi yang tersimpan dibaca ulang, ukuran dan checksum cocok, dan nama tujuan masih tersedia. Pertahankan hasil sebelumnya yang sudah terverifikasi. Jika ada kegagalan, catatan pekerjaan yang sudah dimulai tersedia untuk ditinjau ulang. Pengguna tidak perlu mengunduh kembali hasil yang masih identik.

**Dasar keputusan** · [Permintaan Drive](../app/src/main/java/id/azavern/backupcenter/DriveTransport.kt), [pembacaan media](../app/src/main/java/id/azavern/backupcenter/DriveDownload.kt), [batas layanan](../app/src/main/java/id/azavern/backupcenter/ServiceLimit.kt), [pelaksanaan pemulihan](../app/src/main/java/id/azavern/backupcenter/RestoreRun.kt) dan [penyimpanan lokal](../app/src/main/java/id/azavern/backupcenter/RestoreStorage.kt) membedakan penolakan layanan, koneksi terputus, data tidak lengkap dan kegagalan penyimpanan. Masing-masing membutuhkan tindakan yang berbeda.

**Cara memeriksa** · [Uji unduhan dengan koneksi simulasi](../app/src/test/java/id/azavern/backupcenter/DriveDownloadTest.kt) mencakup izin, pengalihan, 401, 403, 429, respons parsial dan rentang yang keliru, jeda, pembatalan, koneksi terputus, serta kegagalan menulis. [Uji batas layanan](../app/src/test/java/id/azavern/backupcenter/ServiceLimitTest.kt) memeriksa pemisahan profil dan waktu tunggu.

## 7. Penanda duplikat dan perlindungan data

**Pertanyaan agen pelaksana**

> Bagaimana membedakan aturan penanda duplikat kustom dari perlindungan data yang tidak boleh dimatikan, dan apa rekomendasi masing-masing operasi?

**Jawaban agen pengambil keputusan**

Sediakan **Rekomendasi** sebagai bawaan dan **Kustom** untuk mengubah cara mencari kemungkinan duplikat pada fitur yang sedang dipakai. Bedakan tiga hasil di pratinjau.

- **Mungkin duplikat** berarti kriteria pengguna cocok. Pengguna bisa memeriksa kedua lokasi dan memilih apakah item itu perlu dikeluarkan dari rencana. Jika dikeluarkan, hitung sebagai dilewati atas pilihan pengguna.
- **Isi sama** berarti ukuran dan checksum yang dapat dibandingkan cocok. Jika berkas juga sudah berada di jalur yang diminta dan identitasnya sesuai, tidak perlu membuat salinan baru.
- **Konflik** berarti jalur yang dibutuhkan sudah dipakai oleh item lain, isi berbeda atau belum bisa dibuktikan sama, atau ada lebih dari satu kecocokan untuk tujuan tersebut. Tahan tindakan yang berisiko. Tampilkan penyebabnya dan minta pengguna memeriksa pilihan atau tujuan.

Dalam mode Kustom, tampilkan hanya kriteria yang relevan untuk operasi itu, misalnya nama lengkap, ukuran dalam byte, tanggal perubahan terakhir atau checksum isi. Padukan kriteria dengan aturan **semua yang dipilih harus cocok**. Jangan menerima pilihan kosong. Jika salah satu nilai tidak tersedia, jelaskan bahwa perbandingan itu belum bisa dilakukan. Dua nilai yang sama-sama kosong tidak membuktikan kecocokan. Untuk tanggal, bandingkan hari kalender pada zona waktu yang sama selama pratinjau dan penerapan. Waktu pengunggahan bisa berbeda dari waktu perubahan lokal. Karena itu, tanggal saja hanya membantu menyaring kandidat.

Batasi pencarian ke pasangan sumber dan folder tujuan yang sedang diperiksa. Nama yang sama di subfolder berlainan tetap bisa sah. Jika pengguna tidak memilih nama sebagai kriteria, berkas bernama lain dengan isi yang sama dapat muncul sebagai kandidat. Jangan diam-diam menghilangkan jalur yang sengaja dipilih pengguna. Sebagai contoh, `Potret.jpg` dan `Sampul.jpg` mungkin menggunakan gambar yang sama untuk dua kebutuhan berbeda.

| Operasi | Rekomendasi dan batas tindakan |
| --- | --- |
| Unggah | Cocokkan folder tujuan, nama lengkap dan ukuran. Periksa checksum sebelum menerima berkas yang sudah ada. Pertahankan satu ID pengiriman untuk setiap sumber agar percobaan ulang tidak membuat salinan baru. |
| Pulihkan | Cocokkan jalur relatif dan jenis item. Periksa ukuran dan checksum isi berkas lokal. Gunakan kembali folder yang cocok secara tunggal. Nama yang dapat merujuk ke dokumen lokal yang sama harus diperlakukan sebagai benturan. |
| Sinkronisasi | Bandingkan jalur dalam pasangan dan isi berkas. Untuk usulan pergantian nama, gunakan catatan ID sebelumnya dan kecocokan isi yang tunggal. Jika beberapa berkas cocok, jangan memilih secara otomatis. Minta persetujuan sebelum mengganti nama. |
| Pencadangan terjadwal | Ikuti pasangan dan aturan yang disetujui pada keputusan kedua. Hanya kirim tambahan baru yang aman. Tahan benturan untuk diperiksa pengguna. Kriteria kustom tidak memberikan izin memperbarui cadangan lama. |
| Salin folder | Cocokkan folder tujuan, nama, jenis, ukuran dan checksum yang sudah dikembalikan Drive. Periksa pula penanda asal salinan bila ada. ID asal yang sama tidak menjamin isi salinan masih sama. Jika salinan terdahulu berganti nama, jangan membuat salinan kedua secara otomatis. Jika checksum tidak bisa dibandingkan, jelaskan keterbatasannya. Hindari mengunduh isi hanya untuk membandingkan dua berkas Drive. |
| Ganti nama | Periksa ID item, folder induk serta nama akhir terhadap nama yang sudah ada dan semua nama yang dipesan dalam rencana. Dua berkas dengan isi sama tetap dapat memiliki nama sah yang berbeda. |
| Rapikan berkas | Periksa ID asal, folder tujuan dan nama akhir sesudah pola penamaan diterapkan. Tandai benturan antartindakan dalam pratinjau. Jangan memindahkan dua item ke nama akhir yang sama. |
| Arsip berkala | Periksa keunikan jalur entri di dalam ZIP dan nama ZIP di folder periode. Berkas identik di dua jalur berbeda perlu tetap berada di kedua jalur agar struktur cadangan utuh. |

Pemeriksaan keamanan selalu berlaku, termasuk saat seluruh kriteria yang menyangkut nama atau isi tidak dipilih. Periksa profil, izin, identitas sumber dan tujuan, batas folder, jenis item, nama yang aman, tujuan yang dipesan dalam pekerjaan, serta perubahan sejak pratinjau. Jangan mengandalkan cache penjelajahan sebagai bukti saat menulis. Gunakan SHA-256 bila tersedia pada kedua sisi dan MD5 hanya bila itulah checksum bersama yang tersedia. Jangan mengabaikan perbedaan checksum dengan mencoba algoritma yang lebih lemah. Ketika memverifikasi transfer, periksa juga bahwa hasilnya berada di tujuan yang benar. Mengubah kriteria setelah pratinjau memerlukan rencana baru. Tidak ada kombinasi sakelar yang mengizinkan penimpaan, penghapusan, atau penandaan sukses tanpa pemeriksaan.

**Dasar keputusan** · Pemilik meminta pilihan rekomendasi dan kriteria kustom per fitur. [Pemeriksaan duplikasi sebelumnya](15-perubahan-0.5.md#pencegahan-duplikasi), [rencana unggahan](../app/src/main/java/id/azavern/backupcenter/LocalPlan.kt), [catatan pengiriman](../app/src/main/java/id/azavern/backupcenter/UploadJournal.kt), [penyalinan](../app/src/main/java/id/azavern/backupcenter/Clone.kt) dan [rencana pemulihan](../app/src/main/java/id/azavern/backupcenter/RestorePlanner.kt) menunjukkan pentingnya memisahkan kesamaan isi dari identitas dan lokasi item.

**Cara memeriksa** · Coba nama sama dengan isi berbeda tetapi ukuran identik, isi sama dengan nama berbeda, metadata tanggal kosong, dua jalur berbeda untuk satu isi, salinan yang diubah setelah dibuat, serta dua usulan nama akhir yang bertabrakan. Ulangi dengan hanya satu kriteria aktif. Periksa alasan setiap item dilewati dan pastikan jumlah yang berhasil tidak mencakup kandidat yang belum diverifikasi.

## 8. Batas pekerjaan paralel dan penolakan layanan

**Pertanyaan agen pelaksana**

> Bagaimana menjalankan hingga 16 berkas sekaligus tanpa jeda buatan dan tetap berhenti saat layanan membatasi permintaan?

**Jawaban agen pengambil keputusan**

Gunakan satu giliran pekerjaan untuk seluruh aplikasi, termasuk saat pengguna berganti profil. Dalam pekerjaan tersebut, pengguna dapat membatasi jumlah berkas aktif dari 2 sampai 16. Aktifkan pilihan paralel jika ada sedikitnya 16 berkas yang memenuhi syarat. Hitung berkas yang benar-benar bisa diproses, tanpa menghitung folder atau tindakan yang sudah dilewati. Matikan mode paralel untuk menjalankan satu berkas setiap saat.

Angka pilihan menyatakan **jumlah berkas yang dapat diproses bersamaan**. Contohnya, jika pengguna memilih 4, mulai hingga empat berkas yang siap. Begitu satu selesai, ambil berkas berikutnya tanpa menunggu tiga lainnya. Setiap berkas dapat membutuhkan beberapa permintaan untuk memeriksa lokasi, membaca metadata, menulis, dan memverifikasi hasil. Jumlah berkas aktif tidak menjamin jumlah berkas selesai per detik, jumlah permintaan per detik, atau bebas pembatasan oleh Drive.

Untuk Unggah, berkas berukuran sampai dengan **5.000.000 byte** per berkas dapat memakai pengiriman multipart paralel. Berkas yang lebih besar tetap memakai unggahan yang dapat dilanjutkan per bagian. Mode normal tetap tersedia. Pertahankan cara kirim, ID yang sudah dipesan dan sesi pekerjaan lama saat melanjutkannya. Perubahan ambang ukuran tidak boleh mengubah berkas yang sudah memiliki sesi aktif menjadi unggahan baru.

Alirkan isi melalui penyangga berukuran tetap per pekerja dan hitung checksum dari byte yang benar-benar dikirim. Menampung 16 berkas berukuran 5 MB sekaligus akan membutuhkan 80 MB hanya untuk isi berkas. Jika memori atau jumlah item independen terbatas, gunakan lebih sedikit pekerja. Jangan menggandakan batas untuk setiap subfolder.

Untuk Ganti nama, Salin folder dan Rapikan berkas, jalankan hanya tindakan yang tidak saling bergantung secara bersamaan. Tetapkan urutan angka dan nama tujuan pada pratinjau. Buat folder induk satu kali sebelum memproses anaknya. Selesaikan perubahan anak sebelum mengganti nama induk. Perubahan metadata di Drive tidak perlu memuat isi berkas ke HP sehingga batas ukuran multipart tidak relevan pada operasi itu. Pertahankan urutan untuk langkah lain yang berbagi satu keluaran, seperti menulis entri ke satu ZIP, atau yang harus menunggu konfirmasi konflik.

Hapus jeda tetap di antara berkas, termasuk jeda 300 milidetik pada pergantian nama dan perapian, serta penundaan untuk meratakan waktu mulai setiap pengiriman normal. Tetap tunggu saat pengguna menjeda, jalur tujuan belum siap, jaringan tidak tersedia, atau layanan mewajibkan waktu tunggu. Pemeriksaan keamanan sebelum menulis dan sesudah menerima hasil tetap berjalan.

Saat pekerja pertama menerima penolakan seperti 429 atau 403 karena pembatasan, catat kegagalan itu untuk seluruh kelompok dan segera hentikan pemberian tugas baru. Periksa status bersama sebelum permintaan berikutnya, termasuk saat hendak memperbarui token atau mengirim data setelah membaca metadata. Jangan mengulang permintaan yang dibatasi atau berpindah profil untuk menghindari batas. Permintaan yang sudah mencapai Drive mungkin tetap selesai. Tunggu pekerja aktif berhenti sebelum melepaskan giliran pekerjaan. Cocokkan hasil yang sudah diterima dan simpan catatan pekerjaan yang belum selesai.

Tampilkan waktu tunggu dari layanan bila tersedia dan beri label **perkiraan** untuk waktu yang dihitung aplikasi. Bedakan penolakan layanan dari gangguan tanpa respons jaringan. Pada gangguan koneksi, batasi percobaan ulang dan periksa dahulu apakah kiriman sebelumnya sudah diterima. Saat melanjutkan, tinjau lagi sumber serta hasil tujuan agar pekerjaan yang sudah berhasil tidak diulang.

**Dasar keputusan** · Permintaan terbaru menaikkan batas menjadi 16 berkas serentak dan 5 MB per unggahan kecil. [Panduan lama](12-perkakas-dan-kuota.md#mengapa-ada-dua-angka-untuk-paralel) mencatat pengaturan berdasarkan waktu mulai di versi terdahulu. [Kebijakan paralel](../app/src/main/java/id/azavern/backupcenter/ParallelPolicy.kt), [antrean unggahan](../app/src/main/java/id/azavern/backupcenter/SmallUploadQueue.kt), [pelaksanaan perkakas](../app/src/main/java/id/azavern/backupcenter/ToolRun.kt) dan [pembatasan layanan](../app/src/main/java/id/azavern/backupcenter/ServiceLimit.kt) menjadi titik pemeriksaan untuk perubahan ini.

**Cara memeriksa** · Simulasikan 15, 16 dan 17 berkas dengan pilihan 2, 4 serta 16 pekerja. Uji ukuran 4.999.999, 5.000.000 dan 5.000.001 byte. Pastikan satu pekerja yang selesai segera diganti jika ada pekerjaan independen. Sisipkan penolakan 429 ketika pekerja lain berada di antara pemeriksaan metadata dan pengiriman. Pastikan tidak ada pengiriman baru setelah penolakan diketahui. Uji pula pembatalan, respons hilang setelah pengiriman berhasil, sesi lama yang belum selesai dan pergantian profil saat dijeda.

## 9. Nama kembar di sumber Salin folder

**Pertanyaan agen pelaksana**

> Bagaimana Cloner harus menangani beberapa berkas dengan nama yang sama di sumber, termasuk berkas dengan isi berbeda, tanpa membuat hasil ganda ketika pekerjaan diulang?

**Jawaban agen pelaksana**

Sebelum membuka pratinjau, tampilkan kelompok nama kembar dan minta pengguna memilih **Sertakan semua berkas** atau **Kecualikan berkas tambahan**. Dengan Sertakan, satu berkas mempertahankan nama awal. Tambahkan nomor dalam kurung sebelum ekstensi untuk berkas tambahan, sambil mencari nama yang belum dipakai. Jika nama itu sudah dipakai oleh salinan yang tercatat, pertahankan sumbernya. Jika belum, ID Drive menentukan pilihan secara konsisten. Dengan Kecualikan, satu berkas dipertahankan berdasarkan urutan ID dan sisanya tampil sebagai dilewati. Saat satu folder berbagi nama dengan berkas, utamakan nama folder. Dua folder senama tetap memerlukan penyelesaian terlebih dahulu.

Tampilkan nama sumber dan tujuan atau alasan berkas dilewati di pratinjau. Bila ada salinan yang sudah dibuat, cocokkan asal salinan dan metadata isi yang tersedia. Tahan hasil yang tidak sesuai. Bila checksum tidak bisa dibandingkan, tandai keterbatasannya. Saat menjumpai hasil yang sudah diverifikasi, pakai hasil itu kembali. Izin serta data akun dan pilihan pengguna tetap ditinjau sebelum penerapan.

## 10. Ganti bagian nama dengan urutan

**Pertanyaan evaluator**

> Bagaimana Renamer mengganti bagian nama yang cocok dengan nomor urut, termasuk berkas bernama sama di Drive, tanpa mengaburkan apa yang akan berubah?

**Jawaban evaluator**

Tambahkan pilihan Ganti teks cocok di dalam Pola. Pengguna dapat memilih akhir, awal, atau semua kemunculan teks literal pada nama. Pencarian berkas dilakukan pada bagian nama sebelum ekstensi. Pilihan akhir adalah bawaan untuk alur seperti mengganti `-0`. Pada angka mulai 1 dan panjang 2, dua berkas `Episode-0.mp4` memperoleh `Episode01.mp4` dan `Episode02.mp4`. Isi label `-` untuk hasil `Episode-01.mp4` dan `Episode-02.mp4`. Item yang tidak cocok atau berada di luar cakupan tidak memakai nomor. Urutan mengikuti nama secara alami dan ID Drive memecahkan urutan saat nama sama. Urutan berlanjut ke subfolder jika diaktifkan. Tampilkan contoh di editor dan hasil yang sebenarnya di pratinjau. Bila nama hasil bertabrakan, hentikan sebelum penerapan. Sebelum menyetujui perubahan rancangan berikutnya, uji dengan contoh pekerjaan pengguna, jelaskan keputusan teknis yang diambil, dan catat keterbatasannya.

## 11. Pintasan folder

**Pertanyaan pengguna**

> Terakhir, folder pintasan tolong bikin supaya terjangkau, saat ini kek placeholder doank. Sengaja kubuat pintasan karena folder aslinya jauh di dalam sub-folder bersarang, wasting time untuk ditelusuri, di situlah gunanya pintasan. Ehh, malah ngga bisa dipencet.

**Jawaban auditor**

Ketuk baris Pintasan folder untuk langsung masuk ke folder Drive aslinya. Tombol kembali membuka folder tempat pintasan berada. Aplikasi memeriksa bahwa tujuan masih berupa folder yang bisa diakses oleh akun aktif dan mencegah jalur berputar. Pada pemilih, folder biasa yang dibuka lewat pintasan diperlakukan sesuai ID aslinya setelah pemeriksaan ulang. Jika akses memakai kunci tautan, rute ini tersedia untuk penelusuran. Gunakan Tautan sumber atau Tautan tujuan di Salin folder jika perlu menggunakan folder yang aksesnya bergantung pada kunci. Pintasan berkas menampilkan petunjuk membuka berkas lewat Google Drive.
