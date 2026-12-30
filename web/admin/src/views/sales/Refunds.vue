<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>退款管理</h2>
        <p>所有退款单均关联原订单与原支付记录，按比例原路退回；退款金额冲减当日销售额与毛利</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="退款单号 / 订单号 / 原因" clearable style="width: 230px" @keyup.enter="search" @clear="search" />
        <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 250px" @change="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无退款记录" style="width: 100%">
        <el-table-column label="退款单号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.refundNo }}</span></template>
        </el-table-column>
        <el-table-column label="原订单号" width="180">
          <template #default="{ row }"><span class="mono muted">{{ row.orderNo }}</span></template>
        </el-table-column>
        <el-table-column prop="storeName" label="门店" min-width="140" show-overflow-tooltip />
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'full' ? 'danger' : 'warning'" effect="light">{{ row.type === 'full' ? '整单退' : row.type === 'partial' ? '部分退' : row.type }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="退款金额" width="100" align="right">
          <template #default="{ row }"><span class="money red">¥{{ money(row.amount) }}</span></template>
        </el-table-column>
        <el-table-column label="退回库存" width="84" align="center">
          <template #default="{ row }"><el-tag size="small" :type="row.restock ? 'success' : 'info'" effect="plain">{{ row.restock ? '是' : '否' }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.reason || '-' }}</template>
        </el-table-column>
        <el-table-column prop="operatorName" label="操作人" width="90" />
        <el-table-column label="退款时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="76" fixed="right">
          <template #default="{ row }"><el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button></template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="load"
          @current-change="load"
        />
      </div>
    </div>

    <el-drawer v-model="detailVisible" :title="detail ? `退款单 ${detail.refundNo}` : '退款详情'" size="680px">
      <el-skeleton v-if="detailLoading" :rows="7" animated />
      <template v-else-if="detail">
        <div class="desc-grid">
          <div class="desc-item"><div class="k">退款单号</div><div class="v mono">{{ detail.refundNo }}</div></div>
          <div class="desc-item"><div class="k">原订单号</div><div class="v mono">{{ detail.orderNo }}</div></div>
          <div class="desc-item"><div class="k">门店</div><div class="v">{{ detail.storeName }}</div></div>
          <div class="desc-item"><div class="k">类型 / 状态</div><div class="v">{{ detail.type === 'full' ? '整单退款' : '部分退款' }} · {{ detail.status === 'success' ? '已完成' : detail.status }}</div></div>
          <div class="desc-item"><div class="k">退款金额</div><div class="v money red">¥{{ money(detail.amount) }}</div></div>
          <div class="desc-item"><div class="k">退回成本</div><div class="v">¥{{ money(detail.costAmount) }}</div></div>
          <div class="desc-item"><div class="k">是否退回库存</div><div class="v">{{ detail.restock ? '是（生成销售退货入库流水）' : '否' }}</div></div>
          <div class="desc-item"><div class="k">操作人 / 时间</div><div class="v">{{ detail.operatorName }} · {{ dt(detail.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">退款原因</div><div class="v">{{ detail.reason || '—' }}</div></div>
        </div>
        <div class="section-title">退货商品</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="180">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="退货数量" width="90" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
          <el-table-column label="退款金额" width="96" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
          <el-table-column label="退回成本" width="96" align="right"><template #default="{ row }">¥{{ money(row.costAmount) }}</template></el-table-column>
        </el-table>
        <div class="section-title">原路退回记录</div>
        <el-table :data="detail.payments || []" size="small" border>
          <el-table-column label="退回方式" width="130"><template #default="{ row }">{{ row.methodName || methodLabel(row.method) }}</template></el-table-column>
          <el-table-column label="退回金额" width="120" align="right"><template #default="{ row }"><span class="money red">¥{{ money(row.amount) }}</span></template></el-table-column>
        </el-table>
        <div v-if="detail.order" class="tip-box mt12">
          原订单应收 ¥{{ money(detail.order.payableAmount) }}，已累计退款 ¥{{ money(detail.order.refundedAmount) }}，订单状态：{{ statusOf(ORDER_STATUS, detail.order.status)[0] }}。
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { salesApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { METHOD_LABEL, ORDER_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const dates = ref<[string, string] | null>(null)
const query = reactive<any>({ keyword: '', page: 1, pageSize: 10 })

function methodLabel(m: string) {
  return METHOD_LABEL[m] || m
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (dates.value?.length === 2) {
      params.startDate = dates.value[0]
      params.endDate = dates.value[1]
    }
    const res: any = await salesApi.refunds(params)
    list.value = res.items || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', page: 1 })
  dates.value = null
  load()
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await salesApi.refund(id)
  } finally {
    detailLoading.value = false
  }
}

onMounted(load)
watch(() => [auth.storeId, route.query._t], load)
</script>
