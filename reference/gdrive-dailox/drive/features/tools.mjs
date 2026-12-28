import { setTimeout as delay } from 'node:timers/promises';
import { cleanFolderName, parseSourceFileName, resolveGroupFolderName } from './anime-name-parser.mjs';
import { similarity } from './anime-similarity.mjs';
import {
  ancestry, children, createFolder, define, FOLDER, folder, id, metadata,
  name, named, oneOf, protect, requireOptions, SHORTCUT, sorted, text, threshold,
} from './shared.mjs';

export const browse = define('browse', '--folder ID', '--folder root', { '--folder': id },
  (p, invalid) => requireOptions(p, invalid, '--folder'),
  async (p, { drive }, invalid) => {
    const target = await folder(drive, p['--folder'], invalid, '--folder');
    return sorted(await children(drive, target.id)).map(({ id, name, mimeType }) => ({ id, name, mimeType }));
  }, { mutates: false });

const renameOption = { '--file': id, '--folder': id, '--name': name, '--find': name, '--replace': text };
export const renamer = define('renamer',
  '(--file ID --name NAME | --folder ID --name NAME | --folder ID --find OLD --replace NEW) (--dry-run | --apply)',
  '--folder FolderABC --find "Prefix " --replace "" --dry-run', renameOption,
  (p, invalid) => {
    if (Boolean(p['--file']) === Boolean(p['--folder'])) throw invalid('pilih satu target: --file atau --folder');
    if (p['--name'] !== undefined) {
      if (p['--find'] !== undefined || p['--replace'] !== undefined) throw invalid('--name tidak dapat digabung dengan --find atau --replace');
      return;
    }
    requireOptions(p, invalid, '--folder', '--find', '--replace');
    if (p['--find'] === p['--replace']) throw invalid('--find dan --replace harus berbeda');
  },
  async (p, { drive }, invalid) => {
    const target = p['--folder'] ? await folder(drive, p['--folder'], invalid, '--folder') : await metadata(drive, p['--file']);
    if (p['--file'] && target.mimeType === FOLDER) throw invalid('--file menunjuk folder. Gunakan --folder untuk folder');
    if (target.id === 'root' || target.mimeType === SHORTCUT) throw invalid('root atau shortcut Drive tidak bisa diubah');
    const branch = await ancestry(drive, target, invalid);
    protect(branch, invalid);
    if (p['--name'] !== undefined && target.mimeType === FOLDER) {
      const isBackupAncestor = target.name === 'Nihilism' ||
        target.name === 'BACKUP-CENTER' && branch[1]?.name === 'Nihilism';
      if (isBackupAncestor) throw invalid('folder induk backup dailox dilindungi dari rename');
      protect([{ ...target, name: p['--name'] }, ...branch.slice(1)], invalid);
    }
    const operations = [];
    let scanned = 0;
    if (p['--name'] !== undefined) {
      const parent = branch[1];
      if (!parent) throw invalid('target --name tidak memiliki folder induk yang dapat diverifikasi');
      scanned += 1;
      const sibling = named(await children(drive, parent.id), p['--name'], invalid);
      if (sibling && sibling.id !== target.id) throw invalid('--name sudah dipakai objek lain dalam folder yang sama');
      if (target.name !== p['--name']) operations.push({ item: target, nextName: p['--name'] });
    } else {
      const visited = new Set();
      async function scan(current, chain) {
        if (visited.has(current.id)) throw invalid('folder sumber membentuk siklus');
        visited.add(current.id);
        protect(chain, invalid);
        const items = sorted(await children(drive, current.id));
        const names = new Map();
        for (const item of items) {
          const eligible = item.mimeType !== FOLDER && item.mimeType !== SHORTCUT;
          const nextName = eligible ? item.name.split(p['--find']).join(p['--replace']) : item.name;
          if (!names.has(nextName)) names.set(nextName, []);
          names.get(nextName).push(item.id);
          if (eligible) {
            scanned += 1;
            if (item.name !== nextName) {
              if (name(nextName)) throw invalid('--replace menghasilkan nama tidak sah atau kosong');
              operations.push({ item, nextName });
            }
          }
        }
        if (operations.some(({ item, nextName }) => names.get(nextName)?.includes(item.id) && names.get(nextName).length > 1)) {
          throw invalid('--replace menghasilkan nama ganda di folder yang sama');
        }
        for (const item of items) if (item.mimeType === FOLDER) await scan(item, [item, ...chain]);
      }
      await scan(target, branch);
    }
    if (p['--apply']) {
      for (const { item, nextName } of operations) {
        const current = await metadata(drive, item.id);
        const currentBranch = await ancestry(drive, current, invalid);
        protect(currentBranch, invalid);
        const parent = currentBranch[1];
        if (current.name !== item.name || !parent) throw invalid('target berubah sejak pengecekan. Jalankan --dry-run lagi');
        const sibling = named(await children(drive, parent.id), nextName, invalid);
        if (sibling && sibling.id !== item.id) throw invalid('nama tujuan sekarang dipakai. Jalankan --dry-run lagi');
        await drive.files.update({ fileId: item.id, requestBody: { name: nextName }, fields: 'id,name', supportsAllDrives: true });
        if (operations.length > 1) await delay(300);
      }
    }
    return { dryRun: Boolean(p['--dry-run']), scanned, planned: operations.length, renamed: p['--apply'] ? operations.length : 0 };
  });

