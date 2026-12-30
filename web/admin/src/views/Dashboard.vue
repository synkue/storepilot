<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>经营看板</h2>
        <p>数据截至 {{ data?.date || today() }} · {{ storeLabel }} · 金额单位：元</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新数据</el-button>
        <el-button v-if="auth.hasPerm('pos:use')" type="primary" :icon="ShoppingCart" @click="$router.push('/pos')">进入收银台</el-button>
      </div>
    </div>

    <el-skeleton v-if="loading && !data" :rows="6" animated />
    <el-empty v-else-if="!data" description="暂无看板数据" />

    <template v-else>
      <div class="grid grid-4">
        <div class="kpi indigo">
          <div class="kpi-label">今日销售额 <span class="muted">（实收）</span></div>
          <div class="kpi-value">¥{{ money(data.todaySales) }}</div>
          <div class="kpi-sub">
            <span>昨日 ¥{{ money(data.yesterdaySales) }}</span>
            <el-tag size="small" :type="delta >= 0 ? 'success' : 'danger'" effect="light" round>
              {{ delta >= 0 ? '↑' : '↓' }} {{ Math.abs(delta).toFixed(1) }}%
            </el-tag>
          </div>
          <div class="kpi-icon"><el-icon><Wallet /></el-icon></div>
        </div>
        <div class="kpi green">
          <div class="kpi-label">今日订单 / 客单价</div>
          <div class="kpi-value">{{ data.todayOrders }}<small>单</small> <span style="font-size: 17px; color: #64748b">/ ¥{{ money(data.avgOrderValue) }}</span></div>
          <div class="kpi-sub"><span>昨日 {{ data.yesterdayOrders }} 单</span></div>
          <div class="kpi-icon"><el-icon><Tickets /></el-icon></div>
        </div>
        <div class="kpi cyan">
          <div class="kpi-label">今日毛利</div>
          <div class="kpi-value">¥{{ money(data.todayGrossProfit) }}</div>
          <div class="kpi-sub"><span>本月销售额 ¥{{ money(data.monthSales) }} · {{ data.monthOrders }} 单</span></div>
          <div class="kpi-icon"><el-icon><TrendCharts /></el-icon></div>
        </div>
        <div class="kpi rose">
          <div class="kpi-label">今日退款</div>
          <div class="kpi-value">¥{{ money(data.todayRefund) }}</div>
          <div class="kpi-sub"><span>退款会冲减销售额与毛利</span></div>
          <div class="kpi-icon"><el-icon><RefreshLeft /></el-icon></div>
        </div>
      </div>

      <div class="grid grid-4 mt12">
        <div class="kpi slate">
          <div class="kpi-label">会员总数</div>
          <div class="kpi-value">{{ data.memberCount }}<small>人</small></div>
          <div class="kpi-sub"><span>今日新增 {{ data.newMembersToday }} 人</span></div>
          <div class="kpi-icon"><el-icon><User /></el-icon></div>
        </div>
        <div class="kpi orange">
          <div class="kpi-label">库存预警</div>
          <div class="kpi-value">{{ data.lowStockCount }}<small>项</small></div>
          <div class="kpi-sub"><span>在售商品 {{ data.productCount }} 个</span></div>
          <div class="kpi-icon"><el-icon><Bell /></el-icon></div>
        </div>
        <div class="kpi slate" style="cursor: pointer" @click="$router.push('/purchase/orders')">
          <div class="kpi-label">采购 / 退货待审批</div>
          <div class="kpi-value">{{ data.pendingPurchase }}<small>/ {{ data.pendingReturn }}</small></div>
          <div class="kpi-sub"><span>点击前往采购订单</span></div>
          <div class="kpi-icon"><el-icon><Document /></el-icon></div>
        </div>
        <div class="kpi slate" style="cursor: pointer" @click="$router.push('/inventory/stocktakes')">
          <div class="kpi-label">盘点 / 调拨 / 报损待审批</div>
          <div class="kpi-value">{{ data.pendingStocktake }}<small>/ {{ data.pendingTransfer }} / {{ data.pendingAdjustment }}</small></div>
          <div class="kpi-sub"><span>点击前往库存盘点</span></div>
          <div class="kpi-icon"><el-icon><List /></el-icon></div>
        </div>
      </div>

      <div class="grid mt12" style="grid-template-columns: 2fr 1fr">
        <div class="sp-card">
          <div class="card-title">近 14 天销售趋势 <span class="sub">销售额 / 毛利 / 订单数</span></div>
          <BaseChart :option="trendOption" height="300px" />
        </div>
        <div class="sp-card">
          <div class="card-title">今日支付方式分布</div>
          <BaseChart v-if="data.paymentDistribution?.length" :option="payOption" height="300px" />
          <el-empty v-else description="今日暂无支付记录" :image-size="80" />
        </div>
      </div>

      <div class="grid mt12" style="grid-template-columns: 2fr 1fr">
        <div class="sp-card">
          <div class="card-title">今日热销商品 TOP 5 <span class="sub">按销售额</span></div>
          <el-table :data="data.topProducts || []" size="small" empty-text="今日暂无销售">
            <el-table-column type="index" label="#" width="46" />
            <el-table-column prop="skuName" label="商品" min-width="170" show-overflow-tooltip />
            <el-table-column prop="categoryName" label="分类" width="110" />
            <el-table-column prop="qty" label="销量" width="80" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
            <el-table-column prop="amount" label="销售额" width="110" align="right"><template #default="{ row }">¥{{ money(row.amount) }}</template></el-table-column>
            <el-table-column prop="grossProfit" label="毛利" width="100" align="right"><template #default="{ row }">¥{{ money(row.grossProfit) }}</template></el-table-column>
          </el-table>
        </div>
        <div class="sp-card">
          <div class="card-title">门店销售排行 <span class="sub">今日</span></div>
          <div v-if="data.storeRank?.length" class="rank-list">
            <div v-for="(s, i) in data.storeRank" :key="s.storeId" class="rank-item">
              <span class="rank-no" :class="'top' + (i + 1)">{{ i + 1 }}</span>
              <div class="grow">
                <div class="flex-between"><b class="ellipsis">{{ s.storeName }}</b><span class="money">¥{{ money(s.salesAmount) }}</span></div>
                <div class="muted" style="font-size: 12px">{{ s.orderCount }} 单 · 毛利 ¥{{ money(s.grossProfit) }}</div>
                <el-progress :percentage="rankPct(s.salesAmount)" :show-text="false" :stroke-width="6" color="#6366f1" style="margin-top: 5px" />
              </div>
            </div>
          </div>
          <el-empty v-else description="暂无门店数据" :image-size="70" />
        </div>
      </div>

      <div class="grid mt12" style="grid-template-columns: 2fr 1fr">
        <div class="sp-card">
          <div class="card-title">最近订单 <span class="sub">当前门店范围</span></div>
          <el-table :data="data.recentOrders || []" size="small" empty-text="暂无订单">
            <el-table-column prop="orderNo" label="订单号" width="185"><template #default="{ row }"><span class="mono">{{ row.orderNo }}</span></template></el-table-column>
            <el-table-column prop="storeName" label="门店" min-width="140" show-overflow-tooltip />
            <el-table-column prop="payableAmount" label="金额" width="100" align="right"><template #default="{ row }">¥{{ money(row.payableAmount) }}</template></el-table-column>
            <el-table-column prop="status" label="状态" width="90"><template #default="{ row }"><el-tag size="small" :type="statusOf(ORDER_STATUS, row.status)[1]">{{ statusOf(ORDER_STATUS, row.status)[0] }}</el-tag></template></el-table-column>
            <el-table-column prop="createdAt" label="时间" width="140"><template #default="{ row }">{{ dt(row.createdAt) }}</template></el-table-column>
          </el-table>
        </div>
        <div class="sp-card">
          <div class="card-title">快捷入口</div>
          <div class="quick-grid">
            <div v-for="q in quicks" :key="q.path" class="quick-link" @click="$router.push(q.path)">
              <div class="qi"><el-icon><component :is="q.icon" /></el-icon></div>
              {{ q.label }}
            </div>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Refresh, ShoppingCart } from '@element-plus/icons-vue'
