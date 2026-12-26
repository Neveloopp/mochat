import { randomBytes, randomUUID, scrypt, timingSafeEqual, createHash } from 'node:crypto'
import { promisify } from 'node:util'

const derive = promisify(scrypt)

export const uuid = randomUUID
export const newToken = () => randomBytes(32).toString('base64url')
export const digest = value => createHash('sha256').update(value).digest('hex')

export class HttpError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

export function ensure(condition, message, status = 400) {
  if (!condition) throw new HttpError(status, message)
}

export function text(value, min, max, label) {
  ensure(typeof value === 'string', `${label} no es válido`)
  const clean = value.trim()
  ensure(clean.length >= min && clean.length <= max, `${label}: entre ${min} y ${max} caracteres`)
  return clean
}

export async function hashPassword(password) {
  const salt = randomBytes(16)
  const key = await derive(password, salt, 64)
  return `${salt.toString('base64')}:${key.toString('base64')}`
}

export async function checkPassword(password, stored) {
  const [salt, key] = stored.split(':')
  const expected = Buffer.from(key, 'base64')
  const actual = await derive(password, Buffer.from(salt, 'base64'), expected.length)
  return timingSafeEqual(actual, expected)
}
