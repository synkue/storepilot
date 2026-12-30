import axios from 'axios'
import { ElMessage } from 'element-plus'

const service = axios.create({ baseURL: '/api/v1', timeout: 30000 })

let unauthorizedHandler: (() => void) | null = null
export function setUnauthorizedHandler(fn: () => void) {
  unauthorizedHandler = fn
}

export function getToken(): string {
  return localStorage.getItem('sp_token') || ''
}

service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = 'Bearer ' + token
  return config
})

function errorMessage(err: any): string {
  const status = err.response?.status
  const body = err.response?.data
  if (body && typeof body === 'object' && body.message) return body.message
  if (status === 403) return '无权限执行该操作'
  if (status === 404) return '资源不存在或已删除'
  if (status === 429) return '操作过于频繁，请稍后再试'
  if (status && status >= 500) return '服务器异常，请稍后重试'
  if (err.code === 'ECONNABORTED') return '请求超时，请检查网络后重试'
  return '网络异常，请检查网络连接'
}

service.interceptors.response.use(
  (res) => {
    if (res.config.responseType === 'blob') return res
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return body
  },
  (err) => {
    const status = err.response?.status
    if (status === 401) {
      unauthorizedHandler?.()
      ElMessage.error(err.response?.data?.message || '登录状态已失效，请重新登录')
    } else if (!err.config?.silent) {
      ElMessage.error(errorMessage(err))
    }
    return Promise.reject(new Error(errorMessage(err)))
  }
)

export const http = {
  get<T = any>(url: string, params?: any, config?: any): Promise<T> {
    return service.get(url, { params, ...(config || {}) }) as unknown as Promise<T>
  },
  post<T = any>(url: string, data?: any, config?: any): Promise<T> {
    return service.post(url, data, config) as unknown as Promise<T>
  },
  put<T = any>(url: string, data?: any): Promise<T> {
    return service.put(url, data) as unknown as Promise<T>
  },
  patch<T = any>(url: string, data?: any, config?: any): Promise<T> {
    return service.patch(url, data, config) as unknown as Promise<T>
  },
  del<T = any>(url: string, config?: any): Promise<T> {
    return service.delete(url, config) as unknown as Promise<T>
  }
}

export async function download(url: string, params?: any, fallbackName = 'export.csv') {
  try {
    const res: any = await service.get(url, { params, responseType: 'blob', timeout: 60000 })
    const blob: Blob = res.data
    if (blob.type && blob.type.includes('application/json')) {
      const text = await blob.text()
      let msg = '导出失败'
      try {
        msg = JSON.parse(text).message || msg
      } catch {
        /* ignore */
      }
      ElMessage.error(msg)
      return
    }
    let filename = fallbackName
    const dispo: string = res.headers?.['content-disposition'] || ''
    const m = /filename\*=UTF-8''([^;]+)/i.exec(dispo)
    if (m) filename = decodeURIComponent(m[1])
    const link = document.createElement('a')
    const href = URL.createObjectURL(blob)
    link.href = href
    link.download = filename
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(href)
    ElMessage.success('导出成功')
  } catch (e: any) {
    ElMessage.error(e?.message || '导出失败')
  }
}

export async function uploadFile(file: File): Promise<{ id: number; url: string; originalName: string }> {
  const form = new FormData()
  form.append('file', file)
  return service.post('/files/upload', form, { headers: { 'Content-Type': 'multipart/form-data' } }) as any
}
