import fs from 'node:fs/promises';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { randomUUID } from 'node:crypto';
import { atomicJson, driveHome, privateDirectory, readJson } from '../core/storage.mjs';
import { getCurrentSeason } from './quarterly-calendar.mjs';
import {
  ancestry, children, createFolder, define, failure, FOLDER, folder, id,
  metadata, name, named, oneOf, protect, requireOptions,
} from './shared.mjs';

const mappingKey = value => /^[A-Za-z][A-Za-z0-9_-]{0,31}$/.test(value) ? undefined : 'nama mapping yang dimulai huruf dan berisi paling banyak 32 huruf, angka, _ atau -';
const localPath = value => value && !/[\u0000-\u001f\u007f]/.test(value) ? undefined : 'path lokal yang tidak kosong';
const scopes = ['main', 'other'];
const LOCAL = '--local';
const TARGET = '--target';

function stateDir(account, io, create = false) {
  if (mappingKey(account.name)) throw failure('Nama akun tidak valid untuk menyimpan status. Cek node drive/cli.mjs accounts.');
  const home = driveHome(io.home);
  privateDirectory(home);
  const root = path.join(home, 'features');
  const dir = path.join(root, account.name);
  try {
    privateDirectory(root, { create });
    privateDirectory(dir, { create });
    return dir;
  } catch (error) {
    if (error.code !== 'ENOENT' || create) throw error;
    return undefined;
  }
}

function readState(dir, file, empty) {
  if (!dir) return empty;
  try {
    return readJson(path.join(dir, file));
  } catch (error) {
    if (error.code === 'ENOENT') return empty;
    throw error;
  }
}

async function locked(dir, run, invalid) {
  const lock = path.join(dir, '.active');
  try {
    await fs.mkdir(lock, { mode: 0o700 });
  } catch (error) {
    if (error.code !== 'EEXIST') throw error;
    throw invalid('ada operasi akun berjalan atau lock lokal tertinggal. Periksa status sebelum mencoba lagi');
  }
  try {
    return await run();
  } finally {
    await fs.rmdir(lock);
  }
}

function showMappings(dir) {
  const map = readState(dir, 'mappings.json', { version: 1, main: [], other: [], quarterlyTarget: null });
  if (map.version !== 1 || scopes.some(scope => !Array.isArray(map[scope])
    || map[scope].some(item => mappingKey(item.key) || localPath(item.local) || !path.isAbsolute(item.local) || id(item.target)))
    || map.quarterlyTarget !== null && id(map.quarterlyTarget)) {
    throw failure('Konfigurasi mapping akun rusak. Periksa format JSON versi 1 pada folder data fitur.');
  }
  return map;
}

const configOptions = {
  '--mode': oneOf('show', 'set', 'move', 'remove', 'quarterly'),
  '--dry-run': true, '--apply': true,
  '--key': mappingKey, '--scope': oneOf(...scopes), [LOCAL]: localPath, [TARGET]: id,
};
const configFlags = {
  show: [], set: ['--key', '--scope', LOCAL, TARGET], move: ['--key', '--scope'], remove: ['--key'], quarterly: [TARGET],
};

