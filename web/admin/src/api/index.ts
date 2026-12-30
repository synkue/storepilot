import { http } from './http'

const get = (url: string, params?: any) => http.get(url, params)

export const authApi = {
  login: (username: string, password: string) => http.post('/auth/login', { username, password }),
  me: () => get('/auth/me'),
  changePassword: (oldPassword: string, newPassword: string) => http.post('/auth/change-password', { oldPassword, newPassword }),
  logout: () => http.post('/auth/logout')
}

export const dashboardApi = {
  get: (storeId?: number | null) => get('/dashboard', storeId ? { storeId } : {})
}

export const platformApi = {
  dashboard: () => get('/platform/dashboard'),
  plans: () => get('/platform/plans'),
  createPlan: (data: any) => http.post('/platform/plans', data),
  updatePlan: (id: number, data: any) => http.put(`/platform/plans/${id}`, data),
  togglePlan: (id: number, active: boolean) => http.patch(`/platform/plans/${id}/status`, null, { params: { active } }),
  tenants: (params: any) => get('/platform/tenants', params),
  tenant: (id: number) => get(`/platform/tenants/${id}`),
  createTenant: (data: any) => http.post('/platform/tenants', data),
  updateTenant: (id: number, data: any) => http.put(`/platform/tenants/${id}`, data),
  changeTenantStatus: (id: number, data: any) => http.post(`/platform/tenants/${id}/status`, data),
  renewTenant: (id: number, data: any) => http.post(`/platform/tenants/${id}/renew`, data),
  subscriptions: (id: number) => get(`/platform/tenants/${id}/subscriptions`),
  deleteTenant: (id: number) => http.del(`/platform/tenants/${id}`),
  auditLogs: (params: any) => get('/platform/audit-logs', params)
}

export const tenantApi = {
  info: () => get('/tenant/info'),
  updateInfo: (data: any) => http.put('/tenant/info', data),
  subscriptions: () => get('/tenant/subscriptions'),
  settings: () => get('/tenant/settings'),
  updateSettings: (data: Record<string, string>) => http.put('/tenant/settings', data)
}

export const orgApi = {
  stores: (params: any) => get('/stores', params),
  createStore: (data: any) => http.post('/stores', data),
  updateStore: (id: number, data: any) => http.put(`/stores/${id}`, data),
  changeStoreStatus: (id: number, status: string) => http.patch(`/stores/${id}/status`, { status }),
  deleteStore: (id: number) => http.del(`/stores/${id}`),
  warehouses: (params: any) => get('/warehouses', params),
  warehouseOptions: (storeId?: number | null) => get('/warehouses/options', storeId ? { storeId } : {}),
  createWarehouse: (data: any) => http.post('/warehouses', data),
  updateWarehouse: (id: number, data: any) => http.put(`/warehouses/${id}`, data),
  deleteWarehouse: (id: number) => http.del(`/warehouses/${id}`),
  departments: () => get('/departments'),
  saveDepartment: (id: number | null, data: any) => http.post('/departments' + (id ? `?id=${id}` : ''), data),
  deleteDepartment: (id: number) => http.del(`/departments/${id}`)
}

export const productApi = {
  categories: () => get('/products/categories'),
  categoriesFlat: () => get('/products/categories/flat'),
  createCategory: (data: any) => http.post('/products/categories', data),
  updateCategory: (id: number, data: any) => http.put(`/products/categories/${id}`, data),
  deleteCategory: (id: number) => http.del(`/products/categories/${id}`),
  brands: () => get('/products/brands'),
  createBrand: (data: any) => http.post('/products/brands', data),
  updateBrand: (id: number, data: any) => http.put(`/products/brands/${id}`, data),
  deleteBrand: (id: number) => http.del(`/products/brands/${id}`),
  spus: (params: any) => get('/products/spus', params),
  spu: (id: number) => get(`/products/spus/${id}`),
  createSpu: (data: any) => http.post('/products/spus', data),
  updateSpu: (id: number, data: any) => http.put(`/products/spus/${id}`, data),
  deleteSpu: (id: number) => http.del(`/products/spus/${id}`),
  changeSpuStatus: (id: number, status: string) => http.patch(`/products/spus/${id}/status`, null, { params: { status } }),
  addBarcode: (skuId: number, data: any) => http.post(`/products/skus/${skuId}/barcodes`, data),
  removeBarcode: (barcodeId: number) => http.del(`/products/barcodes/${barcodeId}`),
  skuOptions: (params: any) => get('/products/sku-options', params)
}

export const supplierApi = {
  list: (params: any) => get('/suppliers', params),
  options: () => get('/suppliers/options'),
  create: (data: any) => http.post('/suppliers', data),
  update: (id: number, data: any) => http.put(`/suppliers/${id}`, data),
  remove: (id: number) => http.del(`/suppliers/${id}`)
}

