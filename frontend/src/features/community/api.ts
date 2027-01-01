import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
export interface CommunityPost { id: ApiId; authorId: ApiId; postType: string; content: string; topics: string[]; mediaIds: ApiId[]; referenceType: string | null; referenceId: ApiId | null; visibility: string; status: 'VISIBLE' | 'DELETED'; version: number; createdAt: string; updatedAt: string }
export interface CommunityHistory { action: string; content: string; topics: string[]; status: string; version: number; createdAt: string }
export interface CommunityCapabilities { publicText: boolean; communityImages: boolean; referenceTypes: string[]; visibilities: string[]; adoptionDiary: boolean; maxContentLength: number; publishPerMinute: number }
export interface PostInput { content: string; topics: string[] }
export function postError(input: PostInput) {
  if (!input.content.trim() || input.content.length > 5000) return '请填写 1 至 5000 字的动态'
  if (input.topics.length > 5 || input.topics.some(t => !t.trim() || t.length > 24)) return '最多添加 5 个话题，每个不超过 24 字'
  return ''
}
export function parseTopics(value: string) { return [...new Set(value.split(/[,，\n]/).map(s => s.trim()).filter(Boolean))] }
export class PostSubmission {
  private body = ''; private key = ''
  for(input: PostInput) {
    const body = JSON.stringify({ content: input.content.trim(), topics: [...new Set(input.topics.map(t => t.trim()))] })
    if (body !== this.body) { this.body = body; this.key = crypto.randomUUID() }
    return this.key
  }
}
export const communityApi = {
  capabilities: async () => (await apiClient.get<CommunityCapabilities>('/community/posts/capabilities')).data,
  list: async (view = 'PUBLIC', page = 0, topic = '', sort = 'createdAt,desc') => (await apiClient.get<Page<CommunityPost>>('/community/posts', { params: { view, page, size: 12, topic: topic.trim(), sort } })).data,
  get: async (id: ApiId) => (await apiClient.get<CommunityPost>(`/community/posts/${id}`)).data,
  create: async (input: PostInput, key: string) => {
    const error = postError(input); if (error) throw new Error(error)
    return (await apiClient.post<{ id: ApiId }>('/community/posts', { postType: 'UPDATE', content: input.content.trim(), topics: [...new Set(input.topics.map(t => t.trim()))], mediaIds: [], visibility: 'PUBLIC' }, { headers: { 'Idempotency-Key': key } })).data
  },
  edit: async (post: CommunityPost, input: PostInput) => {
    const error = postError(input); if (error) throw new Error(error)
    return (await apiClient.put(`/community/posts/${post.id}`, { content: input.content.trim(), topics: input.topics, version: post.version })).data
  },
  remove: async (post: CommunityPost) => (await apiClient.delete(`/community/posts/${post.id}`, { params: { version: post.version } })).data,
  history: async (id: ApiId, page = 0) => (await apiClient.get<Page<CommunityHistory>>(`/community/posts/${id}/history`, { params: { page, size: 10 } })).data,
}
