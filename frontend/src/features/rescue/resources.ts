import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'

export const categories = { VEHICLE: '车辆', CAGE: '笼具', MEDICINE: '药品', EXPENSE: '费用说明', OTHER: '其他' }
export const resourceStatuses = { PENDING_REVIEW: '待审批', APPROVED: '已批准', REJECTED: '已拒绝', CLOSED: '已结算' }
export type ResourceAction = 'APPROVE' | 'REJECT' | 'USE' | 'RETURN' | 'CONSUME' | 'CLOSE'
export const resourceActions: Record<ResourceAction, string> = {
  APPROVE: '批准', REJECT: '拒绝', USE: '领用', RETURN: '归还', CONSUME: '登记耗用', CLOSE: '结算剩余额度',
}
export interface ResourceApplication { category: keyof typeof categories; quantity: number; purpose: string }
export interface ResourceEntry {
  id: ApiId
  applicantId: ApiId
  category: keyof typeof categories
  purpose: string
  status: keyof typeof resourceStatuses
  requestedQuantity: number
  approvedQuantity: number
  usedQuantity: number
  returnedQuantity: number
  consumedQuantity: number
  outstandingQuantity: number
  version: number
  canReview: boolean
  canApprove: boolean
  canUse: boolean
  canSettle: boolean
  history?: { version: number; actorId: ApiId; action: ResourceAction | 'APPLY'; quantity: number; reason: string; createdAt: string }[]
}
export interface ResourcePage extends Page<ResourceEntry> {
  canApply: boolean
  summary: { status: keyof typeof resourceStatuses; count: number }[]
}

export const resourceApi = {
  list: async (caseId: ApiId, page: number) =>
    (await apiClient.get<ResourcePage>(`/rescue-cases/${caseId}/resources`, { params: { page, size: 10 } })).data,
  detail: async (id: ApiId) => (await apiClient.get<ResourceEntry>(`/rescue-resources/${id}`)).data,
  apply: (caseId: ApiId, input: ResourceApplication, key: string) =>
    apiClient.post(`/rescue-cases/${caseId}/resources`, input, { headers: { 'Idempotency-Key': key } }),
  change(id: ApiId, action: ResourceAction, quantity: number, reason: string, version: number) {
    const base = `/rescue-resources/${id}`
    if (action === 'APPROVE' || action === 'REJECT') {
      return apiClient.post(base + '/review', { decision: action, quantity, reason, version })
    }
    if (action === 'CLOSE') return apiClient.post(base + '/close', { reason, version })
    return apiClient.post(base + '/usage', { action, quantity, reason, version })
  },
}
