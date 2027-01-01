<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { isAxiosError } from 'axios'
import { useSessionStore } from '@/stores/session'
import { communityApi, type CommunityPost } from './api'
import { describeError } from '@/api/errors'
import { formatTime } from '@/features/clues/api'
import PrivateImage from '@/components/PrivateImage.vue'
import PageState from '@/components/PageState.vue'
const route = useRoute(), router = useRouter(), session = useSessionStore()
const post = ref<CommunityPost>(), loading = ref(true), error = ref(''), actionError = ref(''), removing = ref(false), dialog = ref<HTMLDialogElement>()
const mine = computed(() => post.value && String(post.value.authorId) === session.userId)
let sequence = 0
async function load() {
  const current = ++sequence; loading.value = true; error.value = ''; actionError.value = ''
  try { const data = await communityApi.get(String(route.params.id)); if (current === sequence) post.value = data }
  catch (e) { if (current === sequence) { error.value = describeError(e); post.value = undefined } }
  finally { if (current === sequence) loading.value = false }
}
async function remove() {
  if (!post.value || removing.value) return
  removing.value = true; actionError.value = ''
  try { await communityApi.remove(post.value); dialog.value?.close(); await router.replace('/community/mine') }
  catch (e) { actionError.value = describeError(e); if (isAxiosError(e) && e.response?.status === 409) { dialog.value?.close(); await load(); actionError.value = '分享已发生变化，请核对最新内容后再操作。' } }
  finally { removing.value = false }
}
watch(() => route.params.id, load, { immediate: true })
</script>
<template>
  <RouterLink class="back-link" to="/community">← 返回校园社区</RouterLink><PageState v-if="loading || error" :loading="loading" :error="error" @retry="load" />
  <article v-else-if="post" class="surface community-post-detail"><header class="post-byline"><span class="post-avatar" aria-hidden="true">☀</span><div><h1>校园日常分享</h1><small>{{ mine ? '我的分享' : '校园成员' }} · {{ formatTime(post.createdAt) }}</small></div><span class="status-pill approved">公开动态</span></header><p class="post-full-content preserve-text">{{ post.content }}</p><div v-if="post.mediaIds.length" class="community-photo-grid"><PrivateImage v-for="id in post.mediaIds" :key="String(id)" :id="id" alt="校园动物日常照片" /></div><RouterLink v-if="post.animalId" :to="`/animals/${post.animalId}`" class="community-animal-link">关联动物 #{{ post.animalId }}</RouterLink><p v-if="post.referenceType && post.referenceType !== 'ANIMAL'" class="muted">{{ post.referenceType === 'RESCUE' ? '关联救助事件' : '关联领养记录' }} #{{ post.referenceId }}</p><div class="tag-list"><RouterLink v-for="tag in post.topics" :key="tag" class="soft-tag" :to="{ path: '/community', query: { topic: tag } }"># {{ tag }}</RouterLink></div><footer v-if="mine" class="post-owner-actions"><RouterLink class="secondary-button" :to="`/community/${post.id}/edit`">编辑分享</RouterLink><RouterLink class="secondary-button" :to="`/community/${post.id}/history`">变更记录</RouterLink><button class="secondary-button" @click="dialog?.showModal()">删除分享</button></footer><p v-if="actionError" role="alert">{{ actionError }}</p></article>
  <dialog ref="dialog" class="community-dialog" aria-labelledby="delete-title" @cancel="removing && $event.preventDefault()"><h2 id="delete-title">删除这条分享？</h2><p>删除后不再公开展示，你仍可查看变更记录。</p><p v-if="actionError" role="alert">{{ actionError }}</p><footer class="dialog-actions"><button class="secondary-button" :disabled="removing" @click="dialog?.close()">取消</button><button class="primary-action danger-button" :disabled="removing" @click="remove">{{ removing ? '正在删除…' : '确认删除分享' }}</button></footer></dialog>
</template>
