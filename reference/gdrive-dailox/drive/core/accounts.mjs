import fs from 'node:fs';
import path from 'node:path';
import {createHash, randomBytes} from 'node:crypto';
import {createServer} from 'node:http';
import {driveHome, privateDirectory, readJson, atomicJson, PublicError} from './storage.mjs';

const DRIVE_SCOPE = 'https://www.googleapis.com/auth/drive';
const ACCOUNT_NAME = /^[A-Za-z][A-Za-z0-9_-]{0,31}$/;
const EMAIL = /^[^\s@\x00-\x1f\x7f]+@[^\s@\x00-\x1f\x7f]+\.[^\s@\x00-\x1f\x7f]+$/;
const ACCEPTED_TOKEN_KEYS = ['access_token', 'refresh_token', 'expiry_date', 'scope', 'token_type', 'id_token'];
const verified = new WeakMap();

const registryPath = home => path.join(home, 'registry.json');
const accountPath = (home, name) => path.join(home, 'accounts', name);
const available = registry => Object.keys(registry.accounts).sort().join(', ') || '(belum ada akun)';

function registryFor(home, {allowMissing = false} = {}) {
  try {
    privateDirectory(home);
    const registry = readJson(registryPath(home));
    if (registry?.version !== 1 || !registry.accounts || typeof registry.accounts !== 'object' ||
        Array.isArray(registry.accounts) || !Object.keys(registry.accounts).every(name =>
          ACCOUNT_NAME.test(name) && EMAIL.test(registry.accounts[name]?.email ?? '')) ||
        (Object.keys(registry.accounts).length ? !Object.hasOwn(registry.accounts, registry.default) : registry.default !== null)) {
      throw new PublicError('Registri akun tidak valid. Periksa konfigurasi akun lokal.');
    }
    return registry;
  } catch (error) {
    if (error instanceof PublicError) throw error;
    if (error.code === 'ENOENT') {
      if (allowMissing) return {version: 1, default: null, accounts: {}};
      throw new PublicError('Registri akun belum ada. Jalankan add-account untuk menambahkan akun pertama.');
    }
    throw new PublicError('Registri akun tidak dapat dibaca.');
  }
}

function select(registry, account) {
  const name = account ?? registry.default;
  if (typeof name !== 'string' || !Object.hasOwn(registry.accounts, name)) {
    throw new PublicError(`Akun tidak terdaftar. Pilihan akun: ${available(registry)}. Contoh: --account Lataveash.`);
  }
  return {name, email: registry.accounts[name].email};
}

function accountFiles(home, name) {
  const dir = accountPath(home, name);
  privateDirectory(path.dirname(dir));
  privateDirectory(dir);
  return {credentials: path.join(dir, 'credentials.json'), token: path.join(dir, 'token.json')};
}

function updateRegistry(home, fn) {
  const lock = path.join(home, '.registry.lock');
  let fd;
  try {
    fd = fs.openSync(lock, 'wx', 0o600);
  } catch (error) {
    if (error.code === 'EEXIST') throw new PublicError('Registri akun sedang dikunci. Coba lagi setelah perubahan akun selesai.');
    throw error;
  }
  try {
    return fn(registryFor(home, {allowMissing: true}));
  } finally {
    fs.closeSync(fd);
    fs.unlinkSync(lock);
  }
}

function credentialsOptions(json, {desktopOnly = false} = {}) {
  if (desktopOnly && !json?.installed) {
    throw new PublicError('add-account membutuhkan OAuth client bertipe Desktop app dari Google Cloud Console.');
  }
  const config = json?.installed ?? json?.web;
  if (!config?.client_id || typeof config.client_id !== 'string' ||
      (config.client_secret !== undefined && typeof config.client_secret !== 'string')) {
    throw new PublicError('File OAuth client tidak berisi data client Google yang diperlukan.');
  }
  return config;
}

