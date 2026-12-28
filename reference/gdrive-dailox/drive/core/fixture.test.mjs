import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {EventEmitter} from 'node:events';
import {test} from 'node:test';
import {loopbackAuthorization, makeAccounts} from './accounts.mjs';
import {makeUploader, resolveFolderPath} from './upload.mjs';
import {PublicError} from './storage.mjs';

const ACCOUNTS = ['Lataveash', 'Azavel', 'Iben'];
const emails = Object.fromEntries(ACCOUNTS.map(name => [name, name.toLowerCase() + '@example.invalid']));
const rootRow = {id: 'ROOT', mimeType: 'application/vnd.google-apps.folder'};
const one = {id: 'PARENT', name: 'Nihilism', parents: ['ROOT'], mimeType: rootRow.mimeType};
const two = {id: 'CENTER', name: 'BACKUP-CENTER', parents: ['PARENT'], mimeType: rootRow.mimeType};
const stages = ['Nihilism', 'BACKUP-CENTER', 'dailox'];
const payload = Buffer.from('fixture only');
const noWait = async () => {};
const digest = (method, bytes = payload) => createHash(method).update(bytes).digest('hex');
const rejectMessage = fragment => error => error instanceof PublicError && error.publicMessage.includes(fragment);

class FakeOAuth extends EventEmitter {
  setCredentials(tokens) { this.credentials = tokens; }
  async getAccessToken() { return {token: this.credentials.access_token}; }
}

async function fixture(t, overrides = {}) {
  const home = await fs.mkdtemp(path.join(os.tmpdir(), 'drive-core-fixture-'));
  t.after(() => fs.rm(home, {recursive: true, force: true}));
  const put = (file, object) => fs.writeFile(file, JSON.stringify(object), {mode: 0o600});
  const get = async file => JSON.parse(await fs.readFile(file, 'utf8'));
  await fs.mkdir(path.join(home, 'accounts'), {mode: 0o700});
  const registry = {version: 1, default: 'Lataveash', accounts: {}};
  for (const name of ACCOUNTS) {
    registry.accounts[name] = {email: emails[name]};
    const dir = path.join(home, 'accounts', name);
    await fs.mkdir(dir, {mode: 0o700});
    await put(path.join(dir, 'credentials.json'), {installed: {client_id: 'fixture-client'}});
    await put(path.join(dir, 'token.json'), {refresh_token: 'fixture-refresh', access_token: name});
  }
  await put(path.join(home, 'registry.json'), registry);
  const localPath = path.join(home, 'local.bin');
  await fs.writeFile(localPath, payload, {mode: 0o600});
  const rows = new Map([one, two].map(item => [item.id, item]));
  let ids = 0;
  let upload;
  let puts = 0;
  const calls = [];
  const drive = ({auth}) => ({
    about: {async get() {
      const name = auth.credentials.access_token;
      calls.push(['about', name]);
      if (overrides.refresh) auth.emit('tokens', {access_token: 'updated-fixture-access'});
      return {data: {user: {emailAddress: overrides.email ?? emails[name] ?? 'new@example.invalid'}}};
    }},
    files: {
      async list({q}) {
        calls.push(['list', q]);
        const [, parent, name] = /and '([^']+)' in parents and name = '([^']+)'/.exec(q);
        return {data: {files: [...rows.values()].filter(r => r.name === name && r.parents.includes(parent))}};
      },
      async get({fileId}) {
        calls.push(['get', fileId]);
        if (fileId === 'root') return {data: rootRow};
        if (!rows.has(fileId)) throw Object.assign(new Error('fake response'), {status: 404});
        return {data: rows.get(fileId)};
      },
      async generateIds() {
        calls.push(['generate']);
        return {data: {ids: [`ID${ids++}`]}};
      },
      async create({requestBody}) {
        calls.push(['create', requestBody.name]);
        rows.set(requestBody.id, requestBody);
        return {data: requestBody};
      },
    },
  });
  const google = {auth: {OAuth2: FakeOAuth}, drive};
  const accounts = makeAccounts({googleFactory: async () => google,
    authorize: async () => ({access_token: 'new', refresh_token: 'fixture-new-refresh'})});
  const fetchImpl = async (uri, options) => {
    calls.push(['fetch', options.method, options.headers['Content-Range']]);
    if (options.method === 'POST') {
      const body = JSON.parse(options.body);
      upload = {id: body.id, name: body.name, parents: body.parents, bytes: Buffer.alloc(0)};
      return new Response(null, {status: 200, headers: {Location: overrides.invalidUri ??
        'https://www.googleapis.com/upload/drive/v3/files?upload_id=fixture'}});
    }
    const range = options.headers['Content-Range'];
    if (range.startsWith('bytes */') && !rows.has(upload.id)) {
      if (overrides.expiredQuery) return new Response(null, {status: 404});
      return new Response(null, {status: 308, headers: upload.bytes.length
        ? {Range: `bytes=0-${upload.bytes.length - 1}`} : {}});
    }
    if (!range.startsWith('bytes */')) {
      assert.match(range, new RegExp(`^bytes ${upload.bytes.length}-`));
      const body = Buffer.from(options.body);
      if (overrides.partial && puts++ === 0) {
        upload.bytes = body.subarray(0, 3);
        return new Response(null, {status: 503});
      }
      if (overrides.interrupt?.()) return new Response(null, {status: 403});
      upload.bytes = Buffer.concat([upload.bytes, body]);
      rows.set(upload.id, {
        id: upload.id, name: upload.name, parents: upload.parents,
        size: String(upload.bytes.length),
        ...(overrides.md5 ? {} : {sha256Checksum: digest('sha256', upload.bytes)}),
        md5Checksum: digest('md5', upload.bytes),
      });
    }
    return Response.json({id: upload.id}, {status: 200});
  };
  const uploader = makeUploader({...accounts, fetchImpl, sleepFn: noWait});
  const run = (account = 'Lataveash') => uploader.uploadBackup({
    home, path: localPath, account, remoteName: 'archive.gpg', parentNames: stages,
  });
  return {home, localPath, accounts, uploader, run, calls, rows, put, get};
}

