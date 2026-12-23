<script setup lang="ts">
import { RouterLink, RouterView } from 'vue-router'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
</script>

<template>
  <div class="app-shell">
    <header class="app-header">
      <RouterLink class="brand" to="/">校园流浪动物信息协作平台</RouterLink>
      <nav aria-label="主要导航">
        <RouterLink to="/">首页</RouterLink>
        <RouterLink v-if="!session.isAuthenticated" to="/login">登录</RouterLink>
        <button v-else type="button" class="link-button" @click="session.clearSession">退出</button>
      </nav>
    </header>
    <main class="page-container">
      <RouterView />
    </main>
  </div>
</template>
