import { beforeEach, describe, expect, it, vi } from 'vitest'
import { apiClient } from '@/api/client'
import { clueApi, clueError, SubmissionKey, wireId, type ClueInput } from './api'
vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), get: vi.fn() } }))
const valid: ClueInput = { areaId: '9007199254740993', appearance: '白色短毛猫，左耳有缺口', foundAt: '2026-01-01T12:00:00Z', mediaIds: ['9007199254740995'] }
beforeEach(() => vi.resetAllMocks())
describe('线索写入边界', () => {
  it('响应丢失后的相同提交使用同一幂等键，编辑后使用新键', () => {
    const keys = new SubmissionKey(), first = keys.for(valid)
    expect(keys.for({ ...valid, mediaIds: [...valid.mediaIds] })).toBe(first)
    expect(keys.for({ ...valid, appearance: '新的外观描述' })).not.toBe(first)
    keys.clear(); expect(keys.for(valid)).not.toBe(first)
  })
  it('发送十进制原始int64和幂等头，不将ID舍入或改成字符串', async () => {
    vi.mocked(apiClient.post).mockResolvedValue({ data: { id: '9007199254740999' } })
    await clueApi.create(valid, 'retry-stable-key')
    const [path, body, config] = vi.mocked(apiClient.post).mock.calls[0]!
    expect(path).toBe('/animal-clues')
    expect(body).toContain('"areaId":9007199254740993')
    expect(body).toContain('"mediaIds":[9007199254740995]')
    expect(config?.headers).toMatchObject({ 'Idempotency-Key': 'retry-stable-key' })
  })
  it('拒绝未来时间、空描述、缺失区域及重复附件', () => {
    expect(clueError({ ...valid, foundAt: new Date(Date.now() + 60000).toISOString() })).toContain('时间')
    expect(clueError({ ...valid, appearance: ' ' })).toContain('描述')
    expect(clueError({ ...valid, areaId: '' })).toContain('区域')
    expect(clueError({ ...valid, mediaIds: [7, '7'] })).toContain('不同')
  })
  it('拒绝已经舍入的数字及超出后端long范围的ID', () => {
    expect(() => wireId(9007199254740993)).toThrow('安全范围')
    expect(() => wireId('9223372036854775808')).toThrow('无效')
    expect(() => wireId('1e9')).toThrow('无效')
  })
  it('核实和批准携带原版本与精确关联目标，冲突不重放', async () => {
    const conflict = { response: { status: 409 } }
    vi.mocked(apiClient.post).mockRejectedValue(conflict)
    await expect(clueApi.review('9007199254740993', { decision: 'RECOMMEND_LINK_ANIMAL', targetAnimalId: '9007199254740995', version: 3 })).rejects.toBe(conflict)
    expect(apiClient.post).toHaveBeenCalledTimes(1)
    expect(vi.mocked(apiClient.post).mock.calls[0]![1]).toContain('"targetAnimalId":9007199254740995')
    expect(vi.mocked(apiClient.post).mock.calls[0]![1]).toContain('"version":3')
  })
})
