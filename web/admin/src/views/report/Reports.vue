<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>经营报表</h2>
        <p>统计口径：按订单业务日期（biz_date）归属，退款按退款发生日冲减；销售成本 = 订单成本 − 退货成本（移动加权平均）；时区 Asia/Shanghai</p>
      </div>
      <div class="actions">
        <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" :clearable="false" style="width: 250px" @change="onDateChange" />
        <el-button :icon="Refresh" :loading="loading" @click="loadTab">刷新</el-button>
        <el-button :icon="Download" :loading="exporting" @click="exportCsv">导出 CSV</el-button>
      </div>
    </div>

    <div class="sp-card">
      <el-tabs v-model="tab" @tab-change="onTabChange">
        <!-- 销售报表 -->
        <el-tab-pane label="销售报表" name="sales">
          <div v-if="sales" v-loading="loading">
            <div class="grid grid-4">
              <div class="kpi indigo"><div class="kpi-label">销售额（应收）</div><div class="kpi-value">¥{{ money(sales.payableAmount) }}</div><div class="kpi-sub">原价 ¥{{ money(sales.totalAmount) }} · 优惠 ¥{{ money(Number(sales.discountAmount) + Number(sales.couponAmount)) }}</div></div>
              <div class="kpi rose"><div class="kpi-label">退款金额</div><div class="kpi-value">¥{{ money(sales.refundAmount) }}</div><div class="kpi-sub">{{ sales.refundCount }} 笔退款 · 净销售 ¥{{ money(Number(sales.payableAmount) - Number(sales.refundAmount)) }}</div></div>
              <div class="kpi green"><div class="kpi-label">销售毛利</div><div class="kpi-value">¥{{ money(sales.grossProfit) }}</div><div class="kpi-sub">销售成本 ¥{{ money(sales.costAmount) }} · 毛利率 {{ money(sales.grossMargin) }}%</div></div>
              <div class="kpi cyan"><div class="kpi-label">订单数 / 客单价</div><div class="kpi-value">{{ sales.orderCount }}<small>单</small> / ¥{{ money(sales.avgOrderValue) }}</div><div class="kpi-sub">{{ dates?.[0] }} 至 {{ dates?.[1] }}</div></div>
            </div>
            <div class="sp-card mt12" style="box-shadow: none">
              <div class="card-title">每日销售趋势</div>
              <BaseChart :option="salesTrendOption" height="300px" />
            </div>
            <div class="section-title">每日明细</div>
            <el-table :data="sales.rows || []" size="small" border max-height="420" show-summary :summary-method="salesSummary">
              <el-table-column prop="date" label="日期" width="106" />
              <el-table-column prop="orderCount" label="订单数" width="72" align="right" />
              <el-table-column prop="refundCount" label="退款笔数" width="80" align="right" />
              <el-table-column label="商品原价" width="100" align="right"><template #default="{ row }">¥{{ money(row.totalAmount) }}</template></el-table-column>
              <el-table-column label="优惠 / 券" width="110" align="right"><template #default="{ row }">¥{{ money(Number(row.discountAmount) + Number(row.couponAmount)) }}</template></el-table-column>
              <el-table-column label="销售额" width="100" align="right"><template #default="{ row }"><b>¥{{ money(row.payableAmount) }}</b></template></el-table-column>
              <el-table-column label="退款" width="92" align="right"><template #default="{ row }"><span class="red">¥{{ money(row.refundAmount) }}</span></template></el-table-column>
              <el-table-column label="销售成本" width="100" align="right"><template #default="{ row }">¥{{ money(row.costAmount) }}</template></el-table-column>
              <el-table-column label="毛利" width="96" align="right"><template #default="{ row }"><span class="money green">¥{{ money(row.grossProfit) }}</span></template></el-table-column>
              <el-table-column label="毛利率" width="80" align="right"><template #default="{ row }">{{ money(row.grossMargin) }}%</template></el-table-column>
            </el-table>
          </div>
          <el-skeleton v-else :rows="8" animated />
        </el-tab-pane>

        <!-- 商品与时段 -->
        <el-tab-pane label="商品与时段" name="products">
          <div v-loading="loading">
            <div class="grid" style="grid-template-columns: 1.25fr 1fr">
              <div>
                <div class="section-title" style="margin-top: 0">商品销售排行 TOP {{ productLimit }}</div>
                <el-table :data="products" size="small" border max-height="420" empty-text="所选区间暂无销售">
                  <el-table-column type="index" label="#" width="46" />
                  <el-table-column label="商品" min-width="170"><template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template></el-table-column>
                  <el-table-column prop="categoryName" label="分类" width="100" show-overflow-tooltip />
                  <el-table-column label="销量" width="76" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
                  <el-table-column label="销售额" width="96" align="right"><template #default="{ row }">¥{{ money(row.amount) }}</template></el-table-column>
                  <el-table-column label="毛利" width="90" align="right"><template #default="{ row }"><span class="green">¥{{ money(row.grossProfit) }}</span></template></el-table-column>
                </el-table>
              </div>
              <div>
                <div class="section-title" style="margin-top: 0">分类销售占比</div>
                <BaseChart v-if="categories.length" :option="categoryOption" height="360px" />
                <el-empty v-else description="暂无分类销售数据" :image-size="70" />
              </div>
            </div>
            <div class="sp-card mt12" style="box-shadow: none">
              <div class="card-title">时段销售分布 <span class="sub">按下单小时统计订单数与销售额</span></div>
              <BaseChart v-if="hourly.length" :option="hourlyOption" height="280px" />
              <el-empty v-else description="暂无时段数据" :image-size="70" />
            </div>
          </div>
        </el-tab-pane>

        <!-- 门店对比 -->
        <el-tab-pane label="门店对比" name="stores">
          <div v-loading="loading">
            <div class="section-title" style="margin-top: 0">门店销售额与毛利对比</div>
            <BaseChart v-if="stores.length" :option="storeOption" height="300px" />
            <el-empty v-else description="暂无门店数据" :image-size="70" />
            <el-table :data="stores" size="small" border class="mt12" empty-text="暂无门店对比数据">
              <el-table-column label="门店" min-width="170"><template #default="{ row }"><b>{{ row.storeName }}</b></template></el-table-column>
              <el-table-column prop="orderCount" label="订单数" width="80" align="right" />
              <el-table-column label="销售额" width="110" align="right"><template #default="{ row }"><b>¥{{ money(row.salesAmount) }}</b></template></el-table-column>
              <el-table-column label="退款" width="96" align="right"><template #default="{ row }"><span class="red">¥{{ money(row.refundAmount) }}</span></template></el-table-column>
              <el-table-column label="销售成本" width="106" align="right"><template #default="{ row }">¥{{ money(row.costAmount) }}</template></el-table-column>
              <el-table-column label="毛利" width="106" align="right"><template #default="{ row }"><span class="money green">¥{{ money(row.grossProfit) }}</span></template></el-table-column>
              <el-table-column label="毛利率" width="84" align="right"><template #default="{ row }">{{ money(row.grossMargin) }}%</template></el-table-column>
              <el-table-column label="客单价" width="92" align="right"><template #default="{ row }">¥{{ money(row.avgOrderValue) }}</template></el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- 采购报表 -->
        <el-tab-pane label="采购报表" name="purchase">
          <div v-if="purchase" v-loading="loading">
            <div class="grid grid-4">
              <div class="kpi indigo"><div class="kpi-label">采购单数 / 采购金额</div><div class="kpi-value">{{ purchase.orderCount }}<small>单</small></div><div class="kpi-sub">采购总额 ¥{{ money(purchase.totalAmount) }}（不含取消单）</div></div>
              <div class="kpi green"><div class="kpi-label">已入库金额</div><div class="kpi-value">¥{{ money(purchase.receivedAmount) }}</div><div class="kpi-sub">已审批 / 部分收货 / 已完成</div></div>
              <div class="kpi orange"><div class="kpi-label">待审批采购单</div><div class="kpi-value">{{ purchase.pendingCount }}<small>单</small></div><div class="kpi-sub">待审批与草稿不计入采购金额</div></div>
              <div class="kpi rose"><div class="kpi-label">采购退货金额</div><div class="kpi-value">¥{{ money(purchase.returnAmount) }}</div><div class="kpi-sub">已审批通过的采购退货</div></div>
            </div>
            <div class="grid mt12" style="grid-template-columns: 1.4fr 1fr">
              <div class="sp-card" style="box-shadow: none">
                <div class="card-title">采购金额日趋势</div>
                <BaseChart v-if="purchase.daily?.length" :option="purchaseTrendOption" height="280px" />
                <el-empty v-else description="所选区间暂无采购数据" :image-size="70" />
              </div>
              <div class="sp-card" style="box-shadow: none">
                <div class="card-title">状态分布</div>
                <BaseChart v-if="purchase.statusDistribution?.length" :option="purchaseStatusOption" height="280px" />
                <el-empty v-else description="暂无数据" :image-size="70" />
              </div>
            </div>
            <div class="section-title">供应商采购分析</div>
            <el-table :data="purchase.bySupplier || []" size="small" border empty-text="暂无供应商采购数据">
              <el-table-column type="index" label="#" width="46" />
              <el-table-column prop="supplierName" label="供应商" min-width="180" />
              <el-table-column prop="orderCount" label="采购单数" width="90" align="right" />
              <el-table-column label="采购金额" width="130" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
              <el-table-column label="金额占比" min-width="180">
                <template #default="{ row }">
                  <el-progress :percentage="supplierPct(row.amount)" :stroke-width="8" color="#4f46e5" />
                </template>
              </el-table-column>
            </el-table>
          </div>
          <el-skeleton v-else :rows="8" animated />
        </el-tab-pane>

        <!-- 会员报表 -->
        <el-tab-pane label="会员报表" name="members">
          <div v-if="members" v-loading="loading">
            <div class="grid grid-4">
              <div class="kpi indigo"><div class="kpi-label">会员总数 / 新增</div><div class="kpi-value">{{ members.totalMembers }}<small>人</small></div><div class="kpi-sub">所选区间新增 {{ members.newMembers }} 人</div></div>
              <div class="kpi green"><div class="kpi-label">会员销售额 / 占比</div><div class="kpi-value">¥{{ money(members.memberSales) }}</div><div class="kpi-sub">占全部销售 {{ money(members.memberShare) }}% · {{ members.memberOrderCount }} 单</div></div>
              <div class="kpi cyan"><div class="kpi-label">积分发放 / 消耗</div><div class="kpi-value">{{ members.pointsIssued }}<small>/ {{ members.pointsRedeemed }}</small></div><div class="kpi-sub">当前积分总余额 {{ members.pointsBalance }}</div></div>
              <div class="kpi orange"><div class="kpi-label">储值余额合计</div><div class="kpi-value">¥{{ money(members.totalBalance) }}</div><div class="kpi-sub">全部会员账户余额（预收款）</div></div>
            </div>
            <div class="section-title">会员消费排行 TOP 10</div>
            <el-table :data="members.topMembers || []" size="small" border max-height="420" empty-text="所选区间暂无会员消费">
              <el-table-column type="index" label="#" width="46" />
              <el-table-column label="会员" min-width="150"><template #default="{ row }"><b>{{ row.name }}</b><div class="muted" style="font-size: 12px">{{ maskPhone(row.phone) }} · {{ row.memberNo }}</div></template></el-table-column>
              <el-table-column prop="levelName" label="等级" width="96" />
              <el-table-column prop="orderCount" label="消费次数" width="84" align="right" />
              <el-table-column label="消费金额" width="110" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
              <el-table-column prop="points" label="当前积分" width="90" align="right" />
              <el-table-column label="储值余额" width="100" align="right"><template #default="{ row }">¥{{ money(row.balance) }}</template></el-table-column>
            </el-table>
          </div>
          <el-skeleton v-else :rows="8" animated />
        </el-tab-pane>

        <!-- 库存分析 -->
        <el-tab-pane label="库存分析" name="inventory">
          <div v-if="inventory" v-loading="loading">
            <div class="grid grid-4">
              <div class="kpi indigo"><div class="kpi-label">库存总数量</div><div class="kpi-value">{{ qty(inventory.totalQty) }}</div><div class="kpi-sub">SKU 数 {{ inventory.skuCount }} 个</div></div>
              <div class="kpi green"><div class="kpi-label">库存成本金额</div><div class="kpi-value">¥{{ money(inventory.totalAmount) }}</div><div class="kpi-sub">按移动加权平均成本</div></div>
              <div class="kpi orange"><div class="kpi-label">滞销商品数</div><div class="kpi-value">{{ inventory.slowMovingCount }}<small>个</small></div><div class="kpi-sub">判定：近 30 天无销售或可售天数 &gt; {{ inventory.slowDays }} 天</div></div>
              <div class="kpi rose"><div class="kpi-label">滞销库存金额</div><div class="kpi-value">¥{{ money(inventory.slowMovingAmount) }}</div><div class="kpi-sub">占库存金额 {{ inventory.totalAmount > 0 ? ((Number(inventory.slowMovingAmount) / Number(inventory.totalAmount)) * 100).toFixed(1) : '0.0' }}%</div></div>
            </div>
            <div class="toolbar mt12">
              <el-input v-model="invKeyword" placeholder="商品名称 / 编码 / 分类" clearable style="width: 220px" @keyup.enter="loadInventory" @clear="loadInventory" />
              <span class="muted" style="font-size: 13px">滞销天数阈值</span>
              <el-input-number v-model="slowDays" :min="7" :max="365" size="small" controls-position="right" style="width: 110px" @change="loadInventory" />
              <el-checkbox v-model="onlySlow" label="仅看滞销商品" @change="loadInventory" />
              <el-button type="primary" :icon="Search" @click="loadInventory">查询</el-button>
            </div>
            <el-table :data="inventory.rows || []" size="small" border max-height="480" empty-text="暂无库存数据">
              <el-table-column label="商品" min-width="180"><template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }} · {{ row.categoryName }}</div></template></el-table-column>
              <el-table-column prop="storeName" label="门店" min-width="140" show-overflow-tooltip />
              <el-table-column label="库存数量" width="86" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
              <el-table-column label="平均成本" width="92" align="right"><template #default="{ row }">¥{{ money(row.avgCost, 4) }}</template></el-table-column>
              <el-table-column label="库存金额" width="100" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
              <el-table-column label="近30天销量" width="88" align="right"><template #default="{ row }">{{ qty(row.sales30) }}</template></el-table-column>
              <el-table-column label="近30天销售额" width="100" align="right"><template #default="{ row }">¥{{ money(row.salesAmount30) }}</template></el-table-column>
              <el-table-column label="最近销售" width="100"><template #default="{ row }">{{ row.lastSaleDate || '无销售' }}</template></el-table-column>
              <el-table-column label="动销/滞销" width="86" align="center">
                <template #default="{ row }"><el-tag size="small" :type="row.slowMoving ? 'danger' : 'success'" effect="light">{{ row.slowMoving ? '滞销' : '正常' }}</el-tag></template>
              </el-table-column>
            </el-table>
          </div>
          <el-skeleton v-else :rows="8" animated />
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Search } from '@element-plus/icons-vue'
import BaseChart from '@/components/BaseChart.vue'
import { reportApi } from '@/api'
import { download } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { dateRange, money, qty } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const tab = ref<string>((route.query.tab as string) || 'sales')
const dates = ref<[string, string]>(dateRange('month'))
const loading = ref(false)
const exporting = ref(false)

