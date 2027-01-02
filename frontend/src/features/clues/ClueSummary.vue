<script setup lang="ts">
import { clueStatuses, reviewDecisions, formatTime, type Clue } from './api'
import PrivateImage from '@/components/PrivateImage.vue'
import ClueHistory from './ClueHistory.vue'
import { watch } from 'vue'
const props = defineProps<{ clue: Clue }>()
const emit = defineEmits<{ 'media-ready': [ready: boolean] }>()
const loaded = new Map<string, boolean>()
watch(() => JSON.stringify(props.clue.mediaIds.map(String)), () => { loaded.clear(); emit('media-ready', !props.clue.mediaIds.length) }, { immediate: true })
function mediaReady(id: string, ready: boolean) { loaded.set(id, ready); emit('media-ready', props.clue.mediaIds.every(item => loaded.get(String(item)))) }
</script>
<template>
  <span class="status-pill" :class="['CREATED_ANIMAL','LINKED'].includes(clue.status) ? 'approved' : ['REJECTED','EXPIRED'].includes(clue.status) ? 'rejected' : 'pending'">{{ clueStatuses[clue.status] }}</span>
  <p class="preserve-text clue-description">{{ clue.appearance }}</p>
  <dl class="compact-details"><dt>发现时间</dt><dd>{{ formatTime(clue.foundAt) }}</dd><dt>线索编号</dt><dd class="resource-id">{{ clue.id }}</dd><template v-if="clue.recommendation"><dt>核实建议</dt><dd>{{ reviewDecisions[clue.recommendation] }}</dd></template><template v-if="clue.note"><dt>处理意见</dt><dd class="preserve-text">{{ clue.note }}</dd></template></dl>
  <RouterLink v-if="clue.animalId" class="secondary-button" :to="`/animals/${clue.animalId}`">查看动物档案 →</RouterLink>
  <div v-if="clue.mediaIds.length" class="image-grid"><PrivateImage v-for="id in clue.mediaIds" :key="String(id)" :id="id" @ready="mediaReady(String(id), $event)" /></div>
  <ClueHistory :key="String(clue.id)" :id="clue.id" />
  <p v-if="clue.status === 'PENDING_SUPPLEMENT'" class="feedback">请保留相关资料，补充材料入口开放后可继续处理。</p>
</template>
