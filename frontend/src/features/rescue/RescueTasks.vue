<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import type { ApiId } from '@/api/auth'
import type { Page } from '@/features/animals/api'
import { describeError } from '@/api/errors'
import PaginationBar from '@/components/PaginationBar.vue'
import { rescueApi, taskTypes, taskCapabilities, taskStatuses, type RescueTask, type TaskCreate } from './api'

const props = defineProps<{ caseId: ApiId }>()
const emit = defineEmits<{ membershipChange: [] }>()
const data = ref<Page<RescueTask> & { canManage: boolean }>()
const page = ref(0), loading = ref(false), saving = ref(false), error = ref(''), success = ref('')
const taskType = ref<TaskCreate['taskType']>('TRANSPORT'), capability = ref<TaskCreate['requiredCapability']>('TRANSPORT')
const deadline = ref(''), goal = ref(''), reason = ref(''), volunteerId = ref(''), initialLeader = ref('')
const fixedCapabilities: Partial<Record<TaskCreate['taskType'], TaskCreate['requiredCapability']>> = {
  TRANSPORT: 'TRANSPORT', MEDICAL: 'MEDICAL_ASSIST', FOSTER: 'FOSTER',
}
watch(taskType, type => { if (fixedCapabilities[type]) capability.value = fixedCapabilities[type] })
const filterStatus = ref(''), mine = ref(false)
const privateScope = ref<NonNullable<TaskCreate['privateScope']>>('MANAGERS_ONLY')
const selected = ref<RescueTask>()
const action = ref<'leave' | 'assign' | 'start' | 'resume' | 'pause' | 'cancel'>()
const actionLabels = { leave: '退出任务', assign: '安排接手', start: '开始执行', resume: '恢复执行', pause: '暂停任务', cancel: '取消任务' }
const historyLabels: Record<string, string> = { CREATE_TASK: '创建', JOIN_TASK: '加入', LEAVE_TASK: '退出', ASSIGN_TASK: '安排接手', START_TASK: '开始执行', RESUME_TASK: '恢复执行', PAUSE_TASK: '暂停', CANCEL_TASK: '取消' }
async function load(next = page.value) {
  loading.value = true; page.value = next
  try {
    data.value = await rescueApi.tasks(props.caseId, next, filterStatus.value, mine.value)
    if (selected.value) {
      selected.value = data.value.items.some(task => task.id === selected.value?.id)
        ? await rescueApi.task(selected.value.id) : undefined
    }
  }
  catch (e) { error.value = describeError(e) }
  finally { loading.value = false }
}
async function run(action: () => Promise<unknown>, message: string) {
  if (saving.value) return
  saving.value = true; error.value = ''; success.value = ''
  try { await action(); success.value = message; await load() }
  catch (e) { error.value = describeError(e); await load() }
  finally { saving.value = false }
}
async function create() {
  const date = new Date(deadline.value)
  if (!Number.isFinite(date.getTime()) || date.getTime() <= Date.now()) { error.value = '请选择未来的截止时间'; return }
  await run(async () => {
    await rescueApi.createTask(props.caseId,{ taskType: taskType.value, requiredCapability: capability.value, deadline: date.toISOString(), goal: goal.value.trim() || undefined, leaderId: initialLeader.value.trim() || undefined, privateScope: privateScope.value })
    goal.value = ''; deadline.value = ''; initialLeader.value = ''; page.value = 0
  },'子任务已创建')
}
function join(task: RescueTask) {
  return run(async () => { await rescueApi.joinTask(task.id); emit('membershipChange') }, '已加入子任务')
}
async function show(task: RescueTask) {
  error.value = ''
  action.value = undefined
  try { selected.value = await rescueApi.task(task.id) }
  catch (e) { error.value = describeError(e) }
}

async function prepare(task: RescueTask, next: NonNullable<typeof action.value>) {
  await show(task)
  if (selected.value?.id !== task.id || error.value) return
  action.value = next
  reason.value = ''
  volunteerId.value = ''
}

function submitAction() {
  const task = selected.value, next = action.value, note = reason.value.trim()
  if (!task || !next || !note) return
  return run(async () => {
    if (next === 'leave') {
      await rescueApi.leaveTask(task.id, note, task.version)
      emit('membershipChange')
    }
    if (next === 'assign') {
      await rescueApi.assignTask(task.id, volunteerId.value.trim(), note, task.version)
      emit('membershipChange')
    }
    if (next !== 'assign' && next !== 'leave') {
      await rescueApi.transitionTask(task.id, next, note, task.version)
      if (next === 'cancel') emit('membershipChange')
    }
    action.value = undefined
  }, {
    leave: '已退出，参与历史已保留', assign: '接手人已安排，任务仍处于暂停状态',
    start: '任务正在执行', resume: '任务正在执行', pause: '任务已暂停', cancel: '任务已取消',
  }[next])
}

function filter() {
  selected.value = undefined
  action.value = undefined
  void load(0)
}
function dateLabel(value: string) { return new Date(value).toLocaleString() }
onMounted(() => { void load() })
</script>

