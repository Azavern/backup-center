import fs from 'node:fs';
import {createHash} from 'node:crypto';
import path from 'node:path';
import {setTimeout as sleep} from 'node:timers/promises';
import {atomicJson, privateDirectory, PublicError, readJson} from './storage.mjs';
import {open as openFile} from 'node:fs/promises';
import {resumeUpload, retryRead, statusOf} from './resumable.mjs';
import {verifiedSession} from './accounts.mjs';

const FOLDER = 'application/vnd.google-apps.folder';
const FIELDS = 'id,name,mimeType,parents,trashed,size,sha256Checksum,md5Checksum';
const ID = /^[A-Za-z0-9_-]+$/;
const escapeQuery = value => value.replaceAll('\\', '\\\\').replaceAll("'", "\\'");
const quoteQuery = value => "'" + escapeQuery(value) + "'";

function verifyName(name) {
  if (typeof name !== 'string' || !name.trim() || name === '.' || name === '..' ||
      /[\/\x00-\x1f\x7f]/.test(name)) {
    throw new PublicError('Nama tujuan Drive harus satu nama tanpa slash atau karakter kontrol. Contoh: dailox-20261216-170000-WITA.tar.zstd.gpg.');
  }
}

async function matches(drive, parentId, name, options) {
  const found = [];
  let pageToken;
  const visited = new Set();
  do {
    const {data} = await retryRead(() => drive.files.list({
      q: `trashed = false and ${quoteQuery(parentId)} in parents and name = ${quoteQuery(name)}`,
      fields: `nextPageToken,incompleteSearch,files(${FIELDS})`,
      spaces: 'drive', pageSize: 100, supportsAllDrives: true, includeItemsFromAllDrives: true, pageToken,
    }), options);
    if (!data || data.incompleteSearch) throw new PublicError('Drive tidak dapat memastikan hasil pencarian nama tujuan.');
    for (const item of data.files ?? []) {
      if (item.name === name && item.trashed !== true && item.parents?.includes(parentId)) found.push(item);
      if (found.length > 1) return found;
    }
    pageToken = data.nextPageToken;
    if (pageToken && visited.has(pageToken)) throw new PublicError('Drive mengulangi halaman pencarian. Coba kembali.');
    visited.add(pageToken);
  } while (pageToken);
  return found;
}

async function generateId(drive, options) {
  const {data} = await retryRead(() => drive.files.generateIds({count: 1, space: 'drive', type: 'files'}), options);
  const id = data?.ids?.[0];
  if (typeof id !== 'string' || !ID.test(id)) throw new PublicError('Drive tidak memberikan ID baru yang valid.');
  return id;
}

function pendingStore(home, name, parentId, label, kind) {
  const folder = path.join(home, 'uploads');
  privateDirectory(folder, {create: true});
  const key = createHash('sha256').update(JSON.stringify([kind, name, parentId, label])).digest('hex');
  const checkpoint = path.join(folder, key);
  const file = path.join(checkpoint, 'state.json');
  function read() {
    try {
      return readJson(file);
    } catch (error) {
      if (error.code === 'ENOENT') return null;
      throw error;
    }
  }
  return {
    read,
    create(state) {
      const staging = fs.mkdtempSync(path.join(folder, '.pending-'));
      try {
        privateDirectory(staging);
        atomicJson(path.join(staging, 'state.json'), state);
        // A competing checkpoint is nonempty and cannot be replaced by rename.
        try { fs.renameSync(staging, checkpoint); }
        catch (error) { if (!['EEXIST', 'ENOTEMPTY'].includes(error.code)) throw error; }
      } finally {
        fs.rmSync(staging, {recursive: true, force: true});
      }
      return read();
    },
    update(state) { atomicJson(file, state); },
    clear() {
      const disposal = fs.mkdtempSync(path.join(folder, '.finished-'));
      try {
        try { fs.renameSync(checkpoint, path.join(disposal, 'checkpoint')); }
        catch (error) { if (error.code !== 'ENOENT') throw error; }
      } finally {
        fs.rmSync(disposal, {recursive: true, force: true});
      }
    },
  };
}

function oneFolder(items, name) {
  if (items.length > 1) throw new PublicError(`Nama folder Drive ${name} ambigu. Sisakan satu folder bernama persis sama sebelum mencoba lagi.`);
  if (!items.length) return null;
  const item = items[0];
  if (item.mimeType !== FOLDER || !ID.test(item.id ?? '')) {
    throw new PublicError(`Entri Drive bernama ${name} bukan folder dengan ID yang valid.`);
  }
  return item.id;
}

