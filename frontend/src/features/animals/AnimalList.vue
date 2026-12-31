<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { animalApi, animalName, animalStatuses, speciesLabels, type Animal, type Page } from './api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import PawMark from '@/components/PawMark.vue'
const results = ref<Page<Animal>>(), loading = ref(true), error = ref(''), status = ref(''), sort = ref('createdAt,desc')
let sequence = 0
async function load(page = 0) {
  const current = ++sequence; loading.value = true; error.value = ''
  try { const data = await animalApi.list(page, status.value, sort.value); if (current === sequence) results.value = data }
  catch (e) { if (current === sequence) { error.value = describeError(e); results.value = undefined } }
  finally { if (current === sequence) loading.value = false }
}
onMounted(() => load())
</script>
<template>
  <header class="page-heading"><div><p class="home-kicker">校园里的小邻居</p><h1>认识它们，从看见开始</h1></div><RouterLink class="primary-action" to="/clues/new">提供动物线索 →</RouterLink></header>
  <div class="animal-browse-layout"><aside class="browse-filter surface"><h2>筛选档案</h2><label>当前状态<select v-model="status" @change="load()"><option value="">全部公开状态</option><option v-for="(label, code) in animalStatuses" :key="code" :value="code">{{ label }}</option></select></label><label>排列顺序<select v-model="sort" @change="load()"><option value="createdAt,desc">最近建档</option><option value="createdAt,asc">最早建档</option></select></label><div class="care-note"><span aria-hidden="true">☀</span><p>保持距离，温柔观察。<br />不追逐、不惊扰。</p></div></aside>
    <section class="animal-results" aria-label="公开动物档案" :aria-busy="loading">
      <PageState v-if="loading || error || !results?.items.length" :loading="loading" :error="error" title="暂时没有符合条件的档案" description="可以更换筛选条件，或提供你发现的新线索。" @retry="load()" />
      <template v-else><div class="animal-grid"><RouterLink v-for="animal in results.items" :key="String(animal.id)" class="animal-card" :to="`/animals/${animal.id}`"><div class="animal-card-art" :class="animal.species.toLowerCase()"><PawMark /><span class="species-label">{{ speciesLabels[animal.species] }}</span></div><div class="animal-card-body"><div class="animal-card-title"><h2>{{ animalName(animal) }}</h2><span class="status-pill approved">{{ animalStatuses[animal.status] }}</span></div><p class="animal-excerpt">{{ animal.appearance }}</p><div class="animal-card-footer"><span>⌖ {{ animal.areaName }}</span><strong>认识一下 →</strong></div></div></RouterLink></div><PaginationBar :page="results.page" :size="results.size" :total="results.total" :disabled="loading" @change="load" /></template>
    </section>
  </div>
</template>
