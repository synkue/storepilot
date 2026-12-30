<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>门店调拨</h2>
        <p>调拨流程：创建（待审批）→ 审批通过 → 调出仓出库（在途）→ 调入仓收货入库（完成）；出库与入库分别生成库存流水</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新建调拨单</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="调拨单号 / 备注" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 150px" @change="search">
          <el-option v-for="(v, k) in TRANSFER_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无调拨单" style="width: 100%">
        <el-table-column label="调拨单号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.transferNo }}</span></template>
        </el-table-column>
        <el-table-column label="调出 → 调入" min-width="250">
          <template #default="{ row }">
            <div><span class="orange">调出</span> {{ row.fromStoreName }} · {{ row.fromWarehouseName }}</div>
            <div><span class="green">调入</span> {{ row.toStoreName }} · {{ row.toWarehouseName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="90" align="right">
          <template #default="{ row }">{{ qty(row.totalQty) }}</template>
        </el-table-column>
        <el-table-column label="成本金额" width="110" align="right">
          <template #default="{ row }">¥{{ money(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(TRANSFER_STATUS, row.status)[1]">{{ statusOf(TRANSFER_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="92" />
        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
            <template v-if="row.status === 'pending' && canApprove">
              <el-button link type="success" size="small" @click="act(row, 'approve')">通过</el-button>
              <el-button link type="danger" size="small" @click="act(row, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="row.status === 'approved' && canManage" link type="primary" size="small" @click="act(row, 'ship')">出库</el-button>
            <el-button v-if="row.status === 'in_transit' && canManage" link type="success" size="small" @click="act(row, 'receive')">收货</el-button>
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

    <el-dialog v-model="createVisible" title="新建调拨单" width="680px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="调出仓库" prop="fromWarehouseId">
            <el-select v-model="createForm.fromWarehouseId" placeholder="请选择调出仓库" style="width: 100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" :disabled="w.id === createForm.toWarehouseId" />
            </el-select>
          </el-form-item>
          <el-form-item label="调入仓库" prop="toWarehouseId">
            <el-select v-model="createForm.toWarehouseId" placeholder="请选择调入仓库" style="width: 100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" :disabled="w.id === createForm.fromWarehouseId" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="调拨商品" required>
          <div class="item-editor">
            <div v-for="(it, idx) in createForm.items" :key="idx" class="item-row">
              <el-select v-model="it.skuId" filterable placeholder="选择商品" class="grow">
                <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
              </el-select>
              <el-input-number v-model="it.qty" :min="0.001" :precision="3" :controls="false" placeholder="数量" style="width: 110px" />
              <span class="muted">{{ unitOf(it.skuId) }}</span>
              <el-button :icon="Delete" circle plain type="danger" size="small" @click="createForm.items.splice(idx, 1)" />
            </div>
            <el-button plain size="small" :icon="Plus" @click="createForm.items.push({ skuId: null, qty: 1 })">添加商品</el-button>
          </div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
        <div class="tip-box">调拨单创建后需经审批；审批通过后由调出仓出库（扣减调出仓库存、进入在途），调入仓收货后增加库存并同步成本。</div>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">提交调拨单</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detail ? `调拨单 ${detail.header.transferNo}` : '调拨详情'" size="620px">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <template v-else-if="detail">
        <div class="flex-between mb12">
          <el-tag :type="statusOf(TRANSFER_STATUS, detail.header.status)[1]">{{ statusOf(TRANSFER_STATUS, detail.header.status)[0] }}</el-tag>
          <div class="flex">
            <template v-if="detail.header.status === 'pending' && canApprove">
              <el-button size="small" type="success" @click="act(detail.header, 'approve')">审批通过</el-button>
              <el-button size="small" type="danger" plain @click="act(detail.header, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="detail.header.status === 'approved' && canManage" size="small" type="primary" @click="act(detail.header, 'ship')">确认出库</el-button>
            <el-button v-if="detail.header.status === 'in_transit' && canManage" size="small" type="success" @click="act(detail.header, 'receive')">确认收货</el-button>
            <el-button v-if="['pending', 'approved'].includes(detail.header.status) && canManage" size="small" type="danger" plain @click="act(detail.header, 'cancel')">取消调拨</el-button>
          </div>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">调出</div><div class="v">{{ detail.header.fromStoreName }} · {{ detail.header.fromWarehouseName }}</div></div>
          <div class="desc-item"><div class="k">调入</div><div class="v">{{ detail.header.toStoreName }} · {{ detail.header.toWarehouseName }}</div></div>
          <div class="desc-item"><div class="k">创建人 / 时间</div><div class="v">{{ detail.header.createdByName }} · {{ dt(detail.header.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">审批人 / 时间</div><div class="v">{{ detail.header.approvedByName || '—' }} {{ detail.header.approvedAt ? '· ' + dt(detail.header.approvedAt) : '' }}</div></div>
          <div class="desc-item"><div class="k">出库时间</div><div class="v">{{ detail.header.shippedAt ? dt(detail.header.shippedAt) : '—' }}</div></div>
          <div class="desc-item"><div class="k">收货完成时间</div><div class="v">{{ detail.header.completedAt ? dt(detail.header.completedAt) : '—' }}</div></div>
          <div v-if="detail.header.rejectReason" class="desc-item"><div class="k">驳回原因</div><div class="v red">{{ detail.header.rejectReason }}</div></div>
          <div v-if="detail.header.remark" class="desc-item"><div class="k">备注</div><div class="v">{{ detail.header.remark }}</div></div>
        </div>
        <div class="section-title">调拨明细</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="180">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="数量" width="100" align="right"><template #default="{ row }">{{ qty(row.qty) }} {{ row.unit }}</template></el-table-column>
          <el-table-column label="成本单价" width="100" align="right"><template #default="{ row }">¥{{ money(row.avgCost, 4) }}</template></el-table-column>
          <el-table-column label="成本金额" width="100" align="right"><template #default="{ row }">¥{{ money(row.amount) }}</template></el-table-column>
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { inventoryApi, orgApi, productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { TRANSFER_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const canManage = computed(() => auth.hasPerm('inventory:manage'))
const canApprove = computed(() => auth.hasPerm('inventory:approve'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const warehouses = ref<any[]>([])
const skuOptions = ref<any[]>([])
const query = reactive<any>({ keyword: '', status: undefined, page: 1, pageSize: 10 })

function unitOf(skuId: number | null) {
  return skuOptions.value.find((s) => s.id === skuId)?.unit || ''
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (query.status) params.status = query.status
    const res: any = await inventoryApi.transfers(params)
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
  Object.assign(query, { keyword: '', status: undefined, page: 1 })
  load()
}
async function loadOptions() {
  try {
    warehouses.value = (await orgApi.warehouseOptions()) || []
  } catch {
    warehouses.value = []
  }
  try {
    skuOptions.value = (await productApi.skuOptions({ limit: 100 })) || []
  } catch {
    skuOptions.value = []
  }
}

const createVisible = ref(false)
const creating = ref(false)
const createFormRef = ref()
const createForm = reactive<any>({ fromWarehouseId: null, toWarehouseId: null, items: [{ skuId: null, qty: 1 }], remark: '' })
const createRules = {
  fromWarehouseId: [{ required: true, message: '请选择调出仓库', trigger: 'change' }],
  toWarehouseId: [{ required: true, message: '请选择调入仓库', trigger: 'change' }]
}
async function openCreate() {
  if (!warehouses.value.length) await loadOptions()
  Object.assign(createForm, { fromWarehouseId: auth.storeId ? warehouses.value.find((w) => w.storeId === auth.storeId)?.id ?? null : null, toWarehouseId: null, items: [{ skuId: null, qty: 1 }], remark: '' })
  createVisible.value = true
}
async function submitCreate() {
  await createFormRef.value.validate()
  if (createForm.fromWarehouseId === createForm.toWarehouseId) {
    ElMessage.warning('调出仓库与调入仓库不能相同')
    return
  }
  const items = createForm.items.filter((x: any) => x.skuId && Number(x.qty) > 0)
  if (!items.length) {
    ElMessage.warning('请至少添加一个调拨商品')
    return
  }
  if (new Set(items.map((x: any) => x.skuId)).size !== items.length) {
    ElMessage.warning('同一商品请合并为一行')
    return
  }
  creating.value = true
  try {
    await inventoryApi.createTransfer({ fromWarehouseId: createForm.fromWarehouseId, toWarehouseId: createForm.toWarehouseId, items, remark: createForm.remark || undefined })
    ElMessage.success('调拨单已创建，等待审批')
    createVisible.value = false
    load()
  } finally {
    creating.value = false
  }
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await inventoryApi.transfer(id)
  } finally {
    detailLoading.value = false
  }
}

async function act(row: any, action: string) {
  const id = row.id
  const labels: Record<string, string> = { approve: '审批通过调拨单', ship: '确认调出仓出库', receive: '确认调入仓收货', cancel: '取消调拨单' }
  let reason = ''
  if (action === 'reject') {
    try {
      const r: any = await ElMessageBox.prompt('请填写驳回原因', '驳回调拨单', { inputPlaceholder: '驳回原因' })
      reason = r.value || ''
    } catch {
      return
    }
  } else {
    const tips: Record<string, string> = {
      approve: '审批通过后调出仓可执行出库操作，确定通过吗？',
      ship: '出库将立即扣减调出仓库存并进入在途状态，确定继续吗？',
      receive: '收货将立即增加调入仓库存并完成本调拨单，确定继续吗？',
      cancel: '取消后调拨单终止，不会产生库存变动。确定取消吗？'
    }
    try {
      await ElMessageBox.confirm(tips[action], labels[action], { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    if (action === 'approve') await inventoryApi.approveTransfer(id)
    else if (action === 'reject') await inventoryApi.rejectTransfer(id, reason)
    else if (action === 'ship') await inventoryApi.shipTransfer(id)
    else if (action === 'receive') await inventoryApi.receiveTransfer(id)
    else if (action === 'cancel') await inventoryApi.cancelTransfer(id)
    ElMessage.success('操作成功')
    if (detailVisible.value && detail.value?.header?.id === id) {
      if (action === 'cancel') detailVisible.value = false
      else detail.value = await inventoryApi.transfer(id)
    }
    load()
  } catch {
    /* 错误已提示 */
  }
}

onMounted(() => {
  loadOptions()
  load()
})
watch(() => [auth.storeId, route.query._t], load)
</script>

<style scoped>
.item-editor {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}
.item-row {
  display: flex;
  gap: 8px;
  align-items: center;
  width: 100%;
}
.item-row .grow {
  flex: 1;
  min-width: 180px;
}
</style>
