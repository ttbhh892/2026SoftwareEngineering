export const mockEnabled = import.meta.env.DEV && import.meta.env.VITE_USE_MOCKS === 'true'

/** Preserve int64 lexemes before JavaScript rounds them. Never silently accept a rounded ID. */
export function parseResponse(raw: unknown) {
  if (typeof raw !== 'string' || !raw) return raw
  const parse = JSON.parse as (text: string, reviver: (key: string, value: unknown,
    context?: { source?: string }) => unknown) => unknown
  return parse(raw, (_key, value, context) => {
    if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
      if (context?.source && /^-?\d+$/.test(context.source)) return context.source
      throw new Error('浏览器无法安全读取长整数，请更新 Chrome/Edge 后重试')
    }
    return value
  })
}
