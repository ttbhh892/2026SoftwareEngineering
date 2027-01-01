import { beforeEach, expect, it, vi } from 'vitest'
import { apiClient } from '@/api/client'
import { rescueApi, RescueSubmissionKey } from './api'
vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), get: vi.fn() } }))
beforeEach(() => vi.resetAllMocks())
it('相同提交复用幂等键，编辑后更换', () => {
  const keys = new RescueSubmissionKey(), input = { areaId: 1, summary: '需要救助', mediaIds: [2] }
  expect(keys.for(input)).toBe(keys.for({ ...input }))
  expect(keys.for(input)).not.toBe(keys.for({ ...input, summary: '更新现场情况' }))
})
it('保留大整数附件ID及幂等头', async () => {
  vi.mocked(apiClient.post).mockResolvedValue({ data: { id: 12 } })
  await rescueApi.submit({ areaId: '9007199254740993', summary: '现场情况', mediaIds: ['9007199254740995'] }, 'stable-rescue-key')
  const [, body, config] = vi.mocked(apiClient.post).mock.calls[0]!
  expect(body).toContain('"areaId":9007199254740993')
  expect(body).toContain('"mediaIds":[9007199254740995]')
  expect(config?.headers).toMatchObject({ 'Idempotency-Key': 'stable-rescue-key' })
})
it('冲突不自动重试或忽略版本', async () => {
  const error = { response: { status: 409 } }; vi.mocked(apiClient.post).mockRejectedValue(error)
  await expect(rescueApi.convert(1, { animalId: 2 }, 3)).rejects.toBe(error)
  expect(apiClient.post).toHaveBeenCalledTimes(1)
  expect(vi.mocked(apiClient.post).mock.calls[0]![1]).toContain('"version":3')
})
