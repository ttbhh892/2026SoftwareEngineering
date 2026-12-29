import { apiClient } from './client'

// int64 responses may be numbers in existing APIs; unsafe integers are parsed as strings.
export type ApiId = string | number
export type Role = 'USER' | 'VOLUNTEER' | 'MODERATOR' | 'ADMIN'
export interface Registration { username: string; password: string; nickname: string }
export interface Identity { userId: ApiId; roles: Role[] }
export interface Tokens { accessToken: string; expiresIn: number; refreshToken: string }
export interface RegisteredUser { id: ApiId; username: string; nickname: string; status: string }
export const authApi = {
  register: async (input: Registration) => (await apiClient.post<RegisteredUser>('/auth/register', input)).data,
  login: async (username: string, password: string) =>
    (await apiClient.post<Tokens>('/auth/login', { username, password })).data,
  identity: async () => (await apiClient.get<Identity>('/auth/me')).data,
  logout: async () => { await apiClient.post('/auth/logout') },
}

export function registrationErrors(input: Registration, confirmation: string) {
  const errors: Record<string, string> = {}
  if (input.username !== input.username.trim() || input.username.length < 4 || input.username.length > 40)
    errors.username = '用户名须为 4 至 40 个字符，首尾不能有空白'
  if (!input.password.trim() || input.password.length < 8 || new TextEncoder().encode(input.password).length > 72)
    errors.password = '密码不能全为空白，至少 8 个字符，最多 72 个 UTF-8 字节'
  if (!input.nickname.trim() || input.nickname.length > 40) errors.nickname = '昵称须为 1 至 40 个字符'
  if (input.password !== confirmation) errors.confirmation = '两次输入的密码不一致'
  return errors
}
