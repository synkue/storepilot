<template>
  <div class="page-scroll with-tab">
    <div v-if="loading && !data" class="loading-block"><div class="spinner"></div><span>正在加载经营数据…</span></div>

    <template v-else-if="data">
      <div class="hero-card">
        <div class="hero-label">{{ storeName }} · 今日销售额（实收）</div>
        <div class="hero-value">¥{{ money(data.todaySales) }}</div>
        <div class="hero-meta">
          <div>今日订单<b>{{ data.todayOrders }} 单</b></div>
          <div>客单价<b>¥{{ money(data.avgOrderValue) }}</b></div>
          <div>较昨日<b :style="{ color: diffColor }">{{ diffText }}</b></div>
        </div>
        <div class="mini-bars">
          <div v-for="p in bars" :key="p.date" class="mini-bar-col">
            <div class="mini-bar-track">
              <div class="mini-bar" :class="{ dim: p.dim }" :style="{ height: p.h + '%' }"></div>
            </div>
            <div class="mini-bar-label">{{ p.label }}</div>
          </div>
        </div>
      </div>

      <div class="grid-2 mt12">
        <div class="kpi-card">
          <div class="kpi-label">今日毛利</div>
          <div class="kpi-value green">¥{{ money(data.todayGrossProfit) }}</div>
          <div class="kpi-sub">销售成本已按移动加权口径结转</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">今日退款</div>
          <div class="kpi-value" :class="Number(data.todayRefund) > 0 ? 'red' : ''">¥{{ money(data.todayRefund) }}</div>
          <div class="kpi-sub">退款按退款发生日冲减销售额与毛利</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">本月累计销售</div>
          <div class="kpi-value" style="font-size: 20px">¥{{ money(data.monthSales) }}</div>
          <div class="kpi-sub">本月 {{ data.monthOrders }} 单</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">库存预警</div>
          <div class="kpi-value" :class="data.lowStockCount > 0 ? 'orange' : ''">{{ data.lowStockCount }}<small> 项</small></div>
          <div class="kpi-sub">在售商品 {{ data.productCount }} 个</div>
        </div>
      </div>

      <div class="quick-grid mt12">
        <button class="quick-item" @click="router.push({ path: '/inventory', query: { scan: '1' } })">
          <span class="quick-icon indigo">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7V5a2 2 0 0 1 2-2h2" /><path d="M17 3h2a2 2 0 0 1 2 2v2" /><path d="M21 17v2a2 2 0 0 1-2 2h-2" /><path d="M7 21H5a2 2 0 0 1-2-2v-2" /><path d="M7 12h10" /></svg>
          </span>
          扫码查库存
        </button>
        <button class="quick-item" @click="router.push({ path: '/stocktakes', query: { create: '1' } })">
          <span class="quick-icon green">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="4" width="14" height="17" rx="2" /><path d="M9 4V3h6v1" /><path d="M9 10h6" /><path d="M9 14h6" /></svg>
          </span>
          发起盘点
        </button>
        <button class="quick-item" @click="router.push('/approvals')">
          <span class="quick-icon amber">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 11l3 3 8-8" /><path d="M20 12v6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h9" /></svg>
          </span>
          移动审批
        </button>
        <button class="quick-item" @click="router.push({ path: '/inventory', query: { filter: 'warning' } })">
          <span class="quick-icon rose">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 9v4" /><path d="M12 17h.01" /><path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" /></svg>
          </span>
          库存预警
        </button>
      </div>

      <div class="section-title">
        <span>待我处理</span>
        <span class="more" @click="router.push('/approvals')">全部审批 ›</span>
      </div>
      <div class="card">
        <button v-for="t in todos" :key="t.key" class="todo-row" style="width: 100%; text-align: left" @click="router.push(t.to)">
          <span class="grow">{{ t.label }}</span>
          <span class="todo-count" :class="{ zero: !t.count }">{{ t.count }}</span>
          <span class="chevron">›</span>
        </button>
      </div>

      <div class="section-title">
        <span>最近订单</span>
        <span class="more" @click="load(true)">刷新</span>
      </div>
      <div v-if="recentOrders.length" class="list-card">
        <div v-for="o in recentOrders" :key="o.id" class="list-item">
          <div class="avatar" style="background: #f1f4f9; color: var(--text-2); font-size: 13px">单</div>
          <div class="grow">
            <div class="row" style="gap: 6px">
              <span class="item-title mono ellipsis" style="font-size: 13.5px">{{ o.orderNo }}</span>
              <span class="tag" :class="tagClass(statusOf(ORDER_STATUS, o.status)[1])">{{ statusOf(ORDER_STATUS, o.status)[0] }}</span>
            </div>
            <div class="item-sub">{{ o.storeName || storeName }} · {{ timeOnly(o.createdAt) }}</div>
          </div>
          <div class="bold mono" style="flex-shrink: 0">¥{{ money(o.payableAmount) }}</div>
        </div>
      </div>
      <div v-else class="card" style="text-align: center; padding: 26px 0; color: var(--text-3); font-size: 13px">今日暂无订单</div>

      <div v-if="error" class="error-box mt12">
        <span>⚠️</span>
        <span class="grow">{{ error }}</span>
        <button class="btn btn-sm btn-soft" @click="load(true)">重试</button>
      </div>
    </template>

    <div v-else class="empty">
      <div class="empty-icon">📊</div>
      <div class="empty-title">{{ error || '暂无经营数据' }}</div>
      <div class="empty-desc">{{ error ? '请检查网络后重试' : '可稍后刷新查看' }}</div>
      <button class="btn btn-primary mt12" style="margin-top: 14px" @click="load(true)">重新加载</button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { dashboardApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { ORDER_STATUS, money, statusOf, tagClass, timeOnly } from '@/utils/format'
import { errMsg } from '@/utils/ui'

const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const refreshing = ref(false)
const error = ref('')
const data = ref<any>(null)

const storeName = computed(() => auth.currentStore?.name || '当前门店')

const diffText = computed(() => {
  if (!data.value) return '-'
  const cur = Number(data.value.todaySales || 0)
  const prev = Number(data.value.yesterdaySales || 0)
  if (!prev) return cur > 0 ? '昨日无销售' : '持平'
  const pct = ((cur - prev) / prev) * 100
  return `${pct >= 0 ? '↑' : '↓'} ${Math.abs(pct).toFixed(1)}%`
})
const diffColor = computed(() => {
  if (!data.value) return '#fff'
  const cur = Number(data.value.todaySales || 0)
  const prev = Number(data.value.yesterdaySales || 0)
  if (!prev) return '#fff'
  return cur >= prev ? '#bbf7d0' : '#fecaca'
})

const bars = computed(() => {
  const trend: any[] = data.value?.trend || []
  const list = trend.slice(-7)
  if (!list.length) return []
  const vals = list.map((t) => Number(t.salesAmount || 0))
  const max = Math.max(...vals, 1)
  return list.map((t, i) => {
    const v = vals[i]
    const isToday = dayjs(t.date).isSame(dayjs(), 'day')
    return {
      date: t.date,
      label: dayjs(t.date).format('MM/DD').replace(/^0/, ''),
      h: v > 0 ? Math.max(8, Math.round((v / max) * 100)) : 4,
      dim: !isToday && i < list.length - 1
    }
  })
})

const recentOrders = computed(() => (data.value?.recentOrders || []).slice(0, 5))

const todos = computed(() => {
  const d = data.value || {}
  return [
    { key: 'purchase', label: '采购订单待审批', count: d.pendingPurchase || 0, to: { path: '/approvals', query: { tab: 'purchase' } } },
    { key: 'return', label: '采购退货待审批', count: d.pendingReturn || 0, to: { path: '/approvals', query: { tab: 'return' } } },
    { key: 'transfer', label: '门店调拨待审批', count: d.pendingTransfer || 0, to: { path: '/approvals', query: { tab: 'transfer' } } },
    { key: 'adjustment', label: '报损报溢待审批', count: d.pendingAdjustment || 0, to: { path: '/approvals', query: { tab: 'adjustment' } } },
    { key: 'stocktake', label: '盘点单待复核', count: d.pendingStocktake || 0, to: { path: '/stocktakes', query: { status: 'pending_review' } } }
  ]
})

async function load(manual = false) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    data.value = await dashboardApi.get(auth.storeId)
  } catch (e: any) {
    error.value = errMsg(e, '加载失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => auth.storeId,
  () => {
    data.value = null
    load()
  }
)
onMounted(() => load())
</script>

<style scoped>
.mini-bar-track {
  flex: 1;
  width: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}
.mini-bar {
  background: linear-gradient(180deg, #ffffff, rgba(255, 255, 255, 0.72));
}
.mini-bar.dim {
  background: rgba(255, 255, 255, 0.42);
}
.mini-bar-label {
  color: rgba(255, 255, 255, 0.78);
}
</style>
