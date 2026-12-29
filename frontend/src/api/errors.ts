export interface ApiErrorPayload {
  code: string
  message: string
  requestId: string
  details?: Array<{ field?: string; reason?: string }>
}

export function errorMessage(payload: Partial<ApiErrorPayload> | undefined, status?: number): string {
  if (!payload) return '请求失败，请稍后重试'
  if (payload.code === 'STATE_CONFLICT') return '数据已被其他人修改，请刷新后重试'
  if (payload.code === 'FORBIDDEN') return '当前账号没有执行此操作的权限'
  return payload.message?.trim() || ({ 401: '会话失效，请重新登录', 403: '当前账号没有执行此操作的权限',
    409: '数据冲突，请检查后重试', 422: '提交内容不符合要求，请检查表单', 429: '操作过于频繁，请稍后重试' } as Record<number, string>)[status ?? 0] || '请求失败，请稍后重试'
}

import { isAxiosError } from 'axios'
export function describeError(error: unknown): string {
  if (!isAxiosError(error)) return error instanceof Error ? error.message : '请求失败，请重试'
  const payload = error.response?.data as Partial<ApiErrorPayload> | undefined
  const message = errorMessage(payload ?? {}, error.response?.status)
  const fields = payload?.details?.filter(x => x.reason).map(x => `${x.field || '表单'}：${x.reason}`).join('；')
  const requestId = payload?.requestId || error.response?.headers?.['x-request-id']
  return [message, fields, requestId ? `请求编号：${requestId}` : ''].filter(Boolean).join('；')
}
