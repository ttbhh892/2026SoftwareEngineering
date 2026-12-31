import { describe, it, expect, vi, beforeEach } from 'vitest'
import { apiClient } from '@/api/client'
import { describeError } from '@/api/errors'
import { imageError, mediaApi, maxImageBytes } from './api'
vi.mock('@/api/client', () => ({ apiClient: { post: vi.fn(), get: vi.fn() } }))
beforeEach(() => vi.resetAllMocks())
describe('受控图片接口', () => {
  it('拒绝不支持、超大及空图片', () => {
    expect(imageError({ name: 'file.svg', type: 'image/svg+xml', size: 100 })).toContain('JPG')
    expect(imageError({ name: 'file.png', type: 'image/png', size: maxImageBytes + 1 })).toContain('10 MiB')
    expect(imageError({ name: 'file.png', type: 'image/png', size: 0 })).toContain('为空')
  })
  it('使用multipart并指定线索用途，不手动覆盖boundary', async () => {
    vi.mocked(apiClient.post).mockResolvedValue({ data: { id: 2, status: 'READY' } })
    const file = new File(['test'], 'photo.png', { type: 'image/png' })
    await mediaApi.upload(file)
    const [path, body, config] = vi.mocked(apiClient.post).mock.calls[0]!
    expect(path).toBe('/media'); expect(body).toBeInstanceOf(FormData)
    expect((body as FormData).get('purpose')).toBe('ANIMAL_CLUE')
    expect(config).toBeUndefined()
  })
  it('二进制读取失败时保留后端JSON错误和请求编号', async () => {
    const error = Object.assign(new Error('HTTP404'), { isAxiosError: true, response: { status: 404, data: new Blob([JSON.stringify({ code: 'NOT_FOUND', message: '资源不存在', requestId: 'media-test-request' })], { type: 'application/json' }) } })
    vi.mocked(apiClient.get).mockRejectedValue(error)
    try { await mediaApi.read(2); throw new Error('expected 404') }
    catch (e) { expect(describeError(e)).toContain('media-test-request'); expect(describeError(e)).toContain('资源不存在') }
  })
})