test('pilih tiga akun, default lokal, dan nama tidak dikenal ditolak', async t => {
  const f = await fixture(t);
  for (const name of ACCOUNTS) {
    const selected = await f.accounts.openAccount({home: f.home, account: name});
    assert.equal(selected.email, emails[name]);
  }
  f.accounts.setDefault(f.home, 'Iben');
  assert.equal((await f.accounts.openAccount({home: f.home})).name, 'Iben');
  await assert.rejects(f.accounts.openAccount({home: f.home, account: 'Unknown'}), rejectMessage('Azavel, Iben, Lataveash'));
});

test('email salah mencegah semua operasi file dan perubahan token', async t => {
  const f = await fixture(t, {email: emails.Azavel, refresh: true});
  await assert.rejects(f.run('Lataveash'), rejectMessage('registri mengharapkan'));
  const credentials = await f.get(path.join(f.home, 'accounts/Lataveash/token.json'));
  assert.equal(credentials.access_token, 'Lataveash');
  assert.deepEqual(f.calls, [['about', 'Lataveash']]);
});

test('token refresh hanya ditulis pada akun yang cocok dan tetap privat', async t => {
  const f = await fixture(t, {refresh: true});
  await f.accounts.openAccount({home: f.home, account: 'Azavel'});
  const changed = path.join(f.home, 'accounts/Azavel/token.json');
  assert.equal((await f.get(changed)).access_token, 'updated-fixture-access');
  assert.equal((await fs.stat(changed)).mode & 0o777, 0o600);
  assert.equal((await f.get(path.join(f.home, 'accounts/Iben/token.json'))).access_token, 'Iben');
});

test('akun baru diarahkan ke callback dan diaktifkan setelah about', async t => {
  const f = await fixture(t);
  const added = await f.accounts.addAccount({home: f.home, name: 'Cadangan', email: 'new@example.invalid', clientFrom: 'Iben'});
  assert.deepEqual(added, {name: 'Cadangan', email: 'new@example.invalid'});
  assert.equal(f.accounts.listAccounts(f.home).default, 'Lataveash');
  assert.equal((await fs.stat(path.join(f.home, 'accounts/Cadangan'))).mode & 0o777, 0o700);
  assert.equal((await fs.stat(path.join(f.home, 'accounts/Cadangan/token.json'))).mode & 0o777, 0o600);
  await assert.rejects(f.accounts.addAccount({home: f.home, name: 'Wrong', email: 'wrong@example.invalid', clientFrom: 'Iben'}),
    rejectMessage('registri mengharapkan'));
  assert.equal(Object.hasOwn(f.accounts.listAccounts(f.home).accounts, 'Wrong'), false);
});

