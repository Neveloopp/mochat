import { randomBytes } from 'node:crypto'
import { one, all, run } from './db.js'
import { enqueue, setBots, push } from './hub.js'
import { uuid, digest, ensure, HttpError } from './util.js'

const FATHER = 'botfather'
run('CREATE TABLE IF NOT EXISTS bots(user_id TEXT PRIMARY KEY, owner TEXT NOT NULL, token TEXT NOT NULL)')
run('CREATE TABLE IF NOT EXISTS bot_updates(id INTEGER PRIMARY KEY AUTOINCREMENT, bot TEXT NOT NULL, body TEXT NOT NULL)')
const addUser = (id, username, name) => run(
  "INSERT INTO users(id, username, password, name, about, color, is_bot, created_at) VALUES(?,?,'!',?,'',3,1,?)", id, username, name, Date.now())
if (!one('SELECT 1 FROM users WHERE id = ? OR username = ?', FATHER, FATHER)) addUser(FATHER, FATHER, 'BotFather')

try { run('ALTER TABLE bots ADD COLUMN key TEXT') } catch {}
try { run('ALTER TABLE bots ADD COLUMN commands TEXT') } catch {}
const TYPES = ['text', 'sticker', 'image', 'file', 'voice', 'poll', 'reaction', 'edit', 'delete']
export const botFromToken = secret => ensureBot(one('SELECT user_id AS id FROM bots WHERE token = ?', digest(secret))?.id)
function ensureBot(id) { if (!id) throw new HttpError(401, 'Token no válido'); return id }
run('CREATE TABLE IF NOT EXISTS user_keys(user_id TEXT PRIMARY KEY, key TEXT NOT NULL)')
export const saveUserKey = (id, key) => run('INSERT OR REPLACE INTO user_keys VALUES(?,?)', id, key)
export const botKey = id => one('SELECT key FROM bots WHERE user_id = ?', id)?.key || ''
const userKey = id => one('SELECT key FROM user_keys WHERE user_id = ?', id)?.key || ''
const waiting = new Map()
const states = new Map()
const chatsOf = bot => all('SELECT chat_id AS id FROM members WHERE user_id = ?', bot).map(row => row.id)

function say(bot, chatId, text, ui, sealed, target, type = 'text', content) {
  ensure(TYPES.includes(type), 'type')
  ensure(!content || (typeof content === 'object' && JSON.stringify(content).length <= 30000), 'content')
  ensure(chatsOf(bot).includes(chatId), 'El bot no está en ese chat', 403)
  ensure(typeof text === 'string' && text.length <= 4000, 'text')
  ensure(!ui || JSON.stringify(ui).length <= 30000, 'ui demasiado grande')
  const id = uuid()
  ensure(!sealed || JSON.stringify(sealed).length <= 200000, 'sealed demasiado grande')
  ensure(sealed || !one('SELECT key FROM bots WHERE user_id = ?', bot)?.key, 'Este bot usa cifrado: el mensaje debe ir sellado')
  const createdAt = Date.now()
  const pack = content => JSON.stringify({ v: 1, id, chatId, type: target ? 'bot_edit' : type, ...(target && { target: String(target) }), content, createdAt })
  for (const row of all('SELECT user_id AS id FROM members WHERE chat_id = ? AND user_id <> ?', chatId, bot)) {
    if (!sealed) enqueue(row.id, bot, chatId, id, 0, pack(content || { text, ...(ui && { ui }) }))
    else if (sealed[row.id]) enqueue(row.id, bot, chatId, id, 0, pack({ enc: sealed[row.id] }))
  }
  return { messageId: id, chatId }
}

function receive(bot, userId, chatId, update) {
  if (bot === FATHER) return update.system ? undefined : father(userId, chatId, update)
  run('DELETE FROM queue WHERE recipient = ?', bot)
  const user = { ...one('SELECT id, username, name FROM users WHERE id = ?', userId), publicKey: userKey(userId) }
  run('INSERT INTO bot_updates(bot, body) VALUES(?,?)', bot, JSON.stringify({ chatId, from: user, ...update }))
  run('DELETE FROM bot_updates WHERE bot = ? AND id <= (SELECT MAX(id) - 1000 FROM bot_updates WHERE bot = ?)', bot, bot)
  waiting.get(bot)?.()
}
setBots(receive)

