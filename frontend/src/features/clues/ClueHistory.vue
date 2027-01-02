<script setup lang="ts">
import { ref } from 'vue'
import type { ApiId } from '@/api/auth'
import { apiClient } from '@/api/client'
import { describeError } from '@/api/errors'
import PaginationBar from '@/components/PaginationBar.vue'
import type { Page } from '@/features/animals/api'
import { clueStatuses, formatTime, reviewDecisions } from './api'

const props = defineProps<{ id: ApiId }>()
interface Entry {
  version: number
  action: string
  status: keyof typeof clueStatuses
  reason?: string
  createdAt: string
}
const actions: Record<string, string> = {
  ...reviewDecisions, SUBMIT: '提交线索', APPROVE_CREATE_ANIMAL: '批准建档',
  APPROVE_LINK_ANIMAL: '批准关联', RETURN_FOR_REVIEW: '退回核实',
}
const data = ref<Page<Entry>>()
const error = ref(''), loading = ref(false)

async function load(page = 0) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    data.value = (await apiClient.get<Page<Entry>>(`/animal-clues/${props.id}/history`, { params: { page, size: 10 } })).data
  } catch (e) { error.value = describeError(e) }
  finally { loading.value = false }
}

function open(event: Event) {
  if ((event.currentTarget as HTMLDetailsElement).open && !data.value) void load()
}
</script>

<template>
  <details class="clue-history" @toggle="open">
    <summary>线索处理历史</summary>
    <p v-if="loading" role="status">正在读取线索历史…</p>
    <p v-if="error" class="feedback error" role="alert">{{ error }} <button type="button" @click="load(data?.page)">重试</button></p>
    <ol v-if="data?.items.length">
      <li v-for="entry in data.items" :key="entry.version">
        {{ formatTime(entry.createdAt) }} · {{ actions[entry.action] || entry.action }} · {{ clueStatuses[entry.status] }}
        <p v-if="entry.reason" class="preserve-text">{{ entry.reason }}</p>
      </li>
    </ol>
    <PaginationBar v-if="data" :page="data.page" :size="data.size" :total="data.total" :disabled="loading" @change="load" />
  </details>
</template>

<style scoped>
.clue-history { margin-block: 1rem; }
.clue-history li { margin-block: .5rem; overflow-wrap: anywhere; }
</style>
