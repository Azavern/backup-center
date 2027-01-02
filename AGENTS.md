# AGENTS.md — Aturan Kerja AI Coding Agent (Android App Development)

> Aturan umum yang dapat dipakai ulang di proyek Android mana pun. Keputusan khusus proyek (fitur, layar, nama package, nilai konfigurasi, versi dependency) **tidak** ada di sini — semuanya ada di dokumen proyek.

## Daftar Isi

1. Cara Memakai File Ini
2. Prinsip Kerja Agent
3. Arsitektur Generik
4. Standar Bahasa & UI Framework
5. Kebijakan Versi Dependency
6. Keamanan Resource & Lifecycle
7. Perizinan Berbasis Level API
8. Prinsip Orientasi Layar
9. Kebersihan Kerja & Data Pengguna
10. Pelaporan & Definition of Done Generik
11. Catatan & Pertanyaan Terbuka

---

## 1. Cara Memakai File Ini

- File ini mengatur **cara bekerja**, bukan **apa yang dibangun**. Apa yang dibangun ditentukan dokumen proyek (dokumen kebutuhan produk/PRD, blueprint teknis, dan dokumen turunan lain bila ada).
- Urutan sumber kebenaran: (1) dokumen kebutuhan produk → (2) blueprint/dokumen teknis proyek → (3) file ini untuk hal yang tidak diatur dua dokumen sebelumnya.
- Bila dua sumber bertentangan, **ikuti sumber yang urutannya lebih tinggi dan laporkan pertentangannya** kepada pemilik proyek. Jangan memutuskan sendiri secara diam-diam.
- Bila ada celah atau ambiguitas yang memengaruhi perilaku produk, jangan mengarang. Catat sebagai pertanyaan terbuka dan lanjutkan dengan bagian lain yang tidak terdampak.
- Aturan desain visual ada di dokumen desain terpisah (lihat DESIGN.md, bila tersedia); file ini hanya menyentuh sisi kode-nya.

## 2. Prinsip Kerja Agent

### 2.1 Baca dulu, tulis kemudian
- Selalu gunakan path relatif dari root repo untuk membaca atau menulis file di dalam repo. Jangan pernah memakai atau menyebut path absolut file repo, termasuk dalam perintah, log, chat, dan dokumen. Saring keluaran alat yang dapat mencetak path absolut sebelum menampilkannya atau menyimpannya sebagai log.
- Path absolut hanya boleh dipakai jika akses ke sesuatu di luar repo memang memerlukannya. Dalam laporan cukup sebut nama atau lokasi umumnya. Satu-satunya pengecualian dalam laporan ialah target tautan yang bisa diklik bila diperlukan agar pengguna mudah membuka file. Gunakan nama file atau path relatif sebagai teks tautan.
- Baca **seluruh** dokumen proyek yang relevan sebelum menulis satu baris kode pertama, lalu baca ulang bagian yang berkaitan setiap kali memulai tahap baru.
- Uji usulan desain terhadap contoh pekerjaan nyata. Jika rancangan menghambat tujuan pengguna atau membuat hasil sulit diperiksa, jelaskan temuannya, lalu pilih perilaku yang lebih cocok dalam ruang lingkup yang didelegasikan. Simpan pertanyaan dan jawaban lengkap untuk keputusan yang memengaruhi perilaku.
- Pahami keputusan yang **terkunci** (platform, rentang versi OS, perilaku inti, batasan scope). Keputusan terkunci tidak boleh diubah oleh agent.
- Periksa struktur proyek yang sudah ada sebelum membuat file baru. Jangan membuat duplikat file, class, atau konstanta yang sudah ada.

### 2.2 Bertahap per milestone/fase
- Kerjakan satu milestone/fase pada satu waktu, mengikuti urutan yang ditetapkan dokumen proyek.
- Setiap milestone memiliki **Definition of Done (DoD)**. Milestone dianggap selesai hanya bila **seluruh** butir DoD terpenuhi — bukan "sebagian besar".
- **Dilarang melompati** tahap yang belum selesai, termasuk mengerjakan "sedikit" fitur tahap berikutnya "sekalian". Bila fitur tahap berikutnya dibutuhkan sebagai prasyarat, buat versi minimal yang disebut jelas oleh dokumen proyek, bukan versi penuh.
- Jangan menambah fitur, layar, opsi, atau pengaturan yang tidak diminta dokumen proyek.