export async function resolveFolderPath(account, parentNames, {sleepFn = sleep, sessionFor = verifiedSession} = {}) {
  const {drive, name: accountName} = account;
  const {home} = sessionFor(account);
  if (!Array.isArray(parentNames) || parentNames.length < 2) {
    throw new PublicError('Path tujuan harus memuat folder induk dan folder backup. Contoh: Nihilism/BACKUP-CENTER/dailox.');
  }
  parentNames.forEach(verifyName);
  const options = {sleepFn};
  const {data: root} = await retryRead(() => drive.files.get({fileId: 'root', fields: 'id,mimeType,trashed'}), options);
  if (!ID.test(root?.id ?? '') || root.mimeType !== FOLDER || root.trashed) {
    throw new PublicError('Root Drive akun belum terverifikasi sebagai folder.');
  }
  let parentId = root.id;
  for (const [index, name] of parentNames.entries()) {
    let id = oneFolder(await matches(drive, parentId, name, options), name);
    if (!id && index !== parentNames.length - 1) {
      throw new PublicError(`Folder induk Drive ${name} tidak ditemukan. Periksa path tujuan dari root Drive.`);
    }
    if (!id) {
      const state = pendingStore(home, accountName, parentId, name, 'folder');
      const pending = state.read() ?? state.create({id: await generateId(drive, options)});
      if (!ID.test(pending?.id ?? '')) throw new PublicError('ID pembuatan folder yang tersimpan tidak valid.');
      try {
        const {data} = await retryRead(() => drive.files.create({
          requestBody: {id: pending.id, name, parents: [parentId], mimeType: FOLDER},
          fields: 'id', supportsAllDrives: true,
        }), options);
        if (data?.id !== pending.id) throw new PublicError('ID folder yang dibuat tidak cocok dengan permintaan.');
      } catch (error) {
        if (statusOf(error) !== 409) throw error;
      }
      id = oneFolder(await matches(drive, parentId, name, options), name);
      if (id !== pending.id) throw new PublicError(`Folder Drive ${name} belum bisa diverifikasi setelah pembuatan.`);
      state.clear();
    }
    parentId = id;
  }
  return parentId;
}

const sameStat = (a, b) => a.dev === b.dev && a.ino === b.ino && a.size === b.size &&
  a.mtimeNs === b.mtimeNs && a.ctimeNs === b.ctimeNs;

async function openForHash(localPath) {
  if (typeof localPath !== 'string' || !localPath) throw new PublicError('File upload wajib diisi. Contoh: --file ./dailox-backup.tar.zstd.gpg.');
  let file;
  try {
    file = await openFile(localPath, fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK | fs.constants.O_RDONLY);
    const stat = await file.stat({bigint: true});
    if (!stat.isFile() || stat.size > BigInt(Number.MAX_SAFE_INTEGER)) throw new Error();
    const sha = createHash('sha256');
    const md5 = createHash('md5');
    let bytes = 0;
    for await (const buffer of file.createReadStream({start: 0, autoClose: false})) {
      bytes += buffer.length;
      sha.update(buffer);
      md5.update(buffer);
    }
    if (bytes !== Number(stat.size) || !sameStat(stat, await file.stat({bigint: true}))) {
      throw new PublicError('File lokal berubah saat hash dihitung. Tunggu file stabil dan ulangi.');
    }
    return {file, stat, size: bytes, sha256: sha.digest('hex'), md5: md5.digest('hex')};
  } catch (error) {
    await file?.close().catch(() => {});
    if (error instanceof PublicError) throw error;
    throw new PublicError('File upload tidak dapat dibaca sebagai file biasa. Contoh: --file ./dailox-backup.tar.zstd.gpg.');
  }
}

async function getById(drive, id, options) {
  try {
    return (await retryRead(() => drive.files.get({fileId: id, fields: FIELDS, supportsAllDrives: true}), options)).data;
  } catch (error) {
    if (statusOf(error) === 404) return null;
    throw error;
  }
}

