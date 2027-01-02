import { apiClient } from '@/api/client'
import { wireId } from '@/features/clues/api'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
export const urgencies = { LOW: '低', MEDIUM: '中', HIGH: '高', CRITICAL: '紧急' }
export const statuses: Record<string, string> = { PENDING_VERIFICATION: '待核实', VERIFIED: '待评估', ASSESSED: '待建事件', CONVERTED: '已建事件', REJECTED: '已拒绝', EXPIRED: '已失效', DUPLICATE: '重复线索', PENDING_ASSESSMENT: '待评估', PENDING_DISPATCH: '待分派', IN_PROGRESS: '执行中', WAITING_EXTERNAL: '等待外援', MEDICAL: '医疗处理中', RECOVERING: '康复观察', RESOLVED: '已解决', CANCELLED: '已取消', REOPENED: '已重开' }
export interface Assessment { urgency: keyof typeof urgencies; facts: string; measures: string }
export interface Clue { id: ApiId; areaId: ApiId; areaName: string; summary: string; status: string; version: number; reason?: string; mediaIds: ApiId[]; privateDetails?: { preciseLocation?: string; contact?: string }; assessment?: Assessment; caseId?: ApiId }
export interface RescueCase { id: ApiId; animalId: ApiId; urgency: keyof typeof urgencies; summary: string; status: string; version: number; assessment?: Assessment; sourceClue?: Clue }
export interface Submit { areaId: ApiId; summary: string; preciseLocation?: string; contact?: string; mediaIds: ApiId[] }
export const taskTypes = { FIELD_CHECK: '现场确认', TRANSPORT: '运输', MEDICAL: '就医', SUPPLY: '物资准备', FOSTER: '临时安置', FOLLOW_UP: '回访' }
export const taskCapabilities = { FEEDING: '喂养', TRANSPORT: '运输', MEDICAL_ASSIST: '医疗协助', FOSTER: '临时安置', FOLLOW_UP: '回访' }
export const taskStatuses: Record<string, string> = { WAITING: '待认领', CLAIMED: '已认领', IN_PROGRESS: '执行中', PAUSED: '已暂停', PENDING_REVIEW: '待验收', COMPLETED: '已完成', CANCELLED: '已取消' }
export interface TaskParticipation { id: ApiId; userId: ApiId; joinedAt: string; leftAt?: string | null; leaveReason?: string | null }
export interface RescueTask { id: ApiId; caseId: ApiId; taskType: keyof typeof taskTypes; requiredCapability: keyof typeof taskCapabilities; deadline: string; status: string; version: number; joined: boolean; participantCount: number; canJoin: boolean; canLeave: boolean; canAssign: boolean; canStart: boolean; canResume: boolean; canPause: boolean; canCancel: boolean; goal?: string; leaderId?: ApiId; participants?: TaskParticipation[]; privateDetails?: Clue['privateDetails']; history?: { version: number; action: string; status: string; reason?: string; createdAt: string }[] }
export interface TaskCreate { taskType: keyof typeof taskTypes; requiredCapability: keyof typeof taskCapabilities; deadline: string; goal?: string; leaderId?: ApiId; privateScope?: 'MANAGERS_ONLY' | 'ACTIVE_PARTICIPANTS' }
export function wireBody(input: object) {
  return JSON.stringify(input, (key, value) => ['areaId', 'animalId', 'leaderId', 'volunteerId'].includes(key) && value != null ? wireId(value) : key === 'mediaIds' ? value.map(wireId) : value)
}
export class RescueSubmissionKey {
  private body = ''; private key = ''
  for(input: Submit) { const body = wireBody(input); if (body !== this.body) { this.body = body; this.key = crypto.randomUUID() }; return this.key }
}
async function post(path: string, input: object, key?: string) {
  return (await apiClient.post(path, wireBody(input), { headers: { 'Content-Type': 'application/json', ...(key ? { 'Idempotency-Key': key } : {}) } })).data
}
export const rescueApi = {
  submit: (input: Submit, key: string): Promise<{ id: ApiId }> => post('/rescue-clues', input, key),
  clues: async (view: string, page = 0) => (await apiClient.get<Page<Clue>>('/rescue-clues', { params: { view, page, size: 10 } })).data,
  clue: async (id: ApiId) => (await apiClient.get<Clue>(`/rescue-clues/${id}`)).data,
  verify: (id: ApiId, decision: string, reason: string, version: number) => post(`/rescue-clues/${id}/verify`, { decision, reason, version }),
  assess: (id: ApiId, input: Assessment, version: number) => post(`/rescue-clues/${id}/assess`, { ...input, version }),
  convert: (id: ApiId, input: object, version: number): Promise<{ id: ApiId }> => post(`/rescue-clues/${id}/convert-to-case`, { ...input, version }),
  cases: async (page = 0, status = '') => (await apiClient.get<Page<RescueCase>>('/rescue-cases', { params: { page, size: 10, status: status || undefined } })).data,
  detail: async (id: ApiId) => (await apiClient.get<RescueCase>(`/rescue-cases/${id}`)).data,
  tasks: async (id: ApiId, page = 0, status = '', mine = false) => (await apiClient.get<Page<RescueTask> & { canManage: boolean }>(`/rescue-cases/${id}/tasks`, { params: { page, size: 10, status: status || undefined, mine } })).data,
  task: async (id: ApiId) => (await apiClient.get<RescueTask>(`/rescue-tasks/${id}`)).data,
  createTask: (id: ApiId, input: TaskCreate): Promise<{ id: ApiId }> => post(`/rescue-cases/${id}/tasks`, input),
  joinTask: async (id: ApiId) => (await apiClient.post(`/rescue-tasks/${id}/join`)).data,
  assignTask: (id: ApiId, volunteerId: ApiId, reason: string, version: number) => post(`/rescue-tasks/${id}/assign`, { volunteerId, reason, version }),
  transitionTask: (id: ApiId, action: 'start' | 'resume' | 'pause' | 'cancel', reason: string, version: number) =>
    post(`${action === 'cancel' ? '/admin' : ''}/rescue-tasks/${id}/${action}`, { reason, version }),
  leaveTask: (id: ApiId, reason: string, version: number) => post(`/rescue-tasks/${id}/leave`, { reason, version }),
}
