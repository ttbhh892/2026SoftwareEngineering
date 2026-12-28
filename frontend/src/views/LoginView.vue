<script setup lang="ts">
import { describe } from '@/features/admin-users/accounts'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'

const username = ref('')
const password = ref('')
const route = useRoute()
const router = useRouter()
const session = useSessionStore()

const busy = ref(false)
const error = ref('')
async function submit() {
  if (!username.value || !password.value || busy.value) return
  busy.value = true
  error.value = ''
  try {
    await session.login(username.value, password.value)
    await router.replace(route.query.redirect === '/admin/users' ? '/admin/users' : '/workspace')
  } catch (e) {
    error.value = describe(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="panel narrow-panel">
    <h1>登录</h1>
    <p>使用平台账号登录工作台。</p>
    <form @submit.prevent="submit">
      <label>
        用户名
        <input v-model.trim="username" autocomplete="username" required />
      </label>
      <label>
        密码
        <input v-model="password" type="password" autocomplete="current-password" required />
      </label>
      <p v-if="error" role="alert">{{ error }}</p>
      <button class="primary-action" type="submit" :disabled="busy">登录</button>
    </form>
  </section>
</template>
