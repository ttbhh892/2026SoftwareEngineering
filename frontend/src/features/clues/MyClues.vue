<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { clueApi, clueStatuses, formatTime, type Clue } from './api'
import type { Page } from '@/features/animals/api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import ClueSummary from './ClueSummary.vue'
const route = useRoute(), results = ref<Page<Clue>>(), selected = ref<Clue>(), loading = ref(true), detailLoading = ref(false), error = ref(''), detailError = ref(''), status = ref('')
let sequence = 0, detailSequence = 0
async function open(item: Clue) {
  const current = ++detailSequence; selected.value = item; detailError.value = ''; detailLoading.value = true
  try { const data = await clueApi.detail(item.id); if (current === detailSequence) selected.value = data }
  catch (e) { if (current === detailSequence) { detailError.value = describeError(e); selected.value = undefined } }
  finally { if (current === detailSequence) detailLoading.value = false }
}
async function load(page = 0) {
  const current = ++sequence; detailSequence++; detailLoading.value = false; detailError.value = ''; loading.value = true; error.value = ''; selected.value = undefined
  try {
    const data = await clueApi.list('MINE', page, status.value)
    if (current !== sequence) return
    results.value = data
    const match = data.items.find(c => String(c.id) === route.query.selected)
    if (match) await open(match)
  } catch (e) { if (current === sequence) { error.value = describeError(e); results.value = undefined } }
  finally { if (current === sequence) loading.value = false }
}
onMounted(() => load())
</script>
<template>
  <header class="page-heading"><h1>我的线索</h1><RouterLink class="primary-action" to="/clues/new">＋ 提供新线索</RouterLink></header><p v-if="route.query.submitted === '1'" class="feedback success" role="status">线索已提交，等待志愿者核实。</p>
  <div class="split-list-layout"><section class="surface list-surface"><div class="list-toolbar"><h2>提交记录</h2><div class="toolbar-actions"><label><span class="sr-only">线索状态</span><select v-model="status" @change="load()"><option value="">全部状态</option><option v-for="(label, code) in clueStatuses" :key="code" :value="code">{{ label }}</option></select></label><button class="secondary-button" :disabled="loading" @click="load(results?.page)">刷新</button></div></div>
    <PageState v-if="loading || error || !results?.items.length" :loading="loading" :error="error" title="还没有符合条件的线索" @retry="load()" />
    <template v-else><button v-for="item in results.items" :key="String(item.id)" class="clue-list-row" :class="{ selected: String(selected?.id) === String(item.id) }" @click="open(item)"><span class="status-pill neutral">{{ clueStatuses[item.status] }}</span><strong>{{ item.appearance }}</strong><span class="muted">{{ formatTime(item.foundAt) }}</span><span aria-hidden="true">→</span></button><PaginationBar :page="results.page" :size="results.size" :total="results.total" @change="load" /></template></section>
    <aside class="surface detail-surface"><h2>线索详情</h2><PageState v-if="detailLoading || detailError" :loading="detailLoading" :error="detailError" @retry="load(results?.page)" /><ClueSummary v-else-if="selected" :clue="selected" /><div v-else class="detail-placeholder"><span aria-hidden="true">☀</span><p>选择一条线索，查看当前进度。</p></div></aside>
  </div>
</template>
