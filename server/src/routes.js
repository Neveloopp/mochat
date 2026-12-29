import { randomBytes as newCode } from 'node:crypto'
import { saveUserKey, botKey } from './bots.js'
import { createReadStream, createWriteStream } from 'node:fs'
import { unlink } from 'node:fs/promises'
import { join } from 'node:path'
import { pipeline } from 'node:stream/promises'
import { Transform } from 'node:stream'
import { one, all, run, transaction, blobDir } from './db.js'
import { uuid, newToken, digest, ensure, text, hashPassword, checkPassword, HttpError } from './util.js'
import { push, system, enqueue, membersOf, contactsOf, isOnline, disconnect } from './hub.js'

const maxBlob = Number(process.env.MAX_BLOB_MB || 50) * 1024 * 1024

export const publicUser = row => ({
  id: row.id, username: row.username, name: row.name, about: row.about, avatar: row.avatar,
  color: row.color, isBot: !!row.is_bot, lastSeen: row.last_seen, online: isOnline(row.id), extra: JSON.parse(row.extra || '{}'),
})

const userById = id => one('SELECT * FROM users WHERE id = ?', id)

function chatView(chatId) {
  const chat = one('SELECT * FROM chats WHERE id = ?', chatId)
  const members = all('SELECT u.*, m.role FROM members m JOIN users u ON u.id = m.user_id WHERE m.chat_id = ? ORDER BY u.name', chatId)
  return {
    id: chat.id, type: chat.type, title: chat.title, about: chat.about, avatar: chat.avatar,
    color: chat.color, createdAt: chat.created_at, banner: chat.banner, settings: JSON.parse(chat.settings),
    members: members.map(row => ({ ...publicUser(row), role: row.role })),
  }
}

function broadcastChat(chatId) {
  const view = chatView(chatId)
  for (const member of view.members) push(member.id, { op: 'chat', chat: view })
  return view
}

const color = () => Math.floor(Math.random() * 8)

function session(user) {
  const token = newToken()
  run('INSERT INTO sessions(token, user_id) VALUES(?,?)', digest(token), user.id)
  return { token, user: publicUser(user) }
}

function membership(chatId, userId) {
  const row = one('SELECT m.role, c.type FROM members m JOIN chats c ON c.id = m.chat_id WHERE m.chat_id = ? AND m.user_id = ?', chatId, userId)
  ensure(row, 'Chat no encontrado', 404)
  return row
}

// Entra por enlace o solicitud aprobada: lo añade un administrador del grupo.
function admit(chatId, userId) {
  const actor = one("SELECT user_id AS id FROM members WHERE chat_id = ? AND role <> 'member' LIMIT 1", chatId)
  ensure(actor, 'El grupo no tiene administradores', 403)
  routes.find(route => route[0] === 'POST' && route[1] === '/api/chats/:id/members')[3]({ user: actor, params: { id: chatId }, body: { userId } })
}

function adminOf(chatId, userId) {
  const row = membership(chatId, userId)
  ensure(row.type === 'group' && row.role !== 'member', 'Solo un administrador puede hacer esto', 403)
  return row
}

function avatarValue(value) {
  if (value === null) return null
  ensure(typeof value === 'string' && value.length <= 120_000, 'La imagen es demasiado grande')
  return value
}

function publishUser(userId) {
  const view = publicUser(userById(userId))
  push(userId, { op: 'user', user: view })
  for (const id of new Set(contactsOf(userId).map(row => row.id))) push(id, { op: 'user', user: view })
  return view
}

function removeMember(chatId, userId, actorId) {
  const before = membersOf(chatId)
  run('DELETE FROM members WHERE chat_id = ? AND user_id = ?', chatId, userId)
  run('DELETE FROM queue WHERE recipient = ? AND chat_id = ?', userId, chatId)
  push(userId, { op: 'removed', chatId })
  const left = all('SELECT user_id, role FROM members WHERE chat_id = ?', chatId)
  if (!left.length) return run('DELETE FROM chats WHERE id = ?', chatId)
  if (!left.some(row => row.role === 'owner')) {
    const heir = left.find(row => row.role === 'admin') || left[0]
    run("UPDATE members SET role = 'owner' WHERE chat_id = ? AND user_id = ?", chatId, heir.user_id)
  }
  broadcastChat(chatId)
  system(chatId, before.filter(id => id !== userId), actorId, { event: actorId === userId ? 'left' : 'removed', userId })
}