export const config = define('config',
  '--mode (show|set|move|remove|quarterly) [--key NAME] [--scope main|other] [--local PATH] [--target ID] [--dry-run|--apply]',
  '--mode set --key Camera --scope main --local "$HOME/storage/dcim" --target FolderCamera --dry-run',
  configOptions, (p, invalid) => {
    requireOptions(p, invalid, '--mode');
    const needed = configFlags[p['--mode']];
    requireOptions(p, invalid, ...needed);
    const mutationFlags = ['--dry-run', '--apply'];
    for (const flag of Object.keys(p)) {
      if (flag !== '--mode' && !needed.includes(flag) && !(p['--mode'] !== 'show' && mutationFlags.includes(flag))) {
        throw invalid(`${flag} tidak berlaku untuk --mode ${p['--mode']}`);
      }
    }
    if (p['--mode'] !== 'show' && Boolean(p['--dry-run']) === Boolean(p['--apply'])) {
      throw invalid('pilih tepat satu: --dry-run untuk pratinjau atau --apply untuk menyimpan mapping');
    }
  },
  async (p, account, invalid, io) => {
    const mode = p['--mode'];
    const dir = stateDir(account, io, Boolean(p['--apply']));
    if (mode === 'show') return showMappings(dir);
    const update = async () => {
      const state = showMappings(dir);
      const key = p['--key'];
      const sourceScope = scopes.find(scope => state[scope].some(item => item.key === key));
      if (mode === 'set' || mode === 'quarterly') {
        const remote = await folder(account.drive, p[TARGET], invalid, TARGET);
        protect(await ancestry(account.drive, remote, invalid), invalid);
        if (mode === 'quarterly') state.quarterlyTarget = remote.id;
        else {
          await localFolder(p[LOCAL], invalid);
          if (sourceScope) state[sourceScope] = state[sourceScope].filter(item => item.key !== key);
          state[p['--scope']].push({ key, local: path.resolve(p[LOCAL]), target: remote.id });
        }
      } else {
        if (!sourceScope) throw invalid('--key tidak ditemukan. Lihat mapping dengan config --mode show');
        const item = state[sourceScope].find(entry => entry.key === key);
        state[sourceScope] = state[sourceScope].filter(entry => entry.key !== key);
        if (mode === 'move') state[p['--scope']].push(item);
      }
      if (p['--apply']) atomicJson(path.join(dir, 'mappings.json'), state);
      return { updated: Boolean(p['--apply']), dryRun: Boolean(p['--dry-run']), mode };
    };
    return p['--apply'] ? locked(dir, update, invalid) : update();
  }, { mutates: false });

async function localFolder(input, invalid) {
  const location = path.resolve(input);
  try {
    const stat = await fs.lstat(location);
    if (!stat.isDirectory() || location === path.parse(location).root) {
      throw invalid('--local harus menunjuk direktori biasa selain root, tanpa symlink sebagai target');
    }
    return location;
  } catch (error) {
    if (error.code === 'ENOENT') throw invalid('--local menunjuk direktori yang tidak ada');
    if (error.code === 'EACCES') throw invalid('--local tidak dapat dibaca oleh akun sistem ini');
    throw error;
  }
}

async function localTree(location, deep) {
  const result = [];
  for (const node of (await fs.readdir(location, { withFileTypes: true })).sort((a, b) => a.name.localeCompare(b.name))) {
    const source = path.join(location, node.name);
    if (node.isDirectory()) {
      const stat = await fs.lstat(source);
      if (!stat.isDirectory()) throw failure('Tipe direktori lokal berubah saat dipindai. Jalankan ulang --dry-run.');
      result.push({ name: node.name, source, bytes: 0, mtimeMs: stat.mtimeMs, nested: deep ? await localTree(source, true) : [] });
    } else if (node.isFile()) {
      const stat = await fs.lstat(source);
      if (!stat.isFile()) throw failure('Tipe file lokal berubah saat dipindai. Jalankan ulang --dry-run.');
      result.push({ name: node.name, source, bytes: stat.size, mtimeMs: stat.mtimeMs });
    }
  }
  return result;
}

async function verifyLocal(item, invalid) {
  const stat = await fs.lstat(item.source);
  if (item.nested ? !stat.isDirectory() : !stat.isFile() || stat.size !== item.bytes || stat.mtimeMs !== item.mtimeMs) {
    throw invalid('sumber lokal berubah sejak pengecekan. Jalankan ulang --dry-run');
  }
}

