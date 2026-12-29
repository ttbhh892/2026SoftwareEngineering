<script setup lang="ts">
import { watch, ref } from 'vue'
import { RouterLink, RouterView, useRouter } from 'vue-router'
import { mockEnabled } from '@/api/transport'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const router = useRouter()
const notice = ref('')
watch(() => session.isAuthenticated, (loggedIn) => {
  if (loggedIn) notice.value = ''
  else if (router.currentRoute.value.meta.requiresAuth) router.replace({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
})
async function logout() {
  try { await session.logout() }
  catch { notice.value = '本机已退出，未能确认服务器会话状态。' }
}
</script>

<template>
  <div class="app-shell">
    <header class="app-header">
      <RouterLink class="brand" to="/">校园流浪动物信息协作平台</RouterLink>
      <nav aria-label="主要导航">
        <RouterLink to="/">首页</RouterLink>
        <RouterLink v-if="session.isAuthenticated" to="/workspace">工作台</RouterLink>
        <RouterLink v-if="session.isAdmin" to="/admin/users">账号管理</RouterLink>
        <RouterLink v-if="!session.isAuthenticated" to="/login">登录</RouterLink>
        <RouterLink v-if="!session.isAuthenticated" to="/register">注册</RouterLink>
        <button v-if="session.isAuthenticated" type="button" class="link-button" @click="logout">退出</button>
      </nav>
    </header>
    <main class="page-container">
      <p v-if="mockEnabled" class="mock-banner" role="status">开发模拟模式</p>
      <p v-if="notice" role="alert">{{ notice }}</p>
      <RouterView />
    </main>
  </div>
</template>
