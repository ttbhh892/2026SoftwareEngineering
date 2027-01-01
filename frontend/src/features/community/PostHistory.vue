<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { communityApi, type CommunityHistory } from './api'
import type { Page } from '@/features/animals/api'
import { describeError } from '@/api/errors'
import { formatTime } from '@/features/clues/api'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
const route = useRoute(), data = ref<Page<CommunityHistory>>(), loading = ref(true), error = ref('')
const labels: Record<string,string> = { CREATE: '发布分享', EDIT: '编辑分享', DELETE: '删除分享' }
let sequence = 0
async function load(page = 0) {
  const current = ++sequence; loading.value = true; error.value = ''
  try { const result = await communityApi.history(String(route.params.id), page); if (current === sequence) data.value = result }
  catch (e) { if (current === sequence) error.value = describeError(e) }
  finally { if (current === sequence) loading.value = false }
}
watch(() => route.params.id, () => load(), { immediate: true })
</script>
<template><header class="page-heading"><h1>分享变更记录</h1><RouterLink class="secondary-button" to="/community/mine">我的动态</RouterLink></header><PageState v-if="loading || error || !data?.items.length" :loading="loading" :error="error" title="暂无记录" @retry="load()" /><section v-else class="community-history"><article v-for="item in data.items" :key="item.version" class="surface"><header class="post-history-heading"><h2>{{ labels[item.action] || item.action }}</h2><span class="muted">版本 {{ item.version }} · {{ formatTime(item.createdAt) }}</span></header><p class="preserve-text">{{ item.content }}</p><div class="tag-list"><span v-for="tag in item.topics" :key="tag" class="soft-tag"># {{ tag }}</span></div></article><PaginationBar :page="data.page" :size="data.size" :total="data.total" @change="load" /></section></template>