export const purchaseApi = {
  orders: (params: any) => get('/purchase/orders', params),
  order: (id: number) => get(`/purchase/orders/${id}`),
  create: (data: any) => http.post('/purchase/orders', data),
  update: (id: number, data: any) => http.put(`/purchase/orders/${id}`, data),
  remove: (id: number) => http.del(`/purchase/orders/${id}`),
  submit: (id: number) => http.post(`/purchase/orders/${id}/submit`),
  approve: (id: number) => http.post(`/purchase/orders/${id}/approve`),
  reject: (id: number, reason?: string) => http.post(`/purchase/orders/${id}/reject`, { reason: reason || '' }),
  cancel: (id: number) => http.post(`/purchase/orders/${id}/cancel`),
  receive: (id: number, data: any) => http.post(`/purchase/orders/${id}/receive`, data),
  receipts: (params: any) => get('/purchase/receipts', params),
  receipt: (id: number) => get(`/purchase/receipts/${id}`),
  returns: (params: any) => get('/purchase/returns', params),
  returnDetail: (id: number) => get(`/purchase/returns/${id}`),
  createReturn: (data: any) => http.post('/purchase/returns', data),
  approveReturn: (id: number) => http.post(`/purchase/returns/${id}/approve`),
  rejectReturn: (id: number, reason?: string) => http.post(`/purchase/returns/${id}/reject`, { reason: reason || '' }),
  cancelReturn: (id: number) => http.post(`/purchase/returns/${id}/cancel`)
}

export const inventoryApi = {
  stock: (params: any) => get('/inventory/stock', params),
  summary: (params: any) => get('/inventory/stock/summary', params),
  logs: (params: any) => get('/inventory/logs', params),
  warnings: (params: any) => get('/inventory/warnings', params),
  rules: (params: any) => get('/inventory/rules', params),
  createRule: (data: any) => http.post('/inventory/rules', data),
  updateRule: (id: number, data: any) => http.put(`/inventory/rules/${id}`, data),
  deleteRule: (id: number) => http.del(`/inventory/rules/${id}`),
  stocktakes: (params: any) => get('/inventory/stocktakes', params),
  stocktake: (id: number) => get(`/inventory/stocktakes/${id}`),
  createStocktake: (data: any) => http.post('/inventory/stocktakes', data),
  countStocktake: (id: number, data: any) => http.put(`/inventory/stocktakes/${id}/count`, data),
  addStocktakeItem: (id: number, skuId: number) => http.post(`/inventory/stocktakes/${id}/items`, { skuId }),
  submitStocktake: (id: number) => http.post(`/inventory/stocktakes/${id}/submit-review`),
  approveStocktake: (id: number, reason?: string) => http.post(`/inventory/stocktakes/${id}/approve`, { reason: reason || '' }),
  rejectStocktake: (id: number, reason?: string) => http.post(`/inventory/stocktakes/${id}/reject`, { reason: reason || '' }),
  cancelStocktake: (id: number) => http.post(`/inventory/stocktakes/${id}/cancel`),
  transfers: (params: any) => get('/inventory/transfers', params),
  transfer: (id: number) => get(`/inventory/transfers/${id}`),
  createTransfer: (data: any) => http.post('/inventory/transfers', data),
  approveTransfer: (id: number) => http.post(`/inventory/transfers/${id}/approve`),
  rejectTransfer: (id: number, reason?: string) => http.post(`/inventory/transfers/${id}/reject`, { reason: reason || '' }),
  shipTransfer: (id: number) => http.post(`/inventory/transfers/${id}/ship`),
  receiveTransfer: (id: number) => http.post(`/inventory/transfers/${id}/receive`),
  cancelTransfer: (id: number) => http.post(`/inventory/transfers/${id}/cancel`),
  adjustments: (params: any) => get('/inventory/adjustments', params),
  adjustment: (id: number) => get(`/inventory/adjustments/${id}`),
  createAdjustment: (data: any) => http.post('/inventory/adjustments', data),
  approveAdjustment: (id: number) => http.post(`/inventory/adjustments/${id}/approve`),
  rejectAdjustment: (id: number, reason?: string) => http.post(`/inventory/adjustments/${id}/reject`, { reason: reason || '' }),
  cancelAdjustment: (id: number) => http.post(`/inventory/adjustments/${id}/cancel`)
}

export const memberApi = {
  levels: () => get('/members/levels'),
  createLevel: (data: any) => http.post('/members/levels', data),
  updateLevel: (id: number, data: any) => http.put(`/members/levels/${id}`, data),
  deleteLevel: (id: number) => http.del(`/members/levels/${id}`),
  list: (params: any) => get('/members', params),
  lookup: (keyword: string) => get('/members/lookup', { keyword }),
  get: (id: number) => get(`/members/${id}`),
  create: (data: any) => http.post('/members', data),
  update: (id: number, data: any) => http.put(`/members/${id}`, data),
  changeStatus: (id: number, status: string) => http.put(`/members/${id}/status`, { status }),
  adjustPoints: (id: number, data: any) => http.post(`/members/${id}/points/adjust`, data),
  adjustBalance: (id: number, data: any) => http.post(`/members/${id}/balance/adjust`, data),
  recharge: (id: number, data: any) => http.post(`/members/${id}/recharge`, data),
  pointsLogs: (id: number, params: any) => get(`/members/${id}/points/logs`, params),
  balanceLogs: (id: number, params: any) => get(`/members/${id}/balance/logs`, params)
}

