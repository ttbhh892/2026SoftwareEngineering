<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { isAxiosError } from 'axios'
import { describeError } from '@/api/errors'
import { speciesLabels, type Page, type Species } from '@/features/animals/api'
import AnimalTargetPicker from '@/features/animals/AnimalTargetPicker.vue'
import { clueApi, clueStatuses, reviewDecisions, formatTime, type Clue, type ReviewDecision, type ApprovalDecision } from './api'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import ClueSummary from './ClueSummary.vue'
const route = useRoute(), approval = computed(() => Boolean(route.meta.approval))
const results = ref<Page<Clue>>(), selected = ref<Clue>(), loading = ref(false), detailLoading = ref(false), saving = ref(false)
const failure = ref(''), error = ref(''), notice = ref(''), sort = ref('createdAt,asc')
const decision = ref<ReviewDecision>('RECOMMEND_CREATE_ANIMAL'), target = ref(''), note = ref('')
const approveDecision = ref<ApprovalDecision>('APPROVE_CREATE_ANIMAL'), species = ref<Species | ''>(''), displayName = ref('')
const detailHeading = ref<HTMLHeadingElement>()
const attachmentsReady = ref(false)
let sequence = 0, detailSequence = 0
const needsReason = computed(() => approval.value ? approveDecision.value === 'RETURN_FOR_REVIEW' : ['REQUEST_MORE_INFO','REJECT','MARK_EXPIRED'].includes(decision.value))
watch([decision, target, note, approveDecision, species, displayName], () => { error.value = '' })
async function load(page = 0) {
  const current = ++sequence; loading.value = true; failure.value = ''
  try {
    const data = await clueApi.list(approval.value ? 'PENDING_APPROVAL' : 'VERIFICATION', page, '', sort.value)
    if (current !== sequence) return
    if (!data.items.length && page > 0) return await load(page - 1)
    results.value = data
  } catch (e) { if (current === sequence) { failure.value = describeError(e); results.value = undefined } }
  finally { if (current === sequence) loading.value = false }
}
async function open(item: Clue) {
  if (saving.value) return
  const current = ++detailSequence; selected.value = undefined; detailLoading.value = true; error.value = ''; note.value = ''; target.value = ''; species.value = ''; displayName.value = ''
  try {
    const data = await clueApi.detail(item.id); if (current !== detailSequence) return
    selected.value = data; attachmentsReady.value = !data.mediaIds.length; decision.value = 'RECOMMEND_CREATE_ANIMAL'
    approveDecision.value = data.recommendation === 'RECOMMEND_LINK_ANIMAL' ? 'APPROVE_LINK_ANIMAL' : 'APPROVE_CREATE_ANIMAL'
    await nextTick(); detailHeading.value?.focus()
  } catch (e) { if (current === detailSequence) error.value = describeError(e) }
  finally { if (current === detailSequence) detailLoading.value = false }
}
function close() { if (!saving.value) { detailSequence++; selected.value = undefined; detailLoading.value = false; error.value = '' } }
async function submit() {
  if (!selected.value || saving.value || !attachmentsReady.value) return
  const item = selected.value; error.value = ''
  if (needsReason.value && !note.value.trim()) { error.value = '请填写处理原因'; return }
  if (!approval.value && decision.value === 'RECOMMEND_LINK_ANIMAL' && !target.value) { error.value = '请选择关联的动物档案'; return }
  if (approval.value && approveDecision.value === 'APPROVE_CREATE_ANIMAL' && !species.value) { error.value = '请明确选择动物种类'; return }
  if (note.value.length > 1000 || displayName.value.length > 100) { error.value = '输入内容过长，请调整后提交'; return }
  saving.value = true
  try {
    if (approval.value) await clueApi.approve(item.id, { decision: approveDecision.value, version: item.version,
      ...(note.value.trim() ? { reason: note.value.trim() } : {}),
      ...(approveDecision.value === 'APPROVE_LINK_ANIMAL' && item.targetAnimalId ? { targetAnimalId: item.targetAnimalId } : {}),
      ...(approveDecision.value === 'APPROVE_CREATE_ANIMAL' ? { species: species.value as Species, ...(displayName.value.trim() ? { displayName: displayName.value.trim() } : {}) } : {}),
    })
    else await clueApi.review(item.id, { decision: decision.value, version: item.version,
      ...(note.value.trim() ? { note: note.value.trim() } : {}),
      ...(decision.value === 'RECOMMEND_LINK_ANIMAL' ? { targetAnimalId: target.value } : {}),
    })
    notice.value = approval.value ? (approveDecision.value === 'RETURN_FOR_REVIEW' ? '已退回志愿者继续核实。' : '已批准，动物档案已更新。') : '核实决定已保存。建议新建或关联的线索仍须管理员批准。'
    detailSequence++; selected.value = undefined; await load(results.value?.page)
  } catch (e) {
    if (isAxiosError(e) && e.response?.status === 409) {
      detailSequence++; selected.value = undefined
      notice.value = '记录已发生变化。列表已刷新，请重新选择并确认，不会自动重试。'
      await load(results.value?.page)
    } else error.value = describeError(e)
  } finally { saving.value = false }
}
watch(() => route.path, () => { close(); notice.value = ''; sort.value = 'createdAt,asc'; load() }, { immediate: true })
</script>
<template>
  <header class="page-heading"><h1>{{ approval ? '线索最终批准' : '动物线索核实' }}</h1><span class="status-pill neutral">{{ approval ? '管理员' : '志愿者协作' }}</span></header><p v-if="notice" role="status" class="feedback">{{ notice }}</p>
  <div class="review-workbench"><section class="surface list-surface"><div class="list-toolbar"><h2>{{ approval ? '待批准建议' : '待核实线索' }} <span v-if="results" class="count-badge">{{ results.total }}</span></h2><div class="toolbar-actions"><label><span class="sr-only">排列顺序</span><select v-model="sort" :disabled="saving" @change="load()"><option value="createdAt,asc">最早提交优先</option><option value="createdAt,desc">最新提交优先</option></select></label><button class="secondary-button" :disabled="loading || saving" @click="close(); load(results?.page)">刷新</button></div></div>
    <PageState v-if="loading || failure || !results?.items.length" :loading="loading" :error="failure" :title="approval ? '暂时没有待批准建议' : '暂时没有需要核实的线索'" @retry="load()" />
    <template v-else><button v-for="item in results.items" :key="String(item.id)" class="clue-list-row" :class="{ selected: String(selected?.id) === String(item.id) }" :disabled="saving" @click="open(item)"><span class="status-pill pending">{{ clueStatuses[item.status] }}</span><strong>{{ item.appearance }}</strong><span class="muted">{{ formatTime(item.foundAt) }}</span><span aria-hidden="true">→</span></button><PaginationBar :page="results.page" :size="results.size" :total="results.total" :disabled="saving" @change="close(); load($event)" /></template>
  </section><aside class="surface detail-surface"><template v-if="selected"><div class="dialog-heading"><h2 ref="detailHeading" tabindex="-1">{{ approval ? '批准前确认' : '核实与处理' }}</h2><button class="icon-button" aria-label="关闭线索详情" :disabled="saving" @click="close">×</button></div><ClueSummary :clue="selected" @media-ready="attachmentsReady = $event" /><p v-if="!attachmentsReady" class="feedback" role="status">请等待附件加载；附件不可读取时，暂不能提交处理。</p>
    <form class="review-decision-form" @submit.prevent="submit" novalidate><template v-if="!approval"><label>核实决定<select v-model="decision" :disabled="saving" @change="target = ''"><option v-for="(label, code) in reviewDecisions" :key="code" :value="code">{{ label }}</option></select></label><AnimalTargetPicker v-if="decision === 'RECOMMEND_LINK_ANIMAL'" v-model="target" :disabled="saving" /></template>
      <template v-else><label>最终决定<select v-model="approveDecision" :disabled="saving"><option v-if="selected.recommendation === 'RECOMMEND_CREATE_ANIMAL'" value="APPROVE_CREATE_ANIMAL">批准新建档案</option><option v-if="selected.recommendation === 'RECOMMEND_LINK_ANIMAL'" value="APPROVE_LINK_ANIMAL">批准关联已有档案</option><option value="RETURN_FOR_REVIEW">退回继续核实</option></select></label>
        <template v-if="approveDecision === 'APPROVE_CREATE_ANIMAL'"><label>动物种类<select v-model="species" :disabled="saving"><option value="">请选择种类</option><option v-for="(label, code) in speciesLabels" :key="code" :value="code">{{ label }}</option></select></label><label>档案名称 <span class="heading-hint">选填</span><input v-model="displayName" maxlength="100" :disabled="saving" /></label></template>
        <RouterLink v-if="approveDecision === 'APPROVE_LINK_ANIMAL' && selected.targetAnimalId" :to="`/animals/${selected.targetAnimalId}`">查看已建议的关联档案 →</RouterLink>
      </template>
      <label>处理说明 <span v-if="!needsReason" class="heading-hint">选填</span><textarea v-model="note" rows="3" maxlength="1000" :disabled="saving" :required="needsReason" /></label><p v-if="error" role="alert">{{ error }}</p><button class="primary-action" :disabled="saving || !attachmentsReady">{{ saving ? '正在保存…' : approval ? (approveDecision === 'RETURN_FOR_REVIEW' ? '确认退回' : '确认批准') : '保存核实决定' }}</button>
    </form></template><PageState v-else-if="detailLoading || error" :loading="detailLoading" :error="error" @retry="close(); load(results?.page)" /><div v-else class="detail-placeholder"><span aria-hidden="true">☀</span><h2>每条线索，都值得认真确认</h2><p>从左侧选择一条线索开始处理。</p></div></aside></div>
</template>
