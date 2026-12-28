// Format nama file yang dikenali di folder X:
//   [NEW] Title - Episode 01.mp4
//   Title - Episode 02.mp4
//   Title - Episode 12 [END].mp4
const FILE_PATTERN =
  /^(?:\[NEW\]\s*)?(.+?) - Episode\s+\d+(?:\s*\[END\])?\.[A-Za-z0-9]+$/;

// Suffix tambahan di nama folder folder Y, misal "Angel Beats! (Batch - 720p)"
const FOLDER_SUFFIX_PATTERN = /\s*\([^)]*\)\s*$/;

/**
 * Validasi nama file sumber sekaligus ekstrak judul bersihnya.
 * Return null kalau nama file tidak cocok salah satu dari 3 format yang dikenali
 * (dianggap file random, biar caller bisa masukkan ke daftar skipped).
 */
function parseSourceFileName(fileName) {
  const match = FILE_PATTERN.exec(fileName);
  if (!match) return null;

  const title = match[1].trim();
  if (!title) return null;

  return { title };
}

/**
 * Bersihkan nama folder Anime di folder Y dari suffix tambahan,
 * misal "Angel Beats! (Batch - 720p)" -> "Angel Beats!"
 * Cuma buang SATU blok "(...)" di ekor nama, biar judul yang memang
 * mengandung tanda kurung (misal "Title (2009)") tidak ikut kepotong ganda.
 */
function cleanFolderName(folderName) {
  return folderName.replace(FOLDER_SUFFIX_PATTERN, "").trim();
}

/**
 * Cari karakter alfanumerik pertama pada judul, lewati karakter non-alfanumerik
 * di depan. Contoh: ".Hack" -> "H" (bukan "."), "2.5-jigen..." -> "2".
 */
function firstAlnumChar(title) {
  for (const ch of title) {
    if (/[a-zA-Z0-9]/.test(ch)) return ch;
  }
  return null;
}

/**
 * Tentukan nama folder kelompok di folder Y untuk sebuah judul:
 * - groupConfig.movieGroupName kalau judul mengandung kata movieKeyword
 * - groupConfig.digitGroupName kalau karakter alfanumerik pertama = angka
 * - "Anime <HURUF>" kalau karakter alfanumerik pertama = huruf
 * - null kalau tidak bisa ditentukan (tidak ada karakter alfanumerik sama sekali)
 */
function resolveGroupFolderName(title, groupConfig) {
  const { movieKeyword, movieGroupName, digitGroupName } = groupConfig;

  const movieRegex = new RegExp(`\\b${movieKeyword}\\b`);
  if (movieRegex.test(title)) return movieGroupName;

  const firstChar = firstAlnumChar(title);
  if (!firstChar) return null;

  if (/[0-9]/.test(firstChar)) return digitGroupName;

  return `Anime ${firstChar.toUpperCase()}`;
}

export {
  parseSourceFileName,
  cleanFolderName,
  firstAlnumChar,
  resolveGroupFolderName,
};
