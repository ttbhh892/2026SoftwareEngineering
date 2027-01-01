<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import type { ApiId } from '@/api/auth'
import { mediaApi } from '@/features/media/api'
import { useSessionStore } from '@/stores/session'
const props = defineProps<{ id: ApiId; alt?: string }>()
const emit = defineEmits<{ ready: [ready: boolean] }>()
const session = useSessionStore()
const url = ref(''), failed = ref(false)
let sequence = 0
function release() { if (url.value) URL.revokeObjectURL(url.value); url.value = '' }
watch(() => [props.id, session.accessToken], async () => {
  const current = ++sequence; release(); failed.value = false; emit('ready', false)
  try {
    const data = await mediaApi.read(props.id)
    if (current === sequence) { url.value = URL.createObjectURL(data); emit('ready', true) }
  } catch { if (current === sequence) failed.value = true }
}, { immediate: true })
onBeforeUnmount(() => { sequence++; release() })
</script>
<template><div class="private-image"><img v-if="url" :src="url" :alt="alt || '线索照片'" /><span v-else role="status">{{ failed ? '图片暂不可查看' : '读取图片…' }}</span></div></template>
