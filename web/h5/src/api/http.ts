import axios from 'axios'
import { toast } from '@/utils/ui'

const service = axios.create({ baseURL: '/api/v1', timeout: 15000 })

let unauthorizedHandler: (() => void) | null = null
export function setUnauthorizedHandler(fn: () => void) {
  unauthorizedHandler = fn
}

export function getToken(): string {
  return localStorage.getItem('h5_token') || ''
}

service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = 'Bearer ' + token
  return config
})

function friendlyError(err: any): string {
  const body = err.response?.data
  if (body && typeof body === 'object' && body.message) return body.message
  const status = err.response?.status
  if (status === 403) return '无权限执行该操作'
  if (status === 404) return '数据不存在或已删除，请刷新后重试'
  if (status === 429) return '操作过于频繁，请稍后再试'
  if (status && status >= 500) return '服务开小差了，请稍后重试'
  if (err.code === 'ECONNABORTED' || String(err.message || '').includes('timeout')) return '网络较慢，请求超时，请检查网络后重试'
  if (!err.response) return '网络异常，请检查网络连接后重试'
  return '操作失败，请稍后重试'
}

service.interceptors.response.use(
  (res) => {
    if (res.config.responseType === 'blob') return res
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data
      const msg = body.message || '请求失败'
      if (!(res.config as any).silent) toast(msg, 'error')
      return Promise.reject(new Error(msg))
    }
    return body
  },
  (err) => {
    const status = err.response?.status
    const msg = friendlyError(err)
    if (status === 401) {
      unauthorizedHandler?.()
      toast(err.response?.data?.message || '登录已失效，请重新登录', 'error')
    } else if (!err.config?.silent) {
      toast(msg, 'error')
    }
    return Promise.reject(new Error(msg))
  }
)

export const http = {
  get<T = any>(url: string, params?: any, config?: any): Promise<T> {
    return service.get(url, { params, ...(config || {}) }) as unknown as Promise<T>
  },
  post<T = any>(url: string, data?: any, config?: any): Promise<T> {
    return service.post(url, data, config) as unknown as Promise<T>
  },
  put<T = any>(url: string, data?: any, config?: any): Promise<T> {
    return service.put(url, data, config) as unknown as Promise<T>
  },
  patch<T = any>(url: string, data?: any, config?: any): Promise<T> {
    return service.patch(url, data, config) as unknown as Promise<T>
  },
  del<T = any>(url: string, config?: any): Promise<T> {
    return service.delete(url, config) as unknown as Promise<T>
  }
}
