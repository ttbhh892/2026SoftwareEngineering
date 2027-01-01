import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'

export const capabilities = [
  { code: 'FEEDING', name: '日常喂养', description: '补充食物与清水' },
  { code: 'TRANSPORT', name: '接送协助', description: '就医、救助与安置接送' },
  { code: 'MEDICAL_ASSIST', name: '医疗协助', description: '配合专业人员照护' },
  { code: 'FOSTER', name: '临时安置', description: '提供临时照护空间' },
  { code: 'FOLLOW_UP', name: '领养回访', description: '沟通并记录适应情况' },
] as const
export type Capability = typeof capabilities[number]['code']
export type ApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
export interface Application {
  id: ApiId; applicantId: ApiId; capabilities: Capability[]; reason: string
  status: ApplicationStatus; reviewReason: string | null; version: number
}
export interface ApplicationInput { capabilities: Capability[]; reason: string }
export interface PendingPage { items: Application[]; page: number; size: number; total: number }
export type Decision = 'APPROVE' | 'REJECT'
export const statusLabels: Record<ApplicationStatus, string> = { PENDING: '等待审核', APPROVED: '已通过', REJECTED: '未通过' }
export const capabilityName = (code: string) => capabilities.find(c => c.code === code)?.name ?? code
export function validateApplication(input: ApplicationInput) {
  if (!input.capabilities.length) return '请至少选择一项希望参与的志愿服务'
  if (input.capabilities.length > capabilities.length || new Set(input.capabilities).size !== input.capabilities.length ||
      input.capabilities.some(code => !capabilities.some(c => c.code === code))) return '所选志愿服务无效，请重新选择'
  if (!input.reason.trim() || input.reason.length > 1000) return '请填写 1 至 1000 字的申请说明'
  return ''
}
export const volunteerApi = {
  mine: async () => (await apiClient.get<Application[]>('/volunteer-applications/me')).data,
  apply: async (input: ApplicationInput) => {
    const error = validateApplication(input)
    if (error) throw new Error(error)
    return (await apiClient.post<{ id: ApiId; status: ApplicationStatus; version: number }>('/volunteer-applications',
      { capabilities: [...input.capabilities], reason: input.reason.trim() })).data
  },
  pending: async (page = 0, sort = 'createdAt,asc') =>
    (await apiClient.get<PendingPage>('/admin/volunteer-applications', { params: { page, size: 10, sort } })).data,
  review: async (application: Application, decision: Decision, reason: string) => {
    if (!reason.trim() || reason.length > 1000) throw new Error('请填写 1 至 1000 字的审核说明')
    return (await apiClient.post(`/admin/volunteer-applications/${application.id}/review`,
      { decision, reason: reason.trim(), version: application.version })).data
  },
}
