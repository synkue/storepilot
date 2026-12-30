<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>平台概览</h2>
        <p>全平台租户、套餐订阅与营收概览；营收按线下记账口径统计（已收 / 待收 / 月度经常性收入估算）</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button type="primary" :icon="OfficeBuilding" @click="router.push('/platform/tenants')">租户管理</el-button>
      </div>
    </div>

    <div v-loading="loading">
      <template v-if="data">
        <div class="grid grid-4">
          <div class="kpi indigo">
            <div class="kpi-icon"><el-icon><OfficeBuilding /></el-icon></div>
            <div class="kpi-label">租户总数</div>
            <div class="kpi-value">{{ data.totalTenants }}<small> 家</small></div>
            <div class="kpi-sub">正常 {{ data.activeTenants }} · 试用 {{ data.trialTenants }} · 暂停 {{ data.suspendedTenants }} · 到期 {{ data.expiredTenants }}</div>
          </div>
          <div class="kpi green">
            <div class="kpi-icon"><el-icon><Coin /></el-icon></div>
            <div class="kpi-label">累计已收金额</div>
            <div class="kpi-value">¥{{ money(data.collectedRevenue) }}</div>
            <div class="kpi-sub">待收 ¥{{ money(data.pendingRevenue) }} · 已线下收款口径</div>
          </div>
          <div class="kpi cyan">
            <div class="kpi-icon"><el-icon><TrendCharts /></el-icon></div>
            <div class="kpi-label">月度经常性收入（估算）</div>
            <div class="kpi-value">¥{{ money(data.monthlyRecurring) }}</div>
            <div class="kpi-sub">正常与试用租户按月付价汇总（不含基础版）</div>
          </div>
          <div class="kpi orange">
            <div class="kpi-icon"><el-icon><PriceTag /></el-icon></div>
            <div class="kpi-label">套餐 / 生效订阅</div>
            <div class="kpi-value">{{ data.totalPlans }}<small> 个套餐 · {{ data.activeSubscriptions }} 个生效订阅</small></div>
            <div class="kpi-sub">覆盖 {{ data.totalStores }} 家门店 · {{ data.totalUsers }} 名员工</div>
          </div>
        </div>

        <div class="grid grid-2 mt16">
          <div class="sp-card">
            <div class="card-title">近 6 个月新增租户<span class="sub">按创建时间统计</span></div>
            <BaseChart :option="growthOption" height="280px" />
          </div>
          <div class="sp-card">
            <div class="card-title">租户套餐分布<span class="sub">按当前套餐统计</span></div>
            <BaseChart :option="planOption" height="280px" />
          </div>
        </div>

        <div class="grid grid-2 mt16" style="align-items: start">
          <div class="sp-card">
            <div class="card-title">
              最近入驻租户
              <router-link to="/platform/tenants" style="margin-left: auto; font-size: 13px; font-weight: 500">查看全部</router-link>
            </div>
            <el-table :data="data.recentTenants || []" empty-text="暂无租户" style="width: 100%">
              <el-table-column label="租户" min-width="150">
                <template #default="{ row }">
                  <b>{{ row.name }}</b>
                  <div class="muted mono">{{ row.code }}</div>
                </template>
              </el-table-column>
              <el-table-column prop="planName" label="套餐" width="80" />
              <el-table-column label="状态" width="82" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="statusOf(ACTIVE_STATUS, row.effectiveStatus || row.status)[1]">
                    {{ statusOf(ACTIVE_STATUS, row.effectiveStatus || row.status)[0] }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="到期时间" width="100">
                <template #default="{ row }">{{ d(row.planExpiresAt || row.trialEndsAt) }}</template>
              </el-table-column>
              <el-table-column label="入驻时间" width="100">
                <template #default="{ row }">{{ d(row.createdAt) }}</template>
              </el-table-column>
            </el-table>
          </div>

          <div class="sp-card">
            <div class="card-title">
              最近订阅记录
              <router-link to="/platform/tenants" style="margin-left: auto; font-size: 13px; font-weight: 500">查看租户</router-link>
            </div>
            <el-table :data="data.recentSubscriptions || []" empty-text="暂无订阅记录" style="width: 100%">
              <el-table-column label="租户 / 套餐" min-width="150">
                <template #default="{ row }">
                  <b>{{ row.tenantName }}</b>
                  <div class="muted" style="font-size: 12px">{{ row.planName }}</div>
                </template>
              </el-table-column>
              <el-table-column label="金额" width="92" align="right">
                <template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template>
              </el-table-column>
              <el-table-column label="支付" width="104" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="statusOf(PAYMENT_STATUS, row.paymentStatus)[1]">{{ statusOf(PAYMENT_STATUS, row.paymentStatus)[0] }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="订阅周期" min-width="180">
                <template #default="{ row }">{{ d(row.startAt) }} ~ {{ d(row.endAt) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </template>
      <el-empty v-else-if="!loading" description="暂无平台数据" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Coin, OfficeBuilding, PriceTag, Refresh, TrendCharts } from '@element-plus/icons-vue'
import BaseChart from '@/components/BaseChart.vue'
import { platformApi } from '@/api'
import { ACTIVE_STATUS, PAYMENT_STATUS, d, money, statusOf } from '@/utils/format'

const router = useRouter()
const loading = ref(false)
const data = ref<any>(null)

const growthOption = computed(() => {
  const list = data.value?.tenantGrowth || []
  const months: string[] = []
  const counts: number[] = []
  for (const g of list) {
    const m = String(g.month || '')
    months.push(/(\d{4})-(\d{2})/.test(m) ? `${m.slice(5, 7)}月` : m)
    counts.push(Number(g.count || 0))
  }
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 40, right: 20, top: 24, bottom: 30 },
    xAxis: { type: 'category', data: months, axisLine: { lineStyle: { color: '#cbd5e1' } }, axisLabel: { color: '#64748b' } },
    yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b' } },
    series: [
      {
        name: '新增租户',
        type: 'bar',
        barWidth: 26,
        data: counts,
        itemStyle: { borderRadius: [6, 6, 0, 0], color: '#6366f1' },
        label: { show: true, position: 'top', color: '#475569' }
      }
    ]
  }
})

const planOption = computed(() => {
  const list = data.value?.planDistribution || []
  const items = list.filter((x: any) => Number(x.count || 0) > 0).map((x: any) => ({ name: x.planName, value: Number(x.count || 0) }))
  return {
    tooltip: { trigger: 'item', formatter: '{b}：{c} 家（{d}%）' },
    legend: { bottom: 0, icon: 'circle', textStyle: { color: '#475569' } },
    color: ['#6366f1', '#22c55e', '#f59e0b', '#06b6d4', '#ec4899', '#8b5cf6'],
    series: [
      {
        name: '租户数',
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
        label: { formatter: '{b}\n{c} 家', color: '#475569' },
        data: items
      }
    ]
  }
})

async function load() {
  loading.value = true
  try {
    data.value = await platformApi.dashboard()
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>