<template>
  <section class="rescue-tasks" aria-label="救助子任务">
    <h3>救助子任务</h3>
    <p v-if="error" class="feedback error" role="alert">{{ error }} <button type="button" @click="error = ''; load()">刷新任务</button></p>
    <p v-if="success" role="status">{{ success }}</p>
    <p v-if="loading" role="status">正在加载任务…</p>
    <form v-if="data?.canManage" class="task-form" @submit.prevent="create">
      <h4>创建子任务</h4>
      <fieldset :disabled="saving || loading">
        <label>任务类型<select v-model="taskType"><option v-for="(label,key) in taskTypes" :key="key" :value="key">{{ label }}</option></select></label>
        <label>所需志愿者能力<select v-model="capability" :disabled="Boolean(fixedCapabilities[taskType])"><option v-for="(label,key) in taskCapabilities" :key="key" :value="key">{{ label }}</option></select></label>
        <label>截止时间<input v-model="deadline" type="datetime-local" required /></label>
        <label>任务目标（选填，仅授权人员可见）<textarea v-model="goal" maxlength="1000" rows="2" /></label>
        <label>指定负责人编号（选填）<input v-model.trim="initialLeader" inputmode="numeric" pattern="[1-9][0-9]*" /></label>
        <label>现场位置与联系方式
          <select v-model="privateScope">
            <option value="MANAGERS_ONLY">仅事件负责人及管理员</option>
            <option value="ACTIVE_PARTICIPANTS">另向当前合格参与者共享</option>
          </select>
        </label>
        <button class="primary-action">创建子任务</button>
      </fieldset>
    </form>
    <div v-if="data" class="toolbar-actions">
      <label>任务状态 <select v-model="filterStatus" :disabled="loading || saving" @change="filter">
        <option value="">全部状态</option>
        <option v-for="(label,key) in taskStatuses" :key="key" :value="key">{{ label }}</option>
      </select></label>
      <label><input v-model="mine" type="checkbox" :disabled="loading || saving" @change="filter" /> 我参与过的任务</label>
    </div>
    <p v-if="!loading && data && !data.items.length">暂无符合条件的子任务。</p>
    <article v-for="task in data?.items" :key="String(task.id)" class="task-item">
      <h4>{{ taskTypes[task.taskType] }} · {{ taskStatuses[task.status] }}</h4>
      <p>能力：{{ taskCapabilities[task.requiredCapability] }} · {{ task.participantCount }} 人参与</p>
      <p>截止：{{ dateLabel(task.deadline) }}</p>
      <p v-if="task.goal">{{ task.goal }}</p>
      <p v-if="task.leaderId">负责人编号：{{ task.leaderId }}</p>
      <button v-if="task.canJoin" type="button" class="primary-action" :disabled="saving || loading" @click="join(task)">{{ task.status === 'WAITING' ? '认领任务' : '加入任务' }}</button>
      <p v-else-if="task.joined">已参与</p>
      <div class="toolbar-actions">
        <button type="button" :disabled="saving || loading" @click="show(task)">任务详情与参与历史</button>
        <button v-if="task.canLeave" type="button" :disabled="saving || loading" @click="prepare(task, 'leave')">退出任务</button>
        <button v-if="task.canAssign" type="button" :disabled="saving || loading" @click="prepare(task, 'assign')">安排接手</button>
        <button v-if="task.canStart" type="button" :disabled="saving || loading" @click="prepare(task, 'start')">开始执行</button>
        <button v-if="task.canResume" type="button" :disabled="saving || loading" @click="prepare(task, 'resume')">恢复执行</button>
        <button v-if="task.canPause" type="button" :disabled="saving || loading" @click="prepare(task, 'pause')">暂停任务</button>
        <button v-if="task.canCancel" type="button" :disabled="saving || loading" @click="prepare(task, 'cancel')">取消任务</button>
      </div>
      <section v-if="selected?.id === task.id" class="task-form">
        <h5>任务详情与参与历史</h5>
        <form v-if="action" class="task-form" @submit.prevent="submitAction">
          <label v-if="action === 'assign'">接手志愿者编号<input v-model.trim="volunteerId" inputmode="numeric" pattern="[1-9][0-9]*" required /></label>
          <label>操作说明<textarea v-model="reason" required maxlength="1000" rows="2" /></label>
          <div class="toolbar-actions"><button :disabled="saving || loading">确认{{ actionLabels[action] }}</button><button type="button" @click="action = undefined">取消操作</button></div>
        </form>
        <template v-if="selected.privateDetails">
          <p v-if="selected.privateDetails.preciseLocation">现场位置：{{ selected.privateDetails.preciseLocation }}</p>
          <p v-if="selected.privateDetails.contact">联系方式：{{ selected.privateDetails.contact }}</p>
        </template>
        <ul v-if="selected.participants?.length">
          <li v-for="participant in selected.participants" :key="String(participant.id)">
            志愿者 {{ participant.userId }} · {{ dateLabel(participant.joinedAt) }} 加入
            <span v-if="participant.leftAt"> · {{ dateLabel(participant.leftAt) }} 退出 · {{ participant.leaveReason }}</span>
          </li>
        </ul>
        <p v-else>暂无可查看的参与记录。</p>
        <details v-if="selected.history?.length"><summary>处理历史</summary><ul>
          <li v-for="entry in selected.history" :key="entry.version">{{ dateLabel(entry.createdAt) }} · {{ historyLabels[entry.action] || entry.action }} · {{ taskStatuses[entry.status] }}<span v-if="entry.reason"> · {{ entry.reason }}</span></li>
        </ul></details>
        <button type="button" @click="selected = undefined; action = undefined">收起详情</button>
      </section>
    </article>
    <PaginationBar v-if="data" v-bind="data" :disabled="loading || saving" @change="load" />
  </section>
</template>

<style scoped>
.rescue-tasks { margin-top: 1.5rem; border-top: 1px solid #ddd; padding-top: 1rem; display: grid; gap: 1rem; }
.task-form, .task-item { border: 1px solid #ddd; border-radius: .75rem; padding: 1rem; display: grid; gap: .6rem; min-width: 0; }
.task-form fieldset { margin: 0; padding: 0; border: 0; display: grid; gap: .8rem; min-width: 0; }
.task-form label { display: grid; gap: .35rem; }
.task-form input, .task-form select, .task-form textarea { max-width: 100%; }
.task-item h4, .task-item p { margin: 0; overflow-wrap: anywhere; }
</style>
