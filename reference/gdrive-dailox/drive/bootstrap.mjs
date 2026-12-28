import fs from 'node:fs'
import path from 'node:path'
import { identifyExisting, listAccounts } from './core/index.mjs'
import { atomicJson } from './core/storage.mjs'

const copies = {
  Lataveash: ['credentials.json', 'token.json', 'lataveashankeira@gmail.com'],
  Azavel: ['account/azavern-gdrive-credentials.json', 'account/azavern-gdrive-token.json'],
  Iben: ['tools/credentials.json', 'tools/token.json']
}
process.umask(0o077)
let stage
let lock
let locked = false
let account = null
try {
  const [sourceValue, destinationValue, ...extra] = process.argv.slice(2)
  if (!sourceValue || !destinationValue || extra.length) {
    throw Object.assign(new Error(), { publicMessage: 'Contoh: node drive/bootstrap.mjs ./gdrive-uploader ./drive-accounts' })
  }
  const source = path.resolve(sourceValue)
  const destination = path.resolve(destinationValue)
  lock = destination + '.bootstrap-lock'
  const existing = listAccounts(destination)
  if (Object.keys(existing.accounts).length) {
    if (existing.default !== 'Lataveash' ||
        Object.keys(copies).some(name => !Object.hasOwn(existing.accounts, name)) ||
        existing.accounts.Lataveash.email.toLowerCase() !== copies.Lataveash[2]) {
      throw Object.assign(new Error(), { publicMessage: 'Registri tujuan sudah ada dan tidak cocok dengan pemasangan awal.' })
    }
    console.log('Registri sudah terpasang. File akun yang ada dipertahankan.')
  } else {
    fs.mkdirSync(lock, { mode: 0o700 })
    locked = true
    stage = fs.mkdtempSync(path.join(path.dirname(destination), '.accounts-stage-'))
    fs.mkdirSync(path.join(stage, 'accounts'), { mode: 0o700 })
    const registry = { version: 1, default: 'Lataveash', accounts: {} }
    for (const [name, [credentials, token, expectedEmail]] of Object.entries(copies)) {
      account = name
      const directory = path.join(stage, 'accounts', name)
      fs.mkdirSync(directory, { mode: 0o700 })
      for (const [from, to] of [[credentials, 'credentials.json'], [token, 'token.json']]) {
        const original = path.join(source, from)
        if (!fs.lstatSync(original).isFile()) throw new Error('invalid pair')
        const target = path.join(directory, to)
        fs.copyFileSync(original, target, fs.constants.COPYFILE_EXCL)
        fs.chmodSync(target, 0o600)
      }
      const email = await identifyExisting({ home: stage, name, expectedEmail })
      if (Object.values(registry.accounts).some(item => item.email.toLowerCase() === email.toLowerCase())) {
        throw Object.assign(new Error(), { publicMessage: 'Dua pasangan menunjuk email Google yang sama. Periksa pasangan asal.' })
      }
      registry.accounts[name] = { email }
      console.log(name + ' ' + email)
    }
    atomicJson(path.join(stage, 'registry.json'), registry)
    if (fs.existsSync(destination)) {
      throw Object.assign(new Error(), { publicMessage: 'Direktori tujuan sudah ada. Pemasangan berhenti tanpa menimpa akun.' })
    }
    fs.renameSync(stage, destination)
    stage = undefined
  }
} catch (error) {
  const label = account ? 'Registrasi awal ' + account : 'Registrasi awal'
  console.error(label + ': ' + (error?.publicMessage || 'gagal menyalin pasangan atau menyiapkan direktori akun.'))
  process.exitCode = 1
} finally {
  if (stage) fs.rmSync(stage, { recursive: true, force: true })
  if (locked) fs.rmdirSync(lock)
}
