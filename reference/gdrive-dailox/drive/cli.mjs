#!/usr/bin/env node
import { homedir } from 'node:os'
import { basename, join, resolve } from 'node:path'
import { lstat } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { addAccount, listAccounts, openAccount, setDefault, uploadBackup } from './core/index.mjs'
import { features } from './features/index.mjs'

const home = process.env.DAILOX_DRIVE_HOME || join(homedir(), '.config', 'dailox-drive')
const io = { input: process.stdin, output: process.stdout, error: process.stderr, home }
const production = { addAccount, listAccounts, openAccount, setDefault, uploadBackup }
const prefix = 'node drive/cli.mjs'
const usage = {
  accounts: 'accounts',
  select: 'select Lataveash',
  default: 'default Lataveash',
  'add-account': 'add-account NamaBaru --client-from Lataveash --email nama@example.com',
  upload: 'upload --file ./backup.tar.zstd.gpg --parent Nihilism/BACKUP-CENTER/dailox --name backup.tar.zstd.gpg --account Lataveash'
}
const descriptions = {
  accounts: 'Menampilkan akun terdaftar, email yang sudah diperiksa, dan default.',
  select: 'Memeriksa email token untuk satu akun tanpa mengganti default.',
  default: 'Mengganti default untuk pemakaian umum. Backup VPS tetap memilih Lataveash secara eksplisit.',
  'add-account': 'Gunakan --client-from NAMA atau --credentials-file PATH dari Google Cloud Console. Jalankan dengan --port 53682 bila perlu memilih port loopback.',
  upload: 'Mengunggah satu file melalui sesi resumable dan memeriksa checksum Drive. File dengan nama sama harus cocok.'
}
for (const [name, feature] of Object.entries(features)) {
  usage[name] = feature.example
  descriptions[name] = 'Format: ' + feature.usage
}

function failure(command, message, example = usage[command]) {
  const error = new Error('invalid input')
  const help = example ? '\nContoh: ' + prefix + ' ' + example : ''
  error.publicMessage = command + ': ' + message + help
  return error
}

function takeOption(args, flag, command) {
  const found = args.indexOf(flag)
  if (found < 0) return undefined
  const value = args[found + 1]
  if (!value || value.startsWith('--')) {
    throw failure(command, 'nilai ' + flag + ' belum diisi.')
  }
  args.splice(found, 2)
  if (args.includes(flag)) throw failure(command, flag + ' hanya boleh diberikan sekali.')
  return value
}

function requireCount(args, count, command) {
  const option = args.find(item => item.startsWith('-'))
  if (option) {
    const label = /^--[a-z][a-z0-9-]{0,39}$/.test(option) ? option : 'pada posisi ' + (args.indexOf(option) + 1)
    throw failure(command, 'flag ' + label + ' tidak didukung. Periksa opsi dengan --help.')
  }
  if (args.length < count) throw failure(command, 'argumen wajib belum diberikan.')
  if (args.length > count) throw failure(command, 'ada argumen berlebih setelah perintah.')
}

function commandHelp(name) {
  const available = Object.keys(usage).join(', ')
  if (!name) return 'Perintah tersedia: ' + available + '\nBantuan: ' + prefix + ' upload --help'
  if (!Object.hasOwn(usage, name)) {
    throw failure('perintah', 'perintah tidak dikenal. Pilihan: ' + available + '.', 'accounts')
  }
  return descriptions[name] + '\nContoh: ' + prefix + ' ' + usage[name]
}

async function accountName(selected, command, services) {
  const registry = await services.listAccounts(home)
  const available = Object.keys(registry.accounts)
  const name = selected || registry.default
  if (!name || !Object.hasOwn(registry.accounts, name)) {
    throw failure(command, 'akun tidak dikenal atau belum ada default. Pilihan: ' + (available.join(', ') || 'belum ada akun') + '.')
  }
  return name
}

async function filePath(value, flag, command) {
  if (!value) throw failure(command, flag + ' wajib berisi path file.')
  const path = resolve(value)
  const stat = await lstat(path).catch(() => null)
  if (!stat?.isFile()) {
    throw failure(command, flag + ' harus menunjuk file biasa yang ada.')
  }
  return path
}

