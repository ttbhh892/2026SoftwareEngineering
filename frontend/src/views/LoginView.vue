<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'

const username = ref('')
const password = ref('')
const route = useRoute()
const router = useRouter()
const session = useSessionStore()

async function submit() {
  // Bootstrap阶段使用临时令牌；成员A完成登录接口后替换为真实API调用。
  if (!username.value || !password.value) return
  session.setAccessToken('bootstrap-demo-token')
  await router.push((route.query.redirect as string | undefined) ?? '/workspace')
}
</script>

<template>
  <section class="panel narrow-panel">
    <h1>登录</h1>
    <p>Bootstrap阶段页面已可独立开发，真实认证将在成员A的Issue中接入。</p>
    <form @submit.prevent="submit">
      <label>
        用户名
        <input v-model.trim="username" autocomplete="username" required />
      </label>
      <label>
        密码
        <input v-model="password" type="password" autocomplete="current-password" required />
      </label>
      <button class="primary-action" type="submit">登录</button>
    </form>
  </section>
</template>
