import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
export type ReferenceType = 'ANIMAL' | 'RESCUE' | 'ADOPTION'
export interface ReferenceOption { type: ReferenceType; id: ApiId; animalId: ApiId; label: string }
export interface CommunityPost { id: ApiId; authorId: ApiId; animalId: ApiId | null; postType: string; content: string; topics: string[]; mediaIds: ApiId[]; referenceType: ReferenceType | null; referenceId: ApiId | null; visibility: string; status: 'VISIBLE' | 'DELETED'; version: number; createdAt: string; updatedAt: string }
export interface CommunityHistory { action: string; content: string; topics: string[]; mediaIds: ApiId[]; animalId: ApiId | null; referenceType: string | null; referenceId: ApiId | null; status: string; version: number; createdAt: string }
export interface CommunityCapabilities { publicText: boolean; communityImages: boolean; referenceTypes: ReferenceType[]; visibilities: string[]; adoptionDiary: boolean; maxContentLength: number; publishPerMinute: number }
export interface PostInput { content: string; topics: string[]; animalId: ApiId | ''; mediaIds?: ApiId[]; rescueEventId?: ApiId; adoptionRelationId?: ApiId }
export function postError(input: PostInput) {
  if (!input.content.trim() || input.content.length > 5000) return '请填写 1 至 5000 字的动态'
  if (!/^[1-9]\d*$/.test(String(input.animalId))) return '请选择关联动物'
  if (input.topics.length > 5 || input.topics.some(t => !t.trim() || t.length > 24)) return '最多添加 5 个话题，每个不超过 24 字'
  if ((input.mediaIds?.length || 0) > 9 || new Set(input.mediaIds?.map(String)).size !== (input.mediaIds?.length || 0)) return '最多添加 9 张不同图片'
  if (input.rescueEventId && input.adoptionRelationId) return '只能补充关联一个救助或领养记录'
  return ''
}
export function parseTopics(value: string) { return [...new Set(value.split(/[,，\n]/).map(s => s.trim()).filter(Boolean))] }
function normalized(input: PostInput) {
  return { content: input.content.trim(), topics: [...new Set(input.topics.map(t => t.trim()))], animalId: input.animalId, mediaIds: input.mediaIds || [], ...(input.rescueEventId ? { rescueEventId: input.rescueEventId } : {}), ...(input.adoptionRelationId ? { adoptionRelationId: input.adoptionRelationId } : {}) }
}
export class PostSubmission {
  private body = ''; private key = ''
  for(input: PostInput) {
    const body = JSON.stringify(normalized(input))
    if (body !== this.body) { this.body = body; this.key = crypto.randomUUID() }
    return this.key
  }
}
export const communityApi = {
  capabilities: async () => (await apiClient.get<CommunityCapabilities>('/community/posts/capabilities')).data,
  list: async (view = 'PUBLIC', page = 0, topic = '', sort = 'createdAt,desc', followedAnimals = false) => (await apiClient.get<Page<CommunityPost>>('/community/posts', { params: { view, page, size: 12, topic: topic.trim(), sort, followedAnimals } })).data,
  get: async (id: ApiId) => (await apiClient.get<CommunityPost>(`/community/posts/${id}`)).data,
  create: async (input: PostInput, key: string) => {
    const error = postError(input); if (error) throw new Error(error)
    return (await apiClient.post<{ id: ApiId }>('/community/posts', { ...normalized(input), postType: 'UPDATE', visibility: 'PUBLIC' }, { headers: { 'Idempotency-Key': key } })).data
  },
  edit: async (post: CommunityPost, input: PostInput) => {
    const error = postError(input); if (error) throw new Error(error)
    return (await apiClient.put(`/community/posts/${post.id}`, { ...normalized(input), clearExtraReference: !input.rescueEventId && !input.adoptionRelationId, version: post.version })).data
  },
  remove: async (post: CommunityPost) => (await apiClient.delete(`/community/posts/${post.id}`, { params: { version: post.version } })).data,
  history: async (id: ApiId, page = 0) => (await apiClient.get<Page<CommunityHistory>>(`/community/posts/${id}/history`, { params: { page, size: 10 } })).data,
  references: async (type: ReferenceType, q = '', page = 0) => (await apiClient.get<Page<ReferenceOption>>('/community/reference-options', { params: { type, q, page, size: 12 } })).data,
  follows: async (page = 0) => (await apiClient.get<Page<{ animalId: ApiId; createdAt: string }>>('/community/animal-follows', { params: { page, size: 12 } })).data,
  follow: async (id: ApiId) => (await apiClient.put(`/community/animal-follows/${id}`)).data,
  unfollow: async (id: ApiId) => (await apiClient.delete(`/community/animal-follows/${id}`)).data,
}
