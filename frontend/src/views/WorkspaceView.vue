<script setup lang="ts">
import { useSessionStore } from '@/stores/session'
const session = useSessionStore()
</script>

<template>
  <section class="panel">
    <p class="eyebrow">校园流浪动物信息协作平台</p>
    <h1>项目工作台</h1>
    <RouterLink v-if="session.isAdmin" class="primary-action" to="/admin/users">账号管理</RouterLink>
    <p v-else>已登录。账号管理仅对管理员开放。</p>
  </section>
</template>