async function planUpload(drive, tree, target, branch, invalid) {
  const existing = target ? await children(drive, target.id) : [];
  const ops = [];
  for (const item of tree) {
    const match = named(existing, item.name, invalid);
    if (match && (item.nested ? match.mimeType !== FOLDER : match.mimeType === FOLDER)) {
      throw invalid('nama yang sama di Drive memiliki jenis file atau folder yang berbeda');
    }
    let sub;
    if (item.nested) {
      const node = match ?? { name: item.name };
      protect([node, ...branch], invalid);
      sub = await planUpload(drive, item.nested, match, [node, ...branch], invalid);
    }
    ops.push({ item, match, sub });
  }
  return ops;
}

function countPlan(plan) {
  let files = 0;
  let folders = 0;
  let bytes = 0;
  for (const operation of plan) {
    if (operation.sub) {
      const inner = countPlan(operation.sub);
      files += inner.files;
      folders += inner.folders + (operation.match ? 0 : 1);
      bytes += inner.bytes;
    } else {
      files += 1;
      bytes += operation.item.bytes;
    }
  }
  return { files, folders, bytes };
}

async function uploadOne(account, io, input) {
  const upload = io.uploadToFolder ?? (await import('../core/index.mjs')).uploadToFolder;
  return upload({ account, ...input });
}

async function applyPlan(account, target, plan, invalid, io, index) {
  const { drive } = account;
  const branch = await ancestry(drive, await metadata(drive, target.id), invalid);
  protect(branch, invalid);
  let completed = 0;
  for (const { item, sub, match } of plan) {
    await verifyLocal(item, invalid);
    if (sub) {
      const current = named(await children(drive, target.id), item.name, invalid);
      if (match?.id !== current?.id) throw invalid('folder Drive berubah sejak pengecekan. Jalankan ulang --dry-run');
      protect([{ name: item.name }, ...branch], invalid);
      const destination = current ?? await createFolder(drive, target.id, item.name);
      completed += await applyPlan(account, destination, sub, invalid, io);
      if (index) index.push({ id: destination.id, name: item.name, kind: 'folder', bytes: 0, mtimeMs: item.mtimeMs });
    } else {
      const result = await uploadOne(account, io, { path: item.source, parentId: target.id, remoteName: item.name });
      if (index) index.push({ id: result.fileId, name: item.name, kind: 'file', bytes: item.bytes, mtimeMs: item.mtimeMs });
      completed += 1;
    }
  }
  return completed;
}

async function withJob(account, io, feature, invalid, action) {
  const dir = stateDir(account, io, true);
  const filename = path.join(dir, 'jobs.json');
  return locked(dir, async () => {
    const previous = readState(dir, 'jobs.json', []);
    if (!Array.isArray(previous)) throw invalid('riwayat pekerjaan akun tidak valid');
    const job = { id: randomUUID(), feature, status: 'berjalan', startedAt: new Date().toISOString() };
    const persist = () => atomicJson(filename, [job, ...previous].slice(0, 20));
    persist();
    try {
      const result = await action();
      job.status = 'sukses';
      job.finishedAt = new Date().toISOString();
      persist();
      return result;
    } catch (error) {
      job.status = 'gagal';
      job.finishedAt = new Date().toISOString();
      persist();
      throw error;
    }
  }, invalid);
}

export const jobs = define('jobs', '[--view last|log]', '--view last',
  { '--view': oneOf('last', 'log') }, () => {},
  async (p, account, invalid, io) => {
    const records = readState(stateDir(account, io), 'jobs.json', []);
    if (!Array.isArray(records)) throw invalid('format riwayat pekerjaan akun tidak valid');
    return p['--view'] === 'log' ? records : (records[0] ?? null);
  }, { mutates: false });

