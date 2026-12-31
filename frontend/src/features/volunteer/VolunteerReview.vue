<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { describeError } from '@/api/errors'
import { useSessionStore } from '@/stores/session'
import { capabilityName, volunteerApi, type Application, type Decision, type PendingPage } from './applications'
const session = useSessionStore()
const results = ref<PendingPage>()
const loading = ref(false)
const failure = ref('')
const notice = ref('')
const sort = ref('createdAt,asc')
const selected = ref<Application>()
const decision = ref<Decision>('APPROVE')
const reason = ref('')
const error = ref('')
const saving = ref(false)
const detailHeading = ref<HTMLHeadingElement>()
let request = 0
async function load(page = 0) {
  const current = ++request
  loading.value = true
  failure.value = ''
  try {
    const data = await volunteerApi.pending(page, sort.value)
    if (current !== request) return
    if (!data.items.length && page > 0) return await load(page - 1)
    results.value = data
  } catch (e) { if (current === request) { failure.value = describeError(e); results.value = undefined } }
  finally { if (current === request) loading.value = false }
}
async function open(item: Application) {
  if (saving.value) return
  selected.value = { ...item, capabilities: [...item.capabilities] }
  reason.value = error.value = ''
  decision.value = 'APPROVE'
  await nextTick()
  detailHeading.value?.focus()
}
async function submit() {
  if (!selected.value || saving.value) return
  if (!reason.value.trim() || reason.value.length > 1000) { error.value = '请填写 1 至 1000 字的审核说明'; return }
  saving.value = true
  error.value = ''
  try {
    await volunteerApi.review(selected.value, decision.value, reason.value)
    notice.value = decision.value === 'APPROVE' ? '申请已通过，对应志愿者资格已生效。' : '申请已拒绝，申请人可查看审核意见后重新申请。'
    selected.value = undefined
    await load(results.value?.page)
  } catch (e) {
    if (isAxiosError(e) && e.response?.status === 409) {
      selected.value = undefined
      notice.value = '该申请已被处理或版本发生变化。列表已刷新，请重新选择，不会自动重试审核。'
      await load(results.value?.page)
    } else error.value = describeError(e)
  } finally { saving.value = false }
}
onMounted(() => load())
</script>
<template>
  <header class="page-heading"><div><h1>志愿者资格审核</h1></div></header>
  <div class="review-layout has-detail"><section class="surface review-surface" :aria-busy="loading">
    <div class="list-toolbar"><div><h2>待审核申请 <span v-if="results" class="count-badge">{{ results.total }}</span></h2></div><div class="toolbar-actions"><label><span class="sr-only">排列顺序</span><select v-model="sort" :disabled="loading" @change="load()"><option value="createdAt,asc">最早提交优先</option><option value="createdAt,desc">最新提交优先</option></select></label><button class="secondary-button" :disabled="loading" @click="load(results?.page)">刷新</button></div></div>
    <p v-if="notice" class="feedback" role="status">{{ notice }}</p>
    <p v-if="loading" class="empty-state" role="status">正在读取申请列表…</p>
    <div v-else-if="failure" class="empty-state"><p role="alert">{{ failure }}</p><button class="secondary-button" @click="load()">重新加载</button></div>
    <template v-else-if="results">
      <div v-if="!results.total" class="empty-state"><span class="empty-symbol" aria-hidden="true">✓</span><h2>暂时没有待审核申请</h2></div>
      <article v-for="item in results.items" :key="String(item.id)" class="review-item" :class="{ 'is-selected': String(selected?.id) === String(item.id) }"><div class="applicant-avatar" aria-hidden="true">善</div><div class="review-content"><div class="review-item-heading"><h3>申请人 #{{ item.applicantId }}</h3><span class="status-pill pending">等待审核</span></div><div class="tag-list"><span v-for="code in item.capabilities" :key="code" class="soft-tag">{{ capabilityName(code) }}</span></div><p class="application-excerpt">{{ item.reason }}</p><small class="muted">申请编号 {{ item.id }}</small></div><button class="primary-action" :aria-pressed="String(selected?.id) === String(item.id)" :disabled="saving || String(item.applicantId) === session.userId" @click="open(item)">{{ String(item.applicantId) === session.userId ? '不可审核本人申请' : '查看并审核 →' }}</button></article>
      <footer v-if="results.total" class="pagination"><span class="muted">第 {{ results.page + 1 }} 页 · 共 {{ results.total }} 条</span><div><button class="secondary-button" :disabled="!results.page || loading" @click="load(results.page - 1)">上一页</button><button class="secondary-button" :disabled="(results.page + 1) * results.size >= results.total || loading" @click="load(results.page + 1)">下一页</button></div></footer>
    </template>
  </section>
  <aside v-if="selected" class="context-column"><section class="surface review-detail" aria-labelledby="review-title" :aria-busy="saving">
    <form @submit.prevent="submit"><div class="dialog-heading"><div><h2 id="review-title" ref="detailHeading" tabindex="-1">审核志愿者申请</h2></div><button type="button" class="icon-button" aria-label="关闭申请详情" :disabled="saving" @click="selected = undefined">×</button></div>
      <div v-if="selected" class="review-preview"><strong>申请人 #{{ selected.applicantId }}</strong><div class="tag-list"><span v-for="code in selected.capabilities" :key="code" class="soft-tag">{{ capabilityName(code) }}</span></div><p>{{ selected.reason }}</p></div>
      <fieldset class="decision-options" :disabled="saving"><legend>审核决定</legend><label><input v-model="decision" type="radio" value="APPROVE" />通过申请</label><label><input v-model="decision" type="radio" value="REJECT" />拒绝申请</label></fieldset>
      <label>审核说明<textarea v-model="reason" rows="4" maxlength="1000" required :disabled="saving" placeholder="填写审核理由，申请人可见" /></label>
      <small class="field-hint">{{ reason.length }} / 1000</small>
      <p v-if="error" class="feedback error" role="alert">{{ error }}</p><footer class="dialog-actions"><button class="secondary-button" type="button" :disabled="saving" @click="selected = undefined">暂不处理</button><button class="primary-action" :class="{ 'danger-button': decision === 'REJECT' }" :disabled="saving || !reason.trim()">{{ saving ? '正在提交…' : decision === 'APPROVE' ? '确认通过' : '确认拒绝' }}</button></footer>
    </form>
  </section></aside><aside v-else class="surface review-detail"><div class="detail-placeholder"><span aria-hidden="true">☀</span><h2>让每一份善意，有合适的位置</h2><p>选择一份申请，查看服务意向并审核。</p></div></aside></div>
</template>
