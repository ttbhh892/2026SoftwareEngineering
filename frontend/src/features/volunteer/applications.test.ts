import { beforeEach, describe, expect, it, vi } from 'vitest'
import axios from 'axios'
import { createMockAdapter } from '@/mocks/adapter'
import { apiClient } from '@/api/client'
import { validateApplication, volunteerApi } from './applications'
vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), get: vi.fn() } }))
beforeEach(() => vi.clearAllMocks())
describe('志愿者接口契约', () => {
  it('校验能力白名单、重复项和申请说明', () => {
    expect(validateApplication({ capabilities: [], reason: '说明' })).toContain('至少')
    expect(validateApplication({ capabilities: ['FEEDING', 'FEEDING'], reason: '说明' })).toContain('无效')
    expect(validateApplication({ capabilities: ['FEEDING'], reason: ' ' })).toContain('申请说明')
    expect(validateApplication({ capabilities: ['FEEDING'], reason: 'a'.repeat(1001) })).toContain('申请说明')
  })
  it('审核发送原版本与真实 int64 ID，不自行增加权限字段', async () => {
    vi.mocked(apiClient.post).mockResolvedValue({ data: {} })
    await volunteerApi.review({ id: '9007199254740993', applicantId: '2', capabilities: ['FEEDING'], reason: '申请', reviewReason: null, status: 'PENDING', version: 3 }, 'REJECT', ' 请补充计划 ')
    expect(apiClient.post).toHaveBeenCalledWith('/admin/volunteer-applications/9007199254740993/review', { decision: 'REJECT', reason: '请补充计划', version: 3 })
    await expect(volunteerApi.apply({ capabilities: [], reason: '' })).rejects.toThrow()
    expect(apiClient.post).toHaveBeenCalledTimes(1)
  })
})
it('模拟真实申请、拒绝重提、并发版本冲突、通过后原会话角色生效', async () => {
  const client = axios.create({ adapter: createMockAdapter() })
  const login = async (username: string) => (await client.post('/auth/login', { username, password: 'MockPass123' })).data.accessToken
  const user = await login('demo_user')
  const admin = await login('demo_admin')
  const headers = (token: string) => ({ headers: { Authorization: 'Bearer ' + token } })
  const input = { capabilities: ['FEEDING'], reason: '每周三傍晚参与喂养' }
  const first = (await client.post('/volunteer-applications', input, headers(user))).data
  await expect(client.post('/volunteer-applications', input, headers(user))).rejects.toMatchObject({ response: { status: 409 } })
  await expect(client.get('/admin/volunteer-applications', headers(user))).rejects.toMatchObject({ response: { status: 403 } })
  await client.post(`/admin/volunteer-applications/${first.id}/review`, { decision: 'REJECT', reason: '请说明可参与时间', version: 0 }, headers(admin))
  expect((await client.get('/volunteer-applications/me', headers(user))).data[0].reviewReason).toBe('请说明可参与时间')
  const next = (await client.post('/volunteer-applications', input, headers(user))).data
  const queue = (await client.get('/admin/volunteer-applications', { ...headers(admin), params: { page: 0, size: 10 } })).data
  expect(queue.total).toBe(1)
  const review = { decision: 'APPROVE', reason: '核实通过', version: 0 }
  const concurrent = await Promise.allSettled([1, 2].map(() => client.post(`/admin/volunteer-applications/${next.id}/review`, review, headers(admin))))
  expect(concurrent.filter(x => x.status === 'fulfilled')).toHaveLength(1)
  expect((await client.get('/auth/me', headers(user))).data.roles).toContain('VOLUNTEER')
  expect((await client.get('/volunteer-applications/me', headers(user))).data[0].status).toBe('APPROVED')
})
