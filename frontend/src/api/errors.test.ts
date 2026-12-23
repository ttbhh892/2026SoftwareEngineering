import { describe, expect, it } from 'vitest'
import { errorMessage } from './errors'

describe('errorMessage', () => {
  it('explains optimistic-lock conflicts', () => {
    expect(errorMessage({ code: 'STATE_CONFLICT' })).toContain('刷新')
  })

  it('falls back when the response has no payload', () => {
    expect(errorMessage(undefined)).toBe('请求失败，请稍后重试')
  })
})
