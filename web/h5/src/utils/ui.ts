import { reactive } from 'vue'

type ToastType = 'info' | 'success' | 'error'

interface UiState {
  toast: { show: boolean; msg: string; type: ToastType }
  confirm: {
    show: boolean
    title: string
    message: string
    confirmText: string
    cancelText: string
    danger: boolean
    resolve: ((v: boolean) => void) | null
  }
}

export const ui = reactive<UiState>({
  toast: { show: false, msg: '', type: 'info' },
  confirm: { show: false, title: '', message: '', confirmText: '确定', cancelText: '取消', danger: false, resolve: null }
})

let toastTimer: number | undefined

export function toast(msg: string, type: ToastType = 'info', duration = 2200) {
  if (!msg) return
  ui.toast.msg = String(msg).length > 140 ? String(msg).slice(0, 140) + '…' : String(msg)
  ui.toast.type = type
  ui.toast.show = true
  if (toastTimer) window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    ui.toast.show = false
  }, duration)
}

export function confirmAction(opts: { title: string; message?: string; confirmText?: string; cancelText?: string; danger?: boolean }): Promise<boolean> {
  return new Promise((resolve) => {
    ui.confirm = {
      show: true,
      title: opts.title,
      message: opts.message || '',
      confirmText: opts.confirmText || '确定',
      cancelText: opts.cancelText || '取消',
      danger: !!opts.danger,
      resolve
    }
  })
}

export function answerConfirm(v: boolean) {
  const resolve = ui.confirm.resolve
  ui.confirm.show = false
  ui.confirm.resolve = null
  if (resolve) resolve(v)
}

export function errMsg(e: any, fallback = '操作失败，请稍后重试'): string {
  if (!e) return fallback
  return e.message || e.msg || fallback
}
