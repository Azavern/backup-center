import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {randomUUID} from 'node:crypto';

export class PublicError extends Error {
  constructor(message) {
    super(message);
    this.publicMessage = message;
  }
}

export function driveHome(home) {
  return path.resolve(home ?? process.env.DAILOX_DRIVE_HOME ?? path.join(os.homedir(), '.config/dailox-drive'));
}

export function privateDirectory(dir, {create = false} = {}) {
  if (create) fs.mkdirSync(dir, {recursive: true, mode: 0o700});
  const info = fs.lstatSync(dir);
  if (!info.isDirectory() || (info.mode & 0o777) !== 0o700) {
    throw new PublicError('Direktori data Drive harus direktori asli dengan izin 700.');
  }
}

export function readPrivate(file, {external = false} = {}) {
  const fd = fs.openSync(file, fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK);
  try {
    const info = fs.fstatSync(fd);
    if (!info.isFile() || info.size > 128 * 1024 || (!external && (info.mode & 0o777) !== 0o600)) {
      throw new PublicError('File data akun harus file biasa, maksimal 128 KiB, dan izin file registri harus 600.');
    }
    return fs.readFileSync(fd, 'utf8');
  } finally {
    fs.closeSync(fd);
  }
}

export function readJson(file, options) {
  try {
    return JSON.parse(readPrivate(file, options));
  } catch (error) {
    if (error instanceof SyntaxError) throw new PublicError('Format JSON file data akun tidak valid.');
    throw error;
  }
}

export function atomicJson(file, content) {
  const temp = path.join(path.dirname(file), '.' + randomUUID() + '.tmp');
  const fd = fs.openSync(temp, 'wx', 0o600);
  try {
    try {
      fs.writeFileSync(fd, JSON.stringify(content) + '\n', 'utf8');
      fs.fsyncSync(fd);
    } finally {
      fs.closeSync(fd);
    }
    fs.renameSync(temp, file);
  } finally {
    try { fs.unlinkSync(temp); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }
  }
}
