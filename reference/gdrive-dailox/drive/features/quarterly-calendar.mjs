// lib/quarterly.js
// Deteksi triwulan (quarter) & season saat ini, plus pengecekan mendekati
// akhir triwulan untuk warning startup — sesuai blueprint §13.

const SEASON_NAMES = { 1: "Winter", 2: "Spring", 3: "Summer", 4: "Fall" };

function getQuarter(month1to12) {
  return Math.ceil(month1to12 / 3);
}

/**
 * Nama season saat ini, mis. "Summer 2026".
 * @param {Date} [now]
 */
export function getCurrentSeason(now = new Date()) {
  const month = now.getMonth() + 1;
  const year = now.getFullYear();
  const q = getQuarter(month);
  return `${SEASON_NAMES[q]} ${year}`;
}

/** Tanggal akhir triwulan berjalan — persis mengikuti kode referensi §13. */
export function getQuarterEndDate(now = new Date()) {
  const q = getQuarter(now.getMonth() + 1);
  const y = now.getFullYear();
  const ends = {
    1: new Date(y, 2, 31), // 31 Mar
    2: new Date(y, 5, 30), // 30 Jun
    3: new Date(y, 8, 30), // 30 Sep
    4: new Date(y, 11, 31), // 31 Des
  };
  return ends[q];
}

/**
 * Info lengkap season berjalan: nama, quarter, tahun, tanggal akhir.
 * @param {Date} [now]
 */
export function getCurrentSeasonInfo(now = new Date()) {
  const q = getQuarter(now.getMonth() + 1);
  return {
    name: getCurrentSeason(now),
    quarter: q,
    year: now.getFullYear(),
    endDate: getQuarterEndDate(now),
  };
}

/**
 * True kalau sekarang sudah dalam N hari terakhir sebelum triwulan berakhir.
 * @param {number} warningDaysBeforeEnd default 7 (config.quarterly.warningDaysBeforeEnd)
 * @param {Date} [now]
 */
export function isNearQuarterEnd(warningDaysBeforeEnd = 7, now = new Date()) {
  const end = getQuarterEndDate(now);
  const daysLeft = (end - now) / 86400000;
  return daysLeft <= warningDaysBeforeEnd;
}
