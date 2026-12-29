# Verifikasi melalui Google Drive di Chrome

[Indeks](README.md) · [Urutan unggah](02-unggah.md) · [Alat dan arsip](04-perkakas.md)

**Hasil akhir** — Satu folder uji di bawah induk yang sudah ada. Di dalamnya ada 12 berkas dengan total ukuran logis **8.389.515 byte**, termasuk satu ZIP 552 byte. Terdapat empat folder kosong. Jumlah ini tidak menghitung ulang isi ZIP.

## Cara pengecekan

1. Saya mencocokkan profil Chrome dan akun aktif di HP, lalu membandingkan nama enam folder teratas dengan gambar acuan. Induk uji awalnya kosong.
2. Saya membuka folder tujuan di Chrome setelah unggah. Di antara pengujian, saya memeriksa isi teks asli, ukuran, folder kosong, serta lokasi salinan sebelum dan sesudah diganti nama. Pemeriksaan akhir memperlihatkan satu folder `BCQA-1229` di bawah induk uji. Di tingkat teratas Drive Saya, keenam nama folder tetap sama dan tidak ada item tambahan.
3. Saya mengunduh hanya `BCQA-1229` dari Chrome. Drive mengemasnya menjadi ZIP 37.717 byte. Ukuran unduhan kecil karena isi berkas biner berupa urutan 256 byte yang diulang. Ukuran logis berkas biner setelah dibaca kembali adalah 8.388.618 byte.
4. Saya memeriksa CRC kedua ZIP, memastikan tidak ada jalur berkas ganda pada bundel, lalu membandingkan byte setiap berkas dengan sumber buatan di komputer. SHA-256 seluruh 13 sumber di HP juga cocok dengan sumber di komputer, termasuk dua berkas kontrol yang tidak ikut diunggah.
5. Untuk ZIP buatan aplikasi, saya memeriksa dua entri folder dan dua entri berkas. Semuanya memakai metode `STORED`. Kedua berkas cocok byte demi byte dengan sumber. Perincian ada di [pengujian arsip](04-perkakas.md).

## Struktur akhir di Drive

Angka setelah nama berkas adalah ukuran dalam byte. Baris bertanda kosong menyatakan folder yang bisa dibuka dan tidak berisi item.

```text
BCQA-1229/
├── 01-Catatan.txt                                    36
├── 02-Kosong/                                        kosong
├── 04-Mix/
│   ├── 04-Akar.txt                                   36
│   └── Sub/
│       └── 04-Unggah.txt                             29
├── 06-DuaBagian.bin                                  8.388.618
├── 07-Nol.txt                                        0
├── 09-Alat/
│   ├── Fall 2026/
│   │   └── 05-Sinkron-2026-12-29T08-18-50-216Z.zip  552
│   ├── Katalog/
│   │   └── Anime B/
│   │       └── Biru/
│   │           └── Biru - Episode 01.txt              37
│   ├── Masuk/                                         kosong
│   ├── Salinan/
│   │   └── Nama-Baru.txt                             55
│   └── Sinkron/
│       ├── 05-Langsung.txt                           25
│       └── Anak/                                      kosong
├── Kotak/
│   └── 03-Dalam.txt                                  55
└── Paket/
    ├── Kosong/                                        kosong
    ├── Lapis-2/
    │   └── kopi édisi.csv                            24
    └── laporan satu.txt                              48
```

### Pemeriksaan yang tidak cukup dengan melihat ukuran

- **Duplikasi dan konflik.** Sesudah U03–U05, pratinjau teks di Chrome memperlihatkan `BCQA-1229 | file tunggal | bukti 17`. Hanya ada satu `01-Catatan.txt`. Pemeriksaan byte mengonfirmasi bahwa versi dengan angka 18 tidak menimpa aslinya.
- **Pemilihan satu berkas.** `03-Tetangga.txt` dan dua folder asal tidak ikut. Isi `Kotak/03-Dalam.txt` sama dengan isi `09-Alat/Salinan/Nama-Baru.txt`. Salinan kedua memang dibuat untuk uji alat.
- **Batal dan ulang.** Ada tepat satu `06-DuaBagian.bin` setelah percobaan ulang. `08-Batal.txt` tidak ditemukan di seluruh bundel.
- **Nol byte.** Daftar web menampilkan `—`. Hasil unduhan membuktikan ada entri berkas sepanjang nol byte. Berkas itu berbeda dari folder kosong.
- **Batas satu tingkat.** Berkas 27 byte yang lebih dalam ada di ZIP aplikasi. Folder `Sinkron/Anak` tetap kosong.

## Sidik berkas

Sebelas berkas biasa dan dua berkas di dalam arsip aplikasi cocok dengan sumber. Hash ZIP mencatat hasil sesi ini. Timestamp arsip dan metadata kemasan bisa berubah pada pembuatan berikutnya. Gunakan isi per berkas untuk membandingkan dua sesi.

| Berkas relatif terhadap folder uji | SHA-256 |
| --- | --- |
| `01-Catatan.txt` | `be7a125a8ef1b7cd92a43744b3e5465baf23d21baf44946a9b1a109e419f0aa6` |
| `04-Mix/04-Akar.txt` | `4523ef91c41df6e0d84e429c151be3f3623d73f197d44f1df7e25b0154ae92c4` |
| `04-Mix/Sub/04-Unggah.txt` | `c6e91792d8ebc93221b4120f6d86ce00ec5ee0e71da286239fa780101fe63c94` |
| `06-DuaBagian.bin` | `d37400b40c666c2532fd3dbc21be7b160d3bb1af843b3bdeeb7dd6b96d7cddde` |
| `07-Nol.txt` | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `09-Alat/Fall 2026/05-Sinkron-2026-12-29T08-18-50-216Z.zip` | `d2aafe1ac47086286de620804fdc0b396926c149194af45b2dce99aea8900d74` |
| `09-Alat/Katalog/Anime B/Biru/Biru - Episode 01.txt` | `db7337956291dfd76bd22295b84f8dd084a7b9dc6daac127b8b5b7de28c5089a` |
| `09-Alat/Salinan/Nama-Baru.txt` | `3fea896978543778546557b246bdd5bde4e6e4f9db3d6e3c2ecd17a7a7e8e997` |
| `09-Alat/Sinkron/05-Langsung.txt` | `cdf0738069501451d022d2f787efc7857062e40807a834c7b66cabce3cc6f2e1` |
| `Kotak/03-Dalam.txt` | `3fea896978543778546557b246bdd5bde4e6e4f9db3d6e3c2ecd17a7a7e8e997` |
| `Paket/Lapis-2/kopi édisi.csv` | `86504a33fe0de1c315e7771a4577b52b6635297839acf6f5d71a547850a8ea1b` |
| `Paket/laporan satu.txt` | `5282757d9ab7ccc49891adff5eb570c6340712feed46823e7855999a08aa4400` |
| `Dalam ZIP • 05-Sinkron/05-Langsung.txt` | `cdf0738069501451d022d2f787efc7857062e40807a834c7b66cabce3cc6f2e1` |
| `Dalam ZIP • 05-Sinkron/Anak/05-Lebih-dalam.txt` | `1166b3ff1dd6ac858314db66158ba6962f61bf0eec4d7e7d0c657eb68cee8570` |

SHA-256 bundel yang diunduh lewat Chrome adalah `8f0cc8cc6b82c8ce15f662ae6674fc0a601c1898e7e3aed3f37cd2a32c05c9b1`.
