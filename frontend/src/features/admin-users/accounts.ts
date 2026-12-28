import { apiClient } from '@/api/client'
import { isAxiosError } from 'axios'
import { errorMessage } from '@/api/errors'

export type Status = 'ACTIVE' | 'DISABLED'
export interface Account {
  id: number
  username: string
  nickname: string
  status: Status
  admin: boolean
  version: number
}
export interface Entry {
  action: 'DISABLE' | 'RESTORE'
  operator: string
  reason: string
  createdAt: string
}
export interface Page<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const base = '/admin/users'
export async function accounts(keyword: string, status: string, page: number) {
  return (await apiClient.get<Page<Account>>(base, {
    params: { keyword: keyword.trim(), status: status || undefined, page, size: 10 },
  })).data
}

export async function history(id: number, page: number) {
  return (await apiClient.get<Page<Entry>>(`${base}/${id}/history`, { params: { page, size: 10 } })).data
}

export async function changeStatus(user: Account, reason: string) {
  if (!reason.trim() || reason.length > 1000) throw new Error('请填写 1 至 1000 字的原因')
  const action = user.status === 'ACTIVE' ? 'disable' : 'restore'
  await apiClient.post(`${base}/${user.id}/${action}`, { version: user.version, reason: reason.trim() })
}

export function describe(error: unknown) {
  if (isAxiosError(error)) return errorMessage(error.response?.data)
  return error instanceof Error ? error.message : '请求失败，请重试'
}
