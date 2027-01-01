<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { ApiId } from '@/api/auth'
import { animalApi, animalName, type Animal, type Page } from './api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
defineProps<{ modelValue: string; disabled?: boolean }>()
defineEmits<{ 'update:modelValue': [id: string] }>()
const results = ref<Page<Animal>>(), loading = ref(true), error = ref('')
let sequence = 0
async function load(page = 0) {
  const current = ++sequence; loading.value = true; error.value = ''
  try { const data = await animalApi.list(page, '', 'createdAt,desc', 6); if (current === sequence) results.value = data }
  catch (e) { if (current === sequence) error.value = describeError(e) }
  finally { if (current === sequence) loading.value = false }
}
function id(value: ApiId) { return String(value) }
onMounted(() => load())
</script>
<template>
  <fieldset class="target-picker" :disabled="disabled"><legend>关联已有动物档案</legend><PageState v-if="loading || error || !results?.items.length" :loading="loading" :error="error" title="暂时没有可关联的公开档案" @retry="load()" /><template v-else><label v-for="animal in results.items" :key="id(animal.id)" class="target-option" :class="{ selected: modelValue === id(animal.id) }"><input type="radio" name="target-animal" :value="id(animal.id)" :checked="modelValue === id(animal.id)" @change="$emit('update:modelValue', id(animal.id))" /><span><strong>{{ animalName(animal) }}</strong><small>{{ animal.areaName }} · {{ animal.appearance }}</small></span></label><PaginationBar :page="results.page" :size="results.size" :total="results.total" :disabled="disabled || loading" @change="load" /></template><p v-if="modelValue" class="selected-target">已选档案：{{ modelValue }}</p></fieldset>
</template>
