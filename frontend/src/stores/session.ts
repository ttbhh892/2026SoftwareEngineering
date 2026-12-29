import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi, type Role } from '@/api/auth'
import { mockEnabled } from '@/api/transport'

const key = mockEnabled ? 'campus-animal.mock-access-token' : 'campus-animal.access-token'

export const useSessionStore = defineStore('session', () => {
  const accessToken = ref<string | null>(sessionStorage.getItem(key))
  const userId = ref<string>()
  const roles = ref<Role[]>([])
  const isAuthenticated = computed(() => Boolean(accessToken.value))
  const isAdmin = computed(() => roles.value.includes('ADMIN'))

  async function identify() {
    const token = accessToken.value
    const data = await authApi.identity()
    if (token === accessToken.value) {
      userId.value = String(data.userId)
      roles.value = data.roles
    }
  }

  async function login(username: string, password: string) {
    const data = await authApi.login(username, password)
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
      await authApi.logout()
    } finally {
      clearSession()
    }
  }

  return { accessToken, userId, roles, isAdmin, isAuthenticated, login, identify, logout, clearSession }
})
