import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

const STORAGE_KEY = 'campus-animal.access-token'

export const useSessionStore = defineStore('session', () => {
  const accessToken = ref<string | null>(localStorage.getItem(STORAGE_KEY))
  const isAuthenticated = computed(() => Boolean(accessToken.value))

  function setAccessToken(token: string) {
    accessToken.value = token
    localStorage.setItem(STORAGE_KEY, token)
  }

  function clearSession() {
    accessToken.value = null
    localStorage.removeItem(STORAGE_KEY)
  }

  return { accessToken, isAuthenticated, setAccessToken, clearSession }
})