export const cloner = define('cloner', '--source ID --target ID (--dry-run | --apply)',
  '--source FolderSumber --target FolderTujuan --dry-run', { '--source': id, '--target': id },
  (p, invalid) => {
    requireOptions(p, invalid, '--source', '--target');
    if (p['--source'] === p['--target']) throw invalid('--source dan --target harus berbeda');
  },
  async (p, { drive }, invalid) => {
    const source = await folder(drive, p['--source'], invalid, '--source');
    const target = await folder(drive, p['--target'], invalid, '--target');
    const targetBranch = await ancestry(drive, target, invalid);
    const sourceBranch = await ancestry(drive, source, invalid);
    if (sourceBranch.some(node => node.id === target.id) || targetBranch.some(node => node.id === source.id)) {
      throw invalid('--source dan --target tidak boleh sama atau berada di dalam satu sama lain');
    }
    protect(targetBranch, invalid);
    const counts = { folders: 0, files: 0, skipped: 0 };
    const visited = new Set();
    async function plan(sourceId, remoteParent, branch) {
      if (visited.has(sourceId)) throw invalid('folder sumber membentuk siklus');
      visited.add(sourceId);
      if (branch) protect(branch, invalid);
      const sourceItems = sorted(await children(drive, sourceId));
      const targetItems = remoteParent ? await children(drive, remoteParent.id) : [];
      if (new Set(sourceItems.map(item => item.name)).size !== sourceItems.length) {
        throw invalid('--source memuat beberapa objek dengan nama sama dalam satu folder');
      }
      const operations = [];
      for (const item of sourceItems) {
        if (item.mimeType === SHORTCUT) {
          counts.skipped += 1;
          continue;
        }
        const existing = named(targetItems, item.name, invalid);
        if (item.mimeType === FOLDER) {
          if (existing && existing.mimeType !== FOLDER) throw invalid('--target memuat file saat folder diperlukan');
          if (!existing) counts.folders += 1;
          const child = existing ?? { name: item.name };
          operations.push({ item, existing, sub: await plan(item.id, existing, [child, ...branch]) });
        } else if (existing) {
          if (existing.mimeType === FOLDER || existing.mimeType === SHORTCUT
            || existing.appProperties?.cloneSource && existing.appProperties.cloneSource !== item.id) {
            throw invalid('--target memuat objek yang bentrok dengan file sumber');
          }
          counts.skipped += 1;
        } else {
          counts.files += 1;
          operations.push({ item });
        }
      }
      return operations;
    }
    const tree = await plan(source.id, target, targetBranch);
    async function apply(parent, operations) {
      const parentBranch = await ancestry(drive, await metadata(drive, parent.id), invalid);
      protect(parentBranch, invalid);
      for (const { item, existing, sub } of operations) {
        const live = named(await children(drive, parent.id), item.name, invalid);
        if (live?.id !== existing?.id) throw invalid('--target berubah sejak pengecekan. Jalankan --dry-run lagi');
        if (sub) {
          protect([{ name: item.name }, ...parentBranch], invalid);
          await apply(existing ?? await createFolder(drive, parent.id, item.name), sub);
        } else {
          const { data } = await drive.files.copy({
            fileId: item.id, supportsAllDrives: true, fields: 'id,name',
            requestBody: { name: item.name, parents: [parent.id], appProperties: { cloneSource: item.id } },
          });
          if (!data?.id) throw invalid('Drive belum mengembalikan ID salinan. Periksa tujuan, lalu jalankan --dry-run lagi');
        }
      }
    }
    if (p['--apply']) await apply(target, tree);
    return { dryRun: Boolean(p['--dry-run']), ...counts };
  });

