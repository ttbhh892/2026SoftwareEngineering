<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
import { communityApi } from './api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import ReferencePicker from './ReferencePicker.vue'
const animalId = ref<ApiId | ''>(''), available = ref(false), loading = ref(true), saving = ref(false), error = ref(''), actionError = ref('')
const data = ref<Page<{ animalId: ApiId; createdAt: string }>>()
async function load(page = 0) {
  loading.value = true; error.value = ''
  try { data.value = await communityApi.follows(page); available.value = (await communityApi.capabilities()).referenceTypes.includes('ANIMAL') }
  catch (e) { error.value = describeError(e) }
  finally { loading.value = false }
}
async function set(id: ApiId, value: boolean) {
  if (saving.value) return
  saving.value = true; actionError.value = ''
  try { if (value) await communityApi.follow(id); else await communityApi.unfollow(id); animalId.value = ''; await load() }
  catch (e) { actionError.value = describeError(e) }
  finally { saving.value = false }
}
onMounted(load)
</script>
<template><header class="page-heading"><h1>关注的动物</h1><RouterLink class="secondary-button" to="/community">返回社区</RouterLink></header><PageState v-if="loading || error" :loading="loading" :error="error" @retry="load()" /><div v-else class="form-aside-layout"><section class="surface"><p v-if="!data?.items.length" class="muted">暂时没有关注的动物</p><ul class="follow-list"><li v-for="item in data?.items" :key="String(item.animalId)"><RouterLink :to="`/animals/${item.animalId}`">动物档案 #{{ item.animalId }}</RouterLink><button class="secondary-button" :disabled="saving" @click="set(item.animalId, false)">取消关注</button></li></ul><PaginationBar v-if="data" :page="data.page" :size="data.size" :total="data.total" :disabled="saving" @change="load" /></section><aside class="surface"><h2>关注一位小邻居</h2><ReferencePicker v-model="animalId" type="ANIMAL" label="关注动物" :disabled="saving || !available" /><p v-if="!available" class="muted">动物服务接通后开放新增关注。</p><button class="primary-action" :disabled="saving || !available || !animalId" @click="animalId && set(animalId, true)">关注动物</button><p v-if="actionError" role="alert">{{ actionError }}</p></aside></div></template>