export async function run(argv, services = production, activeFeatures = features) {
  const [command, ...args] = argv
  if (!command || command === '--help' || command === '-h') {
    requireCount(args, 0, 'bantuan')
    console.log(commandHelp())
    return
  }
  if (!Object.hasOwn(usage, command)) throw failure('perintah', 'perintah tidak dikenal. Pilihan: ' + Object.keys(usage).join(', ') + '.', 'accounts')
  if (args.length === 1 && ['--help', '-h'].includes(args[0])) {
    console.log(commandHelp(command))
    return
  }
  if (command === 'accounts') {
    requireCount(args, 0, command)
    const registry = await services.listAccounts(home)
    const names = Object.keys(registry.accounts)
    if (!names.length) console.log('Belum ada akun terdaftar.')
    for (const name of names) console.log(name + ' ' + registry.accounts[name].email + (name === registry.default ? ' (default)' : ''))
    return
  }
  if (command === 'select' || command === 'default') {
    requireCount(args, 1, command)
    const name = await accountName(args[0], command, services)
    if (command === 'default') {
      await services.setDefault(home, name)
      console.log('Default: ' + name)
    } else {
      const account = await services.openAccount({ home, account: name })
      console.log(account.name + ' ' + account.email)
    }
    return
  }
  if (command === 'add-account') {
    const clientFrom = takeOption(args, '--client-from', command)
    const credentials = takeOption(args, '--credentials-file', command)
    const email = takeOption(args, '--email', command)
    const port = takeOption(args, '--port', command)
    requireCount(args, 1, command)
    if (!/^[A-Za-z][A-Za-z0-9_-]{0,31}$/.test(args[0])) {
      throw failure(command, 'nama akun harus 1–32 karakter, dimulai huruf, lalu huruf, angka, garis bawah, atau tanda hubung.')
    }
    if (Boolean(clientFrom) === Boolean(credentials)) {
      throw failure(command, 'pilih tepat satu dari --client-from NAMA atau --credentials-file PATH.')
    }
    if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) throw failure(command, '--email wajib berupa alamat email, misalnya veo@example.com.')
    if (port && (!/^\d+$/.test(port) || Number(port) < 1024 || Number(port) > 65535)) {
      throw failure(command, '--port harus bilangan bulat 1024–65535, misalnya 53682.')
    }
    const client = clientFrom ? await accountName(clientFrom, command, services) : undefined
    const credentialsFile = credentials ? await filePath(credentials, '--credentials-file', command) : undefined
    const result = await services.addAccount({ home, name: args[0], clientFrom: client, credentialsFile, email, port: port ? Number(port) : undefined })
    console.log('Akun terdaftar: ' + result.name + ' ' + result.email)
    return
  }
  const selected = takeOption(args, '--account', command)
  if (command === 'upload') {
    const input = takeOption(args, '--file', command)
    const parent = takeOption(args, '--parent', command)
    const remoteName = takeOption(args, '--name', command)
    requireCount(args, 0, command)
    const file = await filePath(input, '--file', command)
    const parentNames = parent?.split('/')
    if (!parentNames?.length || parentNames.some(item => !item.trim() || ['.', '..'].includes(item))) {
      throw failure(command, '--parent harus path relatif folder Drive tanpa komponen kosong atau titik.')
    }
    if (!remoteName || remoteName !== basename(remoteName) || ['.', '..'].includes(remoteName) || /[\x00-\x1f]/.test(remoteName)) {
      throw failure(command, '--name harus nama file saja tanpa slash atau karakter kontrol.')
    }
    const account = await accountName(selected, command, services)
    const result = await services.uploadBackup({ home, account, path: file, parentNames, remoteName })
    console.log(JSON.stringify(result))
    return
  }
  const feature = activeFeatures[command]
  const parsed = await feature.parse(args)
  const name = await accountName(selected, command, services)
  const account = await services.openAccount({ home, account: name })
  await feature.run({ parsed, account, io })
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const command = process.argv[2]
  try {
    await run(process.argv.slice(2))
  } catch (error) {
    const known = command && Object.hasOwn(usage, command)
    const safe = error?.publicMessage
    if (known && safe && !safe.startsWith(command + ':')) {
      console.error(failure(command, safe).publicMessage)
    } else {
      console.error(safe || (known ? failure(command, 'operasi gagal. Periksa akun, koneksi, dan opsi dengan --help.').publicMessage
        : 'Perintah tidak dapat dijalankan. Gunakan ' + prefix + ' --help.'))
    }
    process.exitCode = 1
  }
}