### 2.3 Verifikasi build setiap tahap
- Jalankan `./gradlew assembleDebug` di akhir **setiap** tahap dan setelah setiap perubahan konfigurasi build/dependency. Build harus hijau sebelum tahap dinyatakan selesai.
- Bila build gagal: perbaiki akar masalah. Jangan menonaktifkan lint/test, menurunkan target secara diam-diam, atau menyembunyikan error untuk "meloloskan" build.
- Bila proyek memiliki test atau lint, jalankan juga sesuai instruksi dokumen proyek.
- Bedakan dengan jujur antara **"build berhasil"** dan **"perilaku sudah terbukti di perangkat"**. Bila sebuah DoD memerlukan uji di perangkat dan agent tidak dapat melakukannya, katakan itu secara eksplisit dalam laporan; jangan menyatakan lulus.

### 2.4 Disiplin ruang lingkup
- Perubahan sekecil dan sefokus mungkin untuk tahap yang sedang berjalan.
- Refactor besar, penggantian library, atau perubahan arsitektur hanya dengan persetujuan eksplisit pemilik proyek.
- Jangan meninggalkan kode mati, `TODO` tersembunyi, atau stub yang tampak seolah fungsional. Stub yang disengaja harus diberi penanda jelas dan disebut dalam laporan.

## 3. Arsitektur Generik

### 3.1 Pola dan arah aliran
Gunakan pemisahan layer dengan aliran **state turun, event naik**:

```
UI (stateless, reaktif)  ←  ViewModel / UiState
                                  │
                              Repository
                                  │
                         DataSource / Storage
                                  
Manager khusus (mis. pemutar media) — dimiliki eksklusif satu pemilik
```

### 3.2 Tanggung jawab dan larangan per layer

| Layer | Tanggung jawab | Dilarang |
|---|---|---|
| UI (Activity + Composable) | Merender `UiState`; meneruskan event pengguna ke ViewModel | Akses storage/jaringan/resource berat secara langsung; logika bisnis |
| ViewModel | Logika presentasi; mengubah data menjadi `UiState`; orkestrasi Repository/Manager | Memegang referensi `Context`/`Activity`/`View`; menyentuh API UI |
| Repository | Menggabungkan satu atau lebih sumber data; menerapkan aturan data | Mengetahui UI atau ViewModel |
| DataSource / Storage | Akses data mentah (file, query sistem, database, preferensi) | Logika bisnis; mengetahui layer di atasnya |
| Manager khusus | Mengelola satu resource kompleks secara eksklusif (mis. pemutar media, kamera) | Mengetahui UI atau ViewModel |

### 3.3 Aturan "satu pemilik eksklusif"
- Setiap komponen kritis (pemutar media, decoder, retriever, koneksi database, dsb.) **hanya boleh disentuh oleh satu manager/pemilik** yang ditetapkan dokumen proyek.
- Layer lain mengakses komponen itu **hanya lewat API pemilik**, tidak pernah langsung. Tidak ada pemanggilan API komponen kritis di Activity atau Composable.
- Pemilik bertanggung jawab atas pembuatan **dan** pelepasan komponen. Scope pemilik (mis. terikat Activity vs Application) mengikuti lifecycle komponen yang dimiliki.

### 3.4 State & event
- Satu `UiState` immutable per layar, diekspos sebagai aliran state (mis. `StateFlow`). UI hanya membaca state itu.
- Event sekali-pakai (navigasi, pesan singkat, hasil aksi) dimodelkan sebagai state yang **dikonsumsi lalu dibersihkan**, atau saluran event — jangan sebagai flag yang bisa terpicu ulang saat konfigurasi berubah.
- Dependency antar-layer disuntikkan lewat DI; tidak ada singleton global manual.

## 4. Standar Bahasa & UI Framework

