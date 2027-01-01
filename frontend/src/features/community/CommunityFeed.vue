<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import type { Page } from '@/features/animals/api'
import { communityApi, type CommunityPost } from './api'
import { describeError } from '@/api/errors'
import { formatTime } from '@/features/clues/api'
import PrivateImage from '@/components/PrivateImage.vue'
import PageState from '@/components/PageState.vue'
import PaginationBar from '@/components/PaginationBar.vue'
const route = useRoute(), session = useSessionStore(), mine = computed(() => route.path === '/community/mine')
const data = ref<Page<CommunityPost>>(), loading = ref(true), error = ref(''), topicInput = ref(''), topic = ref(''), sort = ref('createdAt,desc'), followedAnimals = ref(false)
let sequence = 0
async function load(page = 0) {
  const current = ++sequence; loading.value = true; error.value = ''
  try { const result = await communityApi.list(mine.value ? 'MINE' : 'PUBLIC', page, topic.value, sort.value, followedAnimals.value); if (current === sequence) data.value = result }
  catch (e) { if (current === sequence) { error.value = describeError(e); data.value = undefined } }
  finally { if (current === sequence) loading.value = false }
}
function search() { topic.value = topicInput.value.trim(); load() }
watch(() => [route.path, route.query.topic], () => { topicInput.value = topic.value = typeof route.query.topic === 'string' ? route.query.topic.slice(0, 24) : ''; load() }, { immediate: true })
</script>
<template>
  <header class="page-heading"><div><p class="home-kicker">把温暖，留在日常里</p><h1>{{ mine ? '我的动态' : '校园社区' }}</h1></div><RouterLink class="primary-action" to="/community/new">＋ 分享日常</RouterLink></header>
  <div class="community-layout"><section class="community-feed"><form class="community-filter" @submit.prevent="search"><label><span class="sr-only">筛选话题</span><input v-model="topicInput" placeholder="按话题筛选" maxlength="24" /></label><button class="secondary-button">筛选</button><label><span class="sr-only">排列顺序</span><select v-model="sort" @change="load()"><option value="createdAt,desc">最新分享</option><option value="createdAt,asc">最早分享</option></select></label><label v-if="session.isAuthenticated" class="follow-filter"><input v-model="followedAnimals" type="checkbox" @change="load()" />只看关注动物</label></form>
    <PageState v-if="loading || error || !data?.items.length" :loading="loading" :error="error" :title="mine ? '你还没有符合条件的分享' : '这里等待第一份温暖的分享'" @retry="load()" />
    <template v-else><article v-for="post in data.items" :key="String(post.id)" class="surface post-card"><div class="post-byline"><span class="post-avatar" aria-hidden="true">☀</span><div><strong>{{ String(post.authorId) === session.userId ? '我的分享' : '校园成员' }}</strong><small>{{ formatTime(post.createdAt) }}</small></div><span v-if="post.status === 'DELETED'" class="status-pill neutral">已删除</span><span v-else-if="post.status === 'VISIBLE'" class="status-pill approved">公开动态</span><span v-else class="status-pill neutral">暂不可公开</span></div><p class="post-excerpt preserve-text">{{ post.content }}</p><div v-if="post.mediaIds.length && post.status === 'VISIBLE'" class="community-photo-grid"><PrivateImage v-for="id in post.mediaIds" :key="String(id)" :id="id" alt="校园动物日常照片" /></div><RouterLink v-if="post.animalId" :to="`/animals/${post.animalId}`" class="community-animal-link">关联动物 #{{ post.animalId }}</RouterLink><div class="tag-list"><span v-for="tag in post.topics" :key="tag" class="soft-tag"># {{ tag }}</span></div><footer class="post-card-footer"><RouterLink v-if="post.status === 'VISIBLE'" :to="`/community/${post.id}`">查看分享 →</RouterLink><RouterLink v-if="mine" :to="`/community/${post.id}/history`">变更记录</RouterLink></footer></article><PaginationBar :page="data.page" :size="data.size" :total="data.total" @change="load" /></template>
  </section><aside class="context-aside community-aside"><span class="aside-sun" aria-hidden="true">☀</span><h2>小小的日常，也值得分享</h2><p>分享你的校园观察与关爱故事，尊重动物，也尊重彼此。</p><RouterLink v-if="session.isAuthenticated" :to="mine ? '/community' : '/community/mine'">{{ mine ? '回到社区 →' : '查看我的动态 →' }}</RouterLink><RouterLink v-if="session.isAuthenticated" to="/community/follows">管理关注动物 →</RouterLink><RouterLink to="/animals">认识校园里的小邻居 →</RouterLink><p class="community-privacy-note">请勿发布精确位置、联系方式或未经同意的人像。</p></aside></div>
</template>