const button = (text, data) => ({ text, data })
const menu = [[button('➕ Crear bot', 'new'), button('🤖 Mis bots', 'list')], [button('🎨 Ver tipos de mensaje', 'demo')]]
const samples = {
  buttons: ['Botones', 'Pulsar, copiar o abrir', { buttons: [[button('Pulsar', 'tap:hola'), { text: 'Copiar', copy: 'Mochat' }], [{ text: 'Abrir web', url: 'https://github.com/Neveloopp/mochat' }]] }],
  pages: ['Páginas', 'Cambian sin enviar mensajes', { pages: [{ text: 'Página 1 de 2', buttons: [[{ text: 'Siguiente ▶', page: 1 }]] }, { text: 'Página 2 de 2', buttons: [[{ text: '◀ Volver', page: 0 }]] }] }],
  list: ['Lista', 'Opciones con descripción', { list: { title: 'Menú', items: [{ title: 'Café', subtitle: 'Caliente', data: 'tap:café' }, { title: 'Jugo', subtitle: 'Frío', data: 'tap:jugo' }] } }],
  carousel: ['Carrusel', 'Tarjetas deslizables', { carousel: [1, 2, 3].map(n => ({ title: 'Producto ' + n, text: 'Descripción corta', buttons: [[button('Elegir', 'tap:producto ' + n)]] })) }],
  quiz: ['Cuestionario', 'Con respuesta correcta', { quiz: { question: '¿Cuánto es 7 × 8?', options: ['54', '56', '64'], correct: 1, explanation: '7 × 8 = 56' } }],
  checklist: ['Casillas', 'Elegir varias', { checklist: { title: '¿Qué te gusta?', items: ['Música', 'Cine', 'Juegos'], data: 'check' } }],
  input: ['Campo de texto', 'Responder sin salir del mensaje', { input: { placeholder: 'Tu nombre', data: 'input' } }],
  poll: ['Encuesta', 'Votan todos'],
  progress: ['Progreso', 'El mensaje se edita solo'],
}
function demo(chatId, kind) {
  const sample = samples[kind]
  if (!sample) return say(FATHER, chatId, 'Elige qué quieres ver', { list: { items: Object.entries(samples).map(([key, [title, subtitle]]) => ({ title, subtitle, data: 'demo:' + key })) } })
  if (kind === 'poll') return say(FATHER, chatId, '', undefined, undefined, undefined, 'poll', { question: '¿Qué prefieres?', options: ['Playa', 'Montaña'] })
  if (kind !== 'progress') return say(FATHER, chatId, sample[0], sample[2])
  const bar = value => ({ progress: { label: value < 1 ? 'Procesando…' : 'Listo', value } })
  const { messageId } = say(FATHER, chatId, sample[0], bar(0))
  ;[0.35, 0.7, 1].forEach((value, i) => setTimeout(() => { try { say(FATHER, chatId, sample[0], bar(value), undefined, messageId) } catch {} }, (i + 1) * 1200))
}
const token = bot => {
  const value = `${bot}:${randomBytes(24).toString('base64url')}`
  run('UPDATE bots SET token = ? WHERE user_id = ?', digest(value), bot)
  return value
}