async function loadGoogle() {
  try {
    return (await import('googleapis')).google;
  } catch {
    throw new PublicError('Dependensi googleapis belum siap. Jalankan npm ci --omit=dev di drive/core sebagai pengguna biasa.');
  }
}

async function verifiedEmail(drive, expected, name) {
  let email;
  try {
    const result = await drive.about.get({fields: 'user(emailAddress)'});
    email = result.data?.user?.emailAddress;
  } catch {
    throw new PublicError(`Drive about gagal untuk akun ${name}. Periksa otorisasi akun dan koneksi, lalu coba kembali.`);
  }
  if (typeof email !== 'string' || !EMAIL.test(email)) {
    throw new PublicError(`Drive tidak mengembalikan email terverifikasi untuk akun ${name}.`);
  }
  if (expected && email.toLowerCase() !== expected.toLowerCase()) {
    throw new PublicError(`Email token untuk akun ${name} adalah ${email}; registri mengharapkan ${expected}. Pilih akun yang benar.`);
  }
  return email;
}

function selectedTokenFields(data) {
  return Object.fromEntries(ACCEPTED_TOKEN_KEYS.filter(key => data[key] != null).map(key => [key, data[key]]));
}

export async function loopbackAuthorization({auth, email, port, notify, timeoutMs = 300_000, createServerFn = createServer}) {
  const state = randomBytes(32).toString('base64url');
  const verifier = randomBytes(48).toString('base64url');
  const challenge = createHash('sha256').update(verifier).digest('base64url');
  const redirect = `http://127.0.0.1:${port}/oauth2callback`;
  const server = createServerFn();
  server.requestTimeout = 10_000;
  const listen = new Promise((resolve, reject) => {
    server.once('error', () => reject(new PublicError(`Port loopback ${port} gagal dibuka. Pilih port lain, misalnya --port 53683.`)));
    server.listen(port, '127.0.0.1', resolve);
  });
  let timer;
  try {
    await listen;
    const received = new Promise((resolve, reject) => {
      timer = setTimeout(() => reject(new PublicError('Persetujuan Google belum diterima dalam 5 menit. Jalankan add-account lagi.')), timeoutMs);
      server.on('request', (req, res) => {
        let callback;
        try {
          if (req.method !== 'GET' || req.headers.host !== `127.0.0.1:${port}` || !req.url?.startsWith('/')) throw new Error();
          callback = new URL(req.url, redirect);
          if (callback.origin !== new URL(redirect).origin ||
              callback.pathname !== '/oauth2callback' || callback.searchParams.get('state') !== state) throw new Error();
        } catch {
          res.writeHead(404, {'content-type': 'text/plain;charset=utf-8', 'cache-control': 'no-store', connection: 'close'});
          res.end('Alamat callback OAuth tidak cocok.');
          return;
        }
        res.writeHead(200, {
          'content-type': 'text/plain;charset=utf-8', 'cache-control': 'no-store',
          'referrer-policy': 'no-referrer', connection: 'close'
        });
        res.end('Kembali ke terminal untuk melihat hasil verifikasi akun.');
        const code = callback.searchParams.get('code');
        if (!code || callback.searchParams.has('error')) {
          reject(new PublicError('Google tidak memberikan izin. Jalankan add-account lagi dan klik Izinkan pada akun yang benar.'));
        } else {
          resolve(code);
        }
      });
    });
    const url = auth.generateAuthUrl({
      access_type: 'offline', prompt: 'consent', scope: [DRIVE_SCOPE], redirect_uri: redirect,
      code_challenge: challenge, code_challenge_method: 'S256', login_hint: email, state,
    });
    notify(`Buka tautan ini di browsermu, pilih akun ${email}, lalu klik Izinkan. Gunakan browser di HP yang menjalankan Termux, atau untuk sesi VPS buka browser di perangkat yang meneruskan port lokal ${port} ke loopback VPS. Kembali ke terminal setelah halaman callback terbuka.\n${url}`);
    const code = await received;
    const {tokens} = await auth.getToken({code, codeVerifier: verifier, redirect_uri: redirect});
    if (!tokens?.refresh_token) throw new PublicError('Google tidak mengembalikan refresh token. Jalankan add-account lagi dan klik Izinkan.');
    return selectedTokenFields(tokens);
  } finally {
    clearTimeout(timer);
    server.close();
    server.closeAllConnections();
  }
}

