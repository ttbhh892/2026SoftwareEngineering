<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import type { ApiId } from '@/api/auth'
import { describeError } from '@/api/errors'
import PaginationBar from '@/components/PaginationBar.vue'
import { categories, resourceActions, resourceApi, resourceStatuses, type ResourceAction, type ResourceApplication, type ResourceEntry, type ResourcePage } from './resources'

const props = defineProps<{ caseId: ApiId; accessVersion: number }>()
const data = ref<ResourcePage>()
const selected = ref<ResourceEntry>()
const action = ref<ResourceAction>()
const category = ref<ResourceApplication['category']>('VEHICLE')
const requested = ref(1), amount = ref(1), purpose = ref(''), note = ref('')
const page = ref(0), loading = ref(false), busy = ref(false), error = ref(''), success = ref('')
let lastBody = '', idempotencyKey = '', request = 0

async function load(next = page.value) {
  const sequence = ++request
  loading.value = true
  page.value = next
  try {
    const response = await resourceApi.list(props.caseId, next)
    if (sequence === request) data.value = response
  } catch (e) {
    if (sequence === request) error.value = describeError(e)
  } finally {
    if (sequence === request) loading.value = false
  }
}

async function apply() {
  if (busy.value || !purpose.value.trim()) return
  const input = { category: category.value, quantity: requested.value, purpose: purpose.value.trim() }
  const body = JSON.stringify(input)
  if (body !== lastBody) {
    lastBody = body
    idempotencyKey = crypto.randomUUID()
  }
  busy.value = true
  error.value = ''
  success.value = ''
  try {
    await resourceApi.apply(props.caseId, input, idempotencyKey)
    lastBody = ''
    purpose.value = ''
    requested.value = 1
    success.value = '资源申请已提交'
    await load(0)
  } catch (e) { error.value = describeError(e) }
  finally { busy.value = false }
}

async function detail(id: ApiId) {
  action.value = undefined
  error.value = ''
  try { selected.value = await resourceApi.detail(id) }
  catch (e) { error.value = describeError(e) }
}

function choices(entry: ResourceEntry): ResourceAction[] {
  if (entry.canReview) return entry.canApprove ? ['APPROVE', 'REJECT'] : ['REJECT']
  if (!entry.canSettle) return []
  const options: ResourceAction[] = []
  if (entry.canUse && entry.usedQuantity < entry.approvedQuantity) options.push('USE')
  if (entry.outstandingQuantity > 0) options.push('RETURN', 'CONSUME')
  else options.push('CLOSE')
  return options
}

function choose(next: ResourceAction) {
  action.value = next
  note.value = ''
  amount.value = 1
}

async function update() {
  const entry = selected.value, next = action.value
  if (!entry || !next || !note.value.trim() || busy.value) return
  busy.value = true
  error.value = ''
  success.value = ''
  try {
    await resourceApi.change(entry.id, next, next === 'REJECT' || next === 'CLOSE' ? 0 : amount.value, note.value.trim(), entry.version)
    success.value = '资源记录已更新'
    await detail(entry.id)
    await load()
  } catch (e) {
    const message = describeError(e)
    await detail(entry.id)
    await load()
    error.value = message
  } finally { busy.value = false }
}

onMounted(() => void load())
watch(() => props.accessVersion, () => void load(0))
</script>

<template>
  <section class="resources" aria-label="救助资源">
    <h3>救助资源</h3>
    <p v-if="error" class="feedback error" role="alert">{{ error }} <button type="button" @click="error = ''; load()">刷新资源</button></p>
    <p v-if="success" role="status">{{ success }}</p>
    <p v-if="loading" role="status">正在加载资源…</p>
    <form v-if="data?.canApply" @submit.prevent="apply">
      <h4>申请资源</h4>
      <label>资源类别 <select v-model="category"><option v-for="(label,key) in categories" :key="key" :value="key">{{ label }}</option></select></label>
      <label>申请数量 <input v-model.number="requested" type="number" min="1" max="2147483647" required /></label>
      <label>资源用途或费用说明 <textarea v-model="purpose" required maxlength="1000" rows="2" /></label>
      <button class="primary-action" :disabled="busy || loading">提交资源申请</button>
    </form>
    <ul v-if="data?.summary.length" aria-label="资源申请汇总">
      <li v-for="item in data.summary" :key="item.status">{{ resourceStatuses[item.status] }} {{ item.count }} 项</li>
    </ul>
    <p v-if="data && !data.items.length">暂无可查看的资源申请。</p>
    <article v-for="entry in data?.items" :key="String(entry.id)">
      <h4>{{ categories[entry.category] }} · {{ resourceStatuses[entry.status] }}</h4>
      <p>{{ entry.purpose }}</p>
      <p>申请 {{ entry.requestedQuantity }} · 批准 {{ entry.approvedQuantity }} · 领用 {{ entry.usedQuantity }} · 待归还或核销 {{ entry.outstandingQuantity }}</p>
      <button type="button" :disabled="busy || loading" @click="detail(entry.id)">资源详情与记录</button>
      <section v-if="selected?.id === entry.id" aria-label="资源详情">
        <p>申请人 {{ selected.applicantId }} · 已归还 {{ selected.returnedQuantity }} · 已耗用 {{ selected.consumedQuantity }}</p>
        <div v-if="choices(selected).length" class="toolbar-actions">
          <button v-for="option in choices(selected)" :key="option" type="button" :disabled="busy" @click="choose(option)">{{ resourceActions[option] }}</button>
        </div>
        <form v-if="action" @submit.prevent="update">
          <label v-if="action !== 'REJECT' && action !== 'CLOSE'">操作数量 <input v-model.number="amount" type="number" min="1" max="2147483647" required /></label>
          <label>资源操作说明 <textarea v-model="note" required maxlength="1000" rows="2" /></label>
          <div class="toolbar-actions"><button :disabled="busy">确认{{ resourceActions[action] }}</button><button type="button" @click="action = undefined">取消操作</button></div>
        </form>
        <ol><li v-for="record in selected.history" :key="record.version">
          {{ record.action === 'APPLY' ? '提交申请' : resourceActions[record.action] }} · {{ record.quantity }} · {{ record.reason }} · {{ new Date(record.createdAt).toLocaleString() }}
        </li></ol>
        <button type="button" @click="selected = undefined; action = undefined">收起资源详情</button>
      </section>
    </article>
    <PaginationBar v-if="data" :page="data.page" :size="data.size" :total="data.total" :disabled="loading || busy" @change="load" />
  </section>
</template>

<style scoped>
.resources { border-top: 1px solid #ddd; margin-top: 1.5rem; padding-top: 1rem; display: grid; gap: 1rem; }
.resources form, .resources article { border: 1px solid #ddd; border-radius: .75rem; padding: 1rem; display: grid; gap: .6rem; min-width: 0; }
.resources label { display: grid; gap: .35rem; }
.resources :is(h4, p, li) { overflow-wrap: anywhere; }
.resources article section { display: grid; gap: .6rem; }
.resources :is(input, select, textarea) { max-width: 100%; }
</style>
