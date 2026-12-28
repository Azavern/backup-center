# DESIGN.md — Aturan Desain Aplikasi Android

> Aturan desain umum yang dapat dipakai ulang di proyek Android mana pun. Nilai spesifik proyek (ukuran tertentu, posisi tombol tertentu, daftar layar) tidak ada di sini; bila ada angka, ia berupa prinsip atau rentang umum.

## Daftar Isi

1. Fondasi
2. Tema
3. Warna
4. Tipografi
5. Bentuk, Elevasi & Jarak
6. Tata Letak & Komponen
7. Gerak
8. Responsivitas Orientasi & Ukuran Layar
9. Aksesibilitas Dasar
10. Checklist Desain
11. Catatan & Pertanyaan Terbuka

---

## 1. Fondasi

- **Material Design 3 (M3)** adalah basis: peran warna (*color roles*), elevasi halus, sudut membulat konsisten, dan komponen M3 sebagai titik awal sebelum membuat komponen kustom.
- **Dark-first**: tema gelap dirancang **lebih dulu**; tema terang menyesuaikan dari sana — bukan sebaliknya. Setiap komponen harus diperiksa di gelap terlebih dahulu.
- **Keterbacaan di atas dekorasi.** Elemen yang tidak membawa informasi atau fungsi dibuang. Minimalis tetapi informatif.
- **Konsistensi di atas kreativitas lokal.** Pola yang sama untuk kebutuhan yang sama di seluruh aplikasi.
- Keadaan non-ideal (memuat, kosong, error, tanpa izin) adalah bagian dari desain sejak awal, bukan sisa pikiran (lihat §6.8).

## 2. Tema

