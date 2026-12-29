<script setup lang="ts">
import { describeError } from '@/api/errors'
import { mockEnabled } from '@/api/transport'
import { loginDestination } from '@/router/access'
import { ref, defineAsyncComponent } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'

const route = useRoute()
const username = ref(typeof route.query.username === 'string' ? route.query.username : '')
const password = ref('')
const MockLogin = import.meta.env.DEV && mockEnabled
  ? defineAsyncComponent(() => import('@/mocks/MockLogin.vue')) : undefined
function chooseMock(account: { username: string; password: string }) {
  username.value = account.username
  password.value = account.password
}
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
    await router.replace(loginDestination(route.query.redirect))
  } catch (e) {
    error.value = describeError(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="panel narrow-panel">
    <h1>登录</h1>
    <p role="status" v-if="route.query.registered === '1'">注册成功，请使用新账号登录。</p>
    <MockLogin v-if="mockEnabled" @select="chooseMock" />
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
      <button class="primary-action" type="submit" :disabled="busy">{{ busy ? '正在登录…' : '登录' }}</button>
    </form>
    <p class="auth-switch">还没有账号？<RouterLink to="/register">创建账号</RouterLink></p>
  </section>
</template>
