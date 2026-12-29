import axios from 'axios'
import { useSessionStore } from '@/stores/session'

export const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  timeout: 10_000,
  headers: { Accept: 'application/json' },
})

apiClient.interceptors.request.use((config) => {
  const session = useSessionStore()
  if (session.accessToken) {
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
