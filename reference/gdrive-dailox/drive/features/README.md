# Fitur Drive untuk akun terverifikasi

Jalankan perintah dari folder `system/`. Tambahkan `--account Lataveash`, `--account Azavel`, atau `--account Iben` sesuai akun yang dipilih. Nama folder dan file yang terlihat berasal dari akun itu. Fitur Drive memerlukan verifikasi email akun melalui inti yang sama. Pengaturan mapping dan status disimpan per akun.

## Pratinjau dan penggunaan

```bash
node drive/cli.mjs browse --folder root --account Lataveash
node drive/cli.mjs renamer --file FILE_ID --name "Nama baru.ext" --dry-run --account Lataveash
node drive/cli.mjs renamer --folder FOLDER_ID --find "Teks lama" --replace "" --dry-run --account Azavel
node drive/cli.mjs cloner --source FOLDER_SUMBER --target FOLDER_TUJUAN --dry-run --account Iben
node drive/cli.mjs anime-manager --source FOLDER_X --target FOLDER_Y --threshold 90 --movie-keyword Movie --movie-group "Anime Movie" --digit-group "Anime 0-9" --dry-run --account Iben
node drive/cli.mjs upload-folder --local "$HOME/storage/downloads/album" --target FOLDER_ID --dry-run --account Azavel
node drive/cli.mjs config --mode set --key Camera --scope main --local "$HOME/storage/dcim" --target FOLDER_ID --dry-run --account Lataveash
node drive/cli.mjs sync --scope main --dry-run --account Lataveash
node drive/cli.mjs quarterly --local "$HOME/storage/downloads/album" --target FOLDER_ID --dry-run --account Iben
node drive/cli.mjs jobs --view log --account Iben
```

Isi ID Drive yang sesuai. Lihat `browse --folder root` dan telusuri folder melalui ID-nya. Perintah mutasi menerima tepat satu dari `--dry-run` untuk pratinjau dan `--apply` untuk menerapkan. `--help` pada setiap perintah menampilkan format dan pilihan argumennya.

Renamer menjalankan rename manual atau mengganti teks pada nama file secara rekursif. Untuk pembersih preset lama, pakai ID folder dan teks yang sama secara eksplisit dengan `--replace ""`. Jalur pemilihan folder sekarang memakai `browse` dan ID. Cloner meneruskan clone saat dijalankan ulang dengan melewati salinan bernama sama dan memeriksa benturan. Anime Manager menggunakan pola judul, kelompok huruf/angka/movie dan rumus kemiripan asli. Jika hasil terbaik seri atau di bawah ambang, file dilewati. Sumber lama memiliki placeholder untuk Interactive Manager, tanpa alur operasi.

`config --mode show` menampilkan mapping akun. `--mode move --key Camera --scope other` memindah mapping ke kelompok lain. `--mode remove --key Camera` melepas mapping lokal saja. `--mode quarterly --target FOLDER_ID` menetapkan induk arsip kuartal akun. Gunakan `--dry-run` atau `--apply` untuk perubahan config. Isi mapping per akun melalui CLI. Konfigurasi lama dapat tetap disimpan bersama versi lama.

Sync berjalan satu tingkat dan scope bisa `main`, `other`, atau `all`. Folder lokal baru dibuat di Drive dan file diproses lewat upload resumable. ID kandidat rename yang diberi hasil `renameCandidates` dapat dipilih satu per eksekusi dengan `--rename ID --apply`. File yang hilang dari lokal tetap berada di Drive. Proses manual berjalan langsung di terminal. `jobs --view last` atau `--view log` membaca status terakhir atau sampai 20 hasil upload folder, sync, dan ZIP triwulan dari akun itu. Menu dan antrian latar terminal lama digantikan oleh perintah ini.

Quarterly menamai folder musim dengan fungsi triwulan yang sama, membuat ZIP mode store dari folder lokal, dan menguploadnya dengan nama yang memuat waktu selesai ZIP. Gunakan `--target` atau pengaturan quarterly akun. Symlink di folder input tidak dibawa. Python 3 diperlukan untuk ZIP. Di Termux pasang dengan `pkg install python`.

Sinkronisasi project-mirror lama adalah layanan salinan lokal dua arah dengan operasi penghapusan. Layanan itu tidak dijalankan oleh sistem ini. Sync perintah baru mempertahankan isi Drive saat sumber lokal hilang. Folder arsip harian `Nihilism/BACKUP-CENTER/dailox` dilindungi dari mutasi lewat alat manual ini.

## Uji fixture

```bash
node drive/features/features.test.mjs
```

Uji fixture memakai Drive palsu untuk membaca folder, menghitung rencana, mengecek perubahan, menguji ZIP, dan menolak benturan tanpa akun atau kredensial asli.
