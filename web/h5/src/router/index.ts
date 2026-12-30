import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { setUnauthorizedHandler } from '@/api/http'

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'Login', component: () => import('@/views/Login.vue'), meta: { title: '登录', public: true } },
  {
    path: '/',
    component: () => import('@/layouts/MobileLayout.vue'),
    children: [
      { path: '', redirect: '/dashboard' },
      { path: 'dashboard', name: 'Dashboard', component: () => import('@/views/Dashboard.vue'), meta: { title: '经营看板', tab: 'dashboard' } },
      { path: 'inventory', name: 'Inventory', component: () => import('@/views/Inventory.vue'), meta: { title: '库存查询', tab: 'inventory' } },
      { path: 'stocktakes', name: 'Stocktakes', component: () => import('@/views/Stocktakes.vue'), meta: { title: '库存盘点', tab: 'stocktakes' } },
      { path: 'stocktakes/:id', name: 'StocktakeDetail', component: () => import('@/views/StocktakeDetail.vue'), meta: { title: '盘点详情', tab: 'stocktakes', back: '/stocktakes' } },
      { path: 'approvals', name: 'Approvals', component: () => import('@/views/Approvals.vue'), meta: { title: '移动审批', tab: 'approvals' } },
      { path: 'me', name: 'Me', component: () => import('@/views/Me.vue'), meta: { title: '我的', tab: 'me' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta.public) {
    if (to.path === '/login' && auth.token) return { path: '/dashboard' }
    return true
  }
  if (!auth.token) return { path: '/login', query: to.fullPath && to.fullPath !== '/' && to.fullPath !== '/dashboard' ? { redirect: to.fullPath } : {} }
  if (!auth.user) {
    try {
      await auth.fetchMe()
    } catch {
      auth.reset()
      return { path: '/login' }
    }
  }
  return true
})

router.afterEach((to) => {
  const title = (to.meta.title as string) || ''
  document.title = title ? `${title} · StorePilot 店航移动端` : 'StorePilot 店航移动端'
})

setUnauthorizedHandler(() => {
  const auth = useAuthStore()
  auth.reset()
  const current = router.currentRoute.value
  if (current.path !== '/login') {
    router.replace({ path: '/login', query: current.fullPath && current.fullPath !== '/' ? { redirect: current.fullPath } : {} })
  }
})

export default router
