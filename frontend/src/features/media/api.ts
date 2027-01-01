import { isAxiosError } from 'axios'
import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'
export const maxImageBytes = 10 * 1024 * 1024
export function imageError(file: Pick<File, 'size' | 'type' | 'name'>) {
  if (!file.size) return '图片不能为空'
  if (file.size > maxImageBytes) return '单张图片不能超过 10 MiB'
  if (!['image/jpeg', 'image/png'].includes(file.type) || !/\.(jpe?g|png)$/i.test(file.name)) return '请选择 JPG 或 PNG 图片'
  return ''
}
export const mediaApi = {
  upload: async (file: File, purpose: 'ANIMAL_CLUE' | 'RESCUE_CLUE' = 'ANIMAL_CLUE') => {
    const error = imageError(file); if (error) throw new Error(error)
    const body = new FormData(); body.append('file', file); body.append('purpose', purpose)
    return (await apiClient.post<{ id: ApiId; status: 'READY' }>('/media', body)).data
  },
  read: async (id: ApiId): Promise<Blob> => {
    try { return (await apiClient.get<Blob>(`/media/${id}`, { responseType: 'blob' })).data }
    catch (e) {
      if (isAxiosError(e) && e.response?.data instanceof Blob) {
        try { e.response.data = JSON.parse(await e.response.data.text()) } catch { /* Keep generic failure for non-JSON responses. */ }
      }
      throw e
    }
  },
}