export const routes = [
  ['POST', '/api/chats/:id/invite', true, ({ user, params, body }) => {
    adminOf(params.id, user.id)
    let code = one('SELECT invite FROM chats WHERE id = ?', params.id).invite
    if (!code || body?.revoke) run('UPDATE chats SET invite = ? WHERE id = ?', code = newCode(18).toString('base64url'), params.id)
    return { code }
  }],
  ['POST', '/api/join', true, ({ user, body }) => {
    const chat = one("SELECT id, settings FROM chats WHERE invite = ? AND type = 'group'", String(body.code || ''))
    ensure(chat, 'El enlace ya no es válido', 404)
    if (one('SELECT 1 FROM members WHERE chat_id = ? AND user_id = ?', chat.id, user.id)) return { status: 'member', chatId: chat.id }
    if (JSON.parse(chat.settings).approve === 'admins') {
      run('INSERT OR IGNORE INTO join_requests VALUES(?,?)', chat.id, user.id)
      return { status: 'pending', chatId: chat.id }
    }
    admit(chat.id, user.id)
    return { status: 'joined', chatId: chat.id }
  }],
  ['GET', '/api/chats/:id/requests', true, ({ user, params }) => {
    adminOf(params.id, user.id)
    return { requests: all('SELECT u.id, u.name, u.username FROM join_requests j JOIN users u ON u.id = j.user_id WHERE j.chat_id = ?', params.id) }
  }],
  ['POST', '/api/chats/:id/requests', true, ({ user, params, body }) => {
    adminOf(params.id, user.id)
    const found = run('DELETE FROM join_requests WHERE chat_id = ? AND user_id = ?', params.id, String(body.userId))
    ensure(found.changes, 'No hay solicitud', 404)
    if (body.accept) admit(params.id, body.userId)
    return {}
  }],
  ['POST', '/api/botkey', true, ({ user, body }) => { saveUserKey(user.id, text(body.publicKey, 1, 200, 'publicKey')); return {} }],
  ['GET', '/api/bots/:id/key', true, ({ params }) => ({ publicKey: botKey(params.id) })],
  ['POST', '/api/register', false, async ({ body }) => {
    const username = text(body.username, 3, 24, 'Usuario').toLowerCase()
    ensure(/^[a-z0-9_]+$/.test(username), 'El usuario solo admite letras, números y _')
    const password = text(body.password, 8, 128, 'Contraseña')
    const name = text(body.name, 1, 40, 'Nombre')
    const hash = await hashPassword(password)
    ensure(!one('SELECT 1 FROM users WHERE username = ?', username), 'Ese usuario ya existe', 409)
    const id = uuid()
    run('INSERT INTO users(id, username, password, name, color, created_at) VALUES(?,?,?,?,?,?)', id, username, hash, name, color(), Date.now())
    return session(userById(id))
  }],
  ['POST', '/api/login', false, async ({ body }) => {
    const user = one('SELECT * FROM users WHERE username = ?', String(body.username || '').trim().toLowerCase())
    ensure(user && await checkPassword(String(body.password || '').trim(), user.password), 'Usuario o contraseña incorrectos', 401)
    disconnect(user.id)
    run('DELETE FROM sessions WHERE user_id = ?', user.id)
    return session(user)
  }],
  ['POST', '/api/logout', true, ({ user, token }) => {
    run('DELETE FROM sessions WHERE token = ?', token)
    disconnect(user.id)
    return {}
  }],
  ['GET', '/api/me', true, ({ user }) => publicUser(user)],
  ['PATCH', '/api/me', true, ({ user, body }) => {
    const name = body.name === undefined ? user.name : text(body.name, 1, 40, 'Nombre')
    const about = body.about === undefined ? user.about : text(body.about, 0, 140, 'Información')
    const avatar = body.avatar === undefined ? user.avatar : avatarValue(body.avatar)
    const extra = body.extra === undefined ? user.extra : JSON.stringify(Object.fromEntries(
      [['pronouns', 20], ['birthday', 20], ['location', 40], ['link', 100], ['banner', 900]]
        .map(([key, max]) => [key, text(body.extra?.[key] ?? JSON.parse(user.extra || '{}')[key] ?? '', 0, max, 'Perfil')])))
    run('UPDATE users SET name = ?, about = ?, avatar = ?, extra = ? WHERE id = ?', name, about, avatar, extra, user.id)
    return publishUser(user.id)
  }],
  ['POST', '/api/me/password', true, async ({ user, body }) => {
    ensure(await checkPassword(String(body.current || '').trim(), user.password), 'La contraseña actual no coincide', 401)
    run('UPDATE users SET password = ? WHERE id = ?', await hashPassword(text(body.next, 8, 128, 'Contraseña')), user.id)
    return {}
  }],
  ['DELETE', '/api/me', true, async ({ user, body }) => {
    ensure(await checkPassword(String(body.password || '').trim(), user.password), 'Contraseña incorrecta', 401)
    for (const row of all('SELECT chat_id FROM members WHERE user_id = ?', user.id)) removeMember(row.chat_id, user.id, user.id)
    disconnect(user.id)
    run('DELETE FROM users WHERE id = ?', user.id)
    return {}
  }],
  ['PUT', '/api/keys', true, ({ user, body }) => {
    const { registrationId, identityKey, signed, kyber, preKeys } = body
    ensure(identityKey && signed && kyber && Array.isArray(preKeys) && preKeys.length <= 200, 'Claves incompletas')
    const previous = one('SELECT identity_key FROM identities WHERE user_id = ?', user.id)
    transaction(() => {
      run('INSERT OR REPLACE INTO identities VALUES(?,?,?,?,?,?,?,?,?)', user.id, registrationId, identityKey,
        signed.id, signed.key, signed.signature, kyber.id, kyber.key, kyber.signature)
      run('DELETE FROM prekeys WHERE user_id = ?', user.id)
      for (const key of preKeys) run('INSERT INTO prekeys VALUES(?,?,?)', user.id, key.id, key.key)
    })
    if (previous && previous.identity_key !== identityKey) {
      run('DELETE FROM queue WHERE recipient = ?', user.id)
      for (const { id, chatId } of contactsOf(user.id)) {
        const messageId = uuid()
        const payload = { v: 1, id: messageId, chatId, type: 'identity', content: { userId: user.id }, createdAt: Date.now() }
        enqueue(id, user.id, chatId, messageId, 0, JSON.stringify(payload))
      }
    }
    return {}
  }],
  ['POST', '/api/keys/prekeys', true, ({ user, body }) => {
    ensure(Array.isArray(body.preKeys) && body.preKeys.length <= 200, 'Claves no válidas')
    transaction(() => {
      for (const key of body.preKeys) run('INSERT OR REPLACE INTO prekeys VALUES(?,?,?)', user.id, key.id, key.key)
    })
    return {}
  }],
  ['GET', '/api/keys/:id', true, ({ user, params }) => {
    ensure(contactsOf(user.id).some(row => row.id === params.id), 'No compartes ningún chat con esa persona', 403)
    const row = one('SELECT * FROM identities WHERE user_id = ?', params.id)
    ensure(row, 'Esa persona aún no ha configurado el cifrado', 404)
    const preKey = transaction(() => {
      const next = one('SELECT key_id, public_key FROM prekeys WHERE user_id = ? LIMIT 1', params.id)
      if (next) run('DELETE FROM prekeys WHERE user_id = ? AND key_id = ?', params.id, next.key_id)
      return next
    })
    return {
      registrationId: row.registration_id,
      identityKey: row.identity_key,
      signed: { id: row.signed_id, key: row.signed_key, signature: row.signed_sig },
      kyber: { id: row.kyber_id, key: row.kyber_key, signature: row.kyber_sig },
      preKey: preKey ? { id: preKey.key_id, key: preKey.public_key } : null,
    }
  }],
  ['GET', '/api/users', true, ({ user, query }) => {
    const term = (query.get('q') || '').trim().toLowerCase().replace(/^@/, '')
    if (term.length < 2) return []
    const like = `${term.replace(/[\\%_]/g, '\\$&')}%`
    return all("SELECT * FROM users WHERE id <> ? AND (username LIKE ? ESCAPE '\\' OR lower(name) LIKE ? ESCAPE '\\') ORDER BY username LIMIT 20", user.id, like, like).map(publicUser)
  }],
  ['GET', '/api/chats', true, ({ user }) => all('SELECT chat_id FROM members WHERE user_id = ?', user.id).map(row => chatView(row.chat_id))],
  ['POST', '/api/chats/direct', true, ({ user, body }) => {
    ensure(body.userId !== user.id && userById(body.userId), 'Usuario no encontrado', 404)
    const pair = [user.id, body.userId].sort().join(':')
    const existing = one('SELECT id FROM chats WHERE pair = ?', pair)
    if (existing) return chatView(existing.id)
    const id = uuid()
    transaction(() => {
      run("INSERT INTO chats(id, type, color, pair, created_at) VALUES(?,'direct',?,?,?)", id, color(), pair, Date.now())
      for (const member of [user.id, body.userId]) run("INSERT INTO members VALUES(?,?,'member')", id, member)
    })
    return broadcastChat(id)
  }],
  ['POST', '/api/chats/group', true, ({ user, body }) => {
    const title = text(body.title, 1, 60, 'Nombre del grupo')
    const about = text(body.about || '', 0, 200, 'Descripción')
    const others = [...new Set(body.memberIds || [])].filter(id => id !== user.id && userById(id))
    ensure(others.length >= 1 && others.length < 256, 'Añade al menos a una persona')
    const id = uuid()
    transaction(() => {
      run("INSERT INTO chats(id, type, title, about, color, created_at) VALUES(?,'group',?,?,?,?)", id, title, about, color(), Date.now())
      run("INSERT INTO members VALUES(?,?,'owner')", id, user.id)
      for (const member of others) run("INSERT INTO members VALUES(?,?,'member')", id, member)
    })
    const view = broadcastChat(id)
    system(id, membersOf(id), user.id, { event: 'created', title })
    return view
  }],
  ['PATCH', '/api/chats/:id', true, ({ user, params, body }) => {
    const chat = one('SELECT * FROM chats WHERE id = ?', params.id)
    const rules = JSON.parse(chat?.settings || '{}')
    if (chat?.type === 'group' && rules.edit === 'all' && body.settings === undefined) ensure(membersOf(params.id).includes(user.id), 'No estás en el grupo', 403)
    else adminOf(params.id, user.id)
    for (const key of ['send', 'edit', 'add', 'approve']) if (['all', 'admins'].includes(body.settings?.[key])) rules[key] = body.settings[key]
    const banner = body.banner === undefined ? chat.banner : text(body.banner, 0, 900, 'Banner')
    const title = body.title === undefined ? chat.title : text(body.title, 1, 60, 'Nombre del grupo')
    const about = body.about === undefined ? chat.about : text(body.about, 0, 200, 'Descripción')
    const avatar = body.avatar === undefined ? chat.avatar : avatarValue(body.avatar)
    run('UPDATE chats SET title = ?, about = ?, avatar = ?, banner = ?, settings = ? WHERE id = ?', title, about, avatar, banner, JSON.stringify(rules), params.id)
    const view = broadcastChat(params.id)
    system(params.id, membersOf(params.id), user.id, { event: 'updated', title })
    return view
  }],
  ['POST', '/api/chats/:id/members', true, ({ user, params, body }) => {
    if (JSON.parse(one('SELECT settings FROM chats WHERE id = ?', params.id)?.settings || '{}').add === 'all') ensure(membersOf(params.id).includes(user.id), 'No estás en el grupo', 403)
    else adminOf(params.id, user.id)
    ensure(userById(body.userId), 'Usuario no encontrado', 404)
    ensure(membersOf(params.id).length < 256, 'El grupo está lleno')
    const added = run("INSERT OR IGNORE INTO members VALUES(?,?,'member')", params.id, body.userId).changes
    const view = broadcastChat(params.id)
    if (added) system(params.id, membersOf(params.id), user.id, { event: 'added', userId: body.userId })
    return view
  }],
  ['PATCH', '/api/chats/:id/members/:userId', true, ({ user, params, body }) => {
    adminOf(params.id, user.id)
    ensure(membership(params.id, params.userId).role !== 'owner', 'No se puede cambiar al creador del grupo', 403)
    ensure(params.userId !== user.id && ['admin', 'member'].includes(body.role), 'Rol no válido')
    run('UPDATE members SET role = ? WHERE chat_id = ? AND user_id = ?', body.role, params.id, params.userId)
    return broadcastChat(params.id)
  }],
  ['DELETE', '/api/chats/:id/members/:userId', true, ({ user, params }) => {
    const mine = membership(params.id, user.id)
    ensure(mine.type === 'group', 'Solo disponible en grupos')
    if (params.userId !== user.id) {
      adminOf(params.id, user.id)
      const target = membership(params.id, params.userId)
      ensure(target.role !== 'owner' && (mine.role === 'owner' || target.role === 'member'), 'No tienes permiso', 403)
    }
    removeMember(params.id, params.userId, user.id)
    return {}
  }],
  ['POST', '/api/blobs', true, async ({ user, request }) => {
    const id = uuid()
    const path = join(blobDir, id)
    let size = 0
    const limit = new Transform({
      transform(chunk, _, done) {
        size += chunk.length
        done(size > maxBlob ? new HttpError(413, 'El archivo es demasiado grande') : null, chunk)
      },
    })
    try {
      await pipeline(request, limit, createWriteStream(path))
    } catch (error) {
      await unlink(path).catch(() => {})
      throw error
    }
    run('INSERT INTO blobs VALUES(?,?,?,?)', id, user.id, size, Date.now())
    return { id, size }
  }],
  ['GET', '/api/blobs/:id', true, async ({ params, response }) => {
    const blob = one('SELECT * FROM blobs WHERE id = ?', params.id)
    ensure(blob, 'El archivo ya no existe', 404)
    response.writeHead(200, { 'content-type': 'application/octet-stream', 'content-length': blob.size })
    await pipeline(createReadStream(join(blobDir, blob.id)), response)
  }],
]
