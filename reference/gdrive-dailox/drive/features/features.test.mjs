import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { features } from './index.mjs';
import { FOLDER } from './shared.mjs';

const fileMime = 'application/octet-stream';
const folder = (id, name, parent) => ({ id, name, mimeType: FOLDER, parents: parent ? [parent] : [] });
const file = (id, name, parent) => ({ id, name, mimeType: fileMime, parents: [parent] });

function fixture() {
  const data = new Map([
    folder('root', 'My Drive'),
    folder('src', 'Source', 'root'), folder('target', 'Target', 'root'),
    folder('sub', 'Sub', 'src'),
    file('srcfile', '[NEW] Angel Beats! - Episode 01.mp4', 'src'),
    file('subfile', 'Prefix Notes.txt', 'sub'),
    folder('group', 'Anime A', 'target'), folder('anime', 'Angel Beats! (Batch)', 'group'),
    folder('nihilism', 'Nihilism', 'root'), folder('center', 'BACKUP-CENTER', 'nihilism'),
    folder('daily', 'dailox', 'center'), file('dailyfile', 'dailox-20261216.gpg', 'daily'),
    folder('alt', 'Other', 'root'), folder('fakeDaily', 'dailox', 'alt'),
  ].map(item => [item.id, item]));
  const writes = [];
  let created = 0;
  const drive = {
    files: {
      async get({ fileId }) {
        if (!data.has(fileId)) throw new Error('private library response');
        return { data: structuredClone(data.get(fileId)) };
      },
      async list({ q }) {
        const target = q.split("'")[1];
        return { data: { files: [...data.values()].filter(item => !item.trashed && item.parents.includes(target)).map(item => structuredClone(item)) } };
      },
      async create({ requestBody }) {
        const item = { id: 'new' + ++created, ...requestBody };
        writes.push(['create', item.id]);
        data.set(item.id, item);
        return { data: structuredClone(item) };
      },
      async copy({ fileId, requestBody }) {
        const item = { ...data.get(fileId), ...requestBody, id: 'copy' + ++created };
        writes.push(['copy', fileId]);
        data.set(item.id, item);
        return { data: structuredClone(item) };
      },
      async update({ fileId, requestBody, addParents, removeParents }) {
        const item = data.get(fileId);
        if (requestBody) Object.assign(item, requestBody);
        if (removeParents) item.parents = item.parents.filter(parent => parent !== removeParents);
        if (addParents) item.parents.push(addParents);
        writes.push(['update', fileId]);
        return { data: structuredClone(item) };
      },
    },
  };
  return { data, writes, drive };
}

const examples = {
  browse: ['--folder', 'src'],
  renamer: ['--folder', 'src', '--find', 'Prefix ', '--replace', '', '--dry-run'],
  cloner: ['--source', 'src', '--target', 'target', '--dry-run'],
  'anime-manager': ['--source', 'src', '--target', 'target', '--threshold', '90',
    '--movie-keyword', 'Movie', '--movie-group', 'Anime Movie', '--digit-group', 'Anime 0-9', '--dry-run'],
  'upload-folder': ['--local', '/fixture', '--target', 'target', '--dry-run'],
  sync: ['--scope', 'all', '--dry-run'],
  quarterly: ['--local', '/fixture', '--target', 'target', '--dry-run'],
  config: ['--mode', 'show'],
  jobs: ['--view', 'last'],
};

async function run(command, args, account, io = {}) {
  let output = '';
  const result = await features[command].run({
    parsed: features[command].parse(args), account, io: { ...io, output: { write: value => { output += value; } } },
  });
  assert.deepEqual(JSON.parse(output), result);
  return result;
}

test('every exported feature validates inputs with its own command, problem and exact example', () => {
  assert.deepEqual(Object.keys(features).sort(), Object.keys(examples).sort());
  for (const [command, args] of Object.entries(examples)) {
    assert.doesNotThrow(() => features[command].parse(args));
    for (const invalid of [[...args, '--invalid'], [...args, 'surplus'], ['--unrecognized']]) {
      assert.throws(() => features[command].parse(invalid), error => error.publicMessage.includes(command)
        && error.publicMessage.includes('argumen tak dikenal atau berlebih') && error.publicMessage.includes(`Contoh: node drive/cli.mjs ${command}`));
    }
  }
  for (const command of ['browse', 'renamer', 'cloner', 'anime-manager', 'upload-folder', 'sync', 'quarterly', 'config']) {
    assert.throws(() => features[command].parse([]), error => error.publicMessage.includes(command) && error.publicMessage.includes('Contoh:'));
  }
  assert.throws(() => features.jobs.parse(['--view', 'bogus']), /last, log/);
  assert.throws(() => features.browse.parse(['--folder', 'bogus id']), /harus berupa ID Drive/);
});

test('renamer, cloner and anime-manager preview with any selected account and do not write', async () => {
  const fake = fixture();
  for (const name of ['Lataveash', 'Azavel', 'Iben']) {
    const account = { name, email: `${name}@example.test`, drive: fake.drive };
    assert.equal((await run('renamer', examples.renamer, account)).planned, 1);
    assert.equal((await run('cloner', examples.cloner, account)).files, 2);
    assert.equal((await run('anime-manager', examples['anime-manager'], account)).planned, 1);
  }
  assert.deepEqual(fake.writes, []);
});

test('renamer protects backup files and backup ancestors, and applies only the planned change', async () => {
  const fake = fixture();
  const account = { name: 'Lataveash', drive: fake.drive };
  await assert.rejects(run('renamer', ['--file', 'dailyfile', '--name', 'wrong', '--apply'], account), /dilindungi/);
  await assert.rejects(run('renamer', ['--folder', 'center', '--name', 'wrong', '--apply'], account), /dilindungi/);
  assert.deepEqual(fake.writes, []);
  const result = await run('renamer', [...examples.renamer.slice(0, -1), '--apply'], account);
  assert.equal(result.renamed, 1);
  assert.equal(fake.data.get('subfile').name, 'Notes.txt');
});

