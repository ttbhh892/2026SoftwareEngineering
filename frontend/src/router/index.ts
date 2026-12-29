import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'
import NotFoundView from '@/views/NotFoundView.vue'
import { useSessionStore } from '@/stores/session'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/register', name: 'register', component: () => import('@/views/RegisterView.vue') },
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
  if (session.isAuthenticated && (!session.userId || to.meta.admin)) {
    try {
      await session.identify()
    } catch {
      session.clearSession()
      return to.name === 'login' || !to.meta.requiresAuth ? true : { name: 'login' }
    }
  }
  if (to.meta.admin && !session.isAdmin) return { name: 'workspace' }
  if ((to.name === 'login' || to.name === 'register') && session.isAuthenticated) {
    return { name: 'workspace' }
  }
  return true
})

export default router
