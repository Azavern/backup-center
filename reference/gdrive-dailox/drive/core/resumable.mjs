// Adapted from initResumableSession, uploadChunk, queryUploadStatus, and
// finalizeEmptyUpload in the July uploader's lib/drive.js. The transfer loop
// below follows uploadChunkWithRetry in lib/uploadWorker.js and resynchronizes
// acknowledged offsets before retransmitting a chunk.
import {setTimeout as sleep} from 'node:timers/promises';
import {PublicError} from './storage.mjs';

const ENDPOINT = 'https://www.googleapis.com/upload/drive/v3/files';
const CHUNK_SIZE = 8 * 1024 * 1024;
const RETRIES = 4;
const SESSION_HOSTS = new Set(['www.googleapis.com', 'content.googleapis.com', 'upload.drive.google.com']);

export const statusOf = error => Number(error?.response?.status ?? error?.status ?? error?.code);
const isRetryable = error => {
  if (error instanceof PublicError) return false;
  const status = statusOf(error);
  const reason = error?.response?.data?.error?.errors?.[0]?.reason;
  return [408, 429, 500, 502, 503, 504].includes(status)
    || status === 403 && ['rateLimitExceeded', 'userRateLimitExceeded'].includes(reason)
    || !Number.isFinite(status) && ['TypeError', 'TimeoutError', 'AbortError'].includes(error?.name);
};

const wait = (time, attempt) => time(Math.min(1000 * 2 ** attempt, 8000));

export async function retryRead(operation, {sleepFn = sleep} = {}) {
  for (let attempt = 0; ; attempt++) {
    try {
      return await operation();
    } catch (error) {
      if (attempt >= RETRIES || !isRetryable(error)) throw error;
      await wait(sleepFn, attempt);
    }
  }
}

function sessionUrl(value) {
  let url;
  try { url = new URL(value); } catch { throw new PublicError('Drive belum memberikan URL sesi resumable yang valid.'); }
  if (url.protocol !== 'https:' || !SESSION_HOSTS.has(url.hostname) || url.port ||
      url.username || url.password || url.hash || url.pathname !== '/upload/drive/v3/files') {
    throw new PublicError('Drive memberikan URL sesi resumable di luar endpoint upload yang diizinkan.');
  }
  return url.href;
}

function statusError(status) {
  return Object.assign(new Error('Drive request gagal.'), {status});
}

async function request(fetchImpl, getAccessToken, url, method, headers, body) {
  const token = await getAccessToken();
  return fetchImpl(url, {
    method, headers: {Authorization: `Bearer ${token}`, ...headers}, body,
    redirect: 'manual', signal: AbortSignal.timeout(60_000),
  });
}

async function resumableStatus(response, total) {
  if (response.status === 200 || response.status === 201) {
    return {done: true, file: await response.json(), bytesUploaded: total};
  }
  if (response.status === 308) {
    const range = response.headers.get('range');
    const matched = /^bytes=0-(\d+)$/.exec(range ?? '');
    const next = matched ? Number(matched[1]) + 1 : 0;
    if ((range !== null && !matched) || !Number.isSafeInteger(next) || next > total) {
      throw new PublicError('Drive mengembalikan offset resumable yang tidak valid.');
    }
    return {done: false, bytesUploaded: next};
  }
  if (response.status === 404 || response.status === 410) return {expired: true};
  await response.body?.cancel().catch(() => {});
  throw statusError(response.status);
}

async function openSession(ctx, meta, size) {
  const response = await request(ctx.fetchImpl, ctx.getAccessToken,
    ENDPOINT + '?uploadType=resumable&supportsAllDrives=true&fields=id',
    'POST', {
      'Content-Type': 'application/json; charset=UTF-8',
      'X-Upload-Content-Type': 'application/octet-stream',
      'X-Upload-Content-Length': String(size),
    },
    JSON.stringify({...meta, mimeType: 'application/octet-stream'}));
  if (!response.ok) {
    await response.body?.cancel().catch(() => {});
    throw statusError(response.status);
  }
  const uri = sessionUrl(response.headers.get('location'));
  await response.body?.cancel().catch(() => {});
  return uri;
}

async function queryStatus(ctx, uri, total) {
  const response = await request(ctx.fetchImpl, ctx.getAccessToken, sessionUrl(uri), 'PUT', {
    'Content-Range': `bytes */${total}`, 'Content-Length': '0',
  });
  return resumableStatus(response, total);
}

async function readChunk(file, offset, size) {
  const buffer = Buffer.alloc(size);
  let written = 0;
  while (written < size) {
    const {bytesRead} = await file.read(buffer, written, size - written, offset + written);
    if (bytesRead === 0) throw new PublicError('File lokal berubah saat dibaca untuk upload.');
    written += bytesRead;
  }
  return buffer;
}

async function sendChunk(ctx, uri, file, startByte, total) {
  if (total === 0) return queryStatus(ctx, uri, 0);
  const body = await readChunk(file, startByte, Math.min(CHUNK_SIZE, total - startByte));
  const endByte = startByte + body.length - 1;
  const response = await request(ctx.fetchImpl, ctx.getAccessToken, sessionUrl(uri), 'PUT', {
    'Content-Length': String(body.length),
    'Content-Range': `bytes ${startByte}-${endByte}/${total}`,
  }, body);
  return resumableStatus(response, total);
}

export async function resumeUpload({file, size, id, name, parentId, previousSession, saveSession, getAccessToken,
  fetchImpl = fetch, sleepFn = sleep}) {
  const ctx = {getAccessToken, fetchImpl};
  let uri = previousSession;
  let result;
  let attempts = 0;
  for (let restart = 0; restart <= 1; restart++) {
    if (uri) {
      result = await retryRead(() => queryStatus(ctx, uri, size), {sleepFn});
      if (result.done) return result.file;
      if (result.expired) uri = null;
    }
    if (!uri) {
      uri = await retryRead(() => openSession(ctx, {id, name, parents: [parentId]}, size), {sleepFn});
      saveSession(uri);
      result = {bytesUploaded: 0};
    }
    while (true) {
      const start = result.bytesUploaded;
      try {
        // When all bytes are acknowledged, query the server for final metadata.
        result = start === size && size !== 0
          ? await queryStatus(ctx, uri, size)
          : await sendChunk(ctx, uri, file, start, size);
      } catch (error) {
        if (!isRetryable(error) || attempts >= RETRIES) throw error;
        await wait(sleepFn, attempts++);
        result = await retryRead(() => queryStatus(ctx, uri, size), {sleepFn});
      }
      if (result.done) return result.file;
      if (result.expired) {
        uri = null;
        break;
      }
      if (result.bytesUploaded > start) {
        attempts = 0;
        continue;
      }
      if (attempts >= RETRIES) throw new PublicError('Drive tidak mengonfirmasi kemajuan upload setelah beberapa percobaan.');
      await wait(sleepFn, attempts++);
    }
  }
  throw new PublicError('Sesi resumable Drive kedaluwarsa kembali. Coba ulangi upload ini.');
}
