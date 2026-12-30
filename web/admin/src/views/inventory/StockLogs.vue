<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>库存流水</h2>
        <p>记录每一笔库存变动的业务单号、变动前数量、变动数量、变动后数量、成本与操作人，流水不可删除</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="商品 / 单号关键字" clearable style="width: 210px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable style="width: 190px" @change="search">
          <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
        </el-select>
        <el-select v-model="query.bizType" placeholder="全部业务类型" clearable style="width: 160px" @change="search">
          <el-option v-for="(label, key) in BIZ_TYPES" :key="key" :label="label" :value="key" />
        </el-select>
        <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 250px" @change="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无库存流水" style="width: 100%">
        <el-table-column prop="createdAt" label="时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="业务类型" width="112">
          <template #default="{ row }">
            <el-tag size="small" :type="bizTag(row.bizType)" effect="light">{{ row.bizTypeLabel || row.bizType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="业务单号" width="176">
          <template #default="{ row }"><span class="mono">{{ row.orderNo || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="商品" min-width="180">
          <template #default="{ row }">
            <b>{{ row.skuName }}</b>
            <div class="muted mono">{{ row.skuCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="仓库" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }} · {{ row.warehouseName }}</template>
        </el-table-column>
        <el-table-column label="变动前" width="86" align="right">
          <template #default="{ row }">{{ qty(row.qtyBefore) }}</template>
        </el-table-column>
        <el-table-column label="变动数量" width="96" align="right">
          <template #default="{ row }">
            <span class="money" :class="Number(row.changeQty) >= 0 ? 'green' : 'red'">{{ Number(row.changeQty) > 0 ? '+' : '' }}{{ qty(row.changeQty) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="变动后" width="86" align="right">
          <template #default="{ row }"><b>{{ qty(row.qtyAfter) }}</b></template>
        </el-table-column>
        <el-table-column label="单位成本" width="96" align="right">
          <template #default="{ row }">¥{{ money(row.unitCost, 4) }}</template>
        </el-table-column>
        <el-table-column label="金额" width="100" align="right">
          <template #default="{ row }">¥{{ money(row.amount) }}</template>
        </el-table-column>
        <el-table-column prop="operatorName" label="操作人" width="96" show-overflow-tooltip />
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { inventoryApi, orgApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt, money, qty } from '@/utils/format'

const BIZ_TYPES: Record<string, string> = {
  init: '期初建账',
  purchase_in: '采购入库',
  purchase_return: '采购退货',
  sale_out: '销售出库',
  sale_return: '销售退货入库',
  adjustment_loss: '报损出库',
  adjustment_profit: '报溢入库',
  transfer_out: '调拨出库',
  transfer_in: '调拨入库',
  stocktake_profit: '盘点盘盈',
  stocktake_loss: '盘点盘亏'
}

function bizTag(t: string) {
  if (['purchase_in', 'sale_return', 'adjustment_profit', 'transfer_in', 'stocktake_profit', 'init'].includes(t)) return 'success'
  if (['sale_out', 'adjustment_loss', 'transfer_out', 'stocktake_loss', 'purchase_return'].includes(t)) return 'danger'
  return 'info'
}

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const warehouses = ref<any[]>([])
const dates = ref<[string, string] | null>(null)
const query = reactive<any>({
  keyword: '',
  warehouseId: undefined,
  bizType: undefined,
  skuId: route.query.skuId ? Number(route.query.skuId) : undefined,
  page: 1,
  pageSize: 10
})

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    const storeId = route.query.storeId ? Number(route.query.storeId) : auth.storeId
    if (storeId) params.storeId = storeId
    if (query.warehouseId) params.warehouseId = query.warehouseId
    if (query.bizType) params.bizType = query.bizType
    if (query.keyword) params.keyword = query.keyword
    if (query.skuId) params.skuId = query.skuId
    if (dates.value?.length === 2) {
      params.startDate = dates.value[0]
      params.endDate = dates.value[1]
    }
    const res: any = await inventoryApi.logs(params)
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
  Object.assign(query, { keyword: '', warehouseId: undefined, bizType: undefined, skuId: undefined, page: 1 })
  dates.value = null
  load()
}
onMounted(async () => {
  try {
    const storeId = route.query.storeId ? Number(route.query.storeId) : auth.storeId
    warehouses.value = (await orgApi.warehouseOptions(storeId)) || []
  } catch {
    warehouses.value = []
  }
  load()
})
watch(() => [auth.storeId, route.query._t], load)
</script>
