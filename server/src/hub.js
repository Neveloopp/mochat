import { one, all, run, transaction } from './db.js'
import { uuid, ensure } from './util.js'

const sockets = new Map()

export const isOnline = userId => sockets.has(userId)

export function push(userId, frame) {
  const socket = sockets.get(userId)
  if (socket?.readyState === 1) socket.send(JSON.stringify(frame))
}

const envelope = row => ({
  op: 'envelope', seq: row.seq, from: row.sender, chatId: row.chat_id,
  id: row.message_id, kind: row.kind, body: row.body, at: row.created_at,
})

export function enqueue(recipient, sender, chatId, messageId, kind, body, at = Date.now()) {
  if (kind === 0 && isBot(recipient)) {
    if (body.includes('"type":"system"')) bots(recipient, sender, chatId, { system: JSON.parse(body).content })
    return
  }
  const result = run(
    'INSERT OR IGNORE INTO queue(recipient, sender, chat_id, message_id, kind, body, created_at) VALUES(?,?,?,?,?,?,?)',
    recipient, sender, chatId, messageId, kind, body, at,
  )
  if (result.changes) push(recipient, envelope(one('SELECT * FROM queue WHERE seq = ?', result.lastInsertRowid)))
}

export function system(chatId, recipients, actorId, content) {
  const id = uuid()
  const body = JSON.stringify({ v: 1, id, chatId, type: 'system', content, createdAt: Date.now() })
  for (const recipient of recipients) enqueue(recipient, actorId, chatId, id, 0, body)
}

export const membersOf = chatId => all('SELECT user_id FROM members WHERE chat_id = ?', chatId).map(row => row.user_id)

export const contactsOf = userId => all(
  'SELECT DISTINCT m2.user_id AS id, m2.chat_id AS chatId FROM members m1 JOIN members m2 ON m1.chat_id = m2.chat_id WHERE m1.user_id = ? AND m2.user_id <> ?',
  userId, userId,
)

function presence(userId, online) {
  const lastSeen = Date.now()
  run('UPDATE users SET last_seen = ? WHERE id = ?', lastSeen, userId)
  for (const id of new Set(contactsOf(userId).map(row => row.id))) push(id, { op: 'presence', userId, online, lastSeen })
}

const isMember = (chatId, userId) => !!one('SELECT 1 FROM members WHERE chat_id = ? AND user_id = ?', chatId, userId)

let bots = () => {}
export const setBots = handler => { bots = handler }
const isBot = id => !!one('SELECT 1 FROM users WHERE id = ? AND is_bot = 1', id)

const handlers = {
  callback(userId, frame) {
    ensure(isMember(frame.chatId, userId) && typeof frame.data === 'string' && frame.data.length <= 2000, 'callback', 403)
    const bot = membersOf(frame.chatId).find(id => id === frame.botId && isBot(id))
    if (bot) bots(bot, userId, frame.chatId, { ...(frame.sealed ? { sealed: JSON.parse(frame.data) } : { data: frame.data }), messageId: String(frame.messageId) })
  },
  send(userId, frame) {
    const { id, chatId, envelopes } = frame
    ensure(typeof id === 'string' && id.length <= 80, 'id')
    ensure(isMember(chatId, userId), 'No perteneces a este chat', 403)
    ensure(Array.isArray(envelopes) && envelopes.length <= 512, 'envelopes')
    const members = new Set(membersOf(chatId))
    const at = Date.now()
    const accepted = envelopes.filter(item =>
      item.to !== userId && members.has(item.to) && [2, 3, 7].includes(item.kind) &&
      typeof item.body === 'string' && item.body.length <= 200_000)
    transaction(() => {
      for (const item of accepted) enqueue(item.to, userId, chatId, id, item.kind, item.body, at)
    })
    for (const item of envelopes) {
      if ([0, 2, 3].includes(item.kind) && item.to !== userId && members.has(item.to) && isBot(item.to) && item.body?.length <= 200_000) bots(item.to, userId, chatId, item.kind ? { id, signal: { kind: item.kind, body: item.body } } : (body => ({ id, ...(body.enc ? { sealed: body.enc } : { message: body }) }))(JSON.parse(item.body)))
    }
    push(userId, { op: 'sent', id, at })
  },
  ack(userId, frame) {
    ensure(Number.isInteger(frame.seq), 'seq')
    run('DELETE FROM queue WHERE seq = ? AND recipient = ?', frame.seq, userId)
  },
  typing(userId, frame) {
    if (!isMember(frame.chatId, userId)) return
    for (const id of membersOf(frame.chatId)) {
      if (id !== userId) push(id, { op: 'typing', chatId: frame.chatId, userId })
    }
  },
  ping(userId) {
    push(userId, { op: 'pong' })
  },
}

export function attach(socket, userId) {
  sockets.get(userId)?.close(4000, 'replaced')
  sockets.set(userId, socket)
  socket.alive = true
  socket.on('pong', () => { socket.alive = true })
  socket.on('message', raw => {
    let frame
    try {
      frame = JSON.parse(raw)
      handlers[frame.op]?.(userId, frame)
    } catch (error) {
      push(userId, { op: 'error', id: frame?.id, message: error.status ? error.message : 'Petición no válida' })
    }
  })
  socket.on('close', () => {
    if (sockets.get(userId) !== socket) return
    sockets.delete(userId)
    presence(userId, false)
  })
  const prekeys = one('SELECT COUNT(*) AS total FROM prekeys WHERE user_id = ?', userId).total
  push(userId, { op: 'hello', prekeys })
  for (const row of all('SELECT * FROM queue WHERE recipient = ? ORDER BY seq', userId)) push(userId, envelope(row))
  presence(userId, true)
}

export function heartbeat() {
  for (const socket of sockets.values()) {
    if (!socket.alive) socket.terminate()
    else {
      socket.alive = false
      socket.ping()
    }
  }
}

export function disconnect(userId) {
  sockets.get(userId)?.close(4001, 'logout')
}
