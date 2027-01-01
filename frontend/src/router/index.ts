import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'
import NotFoundView from '@/views/NotFoundView.vue'
import { useSessionStore } from '@/stores/session'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/community', component: () => import('@/features/community/CommunityFeed.vue') },
    { path: '/community/mine', component: () => import('@/features/community/CommunityFeed.vue'), meta: { requiresAuth: true } },
    { path: '/community/follows', component: () => import('@/features/community/AnimalFollows.vue'), meta: { requiresAuth: true } },
    { path: '/community/new', component: () => import('@/features/community/PostEditor.vue'), meta: { requiresAuth: true } },
    { path: '/community/:id/edit', component: () => import('@/features/community/PostEditor.vue'), meta: { requiresAuth: true } },
    { path: '/community/:id/history', component: () => import('@/features/community/PostHistory.vue'), meta: { requiresAuth: true } },
    { path: '/community/:id', component: () => import('@/features/community/PostDetail.vue') },
    { path: '/rescue/new', component: () => import('@/features/rescue/RescueWorkspace.vue'), meta: { requiresAuth: true } },
    { path: '/rescue/clues', component: () => import('@/features/rescue/RescueWorkspace.vue'), meta: { requiresAuth: true } },
    { path: '/rescue/review', component: () => import('@/features/rescue/RescueWorkspace.vue'), meta: { requiresAuth: true, reviewer: true } },
    { path: '/rescue/cases', component: () => import('@/features/rescue/RescueWorkspace.vue') },
    { path: '/rescue/cases/:id', component: () => import('@/features/rescue/RescueWorkspace.vue') },
    { path: '/animals', component: () => import('@/features/animals/AnimalList.vue') },
    { path: '/animals/:id', component: () => import('@/features/animals/AnimalDetail.vue') },
    { path: '/clues/new', component: () => import('@/features/clues/ClueCreate.vue'), meta: { requiresAuth: true } },
    { path: '/clues', component: () => import('@/features/clues/MyClues.vue'), meta: { requiresAuth: true } },
    { path: '/reviews/clues', component: () => import('@/features/clues/ClueReview.vue'), meta: { requiresAuth: true, reviewer: true } },
    { path: '/admin/clues', component: () => import('@/features/clues/ClueReview.vue'), meta: { requiresAuth: true, admin: true, approval: true } },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/register', name: 'register', component: () => import('@/views/RegisterView.vue') },
    { path: '/volunteer/apply', component: () => import('@/features/volunteer/VolunteerApply.vue'), meta: { requiresAuth: true } },
    { path: '/admin/volunteer-applications', component: () => import('@/features/volunteer/VolunteerReview.vue'), meta: { requiresAuth: true, admin: true } },
    {
      path: '/admin/users',
      component: () => import('@/features/admin-users/AdminUsers.vue'),
      meta: { requiresAuth: true, admin: true },
    },
    {
      path: '/workspace',
      name: 'workspace',
      component: () => import('@/views/WorkspaceView.vue'),
      meta: { requiresAuth: true },
    },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: NotFoundView },
  ],
})

router.beforeEach(async (to) => {
  const session = useSessionStore()
  if (to.meta.requiresAuth && !session.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (session.isAuthenticated && (!session.userId || to.meta.admin || to.meta.reviewer)) {
    try {
      await session.identify()
    } catch {
      session.clearSession()
      return to.name === 'login' || !to.meta.requiresAuth ? true : { name: 'login' }
    }
  }
  if (to.meta.admin && !session.isAdmin) return { name: 'workspace' }
  if (to.meta.reviewer && !session.isAdmin && !session.roles.includes('VOLUNTEER')) return { name: 'workspace' }
  if ((to.name === 'login' || to.name === 'register') && session.isAuthenticated) {
    return { name: 'workspace' }
  }
  return true
})

export default router
