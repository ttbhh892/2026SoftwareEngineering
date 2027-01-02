<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { describeError } from '@/api/errors'
import { useSessionStore } from '@/stores/session'
import { animalApi, type Area, type Page } from '@/features/animals/api'
import type { ApiId } from '@/api/auth'
import MediaUploader from '@/components/MediaUploader.vue'
import PrivateImage from '@/components/PrivateImage.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import AnimalTargetPicker from '@/features/animals/AnimalTargetPicker.vue'
import RescueTasks from './RescueTasks.vue'
import RescueResources from './RescueResources.vue'
import { rescueApi, RescueSubmissionKey, statuses, urgencies, type Clue, type RescueCase, type Assessment } from './api'
const route = useRoute(), router = useRouter(), session = useSessionStore()
const mode = computed(() => route.path === '/rescue/new' ? 'new' : route.path.includes('/cases') ? 'cases' : 'clues')
const reviewing = computed(() => route.path === '/rescue/review')
const qualified = computed(() => session.isAdmin || session.roles.includes('VOLUNTEER'))
const areas = ref<Area[]>([]), areaId = ref(''), summary = ref(''), location = ref(''), contact = ref(''), mediaIds = ref<ApiId[]>([])
const error = ref(''), loading = ref(false), saving = ref(false), uploading = ref(false), success = ref(''), page = ref(0), filter = ref('')
const clues = ref<Page<Clue>>(), cases = ref<Page<RescueCase>>(), selected = ref<Clue>(), caseDetail = ref<RescueCase>()
const decision = ref('VALID'), reason = ref(''), urgency = ref<Assessment['urgency']>('MEDIUM'), facts = ref(''), measures = ref('')
const animalMode = ref('existing'), animalId = ref(''), species = ref('CAT'), appearance = ref(''), displayName = ref('')
const keys = new RescueSubmissionKey()
const resourceAccessVersion = ref(0)
let sequence = 0
async function load(nextPage = 0) {
  const current = ++sequence; loading.value = true; error.value = ''; page.value = nextPage; selected.value = undefined; caseDetail.value = undefined
  try {
    if (mode.value === 'new') { const result = await animalApi.areas(); if (current === sequence) areas.value = result }
    else if (mode.value === 'cases' && route.params.id) { const result = await rescueApi.detail(String(route.params.id)); if (current === sequence) caseDetail.value = result }
    else if (mode.value === 'cases') { const result = await rescueApi.cases(nextPage, filter.value); if (current === sequence) cases.value = result }
    else { const result = await rescueApi.clues(reviewing.value ? 'VERIFICATION' : 'MINE', nextPage); if (current === sequence) clues.value = result }
  } catch (e) { if (current === sequence) error.value = describeError(e) }
  finally { if (current === sequence) loading.value = false }
}
async function select(id: ApiId) {
  error.value = ''; selected.value = undefined; loading.value = true
  try { selected.value = await rescueApi.clue(id); reason.value = ''; facts.value = ''; measures.value = '' }
  catch (e) { error.value = describeError(e) } finally { loading.value = false }
}
async function submit() {
  if (saving.value || uploading.value) return
  if (!areaId.value || !summary.value.trim()) { error.value = '请选择区域并填写现场情况'; return }
  const input = { areaId: areaId.value, summary: summary.value.trim(), preciseLocation: location.value.trim() || undefined, contact: contact.value.trim() || undefined, mediaIds: mediaIds.value }
  saving.value = true; error.value = ''
  try { await rescueApi.submit(input, keys.for(input)); await router.push('/rescue/clues') }
  catch (e) { error.value = describeError(e) } finally { saving.value = false }
}
async function act(action: 'verify' | 'assess' | 'convert') {
  if (!selected.value || saving.value) return
  const clue = selected.value; saving.value = true; error.value = ''; success.value = ''
  try {
    if (action === 'verify') await rescueApi.verify(clue.id, decision.value, reason.value, clue.version)
    else if (action === 'assess') await rescueApi.assess(clue.id, { urgency: urgency.value, facts: facts.value, measures: measures.value }, clue.version)
    else {
      if (animalMode.value === 'existing' && !animalId.value) throw new Error('请选择关联动物')
      const input = animalMode.value === 'existing' ? { animalId: animalId.value } : { species: species.value, appearance: appearance.value, displayName: displayName.value || undefined }
      const result = await rescueApi.convert(clue.id, input, clue.version); await router.push(`/rescue/cases/${result.id}`); return
    }
    await select(clue.id); clues.value = await rescueApi.clues(reviewing.value ? 'VERIFICATION' : 'MINE', page.value); success.value = '处理结果已保存'
  } catch (e) { error.value = describeError(e) } finally { saving.value = false }
}
watch(() => route.fullPath, () => { success.value = ''; void load() }, { immediate: true })
</script>
<template>
  <header class="page-heading"><h1>救助协作</h1></header>
  <nav class="toolbar-actions rescue-nav" aria-label="救助导航"><RouterLink to="/rescue/cases">公开事件</RouterLink><template v-if="session.isAuthenticated"><RouterLink to="/rescue/new">提交救助线索</RouterLink><RouterLink to="/rescue/clues">我的救助线索</RouterLink><RouterLink v-if="qualified" to="/rescue/review">现场核实与评估</RouterLink></template></nav>
  <p v-if="error" role="alert" class="feedback error">{{ error }} <button type="button" @click="selected ? select(selected.id) : load(page)">刷新当前数据</button></p><p v-if="success" role="status">{{ success }}</p><p v-if="loading" role="status">正在加载…</p>
  <section v-if="mode === 'new'" class="surface rescue-panel"><h2>记录需要帮助的动物</h2><form class="clue-form" @submit.prevent="submit"><fieldset :disabled="saving || loading"><label>活动区域<select v-model="areaId" required><option value="">请选择区域</option><option v-for="area in areas" :key="String(area.id)" :value="String(area.id)">{{ area.publicName }}</option></select></label><p v-if="!loading && !areas.length">暂无可选区域，请稍后重试。</p><label>现场情况<textarea v-model="summary" required maxlength="1000" rows="4" /></label><label>详细位置（选填，仅授权人员可见）<input v-model="location" maxlength="500" /></label><label>联系方式（选填，仅授权人员可见）<input v-model="contact" maxlength="200" /></label><MediaUploader v-model="mediaIds" purpose="RESCUE_CLUE" :disabled="saving" @busy="uploading = $event" /><button class="primary-action" :disabled="uploading || !areas.length">{{ saving ? '保存中…' : '提交待核实线索' }}</button></fieldset></form></section>
  <template v-else-if="mode === 'clues'">
    <h2>{{ reviewing ? '待核实与评估队列' : '我的救助线索' }}</h2>
    <div class="rescue-grid"><section class="surface rescue-panel"><p v-if="!loading && !clues?.items.length">暂无记录</p><button v-for="clue in clues?.items" :key="String(clue.id)" class="rescue-row" @click="select(clue.id)"><strong>{{ clue.areaName }} · {{ statuses[clue.status] }}</strong><span>{{ clue.summary }}</span></button><PaginationBar v-if="clues" v-bind="clues" :disabled="loading || saving" @change="load" /></section>
      <section v-if="selected" class="surface rescue-panel"><h2>{{ selected.areaName }}</h2><p>{{ selected.summary }}</p><p>{{ statuses[selected.status] }} · 版本 {{ selected.version }}</p><p v-if="selected.reason">核实依据：{{ selected.reason }}</p><template v-if="selected.privateDetails"><p>详细位置：{{ selected.privateDetails.preciseLocation || '未提供' }}</p><p>联系方式：{{ selected.privateDetails.contact || '未提供' }}</p></template><div class="image-grid"><PrivateImage v-for="id in selected.mediaIds" :id="id" :key="String(id)" /></div>
      <template v-if="selected.assessment"><p>紧急程度：{{ urgencies[selected.assessment.urgency] }}</p><p>现场事实：{{ selected.assessment.facts }}</p><p>建议措施：{{ selected.assessment.measures }}</p></template><RouterLink v-if="selected.caseId" :to="`/rescue/cases/${selected.caseId}`">查看已建立的事件</RouterLink>
      <form v-if="reviewing && selected.status === 'PENDING_VERIFICATION'" class="clue-form" @submit.prevent="act('verify')"><fieldset :disabled="saving"><label>现场核实结论<select v-model="decision"><option value="VALID">有效</option><option value="REJECT">不属实</option><option value="EXPIRE">已失效</option><option value="DUPLICATE">重复线索</option></select></label><label>核实依据<textarea v-model="reason" required maxlength="1000" /></label><button class="primary-action">保存核实</button></fieldset></form>
      <form v-if="reviewing && selected.status === 'VERIFIED'" class="clue-form" @submit.prevent="act('assess')"><fieldset :disabled="saving"><label>紧急程度<select v-model="urgency"><option v-for="(label, key) in urgencies" :key="key" :value="key">{{ label }}</option></select></label><label>现场事实<textarea v-model="facts" required maxlength="1000" /></label><label>建议措施<textarea v-model="measures" required maxlength="1000" /></label><p>记录现场事实与建议，不代替专业诊断。</p><button class="primary-action">保存评估</button></fieldset></form>
      <form v-if="reviewing && selected.status === 'ASSESSED'" class="clue-form" @submit.prevent="act('convert')"><fieldset :disabled="saving"><label>动物档案<select v-model="animalMode"><option value="existing">关联已有档案</option><option value="new">创建救助档案</option></select></label><AnimalTargetPicker v-if="animalMode === 'existing'" v-model="animalId" :disabled="saving" /><template v-else><label>动物种类<select v-model="species"><option value="CAT">猫</option><option value="DOG">狗</option><option value="OTHER">其他</option></select></label><label>外观<textarea v-model="appearance" required maxlength="1000" /></label><label>名称（选填）<input v-model="displayName" maxlength="100" /></label></template><button class="primary-action">建立待分派事件</button></fieldset></form>
      </section></div>
  </template>
  <section v-else class="surface rescue-panel"><template v-if="caseDetail"><h2>救助事件 {{ caseDetail.id }}</h2><p>{{ statuses[caseDetail.status] }} · 紧急程度：{{ urgencies[caseDetail.urgency] }}</p><p>{{ caseDetail.summary }}</p><RouterLink :to="`/animals/${caseDetail.animalId}`">关联动物档案</RouterLink><template v-if="caseDetail.assessment"><h3>现场评估</h3><p>{{ caseDetail.assessment.facts }}</p><p>{{ caseDetail.assessment.measures }}</p></template><template v-if="caseDetail.sourceClue"><h3>授权现场信息</h3><p>{{ caseDetail.sourceClue.privateDetails?.preciseLocation }}</p><p>{{ caseDetail.sourceClue.privateDetails?.contact }}</p><div class="image-grid"><PrivateImage v-for="id in caseDetail.sourceClue.mediaIds" :id="id" :key="String(id)" /></div></template><RescueTasks v-if="qualified" :key="'tasks-' + caseDetail.id" :case-id="caseDetail.id" @membership-change="resourceAccessVersion++" /><RescueResources v-if="qualified" :key="'resources-' + caseDetail.id" :case-id="caseDetail.id" :access-version="resourceAccessVersion" /></template>
    <template v-else><h2>公开救助进展</h2><label>事件状态<select v-model="filter" @change="load()"><option value="">全部</option><option v-for="state in ['PENDING_ASSESSMENT','PENDING_DISPATCH','IN_PROGRESS','WAITING_EXTERNAL','MEDICAL','RECOVERING','RESOLVED','CANCELLED','REOPENED']" :key="state" :value="state">{{ statuses[state] }}</option></select></label><p v-if="!loading && !cases?.items.length">暂无事件</p><RouterLink v-for="item in cases?.items" :key="String(item.id)" class="rescue-row" :to="`/rescue/cases/${item.id}`"><strong>事件 {{ item.id }} · {{ statuses[item.status] }}</strong><span>紧急程度：{{ urgencies[item.urgency] }}</span></RouterLink><PaginationBar v-if="cases" v-bind="cases" :disabled="loading" @change="load" /></template></section>
</template>
<style scoped>
.rescue-nav { flex-wrap: wrap; gap: 1rem; margin-bottom: 1.5rem; }
.rescue-grid { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(100%,22rem),1fr)); gap: 1rem; }
.rescue-panel { padding: 1.5rem; min-width: 0; overflow-wrap: anywhere; }
.rescue-row { display: flex; flex-direction: column; text-align: left; width: 100%; gap: .5rem; padding: 1rem; margin: .6rem 0; border: 1px solid #ddd; border-radius: .75rem; color: inherit; background: transparent; }
fieldset { border: 0; padding: 0; display: grid; gap: 1rem; min-width: 0; }
label { display: grid; gap: .5rem; } textarea, input, select { max-width: 100%; }
</style>
