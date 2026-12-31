<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { animalApi, animalName, animalStatuses, speciesLabels, type Animal } from './api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
const route = useRoute(), animal = ref<Animal>(), loading = ref(true), error = ref('')
let sequence = 0
async function load() {
  const current = ++sequence; loading.value = true; error.value = ''; animal.value = undefined
  try { const data = await animalApi.detail(String(route.params.id)); if (current === sequence) animal.value = data }
  catch (e) { if (current === sequence) error.value = describeError(e) }
  finally { if (current === sequence) loading.value = false }
}
watch(() => route.params.id, load, { immediate: true })
</script>
<template>
  <RouterLink class="back-link" to="/animals">← 返回动物档案</RouterLink>
  <PageState v-if="loading || error" :loading="loading" :error="error" @retry="load" />
  <div v-else-if="animal" class="animal-detail-layout"><section><header class="animal-detail-header"><span class="status-pill approved">{{ animalStatuses[animal.status] }}</span><h1>{{ animalName(animal) }}</h1><p class="muted">{{ speciesLabels[animal.species] }} · {{ animal.areaName }}</p></header><article class="surface"><h2>它的模样</h2><p class="preserve-text">{{ animal.appearance }}</p></article><div class="detail-actions"><RouterLink class="primary-action" to="/clues/new">提供新线索</RouterLink><RouterLink class="secondary-button" to="/animals">继续浏览</RouterLink></div></section><aside class="animal-care-panel"><img src="/images/campus-kitten.png" width="1024" height="1536" alt="校园关爱主题卡通插画" /><h2>友好的距离，也是关爱</h2><p>不公开精确位置。发现受伤或异常时，请提供线索，由志愿者有序核实。</p></aside></div>
</template>
