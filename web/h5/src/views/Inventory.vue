<template>
  <div class="page-scroll with-tab">
    <div class="search-row">
      <div class="input-wrap">
        <input v-model.trim="keyword" class="input" placeholder="商品名称 / SKU 编码 / 条码" enterkeyhint="search" @keyup.enter="search" />
        <button v-if="keyword" class="input-affix" aria-label="清空" @click="clearKeyword">✕</button>
      </div>
      <button class="scan-btn" aria-label="扫码查询" @click="scanVisible = true">
        <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7V5a2 2 0 0 1 2-2h2" /><path d="M17 3h2a2 2 0 0 1 2 2v2" /><path d="M21 17v2a2 2 0 0 1-2 2h-2" /><path d="M7 21H5a2 2 0 0 1-2-2v-2" /><path d="M7 12h10" /></svg>
      </button>
    </div>

    <div class="chips" style="margin-top: 10px">
      <button class="chip" :class="{ active: filter === 'all' }" @click="switchFilter('all')">全部库存</button>
      <button class="chip" :class="{ active: filter === 'warning' }" @click="switchFilter('warning')">
        仅看预警<span v-if="summary.warningCount">（{{ summary.warningCount }}）</span>
      </button>
    </div>

    <div v-if="lastScan" class="notice-box info mt8">
      <span>📷</span>
      <span class="grow">已扫描条码：<b class="mono">{{ lastScan }}</b></span>
      <button class="small bold" style="color: inherit" @click="lastScan = ''">清除</button>
    </div>

    <div class="summary-strip mt12">
      <div class="summary-cell">
        <div class="v">{{ summary.skuCount ?? '-' }}</div>
        <div class="k">有库存 SKU</div>
      </div>
      <div class="summary-cell">
        <div class="v">{{ qty(summary.totalQty) }}</div>
        <div class="k">库存总量</div>
      </div>
      <div class="summary-cell">
        <div class="v" :class="summary.warningCount > 0 ? 'orange' : ''">{{ summary.warningCount ?? 0 }}</div>
        <div class="k">预警商品</div>
      </div>
    </div>
    <div class="row-between small muted" style="margin: -4px 2px 10px">
      <span>库存金额（成本口径）¥{{ money(summary.totalCost) }}</span>
      <span v-if="filter === 'all'">共 {{ total }} 条</span>
      <span v-else>共 {{ list.length }} 条</span>
    </div>

    <div v-if="loading && !list.length" class="loading-block"><div class="spinner"></div><span>正在查询库存…</span></div>

    <template v-else>
      <div v-if="error" class="error-box">
        <span>⚠️</span>
        <span class="grow">{{ error }}</span>
        <button class="btn btn-sm btn-soft" @click="reload">重试</button>
      </div>

      <div v-if="list.length" class="list-card">
        <button v-for="row in list" :key="row._key" class="list-item" style="width: 100%; text-align: left" @click="detail = row">
          <div class="avatar" :style="row.warning === 'low' || row.warning === 'out' ? 'background: var(--warning-soft); color: var(--warning)' : ''">
            {{ (row.spuName || row.skuName || row.skuCode || '商').slice(0, 1) }}
          </div>
          <div class="grow">
            <div class="item-title ellipsis">{{ row.skuName || row.spuName }}</div>
            <div class="item-sub mono ellipsis">
              {{ row.skuCode }}<span v-if="row.barcode"> · {{ row.barcode }}</span>
            </div>
            <div class="row" style="gap: 6px; margin-top: 5px">
              <span v-if="row.warehouseName" class="tag tag-gray">{{ row.warehouseName }}</span>
              <span v-if="row.warning === 'low'" class="tag tag-amber">库存偏低</span>
              <span v-else-if="row.warning === 'over'" class="tag tag-amber">库存偏高</span>
              <span v-else-if="row.warning === 'out'" class="tag tag-red">缺货</span>
              <span v-if="row.minQty !== undefined && row.minQty !== null" class="faint small">预警线 {{ qty(row.minQty) }}</span>
            </div>
          </div>
          <div class="stock-qty">
            <div class="n" :class="Number(row.qty) <= 0 ? 'zero' : row.warning === 'low' ? 'low' : ''">{{ qty(row.qty) }}</div>
            <div class="u">{{ row.unit || '件' }}</div>
          </div>
        </button>
      </div>

      <div v-else-if="!error" class="empty">
        <div class="empty-icon">📦</div>
        <div class="empty-title">{{ filter === 'warning' ? '暂无库存预警' : keyword ? '未找到匹配的库存商品' : '暂无库存数据' }}</div>
        <div class="empty-desc">{{ filter === 'warning' ? '当前门店库存均在预警线范围内' : keyword ? '请检查关键词或尝试扫码查询' : '可切换门店后重试' }}</div>
      </div>

      <div v-if="filter === 'all' && list.length < total" style="margin-top: 12px">
        <button class="btn btn-block btn-soft" :disabled="loadingMore" @click="loadMore">{{ loadingMore ? '加载中…' : '加载更多' }}</button>
      </div>
    </template>

    <Sheet v-model="detailVisible" :title="detail?.skuName || detail?.spuName || '库存详情'">
      <template v-if="detail">
        <div class="row" style="gap: 8px; flex-wrap: wrap; margin-bottom: 12px">
          <span class="tag tag-gray mono">{{ detail.skuCode }}</span>
          <span v-if="detail.warning === 'low'" class="tag tag-amber">库存偏低</span>
          <span v-else-if="detail.warning === 'over'" class="tag tag-amber">库存偏高</span>
          <span v-else-if="detail.warning === 'normal'" class="tag tag-green">库存正常</span>
          <span v-if="detail.warehouseName" class="tag tag-indigo">{{ detail.storeName || '' }} · {{ detail.warehouseName }}</span>
        </div>
        <div class="kpi-card" style="box-shadow: none; background: #f8fafc; text-align: center; padding: 16px">
          <div class="kpi-label" style="justify-content: center">当前可用库存</div>
          <div class="kpi-value" style="font-size: 34px">{{ qty(detail.qty) }}<small> {{ detail.unit || '件' }}</small></div>
        </div>
        <div class="doc-meta" style="grid-template-columns: 1fr 1fr; margin-top: 12px">
          <div><span class="k">商品名称</span>{{ detail.spuName || detail.skuName || '-' }}</div>
          <div><span class="k">条码</span><span class="mono">{{ detail.barcode || '-' }}</span></div>
          <div><span class="k">门店</span>{{ detail.storeName || '-' }}</div>
          <div><span class="k">仓库</span>{{ detail.warehouseName || '-' }}</div>
          <template v-if="detail.avgCost !== undefined && detail.avgCost !== null">
            <div><span class="k">移动均价</span>¥{{ money(detail.avgCost) }}</div>
            <div><span class="k">库存成本</span>¥{{ money(detail.totalCost) }}</div>
          </template>
          <template v-if="detail.storeQty !== undefined && detail.storeQty !== null">
            <div><span class="k">门店总库存</span>{{ qty(detail.storeQty) }} {{ detail.unit || '件' }}</div>
            <div><span class="k">锁定数量</span>{{ qty(detail.lockedQty) }}</div>
          </template>
          <template v-if="detail.minQty !== undefined && detail.minQty !== null">
            <div><span class="k">最低预警线</span>{{ qty(detail.minQty) }}</div>
            <div><span class="k">最高预警线</span>{{ detail.maxQty !== null && detail.maxQty !== undefined ? qty(detail.maxQty) : '-' }}</div>
          </template>
        </div>
        <div class="notice-box info" style="margin-top: 12px">
          <span>ℹ️</span>
          <span>库存以门店仓可用数量为准；如需调整请通过盘点、报损报溢或调拨单据处理并走审批流程。</span>
        </div>
      </template>
    </Sheet>

    <ScanSheet v-model="scanVisible" @scanned="onScanned" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Sheet from '@/components/Sheet.vue'
