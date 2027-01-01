<script setup lang="ts">
defineProps<{ page: number; size: number; total: number; disabled?: boolean }>()
defineEmits<{ change: [page: number] }>()
</script>
<template>
  <nav v-if="total" class="pagination" aria-label="分页"><span class="muted">共 {{ total }} 条 · 第 {{ page + 1 }} 页</span><div class="toolbar-actions"><button class="secondary-button" :disabled="disabled || !page" @click="$emit('change', page - 1)">上一页</button><button class="secondary-button" :disabled="disabled || (page + 1) * size >= total" @click="$emit('change', page + 1)">下一页</button></div></nav>
</template>
