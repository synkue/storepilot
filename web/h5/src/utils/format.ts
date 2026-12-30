import dayjs from 'dayjs'

export function money(v: any, digits = 2): string {
  const n = Number(v ?? 0)
  if (!isFinite(n)) return '0.00'
  return n.toFixed(digits)
}

export function qty(v: any): string {
  const n = Number(v ?? 0)
  if (!isFinite(n)) return '0'
  return Number.isInteger(n) ? String(n) : n.toFixed(3).replace(/0+$/, '').replace(/\.$/, '')
}

export function dt(v: any, fmt = 'MM-DD HH:mm'): string {
  if (!v) return '-'
  const d = dayjs(v)
  return d.isValid() ? d.format(fmt) : String(v)
}

export function d(v: any): string {
  if (!v) return '-'
  const x = dayjs(v)
  return x.isValid() ? x.format('YYYY-MM-DD') : String(v)
}

export function timeOnly(v: any): string {
  if (!v) return '-'
  const x = dayjs(v)
  return x.isValid() ? x.format('HH:mm') : String(v)
}

export type TagType = 'success' | 'warning' | 'danger' | 'info' | 'primary' | undefined

export function tagClass(type?: TagType | string): string {
  if (type === 'success') return 'tag-green'
  if (type === 'warning') return 'tag-amber'
  if (type === 'danger') return 'tag-red'
  if (type === 'primary') return 'tag-indigo'
  return 'tag-gray'
}

export const PURCHASE_STATUS: Record<string, [string, TagType]> = {
  draft: ['草稿', 'info'],
  pending: ['待审批', 'warning'],
  approved: ['已审批', 'primary'],
  receiving: ['部分收货', 'warning'],
  completed: ['已完成', 'success'],
  rejected: ['已驳回', 'danger'],
  cancelled: ['已取消', 'info']
}

export const STOCKTAKE_STATUS: Record<string, [string, TagType]> = {
  counting: ['盘点中', 'primary'],
  pending_review: ['待复核', 'warning'],
  approved: ['已通过', 'success'],
  rejected: ['已驳回', 'danger'],
  cancelled: ['已取消', 'info']
}

export const TRANSFER_STATUS: Record<string, [string, TagType]> = {
  pending: ['待审批', 'warning'],
  approved: ['已审批待发货', 'primary'],
  in_transit: ['在途', 'warning'],
  completed: ['已入库', 'success'],
  rejected: ['已驳回', 'danger'],
  cancelled: ['已取消', 'info']
}

export const ADJUST_STATUS: Record<string, [string, TagType]> = {
  pending: ['待审批', 'warning'],
  approved: ['已通过', 'success'],
  rejected: ['已驳回', 'danger'],
  cancelled: ['已取消', 'info']
}

export const RETURN_STATUS: Record<string, [string, TagType]> = {
  pending: ['待审批', 'warning'],
  completed: ['已退货完成', 'success'],
  rejected: ['已驳回', 'danger'],
  cancelled: ['已取消', 'info']
}

export const ORDER_STATUS: Record<string, [string, TagType]> = {
  paid: ['已完成', 'success'],
  partially_refunded: ['部分退款', 'warning'],
  refunded: ['已退款', 'danger'],
  cancelled: ['已取消', 'info']
}

export const ACTIVE_STATUS: Record<string, [string, TagType]> = {
  active: ['启用', 'success'],
  inactive: ['停用', 'info'],
  disabled: ['停用', 'info'],
  trial: ['试用中', 'warning'],
  suspended: ['已暂停', 'danger'],
  expired: ['已到期', 'info']
}

export const PAYMENT_STATUS: Record<string, [string, TagType]> = {
  offline_paid: ['已线下收款', 'success'],
  paid: ['已支付', 'success'],
  pending: ['待支付', 'warning'],
  waived: ['已减免', 'info'],
  failed: ['支付失败', 'danger']
}

export function statusOf(map: Record<string, [string, TagType]>, code?: string): [string, TagType] {
  return map[code || ''] || [code || '-', 'info']
}