import BaseChart from '@/components/BaseChart.vue'
import { dashboardApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { ORDER_STATUS, dt, money, qty, statusOf, today } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const data = ref<any>(null)
const storeId = computed(() => (route.query.storeId ? Number(route.query.storeId) : auth.storeId))
const storeLabel = computed(() => (storeId.value ? auth.stores.find((s) => s.id === storeId.value)?.name || '当前门店' : '全部门店'))
const delta = computed(() => {
  if (!data.value) return 0
  const y = Number(data.value.yesterdaySales || 0)
  const t = Number(data.value.todaySales || 0)
  if (y === 0) return t > 0 ? 100 : 0
  return ((t - y) / y) * 100
})

const quicks = [
  { path: '/pos', label: 'POS 收银', icon: 'ShoppingCart', perm: 'pos:use' },
  { path: '/purchase/orders', label: '采购订单', icon: 'Document', perm: 'purchase:view' },
  { path: '/inventory/stock', label: '库存查询', icon: 'Box', perm: 'inventory:view' },
  { path: '/members', label: '会员管理', icon: 'User', perm: 'member:view' },
  { path: '/reports', label: '经营报表', icon: 'TrendCharts', perm: 'report:view' },
  { path: '/ai', label: 'AI 智能中心', icon: 'MagicStick', perm: 'ai:use' }
].filter((q) => auth.hasPerm(q.perm))

const trendOption = computed(() => {
  const t = data.value?.trend || []
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
    grid: { left: 12, right: 12, top: 38, bottom: 6, containLabel: true },
    xAxis: { type: 'category', data: t.map((x: any) => String(x.date).slice(5)), axisLine: { lineStyle: { color: '#cbd5e1' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
    yAxis: [
      { type: 'value', name: '金额', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
      { type: 'value', name: '订单', splitLine: { show: false }, axisLabel: { color: '#64748b', fontSize: 11 } }
    ],
    series: [
      { name: '销售额', type: 'bar', barWidth: 14, data: t.map((x: any) => Number(x.salesAmount)), itemStyle: { color: '#6366f1', borderRadius: [4, 4, 0, 0] } },
      { name: '毛利', type: 'line', smooth: true, symbolSize: 6, data: t.map((x: any) => Number(x.grossProfit)), itemStyle: { color: '#10b981' }, lineStyle: { width: 2.5 }, areaStyle: { color: 'rgba(16,185,129,0.08)' } },
      { name: '订单数', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 0, data: t.map((x: any) => Number(x.orderCount)), itemStyle: { color: '#f59e0b' }, lineStyle: { width: 2, type: 'dashed' } }
    ]
  }
})

const payOption = computed(() => {
  const colors = ['#6366f1', '#22c55e', '#f59e0b', '#06b6d4', '#ec4899', '#94a3b8']
  return {
    tooltip: { trigger: 'item', formatter: '{b}: ¥{c} ({d}%)' },
    legend: { bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { fontSize: 12 } },
    series: [
      {
        type: 'pie',
        radius: ['48%', '72%'],
        center: ['50%', '45%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 6 },
        label: { show: false },
        data: (data.value?.paymentDistribution || []).map((p: any, i: number) => ({
          name: p.name,
          value: Number(p.value),
          itemStyle: { color: colors[i % colors.length] }
        }))
      }
    ]
  }
})

function rankPct(v: any) {
  const max = Math.max(...(data.value?.storeRank || []).map((s: any) => Number(s.salesAmount)), 1)
  return Math.round((Number(v) / max) * 100)
}

async function load() {
  loading.value = true
  try {
    data.value = await dashboardApi.get(storeId.value)
  } finally {
    loading.value = false
  }
}

onMounted(load)
watch(() => [auth.storeId, route.query._t], () => load())
</script>

<style scoped>
.quick-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}
.rank-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.rank-item {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}
.rank-no {
  width: 24px;
  height: 24px;
  border-radius: 7px;
  background: #f1f5f9;
  color: #64748b;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 12px;
  flex-shrink: 0;
}
.rank-no.top1 {
  background: #fef3c7;
  color: #b45309;
}
.rank-no.top2 {
  background: #e2e8f0;
  color: #475569;
}
.rank-no.top3 {
  background: #ffedd5;
  color: #c2410c;
}
</style>