export const uploadFolder = define('upload-folder', '--local PATH --target ID (--dry-run | --apply)',
  '--local "$HOME/storage/downloads/album" --target FolderAlbum --dry-run',
  { [LOCAL]: localPath, [TARGET]: id },
  (p, invalid) => requireOptions(p, invalid, LOCAL, TARGET),
  async (p, account, invalid, io) => {
    const location = await localFolder(p[LOCAL], invalid);
    const target = await folder(account.drive, p[TARGET], invalid, TARGET);
    const branch = await ancestry(account.drive, target, invalid);
    protect(branch, invalid);
    const tree = [{ name: path.basename(location), source: location, nested: await localTree(location, true) }];
    const plan = await planUpload(account.drive, tree, target, branch, invalid);
    if (p['--dry-run']) return { dryRun: true, ...countPlan(plan) };
    return withJob(account, io, 'upload-folder', invalid, async () => ({
      dryRun: false, ...countPlan(plan), completed: await applyPlan(account, target, plan, invalid, io),
    }));
  });

function candidateRenames(previous, plan, destination) {
  if (!Array.isArray(previous?.items) || previous.destination !== destination) return [];
  const localNames = new Set(plan.map(operation => operation.item.name));
  const priorNames = new Set(previous.items.map(row => row.name));
  const additions = plan.filter(operation => !operation.match && !priorNames.has(operation.item.name));
  const missing = previous.items.filter(row => !localNames.has(row.name) && !id(row.id));
  const proposed = [];
  for (const operation of additions) {
    const { item } = operation;
    const matches = missing.filter(row => row.kind === (item.nested ? 'folder' : 'file')
      && row.bytes === item.bytes && Math.floor(row.mtimeMs / 1000) === Math.floor(item.mtimeMs / 1000));
    if (matches.length === 1) proposed.push({ previous: matches[0], operation });
  }
  return proposed.filter(entry => proposed.filter(candidate => candidate.previous.id === entry.previous.id).length === 1);
}

export const sync = define('sync', '--scope main|other|all [--rename ID] (--dry-run | --apply)',
  '--scope main --dry-run', { '--scope': oneOf('main', 'other', 'all'), '--rename': id },
  (p, invalid) => requireOptions(p, invalid, '--scope'),
  async (p, account, invalid, io) => {
    const dir = stateDir(account, io);
    const map = showMappings(dir);
    const scope = p['--scope'];
    const list = scope === 'all' ? [...map.main, ...map.other] : map[scope];
    if (list.length === 0) throw invalid('scope belum punya mapping. Jalankan config --mode set --apply terlebih dahulu');
    const groups = [];
    for (const mapping of list) {
      const location = await localFolder(mapping.local, invalid);
      const target = await folder(account.drive, mapping.target, invalid, TARGET);
      const branch = await ancestry(account.drive, target, invalid);
      protect(branch, invalid);
      const plan = await planUpload(account.drive, await localTree(location, false), target, branch, invalid);
      const indexName = `sync-${mapping.key}.json`;
      const candidates = candidateRenames(readState(dir, indexName, null), plan, target.id);
      groups.push({ target, plan, candidates, indexName });
    }
    const summary = groups.map(({ plan, candidates }) => ({
      ...countPlan(plan),
      renameCandidates: candidates.map(({ previous, operation }) => ({
        id: previous.id, from: previous.name, to: operation.item.name,
      })),
    }));
    const selected = p['--rename'];
    if (selected && groups.flatMap(group => group.candidates).filter(candidate => candidate.previous.id === selected).length !== 1) {
      throw invalid('--rename harus satu ID unik dari renameCandidates hasil --dry-run');
    }
    if (p['--dry-run']) return { dryRun: true, scope, targets: summary };
    return withJob(account, io, 'sync', invalid, async () => {
      let completed = 0;
      let renamed = 0;
      for (const { target, plan, candidates, indexName } of groups) {
        const index = [];
        const chosen = selected && candidates.find(candidate => candidate.previous.id === selected);
        if (chosen) {
          const { operation, previous } = chosen;
          const live = await metadata(account.drive, previous.id);
          const branch = await ancestry(account.drive, live, invalid);
          protect(branch, invalid);
          await verifyLocal(operation.item, invalid);
          if (live.name !== previous.name || branch[1]?.id !== target.id
            || named(await children(account.drive, target.id), operation.item.name, invalid)) {
            throw invalid('sumber atau tujuan rename berubah. Ulangi --dry-run');
          }
          protect([{ name: operation.item.name }, ...branch.slice(1)], invalid);
          await account.drive.files.update({
            fileId: live.id, requestBody: { name: operation.item.name }, fields: 'id,name', supportsAllDrives: true,
          });
          index.push({ ...previous, name: operation.item.name });
          renamed += 1;
        }
        completed += await applyPlan(account, target, plan.filter(operation => operation !== chosen?.operation), invalid, io, index);
        atomicJson(path.join(stateDir(account, io, true), indexName), { destination: target.id, items: index });
      }
      return { dryRun: false, scope, completed, renamed, targets: summary };
    });
  });

