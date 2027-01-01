<script setup lang="ts">
import { ref } from 'vue'
import type { ApiId } from '@/api/auth'
import { mediaApi, imageError } from '@/features/media/api'
import { describeError } from '@/api/errors'
import PrivateImage from './PrivateImage.vue'
const props = withDefaults(defineProps<{ modelValue: ApiId[]; disabled?: boolean; limit?: number; purpose?: 'ANIMAL_CLUE' | 'RESCUE_CLUE' }>(), { limit: 9, purpose: 'ANIMAL_CLUE' })
const emit = defineEmits<{ 'update:modelValue': [ids: ApiId[]]; busy: [busy: boolean] }>()
const busy = ref(false), error = ref(''), progress = ref('')
async function choose(event: Event) {
  const control = event.target as HTMLInputElement
  const files = [...control.files || []]; control.value = ''
  error.value = ''
  if (!files.length || busy.value || props.disabled) return
  if (files.length + props.modelValue.length > props.limit) { error.value = `最多上传 ${props.limit} 张图片`; return }
  for (const file of files) { const invalid = imageError(file); if (invalid) { error.value = `${file.name}：${invalid}`; return } }
  busy.value = true; emit('busy', true)
  const ids = [...props.modelValue]
  try {
    for (const [index, file] of files.entries()) {
      progress.value = `正在上传 ${index + 1} / ${files.length}`
      const result = await mediaApi.upload(file, props.purpose); ids.push(result.id); emit('update:modelValue', [...ids])
    }
  } catch (e) { error.value = describeError(e) }
  finally { busy.value = false; emit('busy', false); progress.value = '' }
}
</script>
<template>
  <div class="media-uploader" :aria-busy="busy">
    <label class="upload-zone"><span class="upload-symbol" aria-hidden="true">＋</span><strong>{{ busy ? progress : '选择图片' }}</strong><span class="muted">JPG / PNG，每张不超过 10 MiB</span><input type="file" accept="image/jpeg,image/png" multiple :disabled="disabled || busy || modelValue.length >= limit" aria-label="上传线索图片" @change="choose" /></label>
    <p v-if="error" role="alert">{{ error }}</p>
    <ul v-if="modelValue.length" class="image-grid"><li v-for="id in modelValue" :key="String(id)"><PrivateImage :id="id" /><button class="remove-image" type="button" :disabled="disabled || busy" :aria-label="`移除图片 ${id}`" @click="$emit('update:modelValue', modelValue.filter(item => String(item) !== String(id)))">×</button></li></ul>
  </div>
</template>
