import { describe, expect, it, vi } from 'vitest'
import { apiClient } from '@/api/client'
import { accounts, changeStatus, history, type Account } from './accounts'

vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), get: vi.fn().mockResolvedValue({data: {}}) } }))
const user: Account = { id: 42, nickname: '访客', username: 'test', status: 'ACTIVE', version: 4, admin: false }

describe('账号管理', () => {
  it('保留搜索、状态和分页条件', async () => {
    await accounts(' test ', 'ACTIVE', 2)
    expect(apiClient.get).toHaveBeenCalledWith('/admin/users',
      { params: { keyword: 'test', status: 'ACTIVE', page: 2, size: 10 } })
    await history(42, 1)
    expect(apiClient.get).toHaveBeenCalledWith('/admin/users/42/history', { params: { page: 1, size: 10 } })
  })
  it('只提交原因和原版本', async () => {
    await changeStatus(user, ' 检查 ')
    expect(apiClient.post).toHaveBeenCalledWith('/admin/users/42/disable', { reason: '检查', version: 4 })
    await changeStatus({ ...user, status: 'DISABLED', version: 5 }, '恢复访问')
    expect(apiClient.post).toHaveBeenCalledWith('/admin/users/42/restore', { reason: '恢复访问', version: 5 })
  })
  it('拒绝空白和超长原因', async () => {
    vi.clearAllMocks()
    await expect(changeStatus(user, ' ')).rejects.toThrow()
    await expect(changeStatus(user, 'a'.repeat(1001))).rejects.toThrow()
    expect(apiClient.post).not.toHaveBeenCalled()
  })
})