const sales = ref<any>(null)
const products = ref<any[]>([])
const categories = ref<any[]>([])
const hourly = ref<any[]>([])
const stores = ref<any[]>([])
const purchase = ref<any>(null)
const members = ref<any>(null)
const inventory = ref<any>(null)
const productLimit = 15
const invKeyword = ref('')
const slowDays = ref(30)
const onlySlow = ref(false)

function maskPhone(p?: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}
function range() {
  const p: any = { startDate: dates.value[0], endDate: dates.value[1] }
  if (auth.storeId) p.storeId = auth.storeId
  return p
}

async function loadSales() {
  sales.value = await reportApi.sales(range())
}
async function loadProducts() {
  const [p, c, h] = await Promise.all([
    reportApi.products({ ...range(), limit: productLimit }),
    reportApi.categories(range()),
    reportApi.hourly(range())
  ])
  products.value = p || []
  categories.value = c || []
  hourly.value = h || []
}
async function loadStores() {
  stores.value = (await reportApi.stores(range())) || []
}
async function loadPurchase() {
  purchase.value = await reportApi.purchase(range())
}
async function loadMembers() {
  members.value = await reportApi.members(range())
}
async function loadInventory() {
  const p: any = { keyword: invKeyword.value || undefined, slowDays: slowDays.value, limit: 500 }
  if (auth.storeId) p.storeId = auth.storeId
  inventory.value = await reportApi.inventory(p)
  if (onlySlow.value && inventory.value?.rows) {
    inventory.value = { ...inventory.value, rows: inventory.value.rows.filter((r: any) => r.slowMoving) }
  }
}

