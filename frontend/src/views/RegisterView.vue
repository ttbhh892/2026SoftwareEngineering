<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { authApi, registrationErrors } from '@/api/auth'
import { describeError } from '@/api/errors'
const form = reactive({ username: '', nickname: '', password: '' })
const confirmation = ref('')
const errors = ref<Record<string, string>>({})
const error = ref('')
const busy = ref(false)
const submitted = ref(false)
watch([() => form.username, () => form.nickname, () => form.password, confirmation], () => {
  if (submitted.value) errors.value = registrationErrors(form, confirmation.value)
})
const router = useRouter()
async function submit() {
  if (busy.value) return
  error.value = ''
  submitted.value = true
  errors.value = registrationErrors(form, confirmation.value)
  if (Object.keys(errors.value).length) return
  busy.value = true
  try {
    await authApi.register({ ...form })
    await router.replace({ name: 'login', query: { registered: '1', username: form.username } })
  } catch (e) { error.value = describeError(e) }
  finally { busy.value = false }
}
</script>
<template>
  <section class="panel narrow-panel">
    <h1>创建账号</h1>
    <form @submit.prevent="submit" novalidate>
      <label>用户名<input v-model="form.username" autocomplete="username" :aria-invalid="!!errors.username" aria-describedby="username-error" />
        <small id="username-error" role="alert" v-if="errors.username">{{ errors.username }}</small></label>
      <label>昵称<input v-model="form.nickname" autocomplete="nickname" :aria-invalid="!!errors.nickname" />
        <small role="alert" v-if="errors.nickname">{{ errors.nickname }}</small></label>
      <label>密码<input v-model="form.password" type="password" autocomplete="new-password" :aria-invalid="!!errors.password" />
        <small>至少 8 个字符，最多 72 个 UTF-8 字节。</small>
        <small role="alert" v-if="errors.password">{{ errors.password }}</small></label>
      <label>确认密码<input v-model="confirmation" type="password" autocomplete="new-password" :aria-invalid="!!errors.confirmation" />
        <small role="alert" v-if="errors.confirmation">{{ errors.confirmation }}</small></label>
      <p v-if="error" role="alert">{{ error }}</p>
      <button class="primary-action" :disabled="busy">{{ busy ? '正在创建…' : '注册' }}</button>
    </form>
    <p class="auth-switch">已有账号？<RouterLink to="/login">前往登录</RouterLink></p>
  </section>
</template>
