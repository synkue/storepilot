<template>
  <div class="page-scroll with-tab">
    <div class="chips" style="margin-bottom: 10px">
      <button v-for="t in visibleTabs" :key="t.key" class="chip" :class="{ active: activeTab === t.key }" @click="switchTab(t.key)">
        {{ t.label }}
      </button>
    </div>

    <div class="row-between" style="margin-bottom: 10px">
      <div class="row" style="gap: 8px">
        <button class="chip" style="min-height: 32px; padding: 0 12px; font-size: 12px" :class="{ active: onlyPending }" @click="setOnlyPending(true)">待审批</button>
        <button class="chip" style="min-height: 32px; padding: 0 12px; font-size: 12px" :class="{ active: !onlyPending }" @click="setOnlyPending(false)">全部单据</button>
      </div>
      <span class="faint small">共 {{ total }} 条</span>
    </div>

    <div v-if="!canApprove" class="notice-box info" style="margin-bottom: 10px">
      <span>ℹ️</span>
      <span>当前角色可查看单据明细，但没有该类型单据的审批权限，请联系店长或租户管理员处理。</span>
    </div>

    <div v-if="loading && !list.length" class="loading-block"><div class="spinner"></div><span>正在加载单据…</span></div>

    <template v-else>
      <div v-if="error" class="error-box">
        <span>⚠️</span>
        <span class="grow">{{ error }}</span>
        <button class="btn btn-sm btn-soft" @click="load">重试</button>
      </div>

      <div v-if="list.length">
        <div v-for="doc in list" :key="doc._key" class="doc-card">
          <div class="doc-head">
            <div class="grow">
              <div class="item-title">{{ doc.title }}</div>
              <div class="doc-no">{{ doc.subtitle }}</div>
            </div>
            <span class="tag" :class="doc.tagClass">{{ doc.statusLabel }}</span>
          </div>
          <div class="doc-meta">
            <div v-for="(ln, i) in doc.lines" :key="i" :style="ln.span ? 'grid-column: span 2' : ''">
              <span class="k">{{ ln.k }}</span><span :class="ln.cls || ''">{{ ln.v }}</span>
            </div>
          </div>
          <div class="doc-actions">
            <button class="btn btn-sm" @click="openDetail(doc)">查看明细</button>
            <template v-if="canApprove && doc.status === 'pending'">
              <button class="btn btn-sm btn-danger" @click="openReject(doc)">驳回</button>
              <button class="btn btn-sm btn-success" :disabled="actingId === doc.rawId" @click="approveDoc(doc)">
                {{ actingId === doc.rawId ? '处理中…' : '通过' }}
              </button>
            </template>
          </div>
        </div>
      </div>
      <div v-else-if="!error" class="empty">
        <div class="empty-icon">✅</div>
        <div class="empty-title">{{ onlyPending ? '当前没有待审批的' + curTab.label : '暂无' + curTab.label + '记录' }}</div>
        <div class="empty-desc">{{ onlyPending ? '所有单据均已处理完毕，可切换「全部单据」查看历史记录' : '有新单据提交后会显示在这里' }}</div>
      </div>

      <div v-if="list.length < total" style="margin-top: 12px">
        <button class="btn btn-block btn-soft" :disabled="loadingMore" @click="loadMore">{{ loadingMore ? '加载中…' : '加载更多' }}</button>
      </div>
    </template>

    <Sheet v-model="detailVisible" :title="curTab.label + '明细'">
      <div v-if="detailLoading" class="loading-block"><div class="spinner"></div><span>加载明细中…</span></div>
      <template v-else-if="detailData">
        <div class="row-top" style="margin-bottom: 10px">
          <div class="grow">
            <div class="bold">{{ detailHeader.orderNo || detailHeader.returnNo || detailHeader.transferNo || detailHeader.adjNo }}</div>
            <div class="doc-no">{{ detailSummary }}</div>
          </div>
          <span class="tag" :class="tagClass(statusOf(curTab.statusMap, detailHeader.status)[1])">{{ statusOf(curTab.statusMap, detailHeader.status)[0] }}</span>
        </div>
        <div class="doc-meta" style="grid-template-columns: 1fr 1fr; margin-bottom: 12px">
          <template v-for="(ln, i) in detailLines" :key="i">
            <div :style="ln.span ? 'grid-column: span 2' : ''"><span class="k">{{ ln.k }}</span>{{ ln.v }}</div>
          </template>
        </div>
        <div class="section-title" style="margin: 4px 0 8px">商品明细（{{ detailItems.length }} 项）</div>
        <div v-if="detailItems.length" class="list-card" style="box-shadow: none; border: 1px solid var(--border)">
          <div v-for="(it, idx) in detailItems" :key="it.id || idx" class="list-item" style="min-height: 52px">
            <div class="grow">
              <div class="item-title" style="font-size: 14px">{{ it.skuName }}</div>
              <div class="item-sub mono">{{ it.skuCode }}<span v-if="it.unit"> · {{ it.unit }}</span></div>
            </div>
            <div style="text-align: right; flex-shrink: 0">
              <div class="bold mono">{{ qty(it.qty) }}{{ it.unit || '' }}</div>
              <div class="faint small mono" v-if="it.amount !== undefined && it.amount !== null">¥{{ money(it.amount) }}</div>
            </div>
          </div>
        </div>
        <div v-else class="faint small">暂无商品明细</div>
      </template>
    </Sheet>

    <Sheet v-model="rejectVisible" :title="'驳回' + curTab.label">
      <div class="row" style="gap: 8px; margin-bottom: 12px">
        <span class="tag tag-gray mono">{{ rejectDoc?.title }}</span>
        <span class="small muted ellipsis">{{ rejectDoc?.subtitle }}</span>
      </div>
      <div class="field">
        <label class="field-label">驳回原因 <span class="red">*</span></label>
        <textarea v-model="rejectReason" class="input" maxlength="200" placeholder="请填写驳回原因，提交人将在消息中心收到通知"></textarea>
      </div>
      <template #footer>
        <button class="btn" @click="rejectVisible = false">取消</button>
        <button class="btn btn-danger" :disabled="!!actingId" @click="confirmReject">{{ actingId ? '处理中…' : '确认驳回' }}</button>
      </template>
    </Sheet>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import Sheet from '@/components/Sheet.vue'