test('callback loopback memvalidasi state dan pertukaran OAuth memakai PKCE', async () => {
  const server = new EventEmitter();
  server.listen = (port, host, callback) => {
    assert.equal(port, 53682);
    assert.equal(host, '127.0.0.1');
    callback();
  };
  server.close = () => {};
  server.closeAllConnections = () => {};
  let query;
  const auth = {
    generateAuthUrl(options) {
      query = options;
      return 'https://accounts.google.com/fixture';
    },
    async getToken({code, codeVerifier, redirect_uri}) {
      assert.equal(code, 'fixture-code');
      assert.equal(redirect_uri, 'http://127.0.0.1:53682/oauth2callback');
      assert.equal(createHash('sha256').update(codeVerifier).digest('base64url'), query.code_challenge);
      return {tokens: {access_token: 'fixture-access', refresh_token: 'fixture-refresh'}};
    },
  };
  const notify = message => {
    assert.match(message, /klik Izinkan/);
    assert.equal(query.code_challenge_method, 'S256');
    assert.equal(query.access_type, 'offline');
    const send = (state, expectedStatus) => server.emit('request', {
      method: 'GET', headers: {host: '127.0.0.1:53682'},
      url: '/oauth2callback?code=fixture-code&state=' + state,
    }, {
      writeHead(status) { assert.equal(status, expectedStatus); },
      end(body) { assert.ok(!body.includes('fixture-code')); },
    });
    send('wrong-state', 404);
    send(query.state, 200);
  };
  const tokens = await loopbackAuthorization({
    auth, email: 'new@example.invalid', port: 53682, notify, createServerFn: () => server,
  });
  assert.equal(tokens.refresh_token, 'fixture-refresh');
});

test('validasi parent, buat hanya tujuan akhir, verifikasi SHA-256 dan retry nama identik', async t => {
  const f = await fixture(t);
  const first = await f.run();
  assert.equal(first.checksumType, 'sha256');
  assert.equal(first.sha256, digest('sha256'));
  assert.equal(first.size, payload.length);
  assert.equal(first.alreadyPresent, false);
  const second = await f.run();
  assert.equal(second.fileId, first.fileId);
  assert.equal(second.alreadyPresent, true);
  assert.equal(f.calls.filter(c => c[0] === 'create').length, 1);
  assert.equal(f.calls.filter(c => c[0] === 'fetch' && c[1] === 'POST').length, 1);
  await fs.writeFile(f.localPath, Buffer.alloc(payload.length, 0x7f));
  await assert.rejects(f.run(), rejectMessage('Checksum'));
  assert.equal(f.calls.filter(c => c[0] === 'fetch' && c[1] === 'POST').length, 1);
});

test('folder induk yang hilang atau ambigu menghentikan sebelum membuat file', async t => {
  const f = await fixture(t);
  const account = await f.accounts.openAccount({home: f.home});
  await assert.rejects(resolveFolderPath(account, ['Nihilism', 'MISSING', 'dailox']),
    rejectMessage('MISSING tidak ditemukan'));
  f.rows.set('OTHER', {...two, id: 'OTHER'});
  await assert.rejects(f.run(), rejectMessage('ambigu'));
  assert.ok(!f.calls.some(c => c[0] === 'fetch' || c[0] === 'create'));
});

test('retry chunk kembali ke offset yang dilaporkan Drive dan memakai MD5 bila SHA-256 tidak ada', async t => {
  const f = await fixture(t, {partial: true, md5: true});
  const result = await f.run();
  assert.equal(result.checksumType, 'md5');
  assert.equal(result.checksum, digest('md5'));
  assert.ok(f.calls.some(c => c[2] === `bytes */${payload.length}`));
  assert.ok(f.calls.some(c => c[2] === `bytes 3-${payload.length - 1}/${payload.length}`));
});

test('sesi tersimpan dapat dilanjutkan pada panggilan berikutnya, tanpa penghapusan lokal', async t => {
  let interrupted = true;
  const f = await fixture(t, {interrupt: () => interrupted});
  await assert.rejects(f.run(), rejectMessage('HTTP 403'));
  assert.deepEqual(await fs.readFile(f.localPath), payload);
  const files = await fs.readdir(path.join(f.home, 'uploads'));
  assert.equal(files.length, 1);
  const checkpoint = path.join(f.home, 'uploads', files[0]);
  assert.equal((await fs.stat(checkpoint)).mode & 0o777, 0o700);
  assert.equal((await fs.stat(path.join(checkpoint, 'state.json'))).mode & 0o777, 0o600);
  interrupted = false;
  await f.run();
  assert.equal(f.calls.filter(c => c[0] === 'fetch' && c[1] === 'POST').length, 1);
  assert.deepEqual(await fs.readdir(path.join(f.home, 'uploads')), []);
  assert.deepEqual(await fs.readFile(f.localPath), payload);
});

test('URL sesi di luar Google ditolak sebelum bearer diteruskan', async t => {
  const f = await fixture(t, {invalidUri: 'https://example.invalid/upload/drive/v3/files'});
  await assert.rejects(f.run(), rejectMessage('di luar endpoint'));
  assert.ok(!f.calls.some(c => c[1] === 'PUT'));
});