async function loadTab() {
  loading.value = true
  try {
    if (tab.value === 'sales') await loadSales()
    else if (tab.value === 'products') await loadProducts()
    else if (tab.value === 'stores') await loadStores()
    else if (tab.value === 'purchase') await loadPurchase()
    else if (tab.value === 'members') await loadMembers()
    else if (tab.value === 'inventory') await loadInventory()
  } finally {
    loading.value = false
  }
}
function onTabChange(name: any) {
  tab.value = name
  router.replace({ path: '/reports', query: { ...route.query, tab: name } })
  loadTab()
}
function onDateChange() {
  loadTab()
}

const exportingName: Record<string, string> = { sales: '销售报表.csv', products: '商品销售排行.csv', inventory: '库存分析.csv' }
async function exportCsv() {
  let type = tab.value
  if (!['sales', 'products', 'inventory'].includes(type)) type = 'sales'
  const p: any = { type }
  if (auth.storeId) p.storeId = auth.storeId
  if (type === 'inventory') {
    if (invKeyword.value) p.keyword = invKeyword.value
    p.slowDays = slowDays.value
  } else {
    p.startDate = dates.value[0]
    p.endDate = dates.value[1]
  }
  exporting.value = true
  try {
    await download('/reports/export', p, exportingName[type])
    if (!['sales', 'products', 'inventory'].includes(tab.value)) ElMessage.info('当前页签无专属导出，已导出销售报表')
  } finally {
    exporting.value = false
  }
}

