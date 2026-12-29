import { AxiosError, AxiosHeaders, type AxiosAdapter } from 'axios'
import { registrationErrors } from '@/api/auth'

export const mockAccounts = [
  { username: 'demo_user', nickname: '普通用户', roles: ['USER'] },
  { username: 'demo_volunteer', nickname: '志愿者', roles: ['USER', 'VOLUNTEER'] },
  { username: 'demo_admin', nickname: '管理员', roles: ['USER', 'ADMIN'] },
  { username: 'demo_moderator', nickname: '内容审核员', roles: ['USER', 'MODERATOR'] },
]
const password = 'MockPass123'
const digest = async (value: string) => Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',
  new TextEncoder().encode(value))), x => x.toString(16).padStart(2, '0')).join('')

export function createMockAdapter(): AxiosAdapter {
  const users = new Map<string, { id: string; username: string; nickname: string; roles: string[]; hash: string }>()
  const sessions = new Map<string, string>()
  let nextId = 9007199254740993n
  const initialized = digest(password).then(hash => {
    for (const account of mockAccounts) users.set(account.username, { ...account, hash, id: String(nextId++) })
  })
  return async config => {
    await initialized
    const body = typeof config.data === 'string' ? JSON.parse(config.data) : config.data
    const headers = AxiosHeaders.from(config.headers)
    const requestId = headers.get('X-Request-Id') || crypto.randomUUID()
    const respond = (status: number, data: unknown) => {
      const response = { status, statusText: String(status), data, config, headers: new AxiosHeaders({ 'X-Request-Id': requestId }) }
      if (status >= 400) throw new AxiosError('Mock request rejected', 'ERR_BAD_RESPONSE', config, undefined, response)
      return response
    }
    const fail = (status: number, code: string, message: string) => respond(status, { code, message, requestId, details: [] })
    if (config.url === '/auth/register' && config.method === 'post') {
      if (!body || !['username', 'password', 'nickname'].every(key => typeof body[key] === 'string')) {
        return fail(400, 'INVALID_REQUEST', '请填写完整注册信息')
      }
      const errors = registrationErrors(body, body.password)
      if (Object.keys(errors).length) return respond(400, { code: 'INVALID_REQUEST',
        message: '请求参数校验失败', requestId,
        details: Object.entries(errors).map(([field, reason]) => ({ field, reason })) })
      if (users.has(body.username)) return fail(409, 'USERNAME_EXISTS', '用户名已存在')
      const user = { id: String(nextId++), username: body.username, nickname: body.nickname, roles: ['USER'], hash: await digest(body.password) }
      users.set(user.username, user)
      return respond(201, { id: user.id, username: user.username, nickname: user.nickname, status: 'ACTIVE' })
    }
    if (config.url === '/auth/login' && config.method === 'post') {
      const user = users.get(body.username)
      if (!user || user.hash !== await digest(body.password)) return fail(401, 'UNAUTHENTICATED', '用户名或密码错误')
      const token = 'mock.' + crypto.randomUUID()
      sessions.set(token, user.username)
      return respond(200, { accessToken: token, expiresIn: 1800, refreshToken: 'mock.' + crypto.randomUUID() })
    }
    const token = String(headers.get('Authorization') || '').replace(/^Bearer /, '')
    const user = users.get(sessions.get(token) || '')
    if (!user) return fail(401, 'UNAUTHENTICATED', '模拟会话已失效，请重新登录')
    if (config.url === '/auth/me' && config.method === 'get') return respond(200, { userId: user.id, roles: user.roles })
    if (config.url === '/auth/logout' && config.method === 'post') { sessions.delete(token); return respond(204, null) }
    if (config.url?.startsWith('/admin/') && !user.roles.includes('ADMIN')) return fail(403, 'FORBIDDEN', '当前账号没有管理权限')
    return fail(501, 'MOCK_NOT_IMPLEMENTED', '此模拟接口尚未实现，请接入对应业务任务')
  }
}
