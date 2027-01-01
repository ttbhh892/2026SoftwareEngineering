<script setup lang="ts">
import { useSessionStore } from '@/stores/session'
const session = useSessionStore()
</script>

<template>
  <header class="page-heading"><div><h1>我的工作台</h1></div><span class="status-pill neutral">{{ session.isAdmin ? '管理员' : session.roles.includes('VOLUNTEER') ? '志愿者' : '校园成员' }}</span></header>
  <div class="dashboard-welcome"><div><span class="home-kicker">校园共护计划</span><h2>从今天的小事开始</h2><p>查看你的申请，或进入需要处理的协作事项。</p></div><img src="/images/campus-kitten.png" width="1176" height="1320" alt="卡通小橘猫" /></div>
  <h2 class="dashboard-section-title">快捷入口</h2>
  <div class="workspace-grid workspace-main">
    <RouterLink class="workspace-card" to="/community"><span class="card-icon peach" aria-hidden="true">☀</span><h2>校园社区</h2><p>分享日常，记录温暖的小事</p><strong>进入 →</strong></RouterLink>
    <RouterLink class="workspace-card" to="/rescue/cases"><h2>救助协作</h2><p>提交线索、现场核实与查看事件进展</p><strong>进入 →</strong></RouterLink>
    <RouterLink class="workspace-card" to="/clues/new"><span class="card-icon" aria-hidden="true">＋</span><h2>提供动物线索</h2><p>记录发现、提交现场情况</p><strong>进入 →</strong></RouterLink>
    <RouterLink class="workspace-card" to="/clues"><span class="card-icon peach" aria-hidden="true">⌕</span><h2>我的线索</h2><p>查看处理进度与核实意见</p><strong>进入 →</strong></RouterLink>
    <RouterLink class="workspace-card" to="/volunteer/apply"><span class="card-icon leaf" aria-hidden="true">♡</span><h2>我的志愿申请</h2><p>申请资格、查看审核结果</p><strong>进入 →</strong></RouterLink>
    <RouterLink v-if="session.isAdmin || session.roles.includes('VOLUNTEER')" class="workspace-card" to="/reviews/clues"><span class="card-icon leaf" aria-hidden="true">⌕</span><h2>动物线索核实</h2><p>查看待核实线索、提出处理建议</p><strong>进入 →</strong></RouterLink>
    <RouterLink v-if="session.isAdmin" class="workspace-card" to="/admin/clues"><span class="card-icon" aria-hidden="true">✓</span><h2>线索最终批准</h2><p>确认建档、关联或退回核实</p><strong>进入 →</strong></RouterLink>
    <RouterLink v-if="session.isAdmin" class="workspace-card" to="/admin/volunteer-applications"><span class="card-icon" aria-hidden="true">✓</span><h2>资格审核</h2><p>处理待审核的志愿者申请</p><strong>进入 →</strong></RouterLink>
  </div>
</template>
