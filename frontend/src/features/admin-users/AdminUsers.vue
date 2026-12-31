<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { accounts, changeStatus, describe, history, type Account, type Entry, type Page } from './accounts'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const input = ref('')
const keyword = ref('')
const status = ref('')
const results = ref<Page<Account>>()
const entries = ref<Page<Entry>>()
const selected = ref<Account>()
const dialog = ref<HTMLDialogElement>()
const mode = ref<'history' | 'change'>('history')
const reason = ref('')
const notice = ref('')
const failure = ref('')
const modalError = ref('')
const saving = ref(false)
const loading = ref(false)
const action = computed(() => selected.value?.status === 'ACTIVE' ? '禁用' : '恢复')
let request = 0
let historyRequest = 0

async function load(page = 0) {
  const current = ++request
  loading.value = true
  failure.value = ''
  try {
    const data = await accounts(keyword.value, status.value, page)
    if (request !== current) return
    if (!data.items.length && page > 0) return await load(page - 1)
    results.value = data
  } catch (e) {
    if (current === request) {
      results.value = undefined
      failure.value = describe(e)
    }
  } finally {
    if (current === request) loading.value = false
  }
}

function search() {
  keyword.value = input.value
  notice.value = ''
  load()
}

async function log(page = 0) {
  const id = ++historyRequest
  entries.value = undefined
  modalError.value = ''
  try {
    const data = await history(selected.value!.id, page)
    if (id === historyRequest) entries.value = data
  } catch (e) {
    if (id === historyRequest) modalError.value = describe(e)
  }
}

function open(user: Account, view: 'change' | 'history') {
  historyRequest++
  selected.value = user
  mode.value = view
  modalError.value = reason.value = notice.value = ''
  if (view === 'history') log()
  dialog.value?.showModal()
}

