<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { describeError } from '@/api/errors'
import { animalApi, type Area } from '@/features/animals/api'
import { clueApi, clueError, SubmissionKey } from './api'
import type { ApiId } from '@/api/auth'
import MediaUploader from '@/components/MediaUploader.vue'
const areas = ref<Area[]>([]), areaId = ref(''), appearance = ref(''), foundAt = ref(''), mediaIds = ref<ApiId[]>([])
const areaLoading = ref(true), areaFailure = ref(''), error = ref(''), saving = ref(false), uploading = ref(false)
const router = useRouter(), submission = new SubmissionKey()
function localNow() { const date = new Date(); date.setMinutes(date.getMinutes() - date.getTimezoneOffset()); return date.toISOString().slice(0, 16) }
foundAt.value = localNow()
async function loadAreas() {
  areaLoading.value = true; areaFailure.value = ''
  try { areas.value = await animalApi.areas() }
  catch (e) { areas.value = []; areaFailure.value = describeError(e) }
  finally { areaLoading.value = false }
}
async function submit() {
  if (saving.value || uploading.value || !areas.value.length) return
  const input = { areaId: areaId.value, appearance: appearance.value, foundAt: foundAt.value ? new Date(foundAt.value).toISOString() : '', mediaIds: [...mediaIds.value] }
  error.value = clueError(input); if (error.value) return
  saving.value = true
  try { const result = await clueApi.create(input, submission.for(input)); submission.clear(); await router.push({ path: '/clues', query: { selected: String(result.id), submitted: '1' } }) }
  catch (e) { error.value = describeError(e) }
  finally { saving.value = false }
}
onMounted(loadAreas)
</script>
<template>
  <header class="page-heading"><h1>提供动物线索</h1><RouterLink class="secondary-button" to="/clues">我的线索</RouterLink></header>
  <div class="form-aside-layout"><section class="surface"><form class="clue-form" @submit.prevent="submit" novalidate><h2>记录你的发现</h2>
    <label>发现区域<select v-model="areaId" :disabled="saving || areaLoading || !areas.length"><option value="">{{ areaLoading ? '正在读取区域…' : '请选择大致区域' }}</option><option v-for="area in areas" :key="String(area.id)" :value="String(area.id)">{{ area.publicName }}</option></select></label>
    <div v-if="!areaLoading && (areaFailure || !areas.length)" class="feedback"><strong>活动区域暂不可用，暂时无法提交新线索。</strong><p v-if="areaFailure" role="alert">{{ areaFailure }}</p><button class="secondary-button" type="button" @click="loadAreas">重新加载区域</button></div>
    <label>发现时间<input v-model="foundAt" type="datetime-local" :max="localNow()" :disabled="saving" /></label>
    <label>外观与现场情况<textarea v-model="appearance" rows="6" maxlength="1000" :disabled="saving" placeholder="例如毛色、体型、明显特征，以及是否有受伤迹象" /><small>{{ appearance.length }} / 1000</small></label>
    <div><h3>现场照片 <span class="heading-hint">选填，最多 9 张</span></h3><MediaUploader v-model="mediaIds" :disabled="saving || areaLoading || !areas.length" @busy="uploading = $event" /></div>
    <p v-if="error" role="alert" class="feedback error">{{ error }}</p><div class="form-footer"><button class="primary-action" :disabled="saving || uploading || areaLoading || !areas.length">{{ saving ? '正在提交…' : uploading ? '请等待图片上传…' : '提交线索' }}</button></div>
  </form></section><aside class="context-aside"><span class="aside-sun" aria-hidden="true">☀</span><h2>看见它，也保护它</h2><p>选择大致区域即可，不填写宿舍号、联系方式或精确定位。</p><ul class="simple-tips"><li>不靠近正在进食或受惊的动物</li><li>照片避免包含人脸和个人信息</li><li>提交后可在“我的线索”查看进度</li></ul><RouterLink to="/animals">先看看已有档案 →</RouterLink></aside></div>
</template>