const salesTrendOption = computed(() => {
  const rows = sales.value?.rows || []
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
    grid: { left: 12, right: 12, top: 36, bottom: 6, containLabel: true },
    xAxis: { type: 'category', data: rows.map((r: any) => String(r.date).slice(5)), axisLabel: { color: '#64748b', fontSize: 11 } },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
    series: [
      { name: '销售额', type: 'bar', barMaxWidth: 16, data: rows.map((r: any) => Number(r.payableAmount)), itemStyle: { color: '#6366f1', borderRadius: [4, 4, 0, 0] } },
      { name: '退款', type: 'bar', barMaxWidth: 16, data: rows.map((r: any) => Number(r.refundAmount)), itemStyle: { color: '#f43f5e', borderRadius: [4, 4, 0, 0] } },
      { name: '毛利', type: 'line', smooth: true, symbolSize: 5, data: rows.map((r: any) => Number(r.grossProfit)), itemStyle: { color: '#10b981' }, lineStyle: { width: 2.5 } }
    ]
  }
})

function salesSummary({ columns, data }: any) {
  const sums: string[] = []
  columns.forEach((col: any, i: number) => {
    if (i === 0) {
      sums[i] = '合计'
      return
    }
    const key = col.property
    if (['orderCount', 'refundCount'].includes(key)) {
      sums[i] = String(data.reduce((s: number, r: any) => s + Number(r[key] || 0), 0))
    } else if (['totalAmount', 'payableAmount', 'refundAmount', 'costAmount', 'grossProfit'].includes(key)) {
      sums[i] = '¥' + money(data.reduce((s: number, r: any) => s + Number(r[key] || 0), 0))
    } else {
      sums[i] = ''
    }
  })
  return sums
}