const animeOptions = {
  '--source': id, '--target': id, '--threshold': threshold, '--movie-keyword': value => /^[A-Za-z0-9]+$/.test(value) ? undefined : 'kata berisi huruf atau angka',
  '--movie-group': name, '--digit-group': name, '--mode': oneOf('constant'),
};
export const animeManager = define('anime-manager',
  '--source ID --target ID --threshold 0-100 --movie-keyword WORD --movie-group NAME --digit-group NAME [--mode constant] (--dry-run | --apply)',
  '--source FolderX --target FolderY --threshold 90 --movie-keyword Movie --movie-group "Anime Movie" --digit-group "Anime 0-9" --dry-run',
  animeOptions,
  (p, invalid) => {
    requireOptions(p, invalid, '--source', '--target', '--threshold', '--movie-keyword', '--movie-group', '--digit-group');
    if (p['--source'] === p['--target']) throw invalid('--source dan --target harus berbeda');
  },
  async (p, { drive }, invalid) => {
    const source = await folder(drive, p['--source'], invalid, '--source');
    const target = await folder(drive, p['--target'], invalid, '--target');
    const sourceBranch = await ancestry(drive, source, invalid);
    const targetBranch = await ancestry(drive, target, invalid);
    if (sourceBranch.some(node => node.id === target.id) || targetBranch.some(node => node.id === source.id)) {
      throw invalid('--source dan --target tidak boleh sama atau berada di dalam satu sama lain');
    }
    protect(sourceBranch, invalid);
    protect(targetBranch, invalid);
    const options = {
      movieKeyword: p['--movie-keyword'],
      movieGroupName: p['--movie-group'],
      digitGroupName: p['--digit-group'],
    };
    const groups = (await children(drive, target.id)).filter(item => item.mimeType === FOLDER);
    const sourceFiles = (await children(drive, source.id)).filter(item => item.mimeType !== FOLDER && item.mimeType !== SHORTCUT);
    const cache = new Map();
    const plans = [];
    const plannedNames = new Map();
    let skipped = 0;
    for (const file of sorted(sourceFiles)) {
      const parsed = parseSourceFileName(file.name);
      const groupName = parsed && resolveGroupFolderName(parsed.title, options);
      const group = groupName && named(groups.map(item => ({ ...item, name: item.name.trim().toLowerCase() })), groupName.toLowerCase(), invalid);
      if (!group) {
        skipped += 1;
        continue;
      }
      if (!cache.has(group.id)) cache.set(group.id, (await children(drive, group.id)).filter(item => item.mimeType === FOLDER));
      const candidates = cache.get(group.id).map(item => ({ ...item, score: similarity(parsed.title, cleanFolderName(item.name)) }));
      candidates.sort((a, b) => b.score - a.score);
      const [best, second] = candidates;
      if (!best || best.score <= Number(p['--threshold']) || best.score === second?.score) {
        skipped += 1;
        continue;
      }
      if (!plannedNames.has(best.id)) plannedNames.set(best.id, new Set((await children(drive, best.id)).map(item => item.name)));
      const names = plannedNames.get(best.id);
      if (names.has(file.name)) {
        skipped += 1;
        continue;
      }
      names.add(file.name);
      plans.push({ file, target: best });
    }
    if (p['--apply']) {
      for (const { file, target: destination } of plans) {
        const live = await metadata(drive, file.id);
        protect(await ancestry(drive, live, invalid), invalid);
        protect(await ancestry(drive, await metadata(drive, destination.id), invalid), invalid);
        if (live.name !== file.name || live.parents?.[0] !== source.id
          || named(await children(drive, destination.id), file.name, invalid)) {
          throw invalid('file sumber atau tujuan berubah sejak pengecekan. Jalankan --dry-run lagi');
        }
        await drive.files.update({
          fileId: file.id, addParents: destination.id, removeParents: source.id, supportsAllDrives: true, fields: 'id,parents',
        });
        if (plans.length > 1) await delay(300);
      }
    }
    return { dryRun: Boolean(p['--dry-run']), scanned: sourceFiles.length, planned: plans.length, moved: p['--apply'] ? plans.length : 0, skipped };
  });