function father(userId, chatId, update) {
  const reply = (text, ui) => say(FATHER, chatId, text, ui)
  const input = (update.data ?? update.message?.content?.text ?? '').trim()
  const [command, id] = input.split(':')
  const state = states.get(userId)
  const own = id && one('SELECT u.* FROM users u JOIN bots b ON b.user_id = u.id WHERE u.id = ? AND b.owner = ?', id, userId)
  if (command === '/demo' || command === 'demo') return demo(chatId, id)
  if (command === 'tap') return reply('Pulsaste: ' + id)
  if (command === 'check') return reply(id ? `Elegiste las opciones ${id.split(',').map(n => Number(n) + 1).join(', ')}` : 'No elegiste nada')
  if (command === 'input') return reply('Escribiste: ' + input.slice(6))
  if (command === 'quiz' || (update.message && update.message.type && update.message.type !== 'text')) return
  if (command === '/start' || command === '/help' || command === '/cancel') {
    states.delete(userId)
    return reply('Soy BotFather. Creo y administro tus bots.', { buttons: menu })
  }
  if (command === 'new' || command === '/newbot') {
    states.set(userId, { step: 'name' })
    return reply('¿Cómo se llamará tu bot?')
  }
  if (command === 'list' || command === '/mybots') {
    const mine = all('SELECT u.id, u.name, u.username FROM users u JOIN bots b ON b.user_id = u.id WHERE b.owner = ?', userId)
    if (!mine.length) return reply('Todavía no tienes bots.', { buttons: menu })
    return reply('Tus bots', { list: { items: mine.map(bot => ({ title: bot.name, subtitle: '@' + bot.username, data: 'bot:' + bot.id })) } })
  }
  if (own && command === 'bot') {
    return reply(`${own.name} (@${own.username})`, { buttons: [
      [button('🔑 Nuevo token', 'token:' + id), button('✏️ Nombre', 'name:' + id)],
      [button('📝 Descripción', 'about:' + id), button('🗑 Eliminar', 'del:' + id)],
    ] })
  }
  if (own && command === 'token') {
    const value = token(id)
    return reply('El token anterior ya no sirve. Guárdalo en secreto:\n`' + value + '`', { buttons: [[{ text: 'Copiar token', copy: value }]] })
  }
  if (own && (command === 'name' || command === 'about')) {
    states.set(userId, { step: command, id })
    return reply(command === 'name' ? 'Escribe el nuevo nombre.' : 'Escribe la nueva descripción.')
  }
  if (own && command === 'del') return reply(`¿Eliminar @${own.username}? No se puede deshacer.`, { buttons: [[button('Sí, eliminar', 'gone:' + id), button('No', 'list')]] })
  if (own && command === 'gone') {
    run("DELETE FROM chats WHERE type = 'direct' AND id IN (SELECT chat_id FROM members WHERE user_id = ?)", id)
    for (const table of ['bot_updates WHERE bot', 'bots WHERE user_id', 'users WHERE id']) run(`DELETE FROM ${table} = ?`, id)
    return reply('Bot eliminado.', { buttons: menu })
  }
  if (state?.step === 'name' && !state.id) {
    if (!input || input.length > 40) return reply('Usa un nombre de 1 a 40 caracteres.')
    states.set(userId, { step: 'username', title: input })
    return reply('Ahora el usuario. Debe terminar en "bot", por ejemplo: clima_bot')
  }
  if (state?.step === 'username') {
    const username = input.replace(/^@/, '').toLowerCase()
    if (!/^[a-z0-9_]{3,29}bot$/.test(username)) return reply('Solo letras, números y _, terminando en "bot".')
    if (one('SELECT 1 FROM users WHERE username = ?', username)) return reply('Ese usuario ya existe. Prueba otro.')
    if (one('SELECT COUNT(*) AS n FROM bots WHERE owner = ?', userId).n >= 20) return reply('Llegaste al máximo de 20 bots.')
    const bot = uuid()
    addUser(bot, username, state.title)
    run('INSERT INTO bots(user_id, owner, token) VALUES(?,?,?)', bot, userId, '')
    states.delete(userId)
    const value = token(bot)
    return reply(`¡Listo! @${username} creado. Su token:\n\`${value}\``, { buttons: [[{ text: 'Copiar token', copy: value }], [button('Administrar', 'bot:' + bot)]] })
  }
  if (state?.id && (state.step === 'name' || state.step === 'about') && input) {
    run(`UPDATE users SET ${state.step} = ? WHERE id = ?`, input.slice(0, state.step === 'name' ? 40 : 140), state.id)
    states.delete(userId)
    return reply('Actualizado.', { buttons: menu })
  }
  return reply('No entendí. Elige una opción:', { buttons: menu })
}

