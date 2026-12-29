import { beforeEach, it, expect, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { authApi } from '@/api/auth'
import { useSessionStore } from './session'
vi.mock('@/api/auth', () => ({ authApi: { login: vi.fn(), identity: vi.fn(), logout: vi.fn() } }))
beforeEach(() => {
  vi.resetAllMocks()
  const data = new Map<string, string>()
  vi.stubGlobal('sessionStorage', { getItem: (k: string) => data.get(k) ?? null,
    setItem: (k: string, v: string) => data.set(k, v), removeItem: (k: string) => data.delete(k) })
  setActivePinia(createPinia())
})
it('真实登录读取身份，失败注销也清除本地凭证', async () => {
  vi.mocked(authApi.login).mockResolvedValue({ accessToken: 'test', refreshToken: 'refresh', expiresIn: 1800 })
  vi.mocked(authApi.identity).mockResolvedValue({ userId: '9007199254740993', roles: ['USER'] })
  const session = useSessionStore()
  await session.login('user', 'password')
  expect(session.userId).toBe('9007199254740993')
  vi.mocked(authApi.logout).mockRejectedValue(new Error('network'))
  await expect(session.logout()).rejects.toThrow('network')
  expect(session.isAuthenticated).toBe(false)
  expect(session.roles).toEqual([])
})
it('登录后身份核验失败不保留半登录状态', async () => {
  vi.mocked(authApi.login).mockResolvedValue({ accessToken: 'test', refreshToken: 'refresh', expiresIn: 1800 })
  vi.mocked(authApi.identity).mockRejectedValue(new Error('expired'))
  const session = useSessionStore()
  await expect(session.login('user', 'password')).rejects.toThrow()
  expect(session.isAuthenticated).toBe(false)
})