async function packZip(source, output) {
  const helper = fileURLToPath(new URL('./pack.py', import.meta.url));
  await new Promise((resolve, reject) => {
    const child = spawn('python3', ['-I', helper, source, output], { stdio: 'ignore' });
    child.once('error', () => reject(failure('quarterly: Python 3 tidak tersedia. Di Termux jalankan pkg install python, lalu ulangi --dry-run.')));
    child.once('exit', code => code === 0 ? resolve() : reject(failure('quarterly: ZIP gagal dibentuk. Periksa ruang, izin baca dan perubahan sumber. Ulangi dengan --dry-run.')));
  });
}

export const quarterly = define('quarterly', '--local PATH [--target ID] (--dry-run | --apply)',
  '--local "$HOME/storage/downloads/album" --target FolderArsip --dry-run',
  { [LOCAL]: localPath, [TARGET]: id },
  (p, invalid) => requireOptions(p, invalid, LOCAL),
  async (p, account, invalid, io) => {
    const { drive } = account;
    const dir = stateDir(account, io);
    const location = await localFolder(p[LOCAL], invalid);
    const targetId = p[TARGET] ?? showMappings(dir).quarterlyTarget;
    if (!targetId) throw invalid('--target kurang. Isi ID atau atur config --mode quarterly --target FolderArsip --apply');
    const parent = await folder(drive, targetId, invalid, TARGET);
    const branch = await ancestry(drive, parent, invalid);
    protect(branch, invalid);
    const season = getCurrentSeason();
    const existing = named(await children(drive, parent.id), season, invalid);
    if (existing && existing.mimeType !== FOLDER) throw invalid('nama musim sudah dipakai file di --target');
    const count = items => items.reduce((total, item) => {
      const nested = item.nested ? count(item.nested) : { bytes: item.bytes, files: 1 };
      return { bytes: total.bytes + nested.bytes, files: total.files + nested.files };
    }, { bytes: 0, files: 0 });
    const summary = count(await localTree(location, true));
    if (p['--dry-run']) return { dryRun: true, season, createsSeasonFolder: !existing, ...summary };
    return withJob(account, io, 'quarterly', invalid, async () => {
      const dataRoot = stateDir(account, io, true);
      const temp = await fs.mkdtemp(path.join(dataRoot, 'quarterly-'));
      try {
        const archive = path.join(temp, 'archive.zip');
        await packZip(location, archive);
        const stamp = new Date().toISOString().replace(/[:.]/g, '-');
        const live = named(await children(drive, parent.id), season, invalid);
        if (live?.id !== existing?.id) throw invalid('folder musim berubah sejak pengecekan. Jalankan --dry-run lagi');
        protect(await ancestry(drive, await metadata(drive, parent.id), invalid), invalid);
        const destination = live ?? await createFolder(drive, parent.id, season);
        const result = await uploadOne(account, io, {
          path: archive, parentId: destination.id, remoteName: `${path.basename(location)}-${stamp}.zip`,
        });
        return { dryRun: false, season, ...summary, fileId: result.fileId };
      } finally {
        await fs.rm(temp, { recursive: true, force: true });
      }
    });
  });
