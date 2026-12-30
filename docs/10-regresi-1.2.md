# Pengujian Backup Center 1.2

[Indeks](README.md) · [Panduan unggahan dan cache](09-unggahan-dan-cache.md) · [Panduan akun](06-akses-google.md)

**30 Desember 2026 · Android debug · versionCode 4**

## APK dan hasil verifikasi lokal

| Pemeriksaan | Hasil |
| --- | --- |
| Unit test JVM | 109 lulus, 0 gagal dan 0 dilewati dalam 15 kelas. |
| Lint debug | 0 kesalahan, 11 peringatan. Sepuluh saran pembaruan dan satu penanda versi resource yang sudah tidak diperlukan. |
| APK hasil build bersih | 4.304.247 byte atau 4,30 MB. Bertambah 291.580 byte dari debug 1.1.1. |
| Tanda tangan | Verifikasi APK v2 berhasil. Sertifikat debug sama dengan build sebelumnya. |
| Isi paket | Satu APK debug dengan ID `id.azavern.backupcenter.debug`. Pemeriksaan ZIP berhasil. Pencarian pola tidak menemukan kunci privat, token, berkas kredensial, alamat Gmail, atau rahasia OAuth yang tertanam. Pemeriksaan pola memiliki keterbatasan. |
| Layanan publik | Empat berkas situs, termasuk kebijakan privasi yang diperbarui, memberi respons HTTPS 200 dengan isi yang sama seperti di repo. URL halaman yang tidak tersedia memberi respons 404. |

SHA-256 paket yang diperiksa adalah `1ff565681080616b436c9f691133518cb471d625a55e844cf0d2af02225964c3`.

Saat pengemasan inkremental, ukuran APK sempat mencapai 8.346.304 byte. Posisi awal DEX baru berada setelah lebih dari 4 MB ruang di awal arsip. Build bersih menghilangkan ruang yang tidak dipakai. Untuk menyiapkan APK dari root repo di Windows, jalankan perintah berikut.

```powershell
.\gradlew.bat --no-daemon :app:clean assembleDebug testDebugUnitTest lintDebug
```

Tidak ada dependensi baru. Gradle memperingatkan bahwa optimasi penuh dan pengaburan kode tidak tersedia pada varian yang dapat di-debug.

## Pengujian di HP dan perbaikan 1.2.1

Setelah pemilik menghentikan unggahan 8,72 GB di versi 1.1.0 dan layanan tidak lagi aktif, pembaruan versi 1.2.0 dan 1.2.1 dipasang lewat USB di Redmi Note 11. Waktu instalasi pertama tetap sama. Profil yang sudah ada masih terlihat. Tes ini tidak memberi izin baru atau mengirim berkas ke Drive.

| Pemeriksaan | Hasil di perangkat |
| --- | --- |
| Akun | Editor memperlihatkan nama tampilan, tindakan ganti foto dan pemulihan bawaan. Editor ditutup tanpa menyimpan perubahan. Layar login Google dan penjelasan izin dapat dibuka. |
| Cache | Penghitung ringkasan kuota turun dari 1 ke 0 setelah pembersihan. Beranda memperlihatkan jeda setelah muat ulang. |
| Drive | Ketuk ulang tab Drive dari subfolder mengembalikan enam folder awal. Setelah membuka lokasi yang sama dari pemilih tujuan, pengaturan menunjukkan dua daftar folder dengan delapan entri. Jumlah permintaan jaringan diuji terpisah menggunakan simulasi. |
| Opsi developer 1.2.1 | Kedua tombol JSON dan dua status tersedia pada potret dan lanskap. Masing-masing membuka pemilih dokumen Android. Membatalkan keduanya mempertahankan status kosong dan tombol simpan nonaktif. |

Versi 1.2.1 (kode 5) lulus 110 tes JVM dalam 15 kelas. Tes baru memeriksa dua pilihan yang berbeda, dokumen yang sama, nama kosong dan pergantian mode. Lint menghasilkan 0 kesalahan dan 11 peringatan yang sama. APK debug 4.304.071 byte lolos pemeriksaan integritas dan verifikasi tanda tangan v2. SHA-256 paket tersebut adalah `03298872623f341e6b552f45dd19a873d35ae7e84e9fb0f1b3d6290fdffd1f5e`.

## Skenario otomatis

| Kelompok | Hasil |
| --- | --- |
| Unggah sebagian folder | Dari 18 video dipilih 16. Dua video yang dikecualikan tidak masuk ke rencana pertama. Pilihan dibalik untuk menghasilkan kelompok kedua. Perubahan centang tidak memanggil API Drive. |
| Struktur dan sumber | Folder kosong yang dipilih tetap ada. Subfolder yang seluruh isinya dikecualikan dipangkas. Dokumen dengan ukuran tidak diketahui baru dibaca saat diperlukan. Nama ganda, pilihan kosong, akses dicabut, dan perubahan sumber diuji. |
| Jeda di tengah kiriman | Pada berkas 98.304 byte, klien sempat menulis 65.536 byte. Server mengakui 32.768 byte. Setelah jeda, klien memeriksa posisi dan mengirim mulai byte 32.768 menggunakan sesi semula. |
| Kegagalan dan keamanan unggahan | Pembatalan membangunkan pekerja yang dijeda. Sesi terenkripsi dipertahankan. Penggantian sumber dengan berkas sama panjang ditolak. Pencarian nama spesifik menolak benturan yang muncul setelah pratinjau. |
| Profil | Pengambilan data Google satu kali, migrasi profil lama, perubahan nama dan foto lokal, pengembalian bawaan, otorisasi ulang, izin dicabut, foto gagal diunduh, serta validasi alamat dan ukuran sumber foto diuji. |
| Batas 24 jam | Pengujian menggeser jam perangkat maju dan mundur, memulai ulang dengan waktu monotonik berbeda, serta mencoba dua permintaan bersamaan. Uji ini membuktikan perilaku aplikasi yang belum dimodifikasi dan masih memiliki data profil. |
| Cache | Membaca folder dua kali dari jalur berbeda memakai satu hasil. Penyegaran subfolder tidak menghapus data induknya. Dua profil dengan ID folder yang sama tetap terpisah. Respons yang terlambat tidak dapat mengisi kembali cache yang dibersihkan. |
| Jeda muat ulang | Setelah satu permintaan, 50 ketukan langsung dan ketukan pada milidetik ke-4.999 ditolak. Ketukan pada milidetik ke-5.000 diterima. |

## Pemeriksaan perangkat yang masih diperlukan

- Periksa kesesuaian setiap pasangan folder dan entri riwayat lama. Uji penyimpanan profil dengan akun contoh dan berkas khusus uji.
- Uji jeda dari kartu dan notifikasi, termasuk saat jaringan terputus. Gunakan satu pekerjaan kecil dengan tujuan subfolder uji. Jangan mengganti APK ketika ada pekerjaan aktif.