export async function botApi(path, body) {
  const [, , secret, method] = path.split('/')
  const bot = secret && one('SELECT user_id AS id FROM bots WHERE token = ?', digest(secret))?.id
  if (!bot) throw new HttpError(401, 'Token no válido')
  if (method === 'getMe') return one('SELECT id, username, name, about FROM users WHERE id = ?', bot)
  if (method === 'setKey') {
    ensure(typeof body.publicKey === 'string' && body.publicKey.length < 200, 'publicKey')
    run('UPDATE bots SET key = ? WHERE user_id = ?', body.publicKey, bot)
    return true
  }
  if (method === 'getMembers') {
    ensure(chatsOf(bot).includes(body.chatId), 'chatId', 403)
    return all('SELECT user_id AS id FROM members WHERE chat_id = ? AND user_id <> ?', body.chatId, bot).map(row => ({ id: row.id, publicKey: userKey(row.id) }))
  }
  if (method === 'editMessage') return say(bot, body.chatId, body.text ?? '', body.ui, body.sealed, ensure(body.messageId, 'messageId') || body.messageId)
  if (method === 'deleteMessage') return say(bot, body.chatId, '', undefined, body.sealed, undefined, 'delete', { target: String(body.messageId) })
  if (method === 'getChat') {
    ensure(chatsOf(bot).includes(body.chatId), 'chatId', 403)
    const chat = one('SELECT id, type, title, about FROM chats WHERE id = ?', body.chatId)
    const members = all('SELECT u.id, u.username, u.name, u.is_bot AS isBot, m.role FROM members m JOIN users u ON u.id = m.user_id WHERE m.chat_id = ?', body.chatId)
    return { ...chat, members: members.map(m => ({ ...m, isBot: !!m.isBot, publicKey: userKey(m.id) })) }
  }
  if (method === 'leaveChat') {
    ensure(one("SELECT 1 FROM chats WHERE id = ? AND type = 'group'", body.chatId) && chatsOf(bot).includes(body.chatId), 'Solo se puede salir de un grupo', 403)
    run('DELETE FROM members WHERE chat_id = ? AND user_id = ?', body.chatId, bot)
    return true
  }
  if (method === 'setMyCommands') {
    ensure(Array.isArray(body.commands) && body.commands.length <= 100 && JSON.stringify(body.commands).length <= 8000, 'commands')
    run('UPDATE bots SET commands = ? WHERE user_id = ?', JSON.stringify(body.commands), bot)
    return true
  }
  if (method === 'getMyCommands') return JSON.parse(one('SELECT commands FROM bots WHERE user_id = ?', bot).commands || '[]')
  if (method === 'sendEnvelopes') {
    ensure(chatsOf(bot).includes(body.chatId) && typeof body.messageId === 'string' && body.messageId.length <= 64 && Array.isArray(body.envelopes) && body.envelopes.length <= 1000, 'envelopes')
    const members = new Set(all('SELECT user_id AS id FROM members WHERE chat_id = ?', body.chatId).map(row => row.id))
    for (const item of body.envelopes) {
      if (members.has(item.to) && item.to !== bot && [2, 3].includes(item.kind) && typeof item.body === 'string' && item.body.length <= 200000) enqueue(item.to, bot, body.chatId, body.messageId, item.kind, item.body)
    }
    return true
  }
  if (method === 'getProfile') {
    ensure(one('SELECT 1 FROM members a JOIN members b ON a.chat_id = b.chat_id WHERE a.user_id = ? AND b.user_id = ?', bot, body.userId), 'No compartís ningún chat', 403)
    return one('SELECT id, username, name, about, avatar FROM users WHERE id = ?', body.userId)
  }
  if (method === 'getChats') return chatsOf(bot)
  if (method === 'sendMessage') {
    const targets = body.chatIds || [body.chatId]
    ensure(Array.isArray(targets) && targets.length <= 100, 'chatIds')
    return targets.map(chatId => say(bot, chatId, body.text ?? '', body.ui, body.sealed, undefined, body.type, body.content))
  }
  if (method === 'sendTyping') {
    ensure(chatsOf(bot).includes(body.chatId), 'chatId', 403)
    for (const row of all('SELECT user_id AS id FROM members WHERE chat_id = ? AND user_id <> ?', body.chatId, bot)) push(row.id, { op: 'typing', chatId: body.chatId, userId: bot })
    return true
  }
  if (method === 'setMyProfile') {
    if (body.name) run('UPDATE users SET name = ? WHERE id = ?', String(body.name).slice(0, 40), bot)
    if (body.about !== undefined) run('UPDATE users SET about = ? WHERE id = ?', String(body.about).slice(0, 140), bot)
    return true
  }
  if (method === 'getUpdates') {
    const offset = Number(body.offset) || 0
    run('DELETE FROM bot_updates WHERE bot = ? AND id < ?', bot, offset)
    const read = () => all('SELECT id, body FROM bot_updates WHERE bot = ? ORDER BY id LIMIT 100', bot)
    let rows = read()
    const timeout = Math.min(Number(body.timeout) || 0, 50)
    if (!rows.length && timeout) {
      await new Promise(resolve => {
        const timer = setTimeout(resolve, timeout * 1000)
        waiting.set(bot, () => { clearTimeout(timer); resolve() })
      })
      rows = read()
    }
    return rows.map(row => ({ updateId: row.id, ...JSON.parse(row.body) }))
  }
  throw new HttpError(404, 'Método no encontrado')
}