import { inventoryApi, purchaseApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import {
  ADJUST_STATUS, PURCHASE_STATUS, RETURN_STATUS, TRANSFER_STATUS,
  dt, money, qty, statusOf, tagClass, type TagType
} from '@/utils/format'
import { confirmAction, errMsg, toast } from '@/utils/ui'

interface TabDef {
  key: string
  label: string
  viewPerm: string
  approvePerm: string
  statusMap: Record<string, [string, TagType]>
}

interface MetaLine {
  k: string
  v: string
  cls?: string
  span?: boolean
}

const tabs: TabDef[] = [
  { key: 'purchase', label: '采购单', viewPerm: 'purchase:view', approvePerm: 'purchase:approve', statusMap: PURCHASE_STATUS },
  { key: 'return', label: '采购退货', viewPerm: 'purchase:view', approvePerm: 'purchase:approve', statusMap: RETURN_STATUS },
  { key: 'transfer', label: '门店调拨', viewPerm: 'inventory:view', approvePerm: 'inventory:approve', statusMap: TRANSFER_STATUS },
  { key: 'adjustment', label: '报损报溢', viewPerm: 'inventory:view', approvePerm: 'inventory:approve', statusMap: ADJUST_STATUS }
]

const route = useRoute()
const auth = useAuthStore()

const visibleTabs = computed(() => tabs.filter((t) => auth.hasPerm(t.viewPerm)))
const activeTab = ref<string>((() => {
  const fromQuery = tabs.find((t) => t.key === route.query.tab && auth.hasPerm(t.viewPerm))
  if (fromQuery) return fromQuery.key
  const first = tabs.find((t) => auth.hasPerm(t.viewPerm))
  return first ? first.key : 'purchase'
})())
const curTab = computed(() => tabs.find((t) => t.key === activeTab.value) || tabs[0])
const canApprove = computed(() => auth.hasPerm(curTab.value.approvePerm))

const onlyPending = ref(true)
const loading = ref(false)
const loadingMore = ref(false)
const error = ref('')
const list = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10

const actingId = ref<number | null>(null)
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailData = ref<any>(null)
const rejectVisible = ref(false)
const rejectDoc = ref<any>(null)
const rejectReason = ref('')

const detailHeader = computed(() => detailData.value?.header || {})
const detailItems = computed<any[]>(() => detailData.value?.items || [])
const detailSummary = computed(() => {
  const hd = detailHeader.value
  switch (activeTab.value) {
    case 'purchase':
      return `${hd.supplierName || '-'} · ${hd.storeName || '-'} / ${hd.warehouseName || '-'}`
    case 'return':
      return `${hd.supplierName || '-'} · 关联采购单 ${hd.orderNo || '-'}`
    case 'transfer':
      return `${hd.fromStoreName || '-'}（${hd.fromWarehouseName || '-'}） → ${hd.toStoreName || '-'}（${hd.toWarehouseName || '-'}）`
    default:
      return `${hd.storeName || '-'} / ${hd.warehouseName || '-'} · ${hd.type === 'profit' ? '报溢入库' : '报损出库'}`
  }
})
const detailLines = computed<MetaLine[]>(() => {
  const hd = detailHeader.value
  if (!hd || !hd.id) return []
  const base: MetaLine[] = [
    { k: '创建人', v: hd.createdByName || '-' },
    { k: '创建时间', v: dt(hd.createdAt) },
    { k: '总数量', v: qty(hd.totalQty) },
    { k: '总金额', v: '¥' + money(hd.totalAmount) }
  ]
  if (hd.approvedByName) base.push({ k: '审批人', v: hd.approvedByName + ' · ' + dt(hd.approvedAt) })
  if (hd.rejectReason) base.push({ k: '驳回原因', v: hd.rejectReason, span: true })
  if (hd.remark) base.push({ k: '备注', v: hd.remark, span: true })
  if (hd.reason) base.push({ k: '原因', v: hd.reason, span: true })
  return base
})

function normalizePurchase(o: any) {
  return {
    _key: 'p' + o.id,
    rawId: o.id,
    kind: 'purchase',
    title: o.orderNo,
    subtitle: `${o.supplierName || '-'} · ${o.warehouseName || o.storeName || '-'}`,
    status: o.status,
    statusLabel: statusOf(PURCHASE_STATUS, o.status)[0],
    tagClass: tagClass(statusOf(PURCHASE_STATUS, o.status)[1]),
    lines: [
      { k: '采购金额', v: '¥' + money(o.totalAmount), cls: 'bold mono' },
      { k: '商品数量', v: qty(o.totalQty) },
      { k: '提交人', v: o.createdByName || '-' },
      { k: '提交时间', v: dt(o.submittedAt || o.createdAt) }
    ]
  }
}
function normalizeReturn(o: any) {
  return {
    _key: 'r' + o.id,
    rawId: o.id,
    kind: 'return',
    title: o.returnNo,
    subtitle: `${o.supplierName || '-'} · 采购单 ${o.orderNo || '-'}`,
    status: o.status,
    statusLabel: statusOf(RETURN_STATUS, o.status)[0],
    tagClass: tagClass(statusOf(RETURN_STATUS, o.status)[1]),
    lines: [
      { k: '退货金额', v: '¥' + money(o.totalAmount), cls: 'bold mono' },
      { k: '退货数量', v: qty(o.totalQty) },
      { k: '创建人', v: o.createdByName || '-' },
      { k: '创建时间', v: dt(o.createdAt) },
      { k: '退货原因', v: o.reason || '-', span: true }
    ]
  }
}
function normalizeTransfer(o: any) {
  return {
    _key: 't' + o.id,
    rawId: o.id,
    kind: 'transfer',
    title: o.transferNo,
    subtitle: `${o.fromStoreName || '-'} → ${o.toStoreName || '-'}`,
    status: o.status,
    statusLabel: statusOf(TRANSFER_STATUS, o.status)[0],
    tagClass: tagClass(statusOf(TRANSFER_STATUS, o.status)[1]),
    lines: [
      { k: '调拨数量', v: qty(o.totalQty) },
      { k: '调拨金额', v: '¥' + money(o.totalAmount), cls: 'bold mono' },
      { k: '调出仓', v: o.fromWarehouseName || '-' },
      { k: '调入仓', v: o.toWarehouseName || '-' },
      { k: '创建人', v: o.createdByName || '-' },
      { k: '创建时间', v: dt(o.createdAt) }
    ]
  }
}
function normalizeAdjustment(o: any) {
  const isProfit = o.type === 'profit'
  return {
    _key: 'a' + o.id,
    rawId: o.id,
    kind: 'adjustment',
    title: o.adjNo,
    subtitle: `${isProfit ? '报溢入库' : '报损出库'} · ${o.warehouseName || o.storeName || '-'}`,
    status: o.status,
    statusLabel: statusOf(ADJUST_STATUS, o.status)[0],
    tagClass: tagClass(statusOf(ADJUST_STATUS, o.status)[1]),
    lines: [
      { k: '单据类型', v: isProfit ? '报溢入库' : '报损出库' },
      { k: '数量', v: qty(o.totalQty) },
      { k: '金额', v: '¥' + money(o.totalAmount), cls: 'bold mono' },
      { k: '创建时间', v: dt(o.createdAt) },
      { k: '原因', v: o.reason || '-', span: true }
    ]
  }
}

function statusParam() {
  return onlyPending.value ? 'pending' : undefined
}

async function fetchPage(p: number) {
  const params: any = { storeId: auth.storeId, status: statusParam(), page: p, pageSize }
  let res: any
  if (activeTab.value === 'purchase') {
    res = await purchaseApi.orders(params)
    return { items: (res?.items || []).map(normalizePurchase), total: res?.total || 0 }
  }
  if (activeTab.value === 'return') {
    res = await purchaseApi.returns(params)
    return { items: (res?.items || []).map(normalizeReturn), total: res?.total || 0 }
  }
  if (activeTab.value === 'transfer') {
    res = await inventoryApi.transfers(params)
    return { items: (res?.items || []).map(normalizeTransfer), total: res?.total || 0 }
  }
  res = await inventoryApi.adjustments(params)
  return { items: (res?.items || []).map(normalizeAdjustment), total: res?.total || 0 }
}

async function load() {
  loading.value = true
  error.value = ''
  page.value = 1
  try {
    const { items, total: t } = await fetchPage(1)
    list.value = items
    total.value = t
  } catch (e: any) {
    error.value = errMsg(e, '单据加载失败，请检查网络后重试')
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadMore() {
  if (loadingMore.value) return
  loadingMore.value = true
  try {
    const next = page.value + 1
    const { items, total: t } = await fetchPage(next)
    list.value = [...list.value, ...items]
    total.value = t
    page.value = next
  } catch (e: any) {
    toast(errMsg(e, '加载更多失败'))
  } finally {
    loadingMore.value = false
  }
}

function switchTab(key: string) {
  if (activeTab.value === key) return
  activeTab.value = key
  detailVisible.value = false
  list.value = []
  load()
}
function setOnlyPending(v: boolean) {
  if (onlyPending.value === v) return
  onlyPending.value = v
  load()
}

async function openDetail(doc: any) {
  detailVisible.value = true
  detailLoading.value = true
  detailData.value = null
  try {
    if (doc.kind === 'purchase') detailData.value = await purchaseApi.order(doc.rawId)
    else if (doc.kind === 'return') detailData.value = await purchaseApi.returnDetail(doc.rawId)
    else if (doc.kind === 'transfer') detailData.value = await inventoryApi.transfer(doc.rawId)
    else detailData.value = await inventoryApi.adjustment(doc.rawId)
  } catch (e: any) {
    detailVisible.value = false
    toast(errMsg(e, '单据明细加载失败'))
  } finally {
    detailLoading.value = false
  }
}

async function doApprove(doc: any) {
  if (doc.kind === 'purchase') return purchaseApi.approve(doc.rawId)
  if (doc.kind === 'return') return purchaseApi.approveReturn(doc.rawId)
  if (doc.kind === 'transfer') return inventoryApi.approveTransfer(doc.rawId)
  return inventoryApi.approveAdjustment(doc.rawId)
}
async function doReject(doc: any, reason: string) {
  if (doc.kind === 'purchase') return purchaseApi.reject(doc.rawId, reason)
  if (doc.kind === 'return') return purchaseApi.rejectReturn(doc.rawId, reason)
  if (doc.kind === 'transfer') return inventoryApi.rejectTransfer(doc.rawId, reason)
  return inventoryApi.rejectAdjustment(doc.rawId, reason)
}

async function approveDoc(doc: any) {
  if (actingId.value) return
  const ok = await confirmAction({
    title: '确认通过',
    message: `确定通过${curTab.value.label}「${doc.title}」吗？\n通过后将按单据流程继续执行（如收货、出库、调整库存等）。`,
    confirmText: '确认通过'
  })
  if (!ok) return
  actingId.value = doc.rawId
  try {
    await doApprove(doc)
    toast('审批已通过', 'success')
    detailVisible.value = false
    await load()
  } catch (e: any) {
    toast(errMsg(e, '审批失败，请重试'))
  } finally {
    actingId.value = null
  }
}

function openReject(doc: any) {
  rejectDoc.value = doc
  rejectReason.value = ''
  rejectVisible.value = true
}
async function confirmReject() {
  const reason = rejectReason.value.trim()
  if (!reason) {
    toast('请填写驳回原因')
    return
  }
  if (actingId.value || !rejectDoc.value) return
  const doc = rejectDoc.value
  actingId.value = doc.rawId
  try {
    await doReject(doc, reason)
    rejectVisible.value = false
    detailVisible.value = false
    toast('单据已驳回')
    await load()
  } catch (e: any) {
    toast(errMsg(e, '驳回失败，请重试'))
  } finally {
    actingId.value = null
  }
}

watch(
  () => auth.storeId,
  () => load()
)

onMounted(() => {
  if (!visibleTabs.value.some((t) => t.key === activeTab.value)) activeTab.value = visibleTabs.value[0]?.key || 'purchase'
  load()
})
</script>
