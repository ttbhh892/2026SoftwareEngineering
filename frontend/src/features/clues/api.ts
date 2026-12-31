import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'
import type { Page, Species } from '@/features/animals/api'
export const clueStatuses = { PENDING_VERIFICATION: '待核实', VERIFYING: '核实中', PENDING_SUPPLEMENT: '待补充', PENDING_APPROVAL: '待管理员批准', LINKED: '已关联档案', CREATED_ANIMAL: '已建立档案', REJECTED: '已拒绝', EXPIRED: '已失效' }
export type ClueStatus = keyof typeof clueStatuses
export const reviewDecisions = { RECOMMEND_CREATE_ANIMAL: '建议新建档案', RECOMMEND_LINK_ANIMAL: '建议关联已有档案', REQUEST_MORE_INFO: '要求补充信息', REJECT: '拒绝线索', MARK_EXPIRED: '标记失效' }
export type ReviewDecision = keyof typeof reviewDecisions
export type ApprovalDecision = 'APPROVE_CREATE_ANIMAL' | 'APPROVE_LINK_ANIMAL' | 'RETURN_FOR_REVIEW'
export interface Clue { id: ApiId; areaId: ApiId; animalId: ApiId | null; appearance: string; foundAt: string; mediaIds: ApiId[]; status: ClueStatus; version: number; recommendation: ReviewDecision | null; targetAnimalId: ApiId | null; note: string | null }
export interface ClueInput { areaId: ApiId; appearance: string; foundAt: string; mediaIds: ApiId[] }
export interface ReviewInput { decision: ReviewDecision; targetAnimalId?: ApiId; note?: string; version: number }
export interface ApprovalInput { decision: ApprovalDecision; targetAnimalId?: ApiId; reason?: string; version: number; species?: Species; displayName?: string }

// Keep int64 IDs numeric on the wire without passing them through a rounded Number.
export function wireId(id: ApiId): number | object {
  if (typeof id === 'number' && !Number.isSafeInteger(id)) throw new Error('资源编号已超出安全范围，请重新加载后重试')
  const value = String(id)
  if (!/^[1-9]\d*$/.test(value) || BigInt(value) > 9223372036854775807n) throw new Error('资源编号无效')
  if (BigInt(value) <= BigInt(Number.MAX_SAFE_INTEGER)) return Number(value)
  const raw = (JSON as unknown as { rawJSON?: (value: string) => object }).rawJSON
  if (!raw) throw new Error('请更新 Chrome 或 Edge 后重试，以安全提交资源编号')
  return raw(value)
}
function bodyWithIds(input: object) {
  return JSON.stringify(input, (key, value) => ['areaId', 'targetAnimalId'].includes(key) && value != null
    ? wireId(value) : key === 'mediaIds' ? value.map(wireId) : value)
}
export class SubmissionKey {
  private fingerprint = ''
  private key = ''
  for(input: ClueInput): string {
    const next = JSON.stringify({ areaId: String(input.areaId), appearance: input.appearance.trim(), foundAt: input.foundAt, mediaIds: input.mediaIds.map(String) })
    if (next !== this.fingerprint) { this.fingerprint = next; this.key = crypto.randomUUID() }
    return this.key
  }
  clear() { this.fingerprint = ''; this.key = '' }
}
export function clueError(input: ClueInput): string {
  if (!/^[1-9]\d*$/.test(String(input.areaId))) return '请选择发现区域'
  if (!input.appearance.trim() || input.appearance.trim().length > 1000) return '请填写 1 至 1000 字的外观描述'
  if (!input.foundAt || !Number.isFinite(Date.parse(input.foundAt)) || Date.parse(input.foundAt) > Date.now()) return '发现时间不能晚于当前时间'
  if (input.mediaIds.length > 9 || new Set(input.mediaIds.map(String)).size !== input.mediaIds.length) return '最多上传 9 张不同的图片'
  return ''
}
export const clueApi = {
  list: async (view = 'MINE', page = 0, status = '', sort = 'createdAt,desc') =>
    (await apiClient.get<Page<Clue>>('/animal-clues', { params: { view, page, size: 10, sort, status: status || undefined } })).data,
  detail: async (id: ApiId) => (await apiClient.get<Clue>(`/animal-clues/${id}`)).data,
  create: async (input: ClueInput, key: string) => {
    const error = clueError(input); if (error) throw new Error(error)
    return (await apiClient.post<{ id: ApiId }>('/animal-clues', bodyWithIds({ ...input, appearance: input.appearance.trim() }), {
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
    })).data
  },
  review: async (id: ApiId, input: ReviewInput) => (await apiClient.post(`/animal-clues/${id}/review`, bodyWithIds(input), { headers: { 'Content-Type': 'application/json' } })).data,
  approve: async (id: ApiId, input: ApprovalInput) => (await apiClient.post(`/admin/animal-clues/${id}/approve`, bodyWithIds(input), { headers: { 'Content-Type': 'application/json' } })).data,
}
export function formatTime(value: string) { return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value)) }
