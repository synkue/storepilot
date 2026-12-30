<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>采购退货</h2>
        <p>向供应商退回商品：提交 → 审批通过后扣减库存并写入「采购退货」出库流水；驳回或取消不产生库存变动</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新建退货单</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="退货单号 / 供应商 / 原因" clearable style="width: 230px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.supplierId" placeholder="全部供应商" clearable filterable style="width: 180px" @change="search">
          <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option v-for="(v, k) in RETURN_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无采购退货单" style="width: 100%">
        <el-table-column label="退货单号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.returnNo }}</span></template>
        </el-table-column>
        <el-table-column prop="supplierName" label="供应商" min-width="150" show-overflow-tooltip />
        <el-table-column label="退货仓库" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="数量" width="80" align="right">
          <template #default="{ row }">{{ qty(row.totalQty) }}</template>
        </el-table-column>
        <el-table-column label="退货金额" width="106" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.totalAmount) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="106" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(RETURN_STATUS, row.status)[1]">{{ statusOf(RETURN_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="92" />
        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
            <template v-if="row.status === 'pending' && canApprove">
              <el-button link type="success" size="small" @click="act(row, 'approve')">通过</el-button>
              <el-button link type="danger" size="small" @click="act(row, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="row.status === 'pending' && canManage" link type="danger" size="small" @click="act(row, 'cancel')">取消</el-button>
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

    <el-dialog v-model="createVisible" title="新建采购退货单" width="760px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="供应商" prop="supplierId">
            <el-select v-model="createForm.supplierId" placeholder="请选择供应商" filterable style="width: 100%" @change="onSupplierChange">
              <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="退货仓库" prop="warehouseId">
            <el-select v-model="createForm.warehouseId" placeholder="请选择退货出库仓库" style="width: 100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="关联采购单">
            <el-select v-model="createForm.orderId" placeholder="可选，选择后可从采购单导入商品" clearable style="width: 100%" @change="onOrderPick">
              <el-option v-for="o in supplierOrders" :key="o.id" :label="`${o.orderNo}（${qty(o.totalQty)} 件 / ¥${money(o.totalAmount)}）`" :value="o.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="退货原因" prop="reason">
            <el-input v-model="createForm.reason" placeholder="如 临期 / 破损 / 质量问题" maxlength="300" />
          </el-form-item>
        </div>
        <el-form-item label="退货商品" required>
          <div class="item-editor">
            <el-table :data="createForm.items" size="small" border style="width: 100%">
              <el-table-column label="商品" min-width="230">
                <template #default="{ row }">
                  <el-select v-model="row.skuId" filterable placeholder="搜索商品" style="width: 100%" @change="onSkuPick(row)">
                    <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="退货数量" width="136">
                <template #default="{ row }"><el-input-number v-model="row.qty" :min="0.001" :precision="3" :controls="false" style="width: 108px" /></template>
              </el-table-column>
              <el-table-column label="退货单价（元）" width="146">
                <template #default="{ row }"><el-input-number v-model="row.unitCost" :min="0" :precision="2" :controls="false" style="width: 116px" /></template>
              </el-table-column>
              <el-table-column label="小计" width="96" align="right">
                <template #default="{ row }"><span class="money">¥{{ money(Number(row.qty || 0) * Number(row.unitCost || 0)) }}</span></template>
              </el-table-column>
              <el-table-column width="54" align="center">
                <template #default="{ $index }"><el-button link type="danger" :icon="Delete" @click="createForm.items.splice($index, 1)" /></template>
              </el-table-column>
            </el-table>
            <el-button plain size="small" :icon="Plus" @click="createForm.items.push({ skuId: null, qty: 1, unitCost: 0 })">添加商品</el-button>
          </div>
        </el-form-item>
        <div class="flex-between" style="padding: 0 0 10px 92px">
          <span class="muted">合计退货金额</span>
          <b class="money" style="font-size: 18px">¥{{ money(createTotal) }}</b>
        </div>
        <div class="tip-box">审批通过后将按退货数量扣减所选仓库库存（不允许负库存），并写入采购退货流水。</div>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">提交退货单</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detail ? `退货单 ${detail.header.returnNo}` : '退货详情'" size="640px">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <template v-else-if="detail">
        <div class="flex-between mb12">
          <el-tag :type="statusOf(RETURN_STATUS, detail.header.status)[1]">{{ statusOf(RETURN_STATUS, detail.header.status)[0] }}</el-tag>
          <div class="flex">
            <template v-if="detail.header.status === 'pending' && canApprove">
              <el-button size="small" type="success" @click="act(detail.header, 'approve')">审批通过</el-button>
              <el-button size="small" type="danger" plain @click="act(detail.header, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="detail.header.status === 'pending' && canManage" size="small" type="danger" plain @click="act(detail.header, 'cancel')">取消退货单</el-button>
          </div>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">供应商</div><div class="v">{{ detail.header.supplierName }}</div></div>
          <div class="desc-item"><div class="k">退货仓库</div><div class="v">{{ detail.header.storeName }} · {{ detail.header.warehouseName }}</div></div>
          <div class="desc-item"><div class="k">关联采购单</div><div class="v mono">{{ detail.header.orderNo || '—' }}</div></div>
          <div class="desc-item"><div class="k">退货金额</div><div class="v money">¥{{ money(detail.header.totalAmount) }}</div></div>
          <div class="desc-item"><div class="k">创建人 / 时间</div><div class="v">{{ detail.header.createdByName }} · {{ dt(detail.header.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">审批人 / 时间</div><div class="v">{{ detail.header.approvedByName || '—' }} {{ detail.header.approvedAt ? '· ' + dt(detail.header.approvedAt) : '' }}</div></div>
          <div class="desc-item"><div class="k">原因</div><div class="v">{{ detail.header.reason || '—' }}</div></div>
          <div v-if="detail.header.rejectReason" class="desc-item"><div class="k">驳回原因</div><div class="v red">{{ detail.header.rejectReason }}</div></div>
        </div>
        <div class="section-title">退货明细</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="190">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="退货数量" width="96" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
          <el-table-column label="退货单价" width="96" align="right"><template #default="{ row }">¥{{ money(row.unitCost) }}</template></el-table-column>
          <el-table-column label="金额" width="100" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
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
import { orgApi, productApi, purchaseApi, supplierApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { RETURN_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const canManage = computed(() => auth.hasPerm('purchase:manage'))
const canApprove = computed(() => auth.hasPerm('purchase:approve'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const suppliers = ref<any[]>([])
const warehouses = ref<any[]>([])
const skuOptions = ref<any[]>([])
const supplierOrders = ref<any[]>([])
const query = reactive<any>({ keyword: '', supplierId: undefined, status: undefined, page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (query.supplierId) params.supplierId = query.supplierId
    if (query.status) params.status = query.status
    const res: any = await purchaseApi.returns(params)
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
  Object.assign(query, { keyword: '', supplierId: undefined, status: undefined, page: 1 })
  load()
}
async function loadOptions() {
  try {
    suppliers.value = (await supplierApi.options()) || []
  } catch {
    suppliers.value = []
  }
  try {
    warehouses.value = (await orgApi.warehouseOptions(auth.storeId)) || []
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
const saving = ref(false)
const createFormRef = ref()
const createForm = reactive<any>({ supplierId: null, warehouseId: null, orderId: null, reason: '', items: [{ skuId: null, qty: 1, unitCost: 0 }] })
const createRules = {
  supplierId: [{ required: true, message: '请选择供应商', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择退货仓库', trigger: 'change' }],
  reason: [{ required: true, message: '请填写退货原因', trigger: 'blur' }]
}
const createTotal = computed(() => createForm.items.reduce((s: number, it: any) => s + Number(it.qty || 0) * Number(it.unitCost || 0), 0))

function onSkuPick(row: any) {
  const s = skuOptions.value.find((x) => x.id === row.skuId)
  if (s && (!row.unitCost || Number(row.unitCost) === 0)) row.unitCost = Number(s.purchasePrice || 0)
}

async function openCreate() {
  if (!suppliers.value.length && !warehouses.value.length) await loadOptions()
  Object.assign(createForm, { supplierId: null, warehouseId: warehouses.value[0]?.id ?? null, orderId: null, reason: '', items: [{ skuId: null, qty: 1, unitCost: 0 }] })
  supplierOrders.value = []
  createVisible.value = true
}

async function onSupplierChange(supplierId: number) {
  createForm.orderId = null
  supplierOrders.value = []
  if (!supplierId) return
  try {
    const res: any = await purchaseApi.orders({ supplierId, page: 1, pageSize: 50 })
    supplierOrders.value = (res.items || []).filter((o: any) => ['approved', 'receiving', 'completed'].includes(o.status))
  } catch {
    supplierOrders.value = []
  }
}

async function onOrderPick(orderId: number) {
  if (!orderId) return
  try {
    const d: any = await purchaseApi.order(orderId)
    createForm.warehouseId = d.header.warehouseId
    createForm.items = (d.items || []).map((it: any) => ({ skuId: it.skuId, qty: Number(it.qty) - Number(it.receivedQty) > 0 ? Number(it.qty) - Number(it.receivedQty) : Number(it.qty), unitCost: Number(it.unitCost) }))
  } catch {
    /* ignore */
  }
}

async function submitCreate() {
  await createFormRef.value.validate()
  const items = createForm.items.filter((it: any) => it.skuId && Number(it.qty) > 0)
  if (!items.length) {
    ElMessage.warning('请至少添加一个退货商品')
    return
  }
  if (new Set(items.map((it: any) => it.skuId)).size !== items.length) {
    ElMessage.warning('同一商品请合并为一行')
    return
  }
  saving.value = true
  try {
    await purchaseApi.createReturn({
      supplierId: createForm.supplierId,
      warehouseId: createForm.warehouseId,
      orderId: createForm.orderId || null,
      reason: createForm.reason,
      items
    })
    ElMessage.success('退货单已提交，等待审批')
    createVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await purchaseApi.returnDetail(id)
  } finally {
    detailLoading.value = false
  }
}

async function act(row: any, action: string) {
  const id = row.id
  let reason = ''
  if (action === 'reject') {
    try {
      const r: any = await ElMessageBox.prompt('请填写驳回原因', '驳回退货单', { inputPlaceholder: '驳回原因' })
      reason = r.value || ''
    } catch {
      return
    }
  } else {
    const tips: Record<string, string> = {
      approve: '审批通过后将立即扣减退货仓库库存并生成采购退货出库流水，且不可撤销。确定通过吗？',
      cancel: '取消后退货单终止，不产生库存变动。确定取消吗？'
    }
    try {
      await ElMessageBox.confirm(tips[action], '采购退货单', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    if (action === 'approve') await purchaseApi.approveReturn(id)
    else if (action === 'reject') await purchaseApi.rejectReturn(id, reason)
    else if (action === 'cancel') await purchaseApi.cancelReturn(id)
    ElMessage.success('操作成功')
    if (detailVisible.value && detail.value?.header?.id === id) {
      if (action === 'cancel') detailVisible.value = false
      else detail.value = await purchaseApi.returnDetail(id)
    }
    load()
  } catch {
    /* ignore */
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
</style>
