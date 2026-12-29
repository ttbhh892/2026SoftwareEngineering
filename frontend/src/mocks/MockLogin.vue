<script setup lang="ts">
const emit = defineEmits<{ select: [account: { username: string; password: string }] }>()
function select(event: Event) {
  const username = (event.target as HTMLSelectElement).value
  if (username) emit('select', { username, password: 'MockPass123' })
}
</script>
<template>
  <div class="mock-notice">
    <label>选择模拟身份<select aria-label="选择模拟身份" @change="select">
      <option value="">请选择</option><option value="demo_user">普通用户</option>
      <option value="demo_volunteer">志愿者</option><option value="demo_admin">管理员</option>
      <option value="demo_moderator">内容审核员</option>
    </select></label>
  </div>
</template>
