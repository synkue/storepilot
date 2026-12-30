import { http } from './http'

const get = (url: string, params?: any, config?: any) => http.get(url, params, config)

export const authApi = {
  login: (username: string, password: string) => http.post('/auth/login', { username, password }),
  me: () => get('/auth/me'),
  changePassword: (oldPassword: string, newPassword: string) => http.post('/auth/change-password', { oldPassword, newPassword }),
  logout: () => http.post('/auth/logout')
}

export const dashboardApi = {
  get: (storeId?: number | null) => get('/dashboard', storeId ? { storeId } : {})
}

export const tenantApi = {
  info: () => get('/tenant/info')
}

export const orgApi = {
  stores: (params: any) => get('/stores', params),
  warehouseOptions: (storeId?: number | null) => get('/warehouses/options', storeId ? { storeId } : {})
}

export const productApi = {
  skuOptions: (params: any) => get('/products/sku-options', params)
}

export const inventoryApi = {
  stock: (params: any) => get('/inventory/stock', params),
  stockSummary: (params: any) => get('/inventory/stock/summary', params),
  logs: (params: any) => get('/inventory/logs', params),
  warnings: (params: any) => get('/inventory/warnings', params),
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
  approveTransfer: (id: number) => http.post(`/inventory/transfers/${id}/approve`),
  rejectTransfer: (id: number, reason?: string) => http.post(`/inventory/transfers/${id}/reject`, { reason: reason || '' }),
  adjustments: (params: any) => get('/inventory/adjustments', params),
  adjustment: (id: number) => get(`/inventory/adjustments/${id}`),
  approveAdjustment: (id: number) => http.post(`/inventory/adjustments/${id}/approve`),
  rejectAdjustment: (id: number, reason?: string) => http.post(`/inventory/adjustments/${id}/reject`, { reason: reason || '' })
}

export const purchaseApi = {
  orders: (params: any) => get('/purchase/orders', params),
  order: (id: number) => get(`/purchase/orders/${id}`),
  approve: (id: number) => http.post(`/purchase/orders/${id}/approve`),
  reject: (id: number, reason?: string) => http.post(`/purchase/orders/${id}/reject`, { reason: reason || '' }),
  returns: (params: any) => get('/purchase/returns', params),
  returnDetail: (id: number) => get(`/purchase/returns/${id}`),
  approveReturn: (id: number) => http.post(`/purchase/returns/${id}/approve`),
  rejectReturn: (id: number, reason?: string) => http.post(`/purchase/returns/${id}/reject`, { reason: reason || '' })
}

export const messageApi = {
  unreadCount: () => get('/messages/unread-count')
}