async function checkRemote(drive, id, local, parentId, name, alreadyPresent, options) {
  if (!ID.test(id ?? '')) throw new PublicError('Drive tidak memberikan ID file upload yang valid.');
  const remote = await getById(drive, id, options);
  if (!remote || remote.id !== id || remote.name !== name || remote.trashed || !remote.parents?.includes(parentId)) {
    throw new PublicError('ID, nama, dan folder file remote belum dapat diverifikasi.');
  }
  if (!/^\d+$/.test(String(remote.size)) || BigInt(remote.size) !== BigInt(local.size)) {
    throw new PublicError('Ukuran file yang bernama sama di Drive berbeda. Salinan lokal dipertahankan.');
  }
  const checksumType = remote.sha256Checksum ? 'sha256' : 'md5';
  const checksum = String(checksumType === 'sha256' ? remote.sha256Checksum : remote.md5Checksum ?? '').toLowerCase();
  if (!checksum || checksum !== local[checksumType]) {
    throw new PublicError('Checksum file remote tidak tersedia atau berbeda. Salinan lokal dipertahankan.');
  }
  if (!sameStat(local.stat, await local.file.stat({bigint: true}))) {
    throw new PublicError('File lokal berubah sebelum verifikasi selesai. Salinan lokal dipertahankan.');
  }
  return {fileId: id, size: local.size, sha256: local.sha256, checksumType, checksum, alreadyPresent};
}

export function makeUploader({openAccount, fetchImpl, sleepFn = sleep, sessionFor = verifiedSession} = {}) {
  async function uploadToFolder({account, path: localPath, parentId, remoteName}) {
    const {home, getAccessToken} = sessionFor(account);
    if (typeof parentId !== 'string' || !ID.test(parentId)) throw new PublicError('ID folder Drive tujuan tidak valid.');
    verifyName(remoteName);
    const {drive, name} = account;
    const options = {sleepFn};
    const local = await openForHash(localPath);
    try {
      const state = pendingStore(home, name, parentId, remoteName, 'file');
      const existing = await matches(drive, parentId, remoteName, options);
      if (existing.length > 1) throw new PublicError('Nama file tujuan ambigu di Drive. Pilih nama yang unik untuk arsip tersebut.');
      if (existing.length === 1) {
        const result = await checkRemote(drive, existing[0].id, local, parentId, remoteName, true, options);
        state.clear();
        return result;
      }
      let pending = state.read() ?? state.create({
        id: await generateId(drive, options), size: local.size, sha256: local.sha256, uri: null,
      });
      if (!ID.test(pending?.id ?? '') || pending.size !== local.size || pending.sha256 !== local.sha256) {
        throw new PublicError('Sesi atas nama file itu terkait dengan arsip lokal yang berbeda. Pilih nama arsip yang unik.');
      }
      let result;
      if (await getById(drive, pending.id, options)) {
        result = await checkRemote(drive, pending.id, local, parentId, remoteName, true, options);
      } else {
        let completed;
        try {
          completed = await resumeUpload({
            file: local.file, size: local.size, id: pending.id, name: remoteName, parentId,
            previousSession: pending.uri, getAccessToken, fetchImpl, sleepFn,
            saveSession(uri) { pending = {...pending, uri}; state.update(pending); },
          });
        } catch (error) {
          if (statusOf(error) !== 409) throw error;
          completed = {id: pending.id};
        }
        if (completed?.id !== pending.id) throw new PublicError('ID yang dikembalikan sesi upload berbeda dengan ID yang tercatat.');
        result = await checkRemote(drive, pending.id, local, parentId, remoteName, false, options);
      }
      const finalMatches = await matches(drive, parentId, remoteName, options);
      if (finalMatches.length !== 1 || finalMatches[0].id !== result.fileId) {
        throw new PublicError('Hasil pencarian nama remote belum cocok dengan hasil upload. Salinan lokal dipertahankan.');
      }
      state.clear();
      return result;
    } catch (error) {
      if (error instanceof PublicError) throw error;
      const status = statusOf(error);
      if (status === 401 || status === 403) {
        throw new PublicError(`Google Drive menolak upload untuk akun ${name} (HTTP ${status}). Periksa cakupan Drive, akses folder, dan kuota; salinan lokal dipertahankan.`);
      }
      throw new PublicError(`Upload atau verifikasi Drive gagal untuk akun ${name}. Ulangi dengan file dan nama tujuan yang sama; salinan lokal dipertahankan.`);
    } finally {
      await local.file.close();
    }
  }

  async function uploadBackup({home, account, path: localPath, parentNames, remoteName}) {
    verifyName(remoteName);
    const selected = await openAccount({home, account});
    try {
      const parentId = await resolveFolderPath(selected, parentNames, {sleepFn, sessionFor});
      return await uploadToFolder({account: selected, path: localPath, parentId, remoteName});
    } catch (error) {
      if (error instanceof PublicError) throw error;
      throw new PublicError(`Path tujuan Drive gagal diverifikasi untuk akun ${selected.name}. Periksa akses dan koneksi, lalu coba lagi.`);
    }
  }

  return {uploadBackup, uploadToFolder};
}
