<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { isAxiosError } from 'axios'
import { useSessionStore } from '@/stores/session'
import { communityApi, parseTopics, postError, PostSubmission, type CommunityPost, type CommunityCapabilities } from './api'
import { describeError } from '@/api/errors'
import PageState from '@/components/PageState.vue'
import ReferencePicker from './ReferencePicker.vue'
import CommunityImageUploader from './CommunityImageUploader.vue'
import type { ApiId } from '@/api/auth'
const animalId = ref<ApiId | ''>(''), mediaIds = ref<ApiId[]>([]), extraType = ref<'NONE' | 'RESCUE' | 'ADOPTION'>('NONE'), extraId = ref<ApiId | ''>(''), uploading = ref(false)
const route = useRoute(), router = useRouter(), session = useSessionStore(), edit = computed(() => Boolean(route.params.id))
const post = ref<CommunityPost>(), capabilities = ref<CommunityCapabilities>(), content = ref(''), topics = ref(''), loading = ref(true), failure = ref(''), error = ref(''), saving = ref(false), conflict = ref(false)
const keys = new PostSubmission(); let sequence = 0
async function load() {
  const current = ++sequence; loading.value = true; failure.value = ''; error.value = ''; conflict.value = false
  try {
    const [available, existing] = await Promise.all([communityApi.capabilities(), edit.value ? communityApi.get(String(route.params.id)) : Promise.resolve(undefined)])
    if (current !== sequence) return
    if (existing && String(existing.authorId) !== session.userId) throw new Error('只能编辑本人的动态')
    capabilities.value = available; post.value = existing; content.value = existing?.content || ''; topics.value = existing?.topics.join('，') || ''; animalId.value = existing?.animalId || ''; mediaIds.value = [...existing?.mediaIds || []]; extraType.value = existing?.referenceType === 'RESCUE' || existing?.referenceType === 'ADOPTION' ? existing.referenceType : 'NONE'; extraId.value = extraType.value === 'NONE' ? '' : existing?.referenceId || ''
  } catch (e) { if (current === sequence) failure.value = describeError(e) }
  finally { if (current === sequence) loading.value = false }
}
async function submit() {
  if (saving.value || uploading.value || conflict.value || !capabilities.value?.publicText) return
  const input = { content: content.value, topics: parseTopics(topics.value), animalId: animalId.value, mediaIds: [...mediaIds.value], ...(extraType.value === 'RESCUE' && extraId.value ? { rescueEventId: extraId.value } : {}), ...(extraType.value === 'ADOPTION' && extraId.value ? { adoptionRelationId: extraId.value } : {}) }; if (extraType.value !== 'NONE' && !extraId.value) { error.value = '请选择补充关联记录'; return } error.value = postError(input); if (error.value) return
  saving.value = true
  try {
    const id = edit.value && post.value ? (await communityApi.edit(post.value, input), post.value.id) : (await communityApi.create(input, keys.for(input))).id
    await router.replace(`/community/${id}`)
  } catch (e) { error.value = describeError(e); if (isAxiosError(e) && e.response?.status === 409) conflict.value = true }
  finally { saving.value = false }
}
watch(() => route.path, load, { immediate: true })
watch([content, topics], () => { if (!conflict.value) error.value = '' })
</script>
<template>
  <header class="page-heading"><h1>{{ edit ? '编辑我的分享' : '分享校园日常' }}</h1><RouterLink class="secondary-button" to="/community">返回社区</RouterLink></header>
  <PageState v-if="loading || failure" :loading="loading" :error="failure" @retry="load" />
  <div v-else class="form-aside-layout"><section class="surface"><form class="post-editor" @submit.prevent="submit" novalidate><span class="status-pill approved">公开动态</span><p v-if="!capabilities?.publicText" role="status" class="feedback">关联动物服务尚未接通，暂时无法发布。</p><ReferencePicker v-model="animalId" type="ANIMAL" label="关联动物" @update:model-value="extraId = ''" :disabled="saving || !capabilities?.referenceTypes.includes('ANIMAL')" /><label>补充关联 <span class="heading-hint">选填</span><select v-model="extraType" :disabled="saving" @change="extraId = ''"><option value="NONE">不补充关联</option><option value="RESCUE" :disabled="!capabilities?.referenceTypes.includes('RESCUE')">救助事件</option><option value="ADOPTION" :disabled="!capabilities?.referenceTypes.includes('ADOPTION')">领养记录</option></select></label><ReferencePicker v-if="extraType !== 'NONE'" v-model="extraId" :type="extraType" :animal-id="animalId" :label="extraType === 'RESCUE' ? '救助事件' : '领养记录'" :disabled="saving || !animalId" /><label>分享内容<textarea v-model="content" rows="9" maxlength="5000" :disabled="saving" placeholder="今天在校园里，有什么温暖的小事？" /><small>{{ content.length }} / 5000</small></label><label>话题 <span class="heading-hint">选填</span><input v-model="topics" :disabled="saving" placeholder="例如：校园日常，理性关爱" /><small>用逗号分隔，最多 5 个，每个不超过 24 字。</small></label><div><h3>日常照片 <span class="heading-hint">选填</span></h3><CommunityImageUploader v-model="mediaIds" :disabled="saving || !capabilities?.communityImages" @busy="uploading = $event" /><p v-if="!capabilities?.communityImages" class="muted">图片服务接通后开放上传。</p></div><p v-if="error" role="alert" class="feedback error">{{ error }}</p><button v-if="conflict" class="secondary-button" type="button" @click="load">重新加载后再编辑</button><footer class="form-footer"><button class="primary-action" :disabled="saving || uploading || conflict || !capabilities?.publicText">{{ saving ? '正在保存…' : edit ? '保存修改' : '发布分享' }}</button></footer></form></section><aside class="context-aside"><span class="aside-sun" aria-hidden="true">☀</span><h2>真实、友善，也保护隐私</h2><p>不填写动物精确位置、个人联系方式或未经核实的信息。</p><p>选择对应动物，让关爱与近况有迹可循。</p></aside></div>
</template>