export function verifiedSession(account) {
  const session = verified.get(account);
  if (!session) throw new PublicError('Akun belum diverifikasi. Pilih akun dari registri dan ulangi perintah.');
  return session;
}

export function makeAccounts({googleFactory = loadGoogle, authorize = loopbackAuthorization} = {}) {
  function listAccounts(home) {
    return registryFor(driveHome(home), {allowMissing: true});
  }

  function setDefault(home, name) {
    home = driveHome(home);
    registryFor(home);
    try {
      return updateRegistry(home, registry => {
        const account = select(registry, name);
        registry.default = account.name;
        atomicJson(registryPath(home), registry);
        return registry;
      });
    } catch (error) {
      if (error instanceof PublicError) throw error;
      throw new PublicError('Gagal menyimpan akun default. Periksa izin direktori registri.');
    }
  }

  async function identifyExisting({home, name, expectedEmail}) {
    if (typeof name !== 'string' || !ACCOUNT_NAME.test(name)) {
      throw new PublicError('Nama akun untuk pemeriksaan pasangan tidak sah.');
    }
    const files = accountFiles(driveHome(home), name);
    const options = credentialsOptions(readJson(files.credentials));
    const token = readJson(files.token);
    if (!token?.refresh_token || typeof token.refresh_token !== 'string') {
      throw new PublicError(`Akun ${name} belum mempunyai refresh token yang valid.`);
    }
    const google = await googleFactory();
    const auth = new google.auth.OAuth2(options.client_id, options.client_secret);
    auth.setCredentials(token);
    const drive = google.drive({version: 'v3', auth});
    return verifiedEmail(drive, expectedEmail, name);
  }

  async function openAccount({home, account} = {}) {
    home = driveHome(home);
    const {name, email} = select(registryFor(home), account);
    let opts, stored, files;
    try {
      files = accountFiles(home, name);
      opts = credentialsOptions(readJson(files.credentials));
      stored = readJson(files.token);
      if (!stored?.refresh_token || typeof stored.refresh_token !== 'string') {
        throw new PublicError(`Akun ${name} belum mempunyai refresh token yang valid.`);
      }
    } catch (error) {
      if (error instanceof PublicError) throw error;
      throw new PublicError(`Pasangan kredensial akun ${name} tidak dapat dibaca. Periksa file akun dan izinnya.`);
    }
    const google = await googleFactory();
    const auth = new google.auth.OAuth2(opts.client_id, opts.client_secret);
    auth.setCredentials(stored);
    let isVerified = false;
    let pending = {};
    function storeUpdates(tokens) {
      pending = {...pending, ...selectedTokenFields(tokens)};
      if (!isVerified || Object.keys(pending).length === 0) return;
      try {
        const latest = readJson(files.token);
        atomicJson(files.token, {...latest, ...pending});
        pending = {};
      } catch {
        throw new PublicError(`Gagal menyimpan token yang diperbarui untuk akun ${name}. Periksa izin direktori akun.`);
      }
    }
    auth.on('tokens', storeUpdates);
    const drive = google.drive({version: 'v3', auth});
    const identity = await verifiedEmail(drive, email, name);
    isVerified = true;
    storeUpdates({});
    const result = Object.freeze({name, email: identity, drive});
    verified.set(result, {home, getAccessToken: async () => {
      const response = await auth.getAccessToken();
      const token = typeof response === 'string' ? response : response?.token;
      if (!token) throw new PublicError(`Access token akun ${name} tidak tersedia. Periksa ulang otorisasinya.`);
      return token;
    }});
    return result;
  }

  async function addAccount({home, name, clientFrom, credentialsFile, email, port = 53682, notify = message => process.stderr.write(message + '\n')} = {}) {
    if (typeof name !== 'string' || !ACCOUNT_NAME.test(name)) {
      throw new PublicError('Nama akun harus 1–32 karakter, diawali huruf, dan berisi huruf, angka, garis bawah atau strip. Contoh: --name Cadangan.');
    }
    if (typeof email !== 'string' || !EMAIL.test(email)) {
      throw new PublicError('Masukkan email Google yang akan diverifikasi. Contoh: --email nama@example.com.');
    }
    if (Boolean(clientFrom) === Boolean(credentialsFile)) {
      throw new PublicError('Pilih satu sumber OAuth client, misalnya --client-from Lataveash atau --credentials-file ./credentials.json.');
    }
    if (!Number.isInteger(port) || port < 1024 || port > 65535) {
      throw new PublicError('Port OAuth harus 1024–65535. Contoh: --port 53682.');
    }
    home = driveHome(home);
    const current = registryFor(home, {allowMissing: true});
    if (Object.hasOwn(current.accounts, name)) {
      throw new PublicError(`Akun ${name} sudah terdaftar. Pilih nama lain; data akun yang ada dipertahankan.`);
    }
    let credentials;
    try {
      credentials = credentialsFile
        ? readJson(path.resolve(credentialsFile), {external: true})
        : readJson(accountFiles(home, select(current, clientFrom).name).credentials);
    } catch (error) {
      if (error instanceof PublicError) throw error;
      throw new PublicError('Sumber OAuth client tidak dapat dibaca. Periksa path atau nama akun yang dipilih.');
    }
    const opts = credentialsOptions(credentials, {desktopOnly: true});
    const google = await googleFactory();
    const auth = new google.auth.OAuth2(opts.client_id, opts.client_secret);
    let tokens;
    try {
      tokens = await authorize({auth, email, port, notify});
    } catch (error) {
      if (error instanceof PublicError) throw error;
      throw new PublicError('Google tidak menyelesaikan pertukaran OAuth. Periksa jenis Desktop app dan izin akun, lalu coba lagi.');
    }
    if (!tokens?.refresh_token) throw new PublicError('Google tidak mengembalikan refresh token untuk akun baru.');
    auth.setCredentials(tokens);
    auth.on('tokens', update => { tokens = {...tokens, ...selectedTokenFields(update)}; });
    const drive = google.drive({version: 'v3', auth});
    const identity = await verifiedEmail(drive, email, name);
    let temp;
    let final;
    let published = false;
    try {
      privateDirectory(home, {create: true});
      privateDirectory(path.join(home, 'accounts'), {create: true});
      return updateRegistry(home, registry => {
        if (Object.hasOwn(registry.accounts, name)) throw new PublicError(`Akun ${name} sudah terdaftar.`);
        final = accountPath(home, name);
        if (fs.existsSync(final)) throw new PublicError(`Direktori akun ${name} sudah ada. Pilih nama lain atau tinjau direktori secara manual.`);
        temp = fs.mkdtempSync(path.join(home, 'accounts', '.new-'));
        fs.chmodSync(temp, 0o700);
        atomicJson(path.join(temp, 'credentials.json'), credentials);
        atomicJson(path.join(temp, 'token.json'), selectedTokenFields(tokens));
        fs.renameSync(temp, final);
        published = true;
        registry.accounts[name] = {email: identity};
        registry.default ??= name;
        atomicJson(registryPath(home), registry);
        return {name, email: identity};
      });
    } catch (error) {
      if (published) fs.rmSync(final, {recursive: true, force: true});
      if (error instanceof PublicError) throw error;
      throw new PublicError('Akun baru sudah diverifikasi, tetapi tidak dapat disimpan. Periksa izin direktori registri.');
    } finally {
      if (temp) fs.rmSync(temp, {recursive: true, force: true});
    }
  }

  return {listAccounts, setDefault, openAccount, addAccount, identifyExisting};
}