export const marketingApi = {
  coupons: (params: any) => get('/marketing/coupons', params),
  createCoupon: (data: any) => http.post('/marketing/coupons', data),
  updateCoupon: (id: number, data: any) => http.put(`/marketing/coupons/${id}`, data),
  deleteCoupon: (id: number) => http.del(`/marketing/coupons/${id}`),
  grant: (id: number, data: any) => http.post(`/marketing/coupons/${id}/grants`, data),
  grants: (params: any) => get('/marketing/grants', params),
  revoke: (id: number) => http.post(`/marketing/grants/${id}/revoke`),
  memberCoupons: (memberId: number) => get(`/marketing/members/${memberId}/coupons`),
  promotions: (params: any) => get('/marketing/promotions', params),
  createPromotion: (data: any) => http.post('/marketing/promotions', data),
  updatePromotion: (id: number, data: any) => http.put(`/marketing/promotions/${id}`, data),
  deletePromotion: (id: number) => http.del(`/marketing/promotions/${id}`)
}

export const salesApi = {
  pricePreview: (data: any) => http.post('/pos/price-preview', data),
  checkout: (data: any) => http.post('/pos/checkout', data),
  holds: (params: any) => get('/pos/holds', params),
  createHold: (data: any) => http.post('/pos/holds', data),
  resumeHold: (id: number) => http.post(`/pos/holds/${id}/resume`),
  cancelHold: (id: number) => http.del(`/pos/holds/${id}`),
  orders: (params: any) => get('/sales/orders', params),
  order: (id: number) => get(`/sales/orders/${id}`),
  refunds: (params: any) => get('/sales/refunds', params),
  refund: (id: number) => get(`/sales/refunds/${id}`),
  createRefund: (data: any) => http.post('/sales/refunds', data),
  currentShift: (storeId?: number | null) => get('/sales/shifts/current', storeId ? { storeId } : {}),
  openShift: (data: any) => http.post('/sales/shifts/open', data),
  closeShift: (id: number, data: any) => http.post(`/sales/shifts/${id}/close`, data),
  shifts: (params: any) => get('/sales/shifts', params)
}

export const reportApi = {
  sales: (params: any) => get('/reports/sales', params),
  products: (params: any) => get('/reports/products', params),
  categories: (params: any) => get('/reports/categories', params),
  hourly: (params: any) => get('/reports/hourly', params),
  stores: (params: any) => get('/reports/stores', params),
  purchase: (params: any) => get('/reports/purchase', params),
  members: (params: any) => get('/reports/members', params),
  inventory: (params: any) => get('/reports/inventory', params),
  rebuild: (params: any) => http.post('/reports/rebuild', null, { params })
}

export const aiApi = {
  generate: (storeId: number) => http.post('/ai/replenish/generate', { storeId }),
  replenish: (params: any) => get('/ai/replenish', params),
  replenishDetail: (id: number) => get(`/ai/replenish/${id}`),
  accept: (data: any) => http.post('/ai/replenish/accept', data),
  dismiss: (id: number, reason?: string) => http.post(`/ai/replenish/${id}/dismiss`, { reason: reason || '' }),
  forecast: (data: any) => http.post('/ai/forecast', data),
  tasks: (params: any) => get('/ai/forecast/tasks', params),
  task: (id: number) => get(`/ai/forecast/tasks/${id}`),
  query: (data: any) => http.post('/ai/query', data),
  suggestions: () => get('/ai/query/suggestions'),
  queryLogs: (params: any) => get('/ai/query/logs', params)
}

export const staffApi = {
  users: (params: any) => get('/staff/users', params),
  user: (id: number) => get(`/staff/users/${id}`),
  createUser: (data: any) => http.post('/staff/users', data),
  updateUser: (id: number, data: any) => http.put(`/staff/users/${id}`, data),
  resetPassword: (id: number, newPassword?: string) => http.post(`/staff/users/${id}/reset-password`, newPassword ? { newPassword } : {}),
  changeStatus: (id: number, status: string) => http.patch(`/staff/users/${id}/status`, { status }),
  deleteUser: (id: number) => http.del(`/staff/users/${id}`),
  roles: () => get('/staff/roles'),
  createRole: (data: any) => http.post('/staff/roles', data),
  updateRole: (id: number, data: any) => http.put(`/staff/roles/${id}`, data),
  deleteRole: (id: number) => http.del(`/staff/roles/${id}`),
  permissions: () => get('/staff/permissions'),
  loginLogs: (params: any) => get('/staff/login-logs', params)
}

export const messageApi = {
  list: (params: any) => get('/messages', params),
  unreadCount: () => get('/messages/unread-count'),
  read: (id: number) => http.post(`/messages/${id}/read`),
  readAll: () => http.post('/messages/read-all')
}

export const auditApi = {
  logs: (params: any) => get('/audit-logs', params)
}
