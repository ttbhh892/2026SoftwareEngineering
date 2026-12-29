import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { apiClient } from '@/api/client'

const key = 'campus-animal.access-token'

export const useSessionStore = defineStore('session', () => {
  const accessToken = ref<string | null>(sessionStorage.getItem(key))
  const userId = ref<number>()
  const roles = ref<string[]>([])
  const isAuthenticated = computed(() => Boolean(accessToken.value))
  const isAdmin = computed(() => roles.value.includes('ADMIN'))

  async function identify() {
    const token = accessToken.value
    const { data } = await apiClient.get<{ userId: number; roles: string[] }>('/auth/me')
    if (token === accessToken.value) {
      userId.value = data.userId
      roles.value = data.roles
    }
  }

  async function login(username: string, password: string) {
    const { data } = await apiClient.post<{ accessToken: string }>('/auth/login', { username, password })
    accessToken.value = data.accessToken
    sessionStorage.setItem(key, data.accessToken)
    try {
      await identify()
    } catch (error) {
      clearSession()
      throw error
    }
  }

  function clearSession() {
    accessToken.value = null
    userId.value = undefined
    roles.value = []
    sessionStorage.removeItem(key)
  }

  async function logout() {
    try {
      await apiClient.post('/auth/logout')
    } finally {
      clearSession()
    }
  }

  return { accessToken, userId, isAdmin, isAuthenticated, login, identify, logout, clearSession }
})