const categoryOption = computed(() => {
  const colors = ['#6366f1', '#22c55e', '#f59e0b', '#06b6d4', '#ec4899', '#8b5cf6', '#f97316', '#14b8a6', '#64748b']
  return {
    tooltip: { trigger: 'item', formatter: '{b}: ¥{c} ({d}%)' },
    legend: { type: 'scroll', bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { fontSize: 11 } },
    series: [
      {
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 5 },
        label: { formatter: '{b}\n{d}%', fontSize: 11, color: '#475569' },
        data: categories.value.map((c: any, i: number) => ({ name: c.categoryName, value: Number(c.amount), itemStyle: { color: colors[i % colors.length] } }))
      }
    ]
  }
})

const hourlyOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
  grid: { left: 12, right: 12, top: 36, bottom: 6, containLabel: true },
  xAxis: { type: 'category', data: hourly.value.map((h: any) => `${String(h.hour).padStart(2, '0')}:00`), axisLabel: { color: '#64748b', fontSize: 11 } },
  yAxis: [
    { type: 'value', name: '销售额', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
    { type: 'value', name: '订单', splitLine: { show: false }, axisLabel: { color: '#64748b', fontSize: 11 } }
  ],
  series: [
    { name: '销售额', type: 'bar', barMaxWidth: 22, data: hourly.value.map((h: any) => Number(h.amount)), itemStyle: { color: '#818cf8', borderRadius: [5, 5, 0, 0] } },
    { name: '订单数', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 5, data: hourly.value.map((h: any) => Number(h.orderCount)), itemStyle: { color: '#f59e0b' }, lineStyle: { width: 2.5 } }
  ]
}))

const storeOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
  grid: { left: 12, right: 12, top: 36, bottom: 6, containLabel: true },
  xAxis: { type: 'category', data: stores.value.map((s: any) => s.storeName), axisLabel: { color: '#64748b', fontSize: 11, interval: 0 } },
  yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
  series: [
    { name: '销售额', type: 'bar', barMaxWidth: 36, data: stores.value.map((s: any) => Number(s.salesAmount)), itemStyle: { color: '#6366f1', borderRadius: [5, 5, 0, 0] } },
    { name: '毛利', type: 'bar', barMaxWidth: 36, data: stores.value.map((s: any) => Number(s.grossProfit)), itemStyle: { color: '#10b981', borderRadius: [5, 5, 0, 0] } }
  ]
}))

const purchaseTrendOption = computed(() => {
  const rows = purchase.value?.daily || []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 12, right: 12, top: 20, bottom: 6, containLabel: true },
    xAxis: { type: 'category', data: rows.map((r: any) => String(r.date).slice(5)), axisLabel: { color: '#64748b', fontSize: 11 } },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
    series: [{ name: '采购金额', type: 'bar', barMaxWidth: 22, data: rows.map((r: any) => Number(r.amount)), itemStyle: { color: '#4f46e5', borderRadius: [4, 4, 0, 0] } }]
  }
})

const STATUS_CN: Record<string, string> = { draft: '草稿', pending: '待审批', approved: '已审批', receiving: '部分收货', completed: '已完成', rejected: '已驳回', cancelled: '已取消' }
const purchaseStatusOption = computed(() => {
  const rows = purchase.value?.statusDistribution || []
  const colors = ['#94a3b8', '#f59e0b', '#6366f1', '#06b6d4', '#22c55e', '#f43f5e', '#cbd5e1']
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} 单 ({d}%)' },
    legend: { bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { fontSize: 11 } },
    series: [
      {
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 5 },
        label: { show: false },
        data: rows.map((r: any, i: number) => ({ name: STATUS_CN[r.name] || r.name, value: Number(r.value), itemStyle: { color: colors[i % colors.length] } }))
      }
    ]
  }
})
function supplierPct(v: any) {
  const total = (purchase.value?.bySupplier || []).reduce((s: number, x: any) => s + Number(x.amount || 0), 0)
  return total > 0 ? Math.round((Number(v) / total) * 1000) / 10 : 0
}

onMounted(loadTab)
watch(() => [auth.storeId, route.query._t], loadTab)
</script>
