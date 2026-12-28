import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { run } from './cli.mjs'
import { features } from './features/index.mjs'

const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'dailox-cli-fixture-'))
const archive = path.join(directory, 'fixture.gpg')
fs.writeFileSync(archive, 'fixture', { mode: 0o600 })
const names = ['Lataveash', 'Azavel', 'Iben']
const registry = {
  version: 1, default: 'Lataveash',
  accounts: Object.fromEntries(names.map(name => [name, { email: name + '@example.test' }]))
}
const calls = []
const services = {
  listAccounts: () => registry,
  openAccount: async ({ account }) => {
    if (mismatch) throw Object.assign(new Error(), { publicMessage: 'Email token berbeda dari registri' })
    return { name: account, email: registry.accounts[account].email }
  },
  setDefault: async (_, account) => calls.push(['default', account]),
  addAccount: async ({ name, email }) => ({ name, email }),
  uploadBackup: async ({ account }) => {
    calls.push(['upload', account])
    return { fileId: 'fixture-file' }
  },
}
let mismatch = false
const fake = Object.fromEntries(Object.entries(features).map(([name, feature]) => [name, {
  ...feature,
  async run({ account }) { calls.push([name, account.name]) }
}]))
const options = {
  browse: ['--folder', 'root'],
  renamer: ['--file', 'FileID', '--name', 'New', '--dry-run'],
  cloner: ['--source', 'SourceID', '--target', 'TargetID', '--dry-run'],
  'anime-manager': ['--source', 'SourceID', '--target', 'TargetID', '--threshold', '80',
    '--movie-keyword', 'Movie', '--movie-group', 'Movies', '--digit-group', 'Animes', '--dry-run'],
  'upload-folder': ['--local', directory, '--target', 'TargetID', '--dry-run'],
  sync: ['--scope', 'main', '--dry-run'],
  quarterly: ['--local', directory, '--target', 'TargetID', '--dry-run'],
  config: ['--mode', 'show'],
  jobs: ['--view', 'last'],
  upload: ['--file', archive, '--parent', 'Nihilism/BACKUP-CENTER/dailox', '--name', 'fixture.gpg']
}
const formatError = name => error => error.publicMessage?.includes(name + ':') && error.publicMessage?.includes('Contoh:')
const log = console.log
console.log = () => {}
try {
  for (const [command, args] of Object.entries(options)) {
    for (const account of names) {
      await run([command, ...args, '--account', account], services, fake)
      assert.deepEqual(calls.at(-1), [command, account])
    }
    await assert.rejects(run([command, ...args, '--account', 'Unknown'], services, fake), formatError(command))
    await assert.rejects(run([command, ...args, '--unexpected'], services, fake), formatError(command))
    if (features[command]) {
      mismatch = true
      const count = calls.length
      await assert.rejects(run([command, ...args], services, fake), error => error.publicMessage?.includes('Email token berbeda'))
      assert.equal(calls.length, count)
      mismatch = false
    }
  }
  for (const command of ['accounts', 'select', 'default', 'add-account']) {
    await assert.rejects(run([command, '--unexpected'], services, fake), formatError(command))
  }
  await assert.rejects(run(['upload', '--file', path.join(directory, 'absent'),
    '--parent', 'Nihilism/BACKUP-CENTER/dailox', '--name', 'fixture.gpg'], services, fake), formatError('upload'))
  await assert.rejects(run(['anime-manager', ...options['anime-manager'].map(x => x === '80' ? '101' : x)], services, fake), formatError('anime-manager'))
  await assert.rejects(run(['perintah-baru'], services, fake), formatError('perintah'))
} finally {
  console.log = log
  fs.rmSync(directory, { recursive: true, force: true })
}
console.log('CLI fixture lulus untuk 10 perintah dengan 3 akun, penolakan email, dan error per perintah.')
