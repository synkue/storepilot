<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>库存查询</h2>
        <p>按门店 / 仓库查看现存量、可用量、移动加权平均成本与库存金额；默认禁止负库存</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="auth.hasPerm('inventory:view')" :icon="Tickets" @click="$router.push('/inventory/logs')">库存流水</el-button>
      </div>
    </div>

    <div class="grid grid-4">
      <div class="kpi indigo">
        <div class="kpi-label">库存 SKU 数</div>
        <div class="kpi-value">{{ summary.skuCount }}<small>个</small></div>
        <div class="kpi-icon"><el-icon><Goods /></el-icon></div>
      </div>
      <div class="kpi cyan">
        <div class="kpi-label">库存总数量</div>
        <div class="kpi-value">{{ qty(summary.totalQty) }}</div>
        <div class="kpi-icon"><el-icon><Box /></el-icon></div>
      </div>
      <div class="kpi green">
        <div class="kpi-label">库存成本金额</div>
        <div class="kpi-value">¥{{ money(summary.totalCost) }}</div>
        <div class="kpi-icon"><el-icon><Money /></el-icon></div>
      </div>
      <div class="kpi orange">
        <div class="kpi-label">预警商品数</div>
        <div class="kpi-value">{{ summary.warningCount }}<small>个</small></div>
        <div class="kpi-icon"><el-icon><Bell /></el-icon></div>
      </div>
    </div>

    <div class="sp-card mt12">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="商品名称 / SKU 编码 / 条码" clearable style="width: 240px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable style="width: 190px" @change="search">
          <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
        </el-select>
        <el-checkbox v-model="query.onlyStock" label="仅看有库存" @change="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div class="right">
          <span class="muted" style="font-size: 12px">成本口径：移动加权平均法</span>
        </div>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无库存数据" style="width: 100%">
        <el-table-column label="商品" min-width="230">
          <template #default="{ row }">
            <div class="flex">
              <div class="grow">
                <b>{{ row.skuName }}</b>
                <div class="muted mono">{{ row.skuCode }} · {{ row.barcode || '无条码' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="门店 / 仓库" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="现存量" width="120" align="right">
          <template #default="{ row }">
            <span class="money" :class="{ red: Number(row.qty) <= 0 }">{{ qty(row.qty) }}</span>
            <span class="muted"> {{ row.unit }}</span>
            <div v-if="row.warning" style="margin-top: 3px">
              <el-tag size="small" :type="row.warning === 'low' ? 'danger' : 'warning'" effect="light">{{ row.warning === 'low' ? '低于下限' : '高于上限' }}</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="锁定量" width="84" align="right">
          <template #default="{ row }">{{ qty(row.lockedQty) }}</template>
        </el-table-column>
        <el-table-column label="平均成本" width="100" align="right">
          <template #default="{ row }">¥{{ money(row.avgCost, 4) }}</template>
        </el-table-column>
        <el-table-column label="库存金额" width="112" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.totalCost) }}</span></template>
        </el-table-column>
        <el-table-column label="预警区间" width="120" align="center">
          <template #default="{ row }">
            <span v-if="row.minQty === null && row.maxQty === null" class="muted">未设置</span>
            <span v-else class="muted">{{ row.minQty !== null ? qty(row.minQty) : '—' }} ~ {{ row.maxQty !== null ? qty(row.maxQty) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="viewLogs(row)">流水</el-button>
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Refresh, RefreshLeft, Search, Tickets } from '@element-plus/icons-vue'
import { inventoryApi, orgApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { money, qty } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const warehouses = ref<any[]>([])
const summary = reactive<any>({ skuCount: 0, totalQty: 0, totalCost: 0, warningCount: 0 })
const query = reactive<any>({ keyword: '', warehouseId: undefined, onlyStock: false, page: 1, pageSize: 10 })

function baseParams() {
  const p: any = {}
  if (auth.storeId) p.storeId = auth.storeId
  if (query.warehouseId) p.warehouseId = query.warehouseId
  return p
}

async function load() {
  loading.value = true
  try {
    const params: any = { ...baseParams(), page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.onlyStock) params.onlyStock = true
    const res: any = await inventoryApi.stock(params)
    list.value = res.items || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

async function loadSummary() {
  try {
    const res: any = await inventoryApi.summary(baseParams())
    Object.assign(summary, res || {})
  } catch {
    /* ignore */
  }
}

async function loadWarehouses() {
  try {
    warehouses.value = (await orgApi.warehouseOptions(auth.storeId)) || []
  } catch {
    warehouses.value = []
  }
}

function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', warehouseId: undefined, onlyStock: false, page: 1 })
  load()
}
function viewLogs(row: any) {
  router.push({ path: '/inventory/logs', query: { skuId: row.skuId, storeId: row.storeId } })
}
function refreshAll() {
  loadWarehouses()
  loadSummary()
  load()
}
onMounted(refreshAll)
watch(() => [auth.storeId, route.query._t], refreshAll)
watch(() => query.warehouseId, loadSummary)
</script>