- Mode tema yang didukung: **Sistem**, **Terang**, **Gelap**, **AMOLED**.
  - *Sistem* mengikuti pengaturan perangkat.
  - *AMOLED* adalah tema gelap dengan **latar dan permukaan utama hitam murni (#000000)** untuk menghemat daya layar OLED dan memberi kontras maksimal; tingkatan permukaan lain tetap dibedakan dengan elevasi tonal yang sangat halus agar hierarki terbaca.
- **Warna aksen dapat diganti pengguna**: pilihan preset (*swatches*) dan input HEX kustom.
- **Dynamic color** dari sistem ditawarkan pada perangkat yang mendukung; pada perangkat yang tidak mendukung, opsinya **disembunyikan**, bukan ditampilkan nonaktif tanpa penjelasan.
- Tema diterapkan **instan** (tanpa memulai ulang layar/aplikasi) dan **konsisten** di semua layar.
- Perubahan tema tidak boleh mengubah tata letak, hanya warna.

## 3. Warna

- **Tidak ada warna yang di-hardcode di komponen.** Semua warna berasal dari peran warna tema (`primary`, `onPrimary`, `surface`, `onSurface`, `surfaceVariant`, `outline`, `error`, dst.). Pengecualian yang sah hanya untuk warna fungsional di atas konten yang tidak terkendali (lihat §6.6) dan harus diberi nama sebagai token.
- Warna aksen dipakai hemat dan bermakna: elemen aktif, progres, fokus, dan aksi utama. Jangan memakai aksen untuk dekorasi.
- Hierarki teks lewat peran warna (teks utama vs sekunder/*subdued*), bukan lewat warna acak.
- Teks dan ikon penting harus memenuhi kontras (lihat §9) di **semua** mode tema dan semua warna aksen yang mungkin dipilih pengguna; bila warna pilihan pengguna merusak kontras, komponen harus menurunkan ke warna "on" yang aman.
- Warna semantik (error, peringatan, sukses) memakai peran yang konsisten dan tidak bergantung warna saja — sertakan ikon/teks.

## 4. Tipografi

- Gunakan **type scale M3** (display, headline, title, body, label) secara berhierarki; jangan membuat ukuran ad-hoc di luar skala kecuali untuk elemen yang memang dapat diatur pengguna.
- Satu peran tipografi per fungsi: judul layar, judul item, teks isi, label metadata, label tombol.
- **Keterbacaan lebih penting daripada gaya**: bobot dan ukuran dipilih untuk keterbacaan di jarak pandang normal; jangan menurunkan ukuran teks informatif di bawah rentang label M3 (sekitar 11–12sp).
- **Perilaku teks panjang** ditetapkan per konteks, sebagai prinsip:
  - Judul item di daftar: batasi 1–2 baris, **ellipsis** di akhir.
  - Teks yang harus terbaca penuh tetapi ruangnya sempit: **marquee** (teks berjalan) hanya bila dipilih eksplisit atau pada satu baris, tidak berjalan di banyak item sekaligus.
  - Jangan memotong tengah teks atau mengecilkan font otomatis sampai tidak terbaca.
- Hormati pengaturan ukuran font sistem; tata letak tidak boleh rusak pada skala font besar.

## 5. Bentuk, Elevasi & Jarak

- **Sudut membulat konsisten** memakai skala bentuk M3 (kecil ≈ 4–8dp, sedang ≈ 12dp, besar ≈ 16–28dp). Elemen sejenis memakai radius yang sama di seluruh aplikasi.
- **Elevasi halus**: bedakan permukaan dengan warna tonal lebih dulu, bayangan sebagai pelengkap tipis. Hindari bayangan tebal.
- Jarak memakai **grid 4dp / 8dp**; margin layar dan jarak antar item seragam di seluruh layar sejenis.
- Padding dalam komponen seragam; jangan ada komponen yang "menempel" ke tepi layar tanpa alasan yang jelas (kecuali konten imersif).
- Hormati area aman (*safe area*): *notch*/*cutout*, bilah navigasi sistem, dan *gesture navigation* — elemen interaktif tidak boleh tertutup atau berada di zona gestur sistem.

## 6. Tata Letak & Komponen Generik

### 6.1 Daftar (list) dan kisi (grid) untuk koleksi media
- **List** untuk koleksi yang kaya metadata dan perlu dipindai cepat (nama panjang, durasi, ukuran, asal). **Grid** untuk koleksi yang lebih visual atau berupa wadah (mis. folder, album), dengan jumlah kolom yang tetap dan terbaca (umumnya 2–3 di ponsel portrait, bertambah mengikuti lebar layar).
- Item list: thumbnail di kiri, blok teks di tengah, aksi sekunder (menu) di kanan. Tinggi item konsisten dan target sentuh ≥ batas minimum (§9).
- Gulir harus mulus: thumbnail dimuat malas dan di-*cache*; item ringan; *placeholder* tampil sebelum gambar siap.

### 6.2 Kartu (card)
- Kartu mengelompokkan satu entitas dengan aksi utama = ketuk seluruh kartu. Gunakan bentuk dan elevasi tonal M3; jangan menumpuk kartu di dalam kartu.
- Efek **ripple** pada semua elemen yang dapat diketuk.

### 6.3 Chip metadata
- Chip dipakai untuk metadata ringkas yang bersifat informatif (asal, kategori, status) dengan ikon kecil + label singkat; gaya *tonal* agar tidak menyaingi aksi utama. Chip informatif tidak diberi tampilan seolah tombol kecuali memang interaktif.

### 6.4 Lencana (badge) informasi di atas thumbnail
- Informasi seperti durasi diletakkan sebagai lencana pada sudut thumbnail (umumnya kanan bawah): latar gelap semi-transparan (± 60–80% opak), teks putih kecil, sudut membulat kecil, padding ringkas. Kontras teks lencana harus terpenuhi pada thumbnail terang maupun gelap.
- Lencana penanda sumber/kategori pada ikon wadah diletakkan di sudut dan tidak menutupi informasi utama.

### 6.5 Bottom navigation
- Untuk navigasi utama dengan **3–5 tujuan** setara. Setiap tujuan: ikon + label singkat.
- Status terpilih ditandai dengan **ikon terisi + warna aksen**; tidak terpilih memakai **ikon garis/*outline* + warna sekunder**. Tidak ada tujuan yang ketiga-nya disembunyikan di balik menu bila masih ≤ 5.
- Perpindahan antar tujuan mempertahankan posisi gulir dan state masing-masing tujuan.

### 6.6 Overlay kontrol untuk konten imersif
- Konten imersif (video, foto layar penuh, pemutar media) tampil **tanpa bilah sistem**, dan kontrol berupa **overlay transparan** di atas konten.
- Overlay muncul/hilang dengan **fade**; hilang otomatis setelah beberapa detik tanpa interaksi (kisaran 2–5 detik) bila konten sedang aktif, dan **tetap tampil** bila konten sedang dijeda.
- Kontras kontrol di atas konten yang tak terkendali dijaga dengan *scrim* gradien gelap tipis di tepi atas/bawah atau latar semi-transparan pada kontrol.
- Kontrol yang paling sering dipakai harus berada di zona yang terjangkau ibu jari pada orientasi mana pun.
- Mode penguncian kontrol (bila ada) harus punya satu jalan keluar yang selalu jelas dan terjangkau.

### 6.7 Placeholder shimmer saat memuat
- Keadaan memuat memakai **placeholder shimmer** yang menyerupai bentuk konten akhir (jumlah dan proporsi mirip), bukan spinner layar penuh, agar tidak ada lompatan tata letak ketika data tiba.
- Shimmer berhenti segera ketika data siap; tidak ada shimmer tanpa batas waktu — bila memuat gagal, beralih ke keadaan error.

### 6.8 Keadaan kosong, error, dan tanpa izin — **selalu dirancang**
Setiap layar yang menampilkan data wajib memiliki desain untuk:
- **Memuat** — shimmer (lihat §6.7).
- **Kosong** — ilustrasi/ikon sederhana, judul singkat, satu kalimat penjelasan, dan aksi bila ada langkah berikutnya yang berguna.
- **Error** — pesan yang menyebut apa yang gagal dengan bahasa awam, dan aksi pemulihan (coba lagi / kembali).
- **Tanpa izin** — layar khusus yang menjelaskan **mengapa** izin dibutuhkan dan menyediakan tombol aksi yang jelas untuk memberi/mengatur izin.
Layar tidak boleh tampil kosong tanpa penjelasan, dan tidak boleh crash pada keadaan-keadaan ini.

### 6.9 Pratinjau langsung untuk pengaturan tampilan
- Pengaturan yang memengaruhi tampilan (tema, gaya teks, susunan tombol) menyertakan **pratinjau langsung** yang bereaksi seketika pada setiap perubahan.
- Kontrol penyesuaian memakai komponen standar: slider untuk rentang kontinu (dengan nilai terbaca), *segmented button* untuk pilihan eksklusif sedikit (2–4), switch/toggle untuk boolean, checklist untuk pilihan jamak.

## 7. Gerak

- Transisi keadaan **konsisten**: *fade* untuk muncul/hilang, *crossfade* untuk pergantian konten pada tempat yang sama, animasi perubahan ukuran untuk elemen yang memuai/menyusut.
- Durasi **singkat dan seragam** (kisaran 150–300 ms untuk transisi kecil; tidak lebih dari ±400 ms untuk transisi besar). Gunakan kurva *easing* standar M3 secara konsisten.
- **Animasi tidak boleh menghalangi interaksi**: elemen tetap bisa diketuk selama transisi, tidak ada animasi yang harus ditunggu selesai, dan input pengguna tidak ditelan.
- Umpan balik gestur bersifat sesaat dan ringan (indikator yang muncul lalu menghilang sendiri).
- Hormati pengaturan sistem untuk mengurangi animasi; tanpa gerak, informasi tetap tersampaikan.
- Hindari gerak dekoratif yang berulang tanpa henti.

## 8. Responsivitas Orientasi & Ukuran Layar

- **Rancang portrait dan landscape sejak awal**, bersama-sama. Dilarang merancang satu orientasi lalu "menyesuaikan" belakangan.
- Untuk setiap layar, tentukan perilaku di kedua orientasi: apa yang berpindah, yang tetap, dan yang disesuaikan. Perubahan orientasi tidak boleh mengubah **makna** atau **urutan prioritas** informasi.
- **Konten berasio lebar di layar portrait**: tampilkan dengan rasio aslinya (*letterbox*) pada lebar penuh, bukan dipotong atau diregangkan; ruang kosong dibiarkan polos/hitam, dan kontrol tetap terjangkau.
- **Konten berasio tinggi di layar landscape**: tampilkan utuh dengan *pillarbox* atau penuh sesuai pilihan pengguna, tidak memotong tanpa sepengetahuan.
- Gunakan tata letak adaptif berdasarkan kelas ukuran jendela (compact / medium / expanded), bukan asumsi satu ukuran perangkat. Jumlah kolom grid dan lebar maksimum konten menyesuaikan.
- Kontrol, teks, dan target sentuh tidak boleh bertabrakan dengan area tidak aman pada orientasi mana pun (notch di sisi saat landscape, bilah gestur sistem di bawah).
- Perubahan orientasi tidak memicu animasi yang mengganggu atau hilangnya konteks (posisi gulir, seleksi, input).

## 9. Aksesibilitas Dasar

- **Target sentuh minimum 48×48dp** untuk semua kontrol interaktif (boleh dengan area sentuh lebih besar dari ikon visualnya); jarak antar target cukup agar tidak salah ketuk.
- **Kontras**: teks biasa ≥ 4,5:1 terhadap latarnya; teks besar dan ikon fungsional ≥ 3:1. Periksa di semua mode tema, termasuk AMOLED dan di atas konten gambar/video.
- **Label ikon**: setiap ikon yang berfungsi sebagai kontrol memiliki `contentDescription` yang bermakna untuk *screen reader* (menyebut aksi, bukan bentuk ikon; menyebut status bila berubah, mis. "kunci aktif"). Ikon murni dekoratif ditandai agar diabaikan.
- Jangan mengandalkan **warna saja** untuk menyampaikan status; sertakan ikon, teks, atau bentuk.
- Urutan fokus dan navigasi *keyboard/TalkBack* logis; kontrol yang muncul sebagai overlay dapat dijangkau dan diumumkan.
- Teks mengikuti skala font sistem dan tata letak bertahan pada skala besar.
- Indikator keadaan sesaat (mis. perubahan mode) juga diumumkan secara aksesibel, bukan hanya visual.

## 10. Checklist Desain

- [ ] Desain gelap selesai lebih dulu, terang dan AMOLED diperiksa.
- [ ] Tidak ada warna/ukuran di-hardcode; semuanya peran tema/token.
- [ ] Type scale M3 dipakai; teks panjang punya aturan ellipsis/marquee.
- [ ] Keadaan memuat/kosong/error/tanpa izin dirancang untuk setiap layar data.
- [ ] Portrait dan landscape dirancang bersama; letterbox/pillarbox diatur.
- [ ] Target sentuh ≥ 48dp; kontras terpenuhi; label ikon lengkap.
- [ ] Animasi konsisten, singkat, tidak menghalangi interaksi.
- [ ] Penegakan di kode (tanpa hardcode, tanpa logika di UI) mengikuti AGENTS.md bila tersedia.

## 11. Catatan & Pertanyaan Terbuka

Tidak ada item khusus proyek — file ini sengaja memuat prinsip, bukan keputusan proyek. Angka berupa rentang adalah titik awal; nilai final per proyek ditetapkan di dokumen spesifikasi visual proyek yang bersangkutan.
