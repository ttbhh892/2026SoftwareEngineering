<script setup lang="ts">
defineProps<{ loading?: boolean; error?: string; title?: string; description?: string }>()
defineEmits<{ retry: [] }>()
</script>
<template>
  <div class="empty-state" :aria-busy="loading">
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="error"><p role="alert">{{ error }}</p><button class="secondary-button" @click="$emit('retry')">重新加载</button></template>
    <template v-else><span class="empty-symbol" aria-hidden="true">☀</span><h2>{{ title || '暂时没有内容' }}</h2><p v-if="description" class="muted">{{ description }}</p><slot /></template>
  </div>
</template>
