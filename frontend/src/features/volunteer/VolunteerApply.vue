<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { describeError } from '@/api/errors'
import { useSessionStore } from '@/stores/session'
import { capabilities, capabilityName, statusLabels, validateApplication, volunteerApi, type Application, type Capability } from './applications'
const session = useSessionStore()
const application = ref<Application>()
const selected = ref<Capability[]>([])
const reason = ref('')
const loading = ref(true)
const saving = ref(false)
const failure = ref('')
const formError = ref('')
const notice = ref('')
async function load() {
  loading.value = true
  failure.value = ''
  try {
    application.value = (await volunteerApi.mine())[0]
    if (application.value?.status === 'APPROVED') await session.identify()
  } catch (e) { failure.value = describeError(e) }
  finally { loading.value = false }
}
async function submit() {
  if (saving.value) return
  formError.value = validateApplication({ capabilities: selected.value, reason: reason.value })
  if (formError.value) return
  saving.value = true
  notice.value = ''
  try {
    await volunteerApi.apply({ capabilities: selected.value, reason: reason.value })
    notice.value = '申请已提交。审核结果会显示在这里。'
    await load()
  } catch (e) {
    formError.value = describeError(e)
    if (isAxiosError(e) && e.response?.status === 409) await load()
  } finally { saving.value = false }
}
onMounted(load)
</script>
<template>
  <div class="volunteer-page">
    <header class="page-heading"><div><h1>志愿者申请</h1></div></header>
    <p v-if="notice" class="feedback success" role="status">{{ notice }}</p>
    <div class="application-layout">
      <section class="surface form-surface" :aria-busy="loading">
        <p v-if="loading" class="empty-state" role="status">正在读取你的申请…</p>
        <div v-else-if="failure" class="empty-state"><p role="alert">{{ failure }}</p><button class="secondary-button" @click="load">重新加载</button></div>
        <template v-else>
          <div v-if="application" class="application-summary">
            <span class="status-pill" :class="application.status.toLowerCase()">{{ statusLabels[application.status] }}</span>
            <h2>{{ application.status === 'APPROVED' ? '志愿者资格已生效' : application.status === 'PENDING' ? '申请已提交' : '请调整后重新申请' }}</h2>
            <div class="tag-list"><span v-for="code in application.capabilities" :key="code" class="soft-tag">{{ capabilityName(code) }}</span></div>
            <dl class="summary-details"><dt>申请说明</dt><dd>{{ application.reason }}</dd><template v-if="application.reviewReason"><dt>审核意见</dt><dd>{{ application.reviewReason }}</dd></template></dl>
            <button class="secondary-button" :disabled="saving" @click="load">刷新申请状态</button>
          </div>
          <div v-else-if="session.roles.includes('VOLUNTEER')" class="empty-state"><span class="status-pill approved">已有志愿者资格</span><h2>无需重复申请</h2></div>
          <form v-if="(!application || application.status === 'REJECTED') && !session.roles.includes('VOLUNTEER')" class="application-form" @submit.prevent="submit">
            <div class="section-title"><span class="step-number">1</span><div><h2>服务意向 <span class="heading-hint">可多选</span></h2></div></div>
            <fieldset class="capability-grid" :disabled="saving"><legend class="sr-only">志愿服务意向</legend>
              <label v-for="item in capabilities" :key="item.code" class="capability-card" :class="{ selected: selected.includes(item.code) }">
                <input v-model="selected" type="checkbox" :value="item.code" /><span><strong>{{ item.name }}</strong><small>{{ item.description }}</small></span>
              </label>
            </fieldset>
            <div class="section-title"><span class="step-number">2</span><div><h2>申请说明</h2></div></div>
            <label class="sr-only" for="application-reason">申请说明</label>
            <textarea id="application-reason" v-model="reason" rows="5" maxlength="1000" :disabled="saving" placeholder="请说明可参与的时段和相关经验" aria-describedby="reason-help" />
            <div id="reason-help" class="field-hint"><span>请勿填写身份证、手机号等私密信息。</span><span>{{ reason.length }} / 1000</span></div>
            <p v-if="formError" class="feedback error" role="alert">{{ formError }}</p>
            <div class="form-footer"><button class="primary-action" :disabled="saving">{{ saving ? '正在提交…' : application ? '重新提交申请 →' : '提交志愿者申请 →' }}</button></div>
          </form>
        </template>
      </section>
      <aside class="context-aside"><span class="aside-sun" aria-hidden="true">☀</span><h2>从擅长的小事开始</h2><p>按自己的时间和经验选择服务意向，审核通过后即可参与协作。</p><RouterLink to="/animals">认识校园里的小邻居 →</RouterLink></aside>
    </div>
  </div>
</template>
