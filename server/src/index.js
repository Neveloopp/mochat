import { createServer } from 'node:http'
import { WebSocketServer } from 'ws'
import { one, dataDir } from './db.js'
import { appendFileSync, existsSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { digest, HttpError } from './util.js'
import { attach, heartbeat } from './hub.js'
import { routes } from './routes.js'
import { botApi } from './bots.js'

const port = Number(process.env.SERVER_PORT || process.env.PORT || 3000)
const attempts = new Map()

function authenticate(request) {
  const header = request.headers.authorization || ''
  if (!header.startsWith('Bearer ')) return null
  const token = digest(header.slice(7))
  const user = one('SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?', token)
  return user && { user, token }
}

function match(pattern, path) {
  const expected = pattern.split('/')
  const actual = path.split('/')
  if (expected.length !== actual.length) return null
  const params = {}
  for (let i = 0; i < expected.length; i++) {
    if (expected[i].startsWith(':')) params[expected[i].slice(1)] = actual[i]
    else if (expected[i] !== actual[i]) return null
  }
  return params
}

async function readJson(request) {
  const chunks = []
  let size = 0
  for await (const chunk of request) {
    size += chunk.length
    if (size > 300_000) throw new HttpError(413, 'Petición demasiado grande')
    chunks.push(chunk)
  }
  try {
    return size ? JSON.parse(Buffer.concat(chunks)) : {}
  } catch {
    throw new HttpError(400, 'JSON no válido')
  }
}

function throttle(request) {
  const peer = request.socket.remoteAddress
  const key = (/127\.0\.0\.1$/.test(peer) && request.headers['cf-connecting-ip']) || peer
  const now = Date.now()
  const recent = (attempts.get(key) || []).filter(at => now - at < 60_000)
  recent.push(now)
  attempts.set(key, recent)
  if (recent.length > 20) throw new HttpError(429, 'Demasiados intentos, espera un minuto')
}

const server = createServer(async (request, response) => {
  const reply = (status, data) => {
    response.writeHead(status, { 'content-type': 'application/json; charset=utf-8' })
    response.end(JSON.stringify(data))
  }
  try {
    const url = new URL(request.url, 'http://local')
    if (url.pathname.startsWith('/bot/') && request.method === 'POST') {
      return reply(200, { ok: true, result: await botApi(url.pathname, await readJson(request)) })
    }
    if (request.method === 'POST' && url.pathname === '/api/crash') {
      let text = ''
      for await (const chunk of request) { text += chunk; if (text.length > 20000) break }
      const log = join(dataDir, 'crash.log')
      if (!existsSync(log) || statSync(log).size < 1_000_000) appendFileSync(log, `\n=== ${new Date().toISOString()}\n${text.slice(0, 20000)}\n`)
      return reply(200, {})
    }
    for (const [method, pattern, secured, handler] of routes) {
      const params = method === request.method && match(pattern, url.pathname)
      if (!params) continue
      const auth = secured ? authenticate(request) : {}
      if (!auth) throw new HttpError(401, 'Sesión no válida')
      if (!secured) throttle(request)
      const body = method !== 'GET' && pattern !== '/api/blobs' ? await readJson(request) : {}
      const result = await handler({ ...auth, params, body, request, response, query: url.searchParams })
      if (!response.headersSent) reply(200, result)
      return
    }
    throw new HttpError(404, 'No encontrado')
  } catch (error) {
    if (!error.status) console.error(error)
    if (response.headersSent) response.destroy()
    else reply(error.status || 500, { error: error.status ? error.message : 'Error interno' })
  }
})

const gateway = new WebSocketServer({ noServer: true, maxPayload: 4 * 1024 * 1024 })

server.on('upgrade', (request, socket, head) => {
  const auth = request.url === '/ws' && authenticate(request)
  if (!auth) return socket.end('HTTP/1.1 401 Unauthorized\r\n\r\n')
  gateway.handleUpgrade(request, socket, head, client => attach(client, auth.user.id))
})

setInterval(heartbeat, 30_000).unref()
server.listen(port, '0.0.0.0', () => console.log(`Mochat escuchando en el puerto ${port}`))