async function save() {
  if (!selected.value || saving.value) return
  saving.value = true
  modalError.value = ''
  try {
    await changeStatus(selected.value, reason.value)
    notice.value = `已${action.value}账号 ${selected.value.username}`
    dialog.value?.close()
    await load(results.value?.page)
  } catch (e) {
    if (isAxiosError(e) && [404, 409].includes(e.response?.status ?? 0)) {
      dialog.value?.close()
      notice.value = describe(e)
      await load(results.value?.page)
    } else modalError.value = describe(e)
  } finally {
    saving.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <section class="users">
    <h1>账号管理</h1>
    <form class="account-toolbar" @submit.prevent="search"><label><span class="sr-only">搜索账号</span><input v-model="input" type="search" maxlength="40" placeholder="搜索用户名或昵称" /></label><label><span class="sr-only">账号状态</span><select v-model="status" @change="search"><option value="">全部状态</option><option value="ACTIVE">正常</option><option value="DISABLED">已禁用</option></select></label><button class="solid" :disabled="loading">查询</button><span v-if="results" class="toolbar-count">共 {{ results.total }} 个账号</span></form>
    <div class="account-layout"><div class="account-results" :aria-busy="loading">
    <p role="status" v-if="notice">{{ notice }}</p>
    <p role="alert" v-if="failure">{{ failure }} <button @click="load()">重试</button></p>
    <p v-else-if="loading">正在查询账号…</p>
    <div class="sheet" v-else-if="results">
      <div class="row labels"><span>用户</span><span>身份</span><span>状态</span><span>操作</span></div>
      <p v-if="!results.total">没有符合条件的账号，请调整筛选条件。</p>
      <div class="row" v-for="user in results.items" :key="user.id">
        <div><strong>{{ user.nickname }}</strong> {{ session.userId === String(user.id) ? '（我）' : '' }}
          <small>@{{ user.username }}</small></div>
        <span>{{ user.admin ? '管理员' : '非管理员' }}</span>
        <span class="badge" :class="{ off: user.status === 'DISABLED' }">{{ user.status === 'ACTIVE' ? '正常' : '已禁用' }}</span>
        <div class="actions">
          <button @click="open(user, 'history')">历史</button>
          <button :disabled="String(user.id) === session.userId" :class="{ danger: user.status === 'ACTIVE' }"
            @click="open(user, 'change')">{{ user.status === 'ACTIVE' ? '禁用' : '恢复' }}</button>
        </div>
      </div>
      <footer>共 {{ results.total }} 个账号
        <button :disabled="!results.page" @click="load(results.page - 1)">上一页</button>
        <button :disabled="(results.page+1)*results.size >= results.total" @click="load(results.page + 1)">下一页</button>
      </footer>
    </div>
    </div></div>
    <dialog ref="dialog" aria-labelledby="title" @cancel="saving && $event.preventDefault()">
      <h2 id="title">{{ mode === 'history' ? '操作历史' : action + '账号' }}</h2>
      <strong>{{ selected?.nickname }} · @{{ selected?.username }}</strong>
      <p role="alert" v-if="modalError">{{ modalError }}</p>
      <form v-if="mode === 'change'" @submit.prevent="save">
        <span>{{ action === '禁用' ? '该用户的所有设备将立即退出，恢复前无法登录。' : '恢复后，用户需要重新登录。' }}</span>
        <label>操作原因<textarea v-model="reason" required maxlength="1000" rows="4" placeholder="填写原因，将保存到操作历史" /></label>
        <footer><button type="button" :disabled="saving" @click="dialog?.close()">取消</button>
          <button class="solid" :class="{ destructive: action === '禁用' }" :disabled="saving || !reason.trim()">
            {{ saving ? '提交中…' : '确认' + action }}</button></footer>
      </form>
      <template v-else>
        <p v-if="!entries && !modalError">正在读取历史…</p>
        <p v-if="entries && !entries.total">暂无状态变更记录。</p>
        <article v-for="(entry,i) in entries?.items" :key="i">
          <b>{{ entry.action === 'DISABLE' ? '禁用' : '恢复' }}</b> · {{ entry.operator }}
          <small>{{ new Date(entry.createdAt).toLocaleString() }}</small>{{ entry.reason }}
        </article>
        <footer>
          <template v-if="entries && entries.total > entries.size">
            <button :disabled="!entries.page" @click="log(entries.page-1)">上一页</button>
            <button :disabled="(entries.page+1)*entries.size >= entries.total" @click="log(entries.page+1)">下一页</button>
          </template>
          <button class="solid" @click="dialog?.close()">关闭</button>
        </footer>
      </template>
    </dialog>
  </section>
</template>

<style scoped>
.users { color:#203d35; overflow-wrap:anywhere }
h1 { font-size:32px; margin:8px 0 24px }
.filters { display:grid; grid-template-columns: minmax(0,1fr) auto auto; gap:10px; margin-bottom:20px }
button,select,textarea { font:inherit; border:1px solid #ccdad3; border-radius:8px; color:#176b4d; background:white; padding:9px 14px }
textarea { width:100%; resize:vertical; color:inherit }
button:not(:disabled),select { cursor:pointer }
button:hover:not(:disabled) { box-shadow:0 0 0 2px #acd6c5 }
button:disabled { opacity:.48 }
.solid { background:#176b4d; color:white; border-color:transparent }
.danger,[role=alert] { color:#a4312c }
.destructive { background:#a4312c }
.sheet,dialog { background:white; border:1px solid #dce5df; border-radius:16px; overflow:hidden }
.sheet>p { padding:16px }
.row { display:grid; grid-template-columns:2fr 1fr 1fr 150px; align-items:center; padding:16px 24px; gap:12px; border-bottom:1px solid #e5ece8 }
.labels { background:#e9f1ec; color:#496458; font-size:14px }
small { display:block; color:#60736a; margin-top:4px }
.badge { background:#e1f5eb; color:#126043; padding:4px 12px; border-radius:20px; width:fit-content; font-size:14px }
.off { background:#fbeae6; color:#99392e }
footer,.actions { display:flex; align-items:center; justify-content:flex-end; flex-wrap:wrap; gap:10px }
footer { padding:16px; font-size:14px }
dialog { padding:24px; width:min(460px,94vw); max-height:85vh; overflow:auto; color:inherit }
dialog::backdrop { background:#112c2580 }
dialog footer { padding:16px 0 0 }
h2 { margin-top:0 }
article { border-top:1px solid #dce5df; margin-top:16px; padding-top:16px; line-height:1.7 }
@media(max-width:680px){
  .filters { grid-template-columns:1fr auto }
  input { grid-column:1/-1 }
  .labels { display:none }
  .row:not(.labels) { grid-template-columns:1fr auto; padding:16px; font-size:14px }
  .actions button { padding:8px 11px }
}
</style>
