import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { tenantMenus, platformMenus } from '@/layouts/menu'

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'Login', component: () => import('@/views/Login.vue'), meta: { title: '登录', public: true } },
  {
    path: '/',
    component: () => import('@/layouts/AdminLayout.vue'),
    children: [
      { path: '', name: 'Home', redirect: '/dashboard' },
      { path: 'dashboard', component: () => import('@/views/Dashboard.vue'), meta: { title: '经营看板', group: '经营总览', perm: 'dashboard:view' } },
      { path: 'pos', component: () => import('@/views/pos/Pos.vue'), meta: { title: 'POS 收银', group: '经营总览', perm: 'pos:use', fullBleed: true } },

      { path: 'products', component: () => import('@/views/product/ProductList.vue'), meta: { title: '商品管理', group: '商品与库存', perm: 'product:view' } },
      { path: 'products/new', component: () => import('@/views/product/ProductEdit.vue'), meta: { title: '新建商品', group: '商品与库存', perm: 'product:manage', activeMenu: '/products' } },
      { path: 'products/:id/edit', component: () => import('@/views/product/ProductEdit.vue'), meta: { title: '编辑商品', group: '商品与库存', perm: 'product:manage', activeMenu: '/products' } },
      { path: 'products/taxonomy', component: () => import('@/views/product/ProductTaxonomy.vue'), meta: { title: '分类与品牌', group: '商品与库存', perm: 'product:view' } },

      { path: 'inventory/stock', component: () => import('@/views/inventory/StockList.vue'), meta: { title: '库存查询', group: '商品与库存', perm: 'inventory:view' } },
      { path: 'inventory/logs', component: () => import('@/views/inventory/StockLogs.vue'), meta: { title: '库存流水', group: '商品与库存', perm: 'inventory:view' } },
      { path: 'inventory/warnings', component: () => import('@/views/inventory/Warnings.vue'), meta: { title: '库存预警', group: '商品与库存', perm: 'inventory:view' } },
      { path: 'inventory/stocktakes', component: () => import('@/views/inventory/Stocktakes.vue'), meta: { title: '库存盘点', group: '商品与库存', perm: 'inventory:view' } },
      { path: 'inventory/transfers', component: () => import('@/views/inventory/Transfers.vue'), meta: { title: '门店调拨', group: '商品与库存', perm: 'inventory:view' } },
      { path: 'inventory/adjustments', component: () => import('@/views/inventory/Adjustments.vue'), meta: { title: '报损报溢', group: '商品与库存', perm: 'inventory:view' } },

      { path: 'purchase/orders', component: () => import('@/views/purchase/PurchaseOrders.vue'), meta: { title: '采购订单', group: '采购管理', perm: 'purchase:view' } },
      { path: 'purchase/receipts', component: () => import('@/views/purchase/Receipts.vue'), meta: { title: '采购入库', group: '采购管理', perm: 'purchase:view' } },
      { path: 'purchase/returns', component: () => import('@/views/purchase/PurchaseReturns.vue'), meta: { title: '采购退货', group: '采购管理', perm: 'purchase:view' } },
      { path: 'purchase/suppliers', component: () => import('@/views/purchase/Suppliers.vue'), meta: { title: '供应商', group: '采购管理', perm: 'purchase:view' } },

      { path: 'sales/orders', component: () => import('@/views/sales/Orders.vue'), meta: { title: '销售订单', group: '销售与会员', perm: 'sale:view' } },
      { path: 'sales/refunds', component: () => import('@/views/sales/Refunds.vue'), meta: { title: '退款管理', group: '销售与会员', perm: 'sale:view' } },
      { path: 'sales/shifts', component: () => import('@/views/sales/Shifts.vue'), meta: { title: '交班管理', group: '销售与会员', perm: 'sale:shift' } },
      { path: 'members', component: () => import('@/views/member/Members.vue'), meta: { title: '会员管理', group: '销售与会员', perm: 'member:view' } },
      { path: 'members/levels', component: () => import('@/views/member/MemberLevels.vue'), meta: { title: '会员等级', group: '销售与会员', perm: 'member:view' } },
      { path: 'marketing/coupons', component: () => import('@/views/marketing/Coupons.vue'), meta: { title: '优惠券', group: '销售与会员', perm: 'marketing:view' } },
      { path: 'marketing/grants', component: () => import('@/views/marketing/Grants.vue'), meta: { title: '发券记录', group: '销售与会员', perm: 'marketing:view' } },
      { path: 'marketing/promotions', component: () => import('@/views/marketing/Promotions.vue'), meta: { title: '促销活动', group: '销售与会员', perm: 'marketing:view' } },

      { path: 'reports', component: () => import('@/views/report/Reports.vue'), meta: { title: '经营报表', group: '数据与智能', perm: 'report:view' } },
      { path: 'ai', component: () => import('@/views/ai/AiCenter.vue'), meta: { title: 'AI 智能中心', group: '数据与智能', perm: 'ai:use' } },

      { path: 'system/stores', component: () => import('@/views/system/Stores.vue'), meta: { title: '门店与仓库', group: '系统管理', perm: 'store:manage' } },
      { path: 'system/staff', component: () => import('@/views/system/Staff.vue'), meta: { title: '员工管理', group: '系统管理', perm: 'staff:view' } },
      { path: 'system/roles', component: () => import('@/views/system/Roles.vue'), meta: { title: '角色权限', group: '系统管理', perm: 'staff:view' } },
      { path: 'system/messages', component: () => import('@/views/system/Messages.vue'), meta: { title: '消息中心', group: '系统管理' } },
      { path: 'system/tenant', component: () => import('@/views/system/TenantSettings.vue'), meta: { title: '租户设置', group: '系统管理', perm: 'setting:manage' } },
      { path: 'system/login-logs', component: () => import('@/views/system/LoginLogs.vue'), meta: { title: '登录日志', group: '系统管理', perm: 'staff:view' } },
      { path: 'system/audit-logs', component: () => import('@/views/system/AuditLogs.vue'), meta: { title: '审计日志', group: '系统管理', perm: 'audit:view' } },

      { path: 'platform', component: () => import('@/views/platform/PlatformDashboard.vue'), meta: { title: '平台概览', group: '平台运营', platform: true } },
      { path: 'platform/tenants', component: () => import('@/views/platform/PlatformTenants.vue'), meta: { title: '租户管理', group: '平台运营', platform: true } },
      { path: 'platform/plans', component: () => import('@/views/platform/PlatformPlans.vue'), meta: { title: '套餐管理', group: '平台运营', platform: true } },
      { path: 'platform/audit-logs', component: () => import('@/views/platform/PlatformAuditLogs.vue'), meta: { title: '平台审计', group: '平台运营', platform: true } },

      { path: '403', component: () => import('@/views/Forbidden.vue'), meta: { title: '无权限' } }
    ]
  },
  { path: '/:pathMatch(.*)*', component: () => import('@/views/NotFound.vue'), meta: { title: '页面不存在', public: true } }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