import ScanSheet from '@/components/ScanSheet.vue'
import { inventoryApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { money, qty } from '@/utils/format'
import { errMsg, toast } from '@/utils/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const keyword = ref('')
const filter = ref<'all' | 'warning'>(route.query.filter === 'warning' ? 'warning' : 'all')
const lastScan = ref('')
const scanVisible = ref(false)

const loading = ref(false)
const loadingMore = ref(false)
const error = ref('')
const list = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 15
const summary = reactive<any>({ skuCount: 0, totalQty: 0, totalCost: 0, warningCount: 0 })

const detail = ref<any>(null)
const detailVisible = computed({
  get: () => !!detail.value,
  set: (v: boolean) => {
    if (!v) detail.value = null
  }
})

function normalizeStock(rows: any[]) {
  return rows.map((r: any) => ({ ...r, _key: 's' + r.id }))
}
function normalizeWarnings(rows: any[]) {
  return rows.map((r: any) => ({
    ...r,
    _key: 'w' + r.ruleId + '-' + r.skuId,
    warning: r.type === 'low' ? 'low' : r.type === 'over' ? 'over' : r.qty !== undefined && Number(r.qty) <= 0 ? 'out' : 'low',
    spuName: r.skuName,
    storeQty: undefined
  }))
}

async function loadSummary() {
  try {
    const s: any = await inventoryApi.stockSummary({ storeId: auth.storeId })
    Object.assign(summary, { skuCount: s?.skuCount ?? 0, totalQty: s?.totalQty ?? 0, totalCost: s?.totalCost ?? 0, warningCount: s?.warningCount ?? 0 })
  } catch {
    /* 汇总失败不阻断列表 */
  }
}

async function load() {
  loading.value = true
  error.value = ''
  page.value = 1
  try {
    if (filter.value === 'warning') {
      const rows: any = await inventoryApi.warnings({ storeId: auth.storeId, keyword: keyword.value || undefined })
      list.value = normalizeWarnings(rows || [])
      total.value = list.value.length
    } else {
      const res: any = await inventoryApi.stock({ storeId: auth.storeId, keyword: keyword.value || undefined, page: 1, pageSize })
      list.value = normalizeStock(res?.items || [])
      total.value = res?.total || 0
    }
  } catch (e: any) {
    error.value = errMsg(e, '库存加载失败，请检查网络后重试')
    list.value = []
  } finally {
    loading.value = false
  }
  loadSummary()
}

async function loadMore() {
  if (filter.value !== 'all' || loadingMore.value) return
  loadingMore.value = true
  try {
    const next = page.value + 1
    const res: any = await inventoryApi.stock({ storeId: auth.storeId, keyword: keyword.value || undefined, page: next, pageSize })
    const items = normalizeStock(res?.items || [])
    list.value = [...list.value, ...items]
    total.value = res?.total || total.value
    page.value = next
  } catch (e: any) {
    toast(errMsg(e, '加载更多失败'))
  } finally {
    loadingMore.value = false
  }
}

async function reload() {
  await load()
}

function search() {
  load()
}
function clearKeyword() {
  keyword.value = ''
  lastScan.value = ''
  load()
}
function switchFilter(f: 'all' | 'warning') {
  if (filter.value === f) return
  filter.value = f
  load()
}

async function onScanned(code: string) {
  lastScan.value = code
  keyword.value = code
  filter.value = 'all'
  await load()
  if (!list.value.length) {
    toast(`未找到条码 ${code} 对应的库存商品，可尝试手动输入商品名称查询`)
  } else if (list.value.length === 1) {
    detail.value = list.value[0]
  } else {
    toast(`找到 ${list.value.length} 条匹配库存`)
  }
}

watch(
  () => auth.storeId,
  () => {
    keyword.value = ''
    lastScan.value = ''
    list.value = []
    load()
  }
)

onMounted(async () => {
  await load()
  if (route.query.scan === '1') {
    router.replace({ path: '/inventory', query: route.query.filter ? { filter: route.query.filter } : {} })
    scanVisible.value = true
  }
})
</script>