test('cloner skips existing copies on rerun, blocks recursive ancestry, and protects a newly planned dailox folder', async () => {
  const fake = fixture();
  const account = { name: 'Azavel', drive: fake.drive };
  await assert.rejects(run('cloner', ['--source', 'src', '--target', 'sub', '--apply'], account), /berada di dalam/);
  fake.data.delete('daily');
  await assert.rejects(run('cloner', ['--source', 'alt', '--target', 'center', '--apply'], account), /dilindungi/);
  assert.deepEqual(fake.writes, []);
  const result = await run('cloner', [...examples.cloner.slice(0, -1), '--apply'], account);
  assert.equal(result.files, 2);
  const resumed = await run('cloner', [...examples.cloner.slice(0, -1), '--apply'], account);
  assert.equal(resumed.files, 0);
  assert.equal(fake.writes.length, 3);
});

test('anime move retains matching thresholds, checks destination and does not change file names', async () => {
  const fake = fixture();
  const account = { name: 'Iben', drive: fake.drive };
  const args = examples['anime-manager'].slice(0, -1);
  const preview = await run('anime-manager', [...args, '--dry-run'], account);
  assert.equal(preview.planned, 1);
  const applied = await run('anime-manager', [...args, '--apply'], account);
  assert.equal(applied.moved, 1);
  assert.deepEqual(fake.data.get('srcfile').parents, ['anime']);
  assert.equal(fake.data.get('srcfile').name, '[NEW] Angel Beats! - Episode 01.mp4');
});

test('local features use per-account state and quarterly uploads an actual ZIP only on apply', async t => {
  const home = await fs.mkdtemp(path.join(os.tmpdir(), 'dailox-feature-fixture-'));
  t.after(() => fs.rm(home, { force: true, recursive: true }));
  const album = path.join(home, 'album');
  await fs.mkdir(album);
  const original = path.join(album, 'original.txt');
  await fs.writeFile(original, 'fixture text');
  await fs.symlink('/etc/passwd', path.join(album, 'symlink'));
  const fake = fixture();
  const account = { name: 'Lataveash', drive: fake.drive };
  const calls = [];
  const io = {
    home,
    async uploadToFolder(options) {
      calls.push(options.remoteName);
      assert.equal(options.account, account);
      if (options.path.endsWith('.zip')) {
        assert.equal((await fs.stat(options.path)).mode & 0o777, 0o600);
        const archive = await fs.readFile(options.path);
        const end = archive.lastIndexOf(Buffer.from([0x50, 0x4b, 0x05, 0x06]));
        const entries = [];
        let offset = archive.readUInt32LE(end + 16);
        for (let index = 0; index < archive.readUInt16LE(end + 10); index += 1) {
          assert.equal(archive.readUInt32LE(offset), 0x02014b50);
          const nameLength = archive.readUInt16LE(offset + 28);
          const extraLength = archive.readUInt16LE(offset + 30);
          const commentLength = archive.readUInt16LE(offset + 32);
          entries.push(archive.subarray(offset + 46, offset + 46 + nameLength).toString('utf8'));
          offset += 46 + nameLength + extraLength + commentLength;
        }
        assert.deepEqual(entries, ['album/', 'album/original.txt']);
      }
      const item = file('fixture-upload-' + calls.length, options.remoteName, options.parentId);
      fake.data.set(item.id, item);
      return { fileId: item.id };
    },
  };

  const set = ['--mode', 'set', '--key', 'Camera', '--scope', 'main', '--local', album, '--target', 'target'];
  assert.equal((await run('config', [...set, '--dry-run'], account, io)).updated, false);
  assert.deepEqual((await run('config', ['--mode', 'show'], account, io)).main, []);
  assert.equal((await run('config', [...set, '--apply'], account, io)).updated, true);
  assert.equal((await run('sync', ['--scope', 'main', '--dry-run'], account, io)).targets[0].files, 1);
  assert.equal((await run('upload-folder', ['--local', album, '--target', 'target', '--dry-run'], account, io)).files, 1);
  assert.equal((await run('quarterly', ['--local', album, '--target', 'target', '--dry-run'], account, io)).files, 1);
  assert.deepEqual(calls, []);
  assert.deepEqual(fake.writes, []);
  await run('quarterly', ['--local', album, '--target', 'target', '--apply'], account, io);
  assert.equal(calls.length, 1);
  await run('sync', ['--scope', 'main', '--apply'], account, io);
  await fs.rename(original, path.join(album, 'renamed.txt'));
  const preview = await run('sync', ['--scope', 'main', '--dry-run'], account, io);
  assert.deepEqual(preview.targets[0].renameCandidates, [
    { id: 'fixture-upload-2', from: 'original.txt', to: 'renamed.txt' },
  ]);
  assert.equal((await run('sync', ['--scope', 'main', '--rename', 'fixture-upload-2', '--apply'], account, io)).renamed, 1);
  assert.equal(fake.data.get('fixture-upload-2').name, 'renamed.txt');
  assert.equal((await run('jobs', ['--view', 'log'], account, io)).length, 3);
  assert.equal(await run('jobs', ['--view', 'last'], { name: 'Iben', drive: fake.drive }, io), null);
  assert.deepEqual((await fs.readdir(path.join(home, 'features/Lataveash'))).sort(), ['jobs.json', 'mappings.json', 'sync-Camera.json']);
});
