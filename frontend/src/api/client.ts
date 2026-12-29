import axios from 'axios'
import { useSessionStore } from '@/stores/session'
import { mockEnabled, parseResponse } from './transport'

export const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  timeout: 10_000,
  headers: { Accept: 'application/json' },
  transformResponse: [parseResponse],
})

// The adapter intercepts the same API entry point; unknown mock routes never reach a real server.
if (import.meta.env.DEV && mockEnabled) {
  const ready = import('@/mocks/adapter').then(({ createMockAdapter }) => createMockAdapter())
  apiClient.defaults.adapter = async config => (await ready)(config)
}

apiClient.interceptors.request.use((config) => {
  const session = useSessionStore()
  if (session.accessToken) {
    if (!mockEnabled && session.accessToken.startsWith('mock.')) {
      session.clearSession()
      throw new Error('模拟会话不能用于真实接口，请重新登录')
    }
    config.headers.Authorization = `Bearer ${session.accessToken}`
  }
  config.headers['X-Request-Id'] = crypto.randomUUID()
  return config
})

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const session = useSessionStore()
    if (error.response?.status === 401 && session.accessToken &&
        error.config?.headers?.Authorization === `Bearer ${session.accessToken}`) {
      session.clearSession()
    }
    return Promise.reject(error)
  },
)
