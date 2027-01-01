<script setup lang="ts">
import { ref } from 'vue'
import type { ApiId } from '@/api/auth'
import { apiClient } from '@/api/client'
import { imageError } from '@/features/media/api'
import { describeError } from '@/api/errors'
import PrivateImage from '@/components/PrivateImage.vue'
const props = defineProps<{ modelValue: ApiId[]; disabled?: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: ApiId[]]; busy: [value: boolean] }>()
const busy = ref(false), error = ref('')
async function choose(event: Event) {
  const control = event.target as HTMLInputElement, files = [...control.files || []]; control.value = ''; error.value = ''
  if (!files.length || busy.value || props.disabled) return
  if (files.length + props.modelValue.length > 9) { error.value = '最多添加 9 张图片'; return }
  for (const file of files) { const invalid = imageError(file); if (invalid) { error.value = invalid; return } }
  busy.value = true; emit('busy', true); const ids = [...props.modelValue]
  try {
    for (const file of files) {
      const body = new FormData(); body.append('file', file); body.append('purpose', 'COMMUNITY_POST')
      const result = (await apiClient.post<{ id: ApiId; status: string }>('/media', body)).data
      if (result.status !== 'READY') throw new Error('图片尚未完成安全处理')
      ids.push(result.id); emit('update:modelValue', [...ids])
    }
  } catch (e) { error.value = describeError(e) }
  finally { busy.value = false; emit('busy', false) }
}
</script>
<template><div class="media-uploader"><label class="upload-zone"><strong>{{ busy ? '正在上传…' : '添加照片' }}</strong><span class="muted">JPG / PNG，每张不超过 10 MiB，最多 9 张</span><input type="file" accept="image/jpeg,image/png" multiple aria-label="上传社区图片" :disabled="disabled || busy || modelValue.length >= 9" @change="choose" /></label><p v-if="error" role="alert">{{ error }}</p><ul v-if="modelValue.length" class="image-grid"><li v-for="id in modelValue" :key="String(id)"><PrivateImage :id="id" alt="社区动态照片" /><button class="remove-image" type="button" :disabled="disabled || busy" :aria-label="`移除图片 ${id}`" @click="emit('update:modelValue', modelValue.filter(x => String(x) !== String(id)))">×</button></li></ul></div></template>
