<script setup lang="ts">
import { ref, watch } from 'vue'
import { communityApi, type ReferenceType, type ReferenceOption } from './api'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
import { describeError } from '@/api/errors'
import PaginationBar from '@/components/PaginationBar.vue'
const props = defineProps<{ type: ReferenceType; modelValue: ApiId | ''; label: string; disabled?: boolean; animalId?: ApiId | '' }>()
const emit = defineEmits<{ 'update:modelValue': [value: ApiId | ''] }>()
const q = ref(''), data = ref<Page<ReferenceOption>>(), loading = ref(false), error = ref(''); let sequence = 0
async function load(page = 0) {
  if (props.disabled) return
  const current = ++sequence; loading.value = true; error.value = ''
  try { const result = await communityApi.references(props.type, q.value, page); if (current === sequence) data.value = result }
  catch (e) { if (current === sequence) { data.value = undefined; error.value = describeError(e) } }
  finally { if (current === sequence) loading.value = false }
}
watch(() => [props.type, props.disabled], () => { data.value = undefined; if (!props.disabled) load() }, { immediate: true })
</script>
<template>
  <fieldset class="reference-picker" :disabled="disabled"><legend>{{ label }}</legend><div class="community-filter"><input v-model="q" :aria-label="`搜索${label}`" maxlength="80" placeholder="输入名称或关键词" @keydown.enter.prevent="load()" /><button class="secondary-button" type="button" :disabled="loading" @click="load()">查找</button></div><select :value="modelValue" :aria-label="label" :disabled="loading || disabled" @change="emit('update:modelValue', ($event.target as HTMLSelectElement).value)"><option value="">请选择</option><option v-if="modelValue && !data?.items.some(x => String(x.id) === String(modelValue))" :value="String(modelValue)">当前关联 #{{ modelValue }}</option><option v-for="item in data?.items" :key="String(item.id)" :value="String(item.id)" :disabled="Boolean(animalId) && String(item.animalId) !== String(animalId)">{{ item.label }}</option></select><p v-if="error" role="alert">{{ error }}</p><p v-else-if="data && !data.items.length" class="muted">暂无可关联的记录</p><PaginationBar v-if="data" :page="data.page" :size="data.size" :total="data.total" :disabled="loading" @change="load" /></fieldset>
</template>
