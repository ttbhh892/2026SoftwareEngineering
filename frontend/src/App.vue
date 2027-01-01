<script setup lang="ts">
import { computed, watch, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import { mockEnabled } from '@/api/transport'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()
const isWorkspace = computed(() => Boolean(route.meta.requiresAuth))
const roleLabel = computed(() => session.isAdmin ? '管理员' : session.roles.includes('VOLUNTEER') ? '志愿者' : '校园成员')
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
  <div class="app-shell" :class="{ 'workspace-shell': isWorkspace }">
    <header class="app-header">
      <RouterLink class="brand" to="/"><span class="brand-sun" aria-hidden="true">☀</span><span>校园流浪动物信息协作平台</span></RouterLink>
      <nav aria-label="主要导航">
        <RouterLink to="/">首页</RouterLink>
        <RouterLink to="/animals">动物档案</RouterLink>
        <RouterLink to="/community">校园社区</RouterLink>
        <RouterLink to="/rescue/cases">救助进展</RouterLink>
        <RouterLink v-if="!session.isAuthenticated" to="/login">登录</RouterLink>
        <RouterLink v-if="!session.isAuthenticated" to="/register">注册</RouterLink>
        <RouterLink v-if="session.isAuthenticated && !isWorkspace" to="/workspace">工作台</RouterLink>
        <span v-if="session.isAuthenticated" class="profile-label"><span class="profile-dot" aria-hidden="true">{{ session.isAdmin ? '管' : '我' }}</span>{{ roleLabel }}</span>
        <button v-if="session.isAuthenticated" type="button" class="link-button" @click="logout">退出</button>
      </nav>
    </header>
    <div class="workspace-shell-body">
      <aside v-if="isWorkspace" class="workspace-sidebar" aria-label="工作空间导航">
        <p class="nav-group-title">我的空间</p>
        <nav class="side-menu community-menu" aria-label="社区功能"><RouterLink to="/community/mine"><span aria-hidden="true">☀</span>我的动态</RouterLink></nav>
        <nav class="side-menu" aria-label="个人功能"><RouterLink to="/workspace"><span aria-hidden="true">▦</span>工作台</RouterLink><RouterLink to="/clues"><span aria-hidden="true">⌕</span>我的线索</RouterLink><RouterLink to="/clues/new"><span aria-hidden="true">＋</span>提供线索</RouterLink><RouterLink to="/volunteer/apply"><span aria-hidden="true">♡</span>志愿者申请</RouterLink></nav>
        <template v-if="session.isAdmin || session.roles.includes('VOLUNTEER')"><p class="nav-group-title">协作管理</p><nav class="side-menu" aria-label="管理功能"><RouterLink to="/reviews/clues"><span aria-hidden="true">⌕</span>线索核实</RouterLink><template v-if="session.isAdmin"><RouterLink to="/admin/clues"><span aria-hidden="true">✓</span>最终批准</RouterLink><RouterLink to="/admin/volunteer-applications"><span aria-hidden="true">♡</span>资格审核</RouterLink><RouterLink to="/admin/users"><span aria-hidden="true">◎</span>账号管理</RouterLink></template></nav></template>
      </aside>
      <main class="page-container">
      <p v-if="mockEnabled" class="dev-banner" role="status">开发模拟模式 · 数据刷新后重置</p>
      <p v-if="notice" role="alert">{{ notice }}</p>
      <RouterView />
      </main>
    </div>
    <footer v-if="!isWorkspace" class="site-footer"><span>校园流浪动物信息协作平台</span><span>尊重生命 · 理性救助</span></footer>
  </div>
</template>
