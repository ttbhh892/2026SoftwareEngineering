import { beforeEach, describe, expect, it, vi } from 'vitest'
import { apiClient } from '@/api/client'
import { communityApi, parseTopics, postError, PostSubmission, type CommunityPost } from './api'
vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), put: vi.fn(), delete: vi.fn(), get: vi.fn() } }))
beforeEach(() => vi.resetAllMocks())
describe('社区发布与本人管理契约', () => {
  it('拒绝空白或超长正文及超量话题', () => {
    expect(postError({ content: ' ', topics: [], animalId: '1' })).toContain('5000')
    expect(postError({ content: 'a'.repeat(5001), topics: [], animalId: '1' })).toContain('5000')
    expect(postError({ content: '日常', topics: Array(6).fill('猫咪'), animalId: '1' })).toContain('5')
    expect(parseTopics('校园日常，猫咪,校园日常')).toEqual(['校园日常', '猫咪'])
  })
  it('动物必填且附件/关联变化改变幂等摘要', () => {
    expect(postError({ content: '日常', topics: [], animalId: '' })).toContain('关联动物')
    const keys = new PostSubmission(), input = { content: '日常', topics: [], animalId: '1', mediaIds: ['1'] }
    const first = keys.for(input)
    expect(keys.for({ ...input, mediaIds: ['2'] })).not.toBe(first)
    expect(keys.for({ ...input, animalId: '2' })).not.toBe(first)
  })
  it('响应丢失重试复用幂等键，编辑后使用新键', () => {
    const keys = new PostSubmission(), input = { content: '日常', topics: ['猫咪'], animalId: '1' }
    const first = keys.for(input)
    expect(keys.for(input)).toBe(first)
    expect(keys.for({ ...input, content: '新日常' })).not.toBe(first)
  })
  it('PUBLIC动态必须关联动物，不伪造附件/领养关系/角色', async () => {
    vi.mocked(apiClient.post).mockResolvedValue({ data: { id: 1 } })
    await communityApi.create({ content: ' 日常 ', topics: ['猫咪'], animalId: '1' }, 'same-key')
    expect(apiClient.post).toHaveBeenCalledWith('/community/posts', { postType: 'UPDATE', content: '日常', topics: ['猫咪'], animalId: '1', mediaIds: [], visibility: 'PUBLIC' }, { headers: { 'Idempotency-Key': 'same-key' } })
  })
  it('修改删除携带选中版本，409只提交一次', async () => {
    const post = { id: '9007199254740993', version: 3 } as CommunityPost
    vi.mocked(apiClient.put).mockRejectedValue({ response: { status: 409 } })
    await expect(communityApi.edit(post, { content: '修改', topics: [], animalId: '1' })).rejects.toMatchObject({ response: { status: 409 } })
    expect(apiClient.put).toHaveBeenCalledTimes(1)
    expect(apiClient.put).toHaveBeenCalledWith('/community/posts/9007199254740993', { content: '修改', topics: [], animalId: '1', mediaIds: [], clearExtraReference: true, version: 3 })
    vi.mocked(apiClient.delete).mockResolvedValue({ data: {} })
    await communityApi.remove(post)
    expect(apiClient.delete).toHaveBeenCalledWith('/community/posts/9007199254740993', { params: { version: 3 } })
  })
})
