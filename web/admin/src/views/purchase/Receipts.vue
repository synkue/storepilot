<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>采购入库</h2>
        <p>每一笔采购收货都会生成入库单与「采购入库」库存流水，可追溯到采购订单、仓库、收货人与成本</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="auth.hasPerm('purchase:view')" type="primary" plain :icon="Document" @click="$router.push('/purchase/orders')">前往采购订单</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="入库单号 / 采购单号" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无入库记录" style="width: 100%">
        <el-table-column label="入库单号" width="185">
          <template #default="{ row }"><span class="mono">{{ row.receiptNo }}</span></template>
        </el-table-column>
        <el-table-column label="采购单" width="185">
          <template #default="{ row }"><span class="mono muted">{{ orderNoMap[row.orderId] || '#' + row.orderId }}</span></template>
        </el-table-column>
        <el-table-column label="仓库" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="入库数量" width="96" align="right">
          <template #default="{ row }">{{ qty(row.totalQty) }}</template>
        </el-table-column>
        <el-table-column label="入库金额" width="110" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.totalAmount) }}</span></template>
        </el-table-column>
        <el-table-column prop="receivedByName" label="收货人" width="96" />
        <el-table-column label="入库时间" width="145">
          <template #default="{ row }">{{ dt(row.receivedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
          </template>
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

    <el-drawer v-model="detailVisible" :title="detail ? `入库单 ${detail.header.receiptNo}` : '入库单详情'" size="640px">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <template v-else-if="detail">
        <div class="desc-grid">
          <div class="desc-item"><div class="k">入库单号</div><div class="v mono">{{ detail.header.receiptNo }}</div></div>
          <div class="desc-item"><div class="k">采购单号</div><div class="v mono">{{ orderNoMap[detail.header.orderId] || '#' + detail.header.orderId }}</div></div>
          <div class="desc-item"><div class="k">仓库</div><div class="v">{{ detail.header.storeName }} · {{ detail.header.warehouseName }}</div></div>
          <div class="desc-item"><div class="k">收货人 / 时间</div><div class="v">{{ detail.header.receivedByName }} · {{ dt(detail.header.receivedAt) }}</div></div>
          <div class="desc-item"><div class="k">入库数量合计</div><div class="v">{{ qty(detail.header.totalQty) }}</div></div>
          <div class="desc-item"><div class="k">入库金额合计</div><div class="v money">¥{{ money(detail.header.totalAmount) }}</div></div>
          <div class="desc-item"><div class="k">备注</div><div class="v">{{ detail.header.remark || '—' }}</div></div>
        </div>
        <div class="section-title">入库明细</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="190">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="入库数量" width="96" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
          <el-table-column label="入库单价" width="96" align="right"><template #default="{ row }">¥{{ money(row.unitCost) }}</template></el-table-column>
          <el-table-column label="金额" width="100" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Document, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { purchaseApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt, money, qty } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const orderNoMap = ref<Record<number, string>>({})
const query = reactive<any>({ keyword: '', page: 1, pageSize: 10 })

async function fillOrderNos(rows: any[]) {
  const missing = Array.from(new Set(rows.map((r) => r.orderId))).filter((id: any) => id && !orderNoMap.value[id])
  await Promise.all(
    missing.map(async (id: any) => {
      try {
        const od: any = await purchaseApi.order(id)
        orderNoMap.value = { ...orderNoMap.value, [id]: od.header.orderNo }
      } catch {
        /* ignore */
      }
    })
  )
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    const res: any = await purchaseApi.receipts(params)
    list.value = res.items || []
    total.value = res.total || 0
    fillOrderNos(list.value)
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
  load()
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await purchaseApi.receipt(id)
    if (detail.value?.header?.orderId && !orderNoMap.value[detail.value.header.orderId]) {
      try {
        const od: any = await purchaseApi.order(detail.value.header.orderId)
        orderNoMap.value = { ...orderNoMap.value, [detail.value.header.orderId]: od.header.orderNo }
      } catch {
        /* ignore */
      }
    }
  } finally {
    detailLoading.value = false
  }
}

onMounted(load)
watch(() => [auth.storeId, route.query._t], load)
</script>