- Bahasa: **Kotlin**. UI: **Jetpack Compose** dengan state management deklaratif.
- **Tidak ada logika bisnis di Composable.** Composable hanya: membaca state, menampilkan, dan memanggil callback event. Perhitungan non-presentasional pindah ke ViewModel/Repository/utilitas.
- Composable dirancang **stateless** (state diangkat/*state hoisting*); state lokal hanya untuk hal murni visual (mis. animasi, fokus).
- **Hindari hardcode nilai tampilan** — warna, ukuran font, dimensi, string tampil, dan konfigurasi komponen semuanya berasal dari tema, resource, atau model konfigurasi. Tidak ada literal warna/ukuran di dalam komponen.
- Gunakan observasi state yang sadar lifecycle (mis. `collectAsStateWithLifecycle`).
- Operasi berat di dalam komposisi dilarang; gunakan `remember`/`derivedStateOf` dengan benar dan hindari rekomposisi yang tidak perlu pada daftar panjang (key stabil, item ringan).
- Teks antarmuka mengikuti bahasa yang ditetapkan dokumen proyek dan disimpan di resource string, bukan tersebar di kode.

## 5. Kebijakan Versi Dependency

Aturan ini adalah **prinsip**; angka versi milik dokumen proyek.

1. **Pin versi secara eksplisit** lewat *version catalog* (mis. `libs.versions.toml`). Tidak ada versi dinamis (`+`, `latest.release`) dan tidak ada versi tersebar di beberapa file build.
2. **Verifikasi hanya dari sumber resmi** (Google Maven / Maven Central, atau sumber resmi lain yang ditetapkan dokumen proyek) sebelum menetapkan atau mengubah versi. Pengetahuan dari ingatan model atau dokumen lama dianggap **belum terverifikasi** dan bisa usang.
3. **Pilih rilis stabil.** Versi alpha/beta/RC hanya bila dokumen proyek mengizinkan secara eksplisit.
4. **Periksa rantai kompatibilitas** sebelum mengubah satu komponen: build tool ↔ plugin Android ↔ bahasa/compiler ↔ annotation processor ↔ library yang bergantung padanya ↔ versi JDK. Ubah yang terkait **bersama-sama**.
5. **Waspadai perubahan mayor yang breaking.** Perubahan mayor sering mengganti nama artifact/package, mengubah API, mensyaratkan versi build tool tertentu, atau mengubah cara konfigurasi. Konsekuensinya wajib **dicatat di semua dokumen terkait**, bukan hanya mengganti angka di satu file.
6. **Sediakan jalur mundur per komponen.** Bila versi ujung (terbaru) menimbulkan masalah, turunkan **komponen yang bermasalah saja** ke versi stabil terakhir yang diketahui baik — bukan mengganti seluruh rancangan. Catat jalur mundur itu di dokumen proyek.
7. **Catat hasil verifikasi**: tanggal, sumber, dan versi yang dipilih, di tempat yang ditentukan dokumen proyek.
8. Tambahkan dependency baru **hanya** bila dibutuhkan dokumen proyek. Jangan menambah library "untuk jaga-jaga" atau yang memperluas izin/jaringan di luar kebutuhan.

## 6. Keamanan Resource & Lifecycle

- **Resource berat wajib dilepas** pada titik lifecycle yang ditentukan dokumen proyek: pemutar media, decoder, retriever metadata, kamera, stream, cursor, bitmap besar. Gunakan `use {}`/`try-finally` untuk resource yang dapat ditutup.
- Titik pelepasan harus **sesuai karakter resource** dan tertulis eksplisit di dokumen proyek (mis. pada `onStop` vs `onDestroy`). Bila dokumen proyek menentukan titik tertentu, jangan memindahkannya.
- Pastikan pelepasan terjadi **setelah** data yang perlu disimpan (mis. posisi, draf) disimpan, dan simpan data itu dari titik lifecycle yang andal.
- **Tidak ada kebocoran `Context`**: ViewModel dan layer data tidak menyimpan `Activity`/`View`. Bila butuh Context di layer bawah, pakai application context lewat DI, bukan referensi UI.
- **Semua I/O di luar main thread** (coroutine dengan dispatcher yang sesuai). Tidak ada query file/database/MediaStore, decode bitmap, atau operasi disk di main thread.
- Coroutine terikat scope yang tepat (`viewModelScope`, scope lifecycle) dan dibatalkan saat tidak diperlukan; tidak ada `GlobalScope`.
- Penanganan kegagalan yang **diharapkan** (file hilang, izin ditolak, decode gagal) dimodelkan sebagai hasil/state (`Result`/state error), bukan dibiarkan melempar exception sampai crash.

## 7. Perizinan Berbasis Level API

- Perbedaan izin antar level API ditangani **secara eksplisit dan bercabang** (`if (Build.VERSION.SDK_INT ...)`), berdasarkan tabel izin yang ada di dokumen proyek — bukan diasumsikan sama.
- Deklarasikan hanya izin yang benar-benar dibutuhkan; batasi izin lama dengan `maxSdkVersion` bila hanya relevan untuk level tertentu. Jangan menambah izin jaringan bila produk bersifat offline.
- Tangani seluruh keadaan izin: **belum ditanya**, **diberikan**, **ditolak**, **ditolak permanen**, dan **parsial** (pada level API yang mengenal akses terbatas), termasuk izin yang **dicabut saat aplikasi berjalan**.
- **Tanpa izin berarti keadaan layar yang jelas**, bukan crash dan bukan layar kosong tanpa penjelasan: tampilkan alasan dan aksi untuk meminta/mengatur izin.
- Setelah izin diberikan, muat ulang data yang bergantung padanya tanpa meminta pengguna menutup-buka aplikasi.
- Perilaku yang dilihat pengguna harus **konsisten** antar level API yang didukung; perbedaan ditelan di dalam kode.
- Operasi yang di level API tertentu tidak memerlukan izin (mis. menyimpan ke koleksi media bersama lewat API resmi) tidak boleh diberi izin tambahan "untuk aman".

## 8. Prinsip Orientasi Layar

- Orientasi yang dapat berubah adalah **state runtime yang diterapkan aplikasi**, bukan kunci permanen di Manifest.
- **Jangan mengunci orientasi permanen di Manifest** untuk layar yang kontennya dipakai di kedua orientasi (terutama konten media). Kunci di Manifest hanya diizinkan untuk layar yang oleh dokumen proyek dinyatakan memang satu orientasi.
- Orientasi dimodelkan sebagai mode eksplisit (mis. ikuti perangkat / paksa landscape / paksa portrait), disimpan sebagai preferensi, dan diterapkan dari state oleh Activity (ViewModel tidak menyentuh Activity).
- Mode "ikuti perangkat" **menghormati kunci rotasi sistem**. Mode paksa dipakai sebagai jalan keluar sadar dari pengguna, bukan perilaku bawaan.
- **Perubahan orientasi tidak boleh menghancurkan state pengguna**: posisi pemutaran, status putar, kecepatan, input, scroll, dan seleksi bertahan. Bila Activity tidak dibuat ulang (via `configChanges`), pastikan tata letak benar-benar beradaptasi; bila dibuat ulang, state harus dipulihkan tanpa memulai ulang proses yang berjalan.
- Layout wajib **diuji di portrait dan landscape** sejak awal, termasuk rotasi di tengah operasi.
- Perhatikan perubahan perilaku orientasi pada target API tinggi/layar lebar dan catat bila target dinaikkan.

## 9. Kebersihan Kerja & Data Pengguna

- **Dilarang migrasi destruktif** untuk data pengguna (mis. `fallbackToDestructiveMigration`). Perubahan skema harus berupa migrasi nyata yang mempertahankan data; ekspor skema database dan commit file skema.
- Jangan menghapus data, file, preferensi, atau state pengguna yang tidak diminta — termasuk saat "merapikan" atau mereset untuk keperluan uji.
- Jangan menyentuh file pengguna di luar yang diperlukan tugas; operasi hapus/ubah file asli hanya atas perintah eksplisit dokumen proyek.
- **Laporkan konflik dokumen** alih-alih memutuskan sendiri. Format laporan: sumber A berkata apa, sumber B berkata apa, yang diikuti (berdasarkan urutan sumber kebenaran), dan pertanyaan untuk pemilik.
- Jangan memasukkan rahasia (kunci, token, kata sandi) ke repositori. Jangan menambah analitik, pelacakan, atau transmisi data yang tidak ada di dokumen proyek.
- Jangan mengubah file di luar cakupan tugas (termasuk file dokumen sumber) tanpa diminta.

## 10. Pelaporan & Definition of Done Generik

Di akhir setiap tahap, laporkan secara ringkas dan jujur:
1. Apa yang selesai (merujuk butir DoD satu per satu).
2. Hasil verifikasi: build hijau? test/lint? apa yang **sudah** diuji di perangkat dan apa yang **belum**.
3. Penyimpangan, keputusan kecil yang diambil, dan alasannya.
4. Pertanyaan terbuka atau konflik dokumen yang ditemukan.

**Checklist sebelum menyatakan tahap selesai:**
- [ ] Semua butir DoD tahap ini terpenuhi dan dapat ditunjukkan.
- [ ] `assembleDebug` berhasil; peringatan baru sudah ditinjau.
- [ ] Tidak ada logika bisnis di Composable, tidak ada nilai tampilan yang di-hardcode.
- [ ] Resource berat dilepas di titik lifecycle yang ditentukan; I/O tidak di main thread.
- [ ] Izin ditangani untuk semua level API yang didukung; keadaan tanpa izin berupa layar jelas.
- [ ] Tidak ada kunci orientasi permanen yang dilarang; rotasi tidak merusak state.
- [ ] Tidak ada migrasi destruktif dan tidak ada data pengguna terhapus.
- [ ] Tidak ada fitur di luar scope; konflik/celah sudah dilaporkan.

## 11. Catatan & Pertanyaan Terbuka

Tidak ada item khusus proyek — file ini sengaja tidak memuat keputusan proyek. Pengecualian terhadap aturan di atas hanya sah bila tertulis di dokumen proyek yang berurutan lebih tinggi, dan harus disebut dalam laporan tahap.
