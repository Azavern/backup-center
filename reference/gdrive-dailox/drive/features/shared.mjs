import { setTimeout as delay } from 'node:timers/promises';

export const FOLDER = 'application/vnd.google-apps.folder';
export const SHORTCUT = 'application/vnd.google-apps.shortcut';

export function failure(message) {
  return Object.assign(new Error(message), { publicMessage: message });
}

export function define(command, syntax, example, options, validate, handler, { mutates = true } = {}) {
  const usage = `node drive/cli.mjs ${command} ${syntax} [--account NAME]`;
  function invalid(message) {
    return failure(`${command}: ${message}. Format: ${usage}. Contoh: node drive/cli.mjs ${command} ${example}`);
  }
  function parse(args) {
    const parsed = Object.create(null);
    for (let index = 0; index < args.length; index += 1) {
      const flag = args[index];
      const check = Object.hasOwn(options, flag) ? options[flag] : undefined;
      if (!check && !(mutates && ['--dry-run', '--apply'].includes(flag))) {
        const valid = [...Object.keys(options), ...(mutates ? ['--dry-run', '--apply'] : [])];
        const label = /^--[a-z][a-z0-9-]{0,39}$/.test(flag) ? flag : `pada posisi ${index + 1}`;
        throw invalid(`argumen tak dikenal atau berlebih ${label}. Pilihan: ${valid.join(', ')}`);
      }
      if (Object.hasOwn(parsed, flag)) throw invalid(`flag ${flag} ditulis lebih dari sekali`);
      if (check === true || ['--dry-run', '--apply'].includes(flag)) {
        parsed[flag] = true;
        continue;
      }
      const value = args[index + 1];
      if (value === undefined || value.startsWith('--')) throw invalid(`${flag} membutuhkan nilai`);
      const format = check(value);
      if (format) throw invalid(`${flag} harus berupa ${format}`);
      parsed[flag] = value;
      index += 1;
    }
    if (mutates && Boolean(parsed['--dry-run']) === Boolean(parsed['--apply'])) {
      throw invalid('pilih tepat satu: --dry-run untuk pratinjau atau --apply untuk menerapkan');
    }
    validate(parsed, invalid);
    return parsed;
  }
  async function run({ parsed, account, io = { input: process.stdin, output: process.stdout, error: process.stderr } }) {
    try {
      const result = await handler(parsed, account, invalid, io);
      io.output.write(`${JSON.stringify(result, null, 2)}\n`);
      return result;
    } catch (error) {
      if (error?.publicMessage) throw error;
      throw invalid('operasi gagal. Periksa akses folder, kuota Drive, dan izin akun');
    }
  }
  return { usage, example: `${command} ${example}`, parse, run };
}

export const id = value => typeof value === 'string' && /^[A-Za-z0-9_-]+$/.test(value) ? undefined : 'ID Drive (huruf, angka, _ atau -)';
export const name = value => typeof value === 'string' && value.trim() && !/[\u0000-\u001f\u007f]/.test(value) ? undefined : 'nama tidak kosong tanpa karakter kontrol';
export const text = value => !/[\u0000-\u001f\u007f]/.test(value) ? undefined : 'teks tanpa karakter kontrol';
export const oneOf = (...values) => value => values.includes(value) ? undefined : `salah satu: ${values.join(', ')}`;
export const threshold = value => /^\d+(?:\.\d+)?$/.test(value) && Number(value) <= 100 ? undefined : 'angka 0–100';

export function requireOptions(parsed, invalid, ...flags) {
  const missing = flags.filter(flag => !Object.hasOwn(parsed, flag));
  if (missing.length) throw invalid(`argumen wajib kurang: ${missing.join(', ')}`);
}

async function readWithRetry(operation) {
  for (let attempt = 0; ; attempt += 1) {
    try {
      return await operation();
    } catch (error) {
      const code = Number(error.response?.status ?? error.code);
      if (attempt === 2 || ![429, 500, 502, 503, 504].includes(code)) throw error;
      await delay(250 * 2 ** attempt);
    }
  }
}

export async function metadata(drive, fileId) {
  const { data } = await readWithRetry(() => drive.files.get({
    fileId, fields: 'id,name,mimeType,parents,trashed,shortcutDetails',
    supportsAllDrives: true,
  }));
  if (!data?.id || data.trashed) throw failure('Objek Drive tidak tersedia atau sudah di trash. Periksa ID dan akses akun.');
  return data;
}

export async function children(drive, parentId) {
  const result = [];
  const pageTokens = new Set();
  let pageToken;
  do {
    const { data } = await readWithRetry(() => drive.files.list({
      q: `'${parentId}' in parents and trashed = false`,
      fields: 'nextPageToken,files(id,name,mimeType,parents,shortcutDetails,appProperties)',
      pageSize: 1000, pageToken, supportsAllDrives: true, includeItemsFromAllDrives: true,
    }));
    result.push(...(data.files ?? []));
    pageToken = data.nextPageToken;
    if (pageToken && pageTokens.has(pageToken)) throw failure('Daftar Drive tidak selesai. Coba lagi untuk mengambil semua halaman.');
    pageTokens.add(pageToken);
  } while (pageToken);
  return result;
}

export async function folder(drive, folderId, invalid, flag) {
  const item = await metadata(drive, folderId);
  if (item.mimeType !== FOLDER) throw invalid(`${flag} harus menunjuk folder Drive biasa, tanpa shortcut`);
  return item;
}

export async function ancestry(drive, leaf, invalid) {
  const branch = [leaf];
  const seen = new Set([leaf.id]);
  let node = leaf;
  while (node.parents?.length) {
    if (node.parents.length !== 1) throw invalid('objek Drive memiliki beberapa induk. Gunakan folder dengan jalur tunggal');
    const parent = node.parents[0];
    if (seen.has(parent)) throw invalid('rantai induk Drive membentuk siklus');
    node = await metadata(drive, parent);
    seen.add(node.id);
    branch.push(node);
  }
  return branch;
}

export function protect(branch, invalid) {
  const names = branch.map(node => node.name);
  if (names.some((value, i) => value === 'dailox'
    && names[i + 1] === 'BACKUP-CENTER' && names[i + 2] === 'Nihilism')) {
    throw invalid('folder backup harian dailox dilindungi dari perubahan lewat fitur ini');
  }
}

export function named(items, targetName, invalid) {
  const matches = items.filter(item => item.name === targetName);
  if (matches.length > 1) throw invalid('hasil nama Drive ambigu. Pilih folder yang nama turunannya unik');
  return matches[0];
}

export async function createFolder(drive, parentId, folderName) {
  const { data } = await drive.files.create({
    supportsAllDrives: true,
    requestBody: { name: folderName, mimeType: FOLDER, parents: [parentId] },
    fields: 'id,name,mimeType,parents',
  });
  if (!data?.id) throw failure('Drive belum mengembalikan ID folder baru. Periksa folder tujuan sebelum mencoba lagi.');
  return data;
}

export function sorted(items) {
  return [...items].sort((a, b) => a.name.localeCompare(b.name) || a.id.localeCompare(b.id));
}
