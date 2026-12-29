import { DatabaseSync } from 'node:sqlite'
import { mkdirSync } from 'node:fs'
import { join } from 'node:path'

export const dataDir = process.env.DATA_DIR || join(process.cwd(), 'data')
export const blobDir = join(dataDir, 'blobs')
mkdirSync(blobDir, { recursive: true })

const db = new DatabaseSync(join(dataDir, 'mochat.db'))
db.exec(`
PRAGMA journal_mode = WAL;
PRAGMA foreign_keys = ON;
CREATE TABLE IF NOT EXISTS users(
  id TEXT PRIMARY KEY, username TEXT UNIQUE NOT NULL, password TEXT NOT NULL,
  name TEXT NOT NULL, about TEXT NOT NULL DEFAULT '', avatar TEXT, color INTEGER NOT NULL,
  is_bot INTEGER NOT NULL DEFAULT 0, last_seen INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS sessions(
  token TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE);
CREATE TABLE IF NOT EXISTS identities(
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, registration_id INTEGER NOT NULL,
  identity_key TEXT NOT NULL, signed_id INTEGER NOT NULL, signed_key TEXT NOT NULL, signed_sig TEXT NOT NULL,
  kyber_id INTEGER NOT NULL, kyber_key TEXT NOT NULL, kyber_sig TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS prekeys(
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, key_id INTEGER NOT NULL, public_key TEXT NOT NULL,
  PRIMARY KEY(user_id, key_id));
CREATE TABLE IF NOT EXISTS chats(
  id TEXT PRIMARY KEY, type TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', about TEXT NOT NULL DEFAULT '',
  avatar TEXT, color INTEGER NOT NULL, pair TEXT UNIQUE, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS members(
  chat_id TEXT NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, role TEXT NOT NULL,
  PRIMARY KEY(chat_id, user_id));
CREATE TABLE IF NOT EXISTS queue(
  seq INTEGER PRIMARY KEY AUTOINCREMENT, recipient TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  sender TEXT NOT NULL, chat_id TEXT NOT NULL, message_id TEXT NOT NULL, kind INTEGER NOT NULL,
  body TEXT NOT NULL, created_at INTEGER NOT NULL, UNIQUE(recipient, sender, message_id));
CREATE TABLE IF NOT EXISTS blobs(
  id TEXT PRIMARY KEY, owner TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, size INTEGER NOT NULL, created_at INTEGER NOT NULL);
`)

const cache = new Map()
const prepare = sql => cache.get(sql) || cache.set(sql, db.prepare(sql)).get(sql)

try { db.exec("ALTER TABLE users ADD COLUMN extra TEXT NOT NULL DEFAULT '{}'") } catch {}

try { db.exec("ALTER TABLE chats ADD COLUMN banner TEXT NOT NULL DEFAULT ''") } catch {}
try { db.exec("ALTER TABLE chats ADD COLUMN settings TEXT NOT NULL DEFAULT '{}'") } catch {}

try { db.exec('ALTER TABLE chats ADD COLUMN invite TEXT') } catch {}
db.exec('CREATE TABLE IF NOT EXISTS join_requests(chat_id TEXT NOT NULL, user_id TEXT NOT NULL, PRIMARY KEY(chat_id, user_id))')

export const one = (sql, ...args) => prepare(sql).get(...args)
export const all = (sql, ...args) => prepare(sql).all(...args)
export const run = (sql, ...args) => prepare(sql).run(...args)

export function transaction(work) {
  db.exec('BEGIN IMMEDIATE')
  try {
    const result = work()
    db.exec('COMMIT')
    return result
  } catch (error) {
    db.exec('ROLLBACK')
    throw error
  }
}