function firstAccessible(auth: ReturnType<typeof useAuthStore>): string {
  if (auth.isPlatformAdmin) return '/platform'
  for (const g of tenantMenus) {
    for (const it of g.items) {
      if (!it.perm || auth.hasPerm(it.perm)) return it.path
    }
  }
  return '/403'
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta.public) {
    if (to.path === '/login' && auth.token) return { path: firstAccessible(auth) }
    return true
  }
  if (!auth.token) return { path: '/login', query: to.fullPath !== '/' ? { redirect: to.fullPath } : {} }
  if (!auth.user) {
    try {
      await auth.fetchMe()
    } catch {
      auth.reset()
      return { path: '/login' }
    }
  }
  if (to.path === '/') return { path: firstAccessible(auth) }
  if (to.meta.platform && !auth.isPlatformAdmin) return { path: '/403' }
  if (to.meta.perm && !auth.hasPerm(to.meta.perm as string)) {
    if (!auth.isPlatformAdmin && to.path === '/dashboard') return { path: firstAccessible(auth) }
    return { path: '/403' }
  }
  if (!to.meta.platform && auth.isPlatformAdmin && !to.meta.perm) {
    // 平台管理员默认导航到平台端
    if (['/dashboard', '/reports', '/ai', '/pos'].includes(to.path)) return { path: '/platform' }
  }
  return true
})

router.afterEach((to) => {
  const title = (to.meta.title as string) || ''
  document.title = title ? `${title} · StorePilot 店航` : 'StorePilot 店航'
})

export { platformMenus }
export default router
