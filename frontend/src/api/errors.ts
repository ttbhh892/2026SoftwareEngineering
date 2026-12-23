export interface ApiErrorPayload {
  code: string
  message: string
  requestId: string
  details?: Array<{ field?: string; reason?: string }>
}

export function errorMessage(payload: Partial<ApiErrorPayload> | undefined): string {
  if (!payload) return '请求失败，请稍后重试'
  if (payload.code === 'STATE_CONFLICT') return '数据已被其他人修改，请刷新后重试'
  if (payload.code === 'FORBIDDEN') return '当前账号没有执行此操作的权限'
  return payload.message?.trim() || '请求失败，请稍后重试'
}
