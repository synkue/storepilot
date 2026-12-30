import dayjs from 'dayjs'

export function money(v: any, digits = 2): string {
  const n = Number(v ?? 0)
  if (!isFinite(n)) return '0.00'
  return n.toFixed(digits)
}

export function num(v: any, digits = 0): string {
  const n = Number(v ?? 0)
  if (!isFinite(n)) return '0'
  return n.toFixed(digits)
}

export function qty(v: any): string {
  const n = Number(v ?? 0)
  if (!isFinite(n)) return '0'
  return Number.isInteger(n) ? String(n) : n.toFixed(3).replace(/0+$/, '').replace(/\.$/, '')
}

export function dt(v: any): string {
  if (!v) return '-'
  const d = dayjs(v)
  return d.isValid() ? d.format('YYYY-MM-DD HH:mm') : String(v)
}

export function d(v: any): string {
  if (!v) return '-'
  const x = dayjs(v)
  return x.isValid() ? x.format('YYYY-MM-DD') : String(v)
}

export function today(): string {
  return dayjs().format('YYYY-MM-DD')
}

export function daysAgo(n: number): string {
  return dayjs().subtract(n, 'day').format('YYYY-MM-DD')
}

export function monthStart(): string {
  return dayjs().startOf('month').format('YYYY-MM-DD')
}

export function dateRange(shortcut?: string): [string, string] {
  const now = dayjs()
  if (shortcut === 'today') return [now.format('YYYY-MM-DD'), now.format('YYYY-MM-DD')]
  if (shortcut === 'yesterday') return [now.subtract(1, 'day').format('YYYY-MM-DD'), now.subtract(1, 'day').format('YYYY-MM-DD')]
  if (shortcut === 'week') return [now.subtract(6, 'day').format('YYYY-MM-DD'), now.format('YYYY-MM-DD')]
  if (shortcut === 'month') return [now.startOf('month').format('YYYY-MM-DD'), now.format('YYYY-MM-DD')]
  return [now.subtract(29, 'day').format('YYYY-MM-DD'), now.format('YYYY-MM-DD')]
}

export function toIsoDateTime(v: any): string | null {
  if (!v) return null
  const x = dayjs(v)
  return x.isValid() ? x.format('YYYY-MM-DDTHH:mm:ss') : null
}

export type TagType = 'success' | 'warning' | 'danger' | 'info' | 'primary' | undefined

export const ORDER_STATUS: Record<string, [string, TagType]> = {
  paid: ['已完成', 'success'],
  partially_refunded: ['部分退款', 'warning'],
  refunded: ['已退款', 'danger'],
  cancelled: ['已取消', 'info']
}

export const SHIFT_STATUS: Record<string, [string, TagType]> = {
  open: ['当班中', 'success'],
  closed: ['已交班', 'info']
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

export const RECO_STATUS: Record<string, [string, TagType]> = {
  pending: ['待处理', 'warning'],
  accepted: ['已采纳', 'success'],
  dismissed: ['已忽略', 'info'],
  superseded: ['已失效', 'info']
}

export const FORECAST_STATUS: Record<string, [string, TagType]> = {
  pending: ['排队中', 'warning'],
  running: ['计算中', 'primary'],
  done: ['已完成', 'success'],
  insufficient_data: ['数据不足', 'info'],
  failed: ['失败', 'danger']
}

export const COUPON_STATUS: Record<string, [string, TagType]> = {
  unused: ['未使用', 'success'],
  used: ['已核销', 'info'],
  expired: ['已过期', 'warning'],
  revoked: ['已撤销', 'danger']
}

export const ACTIVE_STATUS: Record<string, [string, TagType]> = {
  active: ['启用', 'success'],
  inactive: ['停用', 'info'],
  disabled: ['已禁用', 'danger'],
  trial: ['试用中', 'warning'],
  suspended: ['已暂停', 'danger'],
  expired: ['已到期', 'info']
}

export const METHOD_LABEL: Record<string, string> = {
  cash: '现金',
  wechat: '微信支付',
  alipay: '支付宝',
  bank_card: '银行卡',
  balance: '储值余额',
  offline_bank_transfer: '线下转账',
  offline_cash: '线下现金',
  offline_payment: '线下支付'
}

export const PAYMENT_STATUS: Record<string, [string, TagType]> = {
  offline_paid: ['已线下收款', 'success'],
  paid: ['已支付', 'success'],
  pending: ['待支付', 'warning'],
  waived: ['已减免', 'info'],
  failed: ['支付失败', 'danger'],
  unpaid: ['未支付', 'info']
}

export const MEMBER_GENDER: Record<string, string> = { male: '男', female: '女', unknown: '未知' }

export function statusOf(map: Record<string, [string, TagType]>, code: string): [string, TagType] {
  return map[code] || [code || '-', 'info']
}
