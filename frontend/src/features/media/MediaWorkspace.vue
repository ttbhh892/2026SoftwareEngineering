<script setup lang="ts">
import { ref } from 'vue'
import type { ApiId } from '@/api/auth'
import MediaUploader from '@/components/MediaUploader.vue'
const images = ref<ApiId[]>([])
</script>
<template>
  <header class="page-heading"><h1>图片上传</h1><RouterLink class="secondary-button" to="/clues/new">提供动物线索 →</RouterLink></header>
  <div class="form-aside-layout"><section class="surface"><h2>本次上传</h2><p class="muted">图片私密保存，上传成功后可在这里预览。</p><MediaUploader v-model="images" /><p v-if="images.length" class="feedback success" role="status">已上传 {{ images.length }} 张图片。</p></section><aside class="context-aside"><span class="aside-sun" aria-hidden="true">☀</span><h2>照片，也需要被保护</h2><p>当前图片仅本人可读取。提交线索时，请在对应表单中上传照片。</p><p>这里展示本次上传结果，刷新后列表会清空，服务器中的图片不会因此删除。</p></aside></div>
</template>
