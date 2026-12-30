<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>采购订单</h2>
        <p>采购流程：草稿 → 提交审批（待审批）→ 审批通过 → 收货入库（支持部分收货）→ 完成；重复收货请求由幂等键保护</p>
      </div>
      <div class="actions">
        <el-button :icon="Download" :loading="exporting" @click="exportCsv">导出 CSV</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openEdit()">新建采购单</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="采购单号 / 供应商 / 备注" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.supplierId" placeholder="全部供应商" clearable filterable style="width: 180px" @change="search">
          <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option v-for="(v, k) in PURCHASE_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 240px" @change="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无采购订单" style="width: 100%">
        <el-table-column label="采购单号" width="180">
          <template #default="{ row }">
            <span class="mono">{{ row.orderNo }}</span>
            <el-tag v-if="row.source === 'ai_replenish'" size="small" type="primary" effect="plain" style="margin-left: 4px">AI 补货</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="supplierName" label="供应商" min-width="160" show-overflow-tooltip />
        <el-table-column label="收货仓库" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="采购数量" width="110" align="right">
          <template #default="{ row }">{{ qty(row.totalQty) }}<div class="muted" style="font-size: 12px">已收 {{ qty(row.receivedQty) }}</div></template>
        </el-table-column>
        <el-table-column label="采购金额" width="110" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.totalAmount) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(PURCHASE_STATUS, row.status)[1]">{{ statusOf(PURCHASE_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="90" />
        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
            <template v-if="canManage && row.status === 'draft'">
              <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button link type="success" size="small" @click="act(row, 'submit')">提交审批</el-button>
              <el-button link type="danger" size="small" @click="act(row, 'delete')">删除</el-button>
            </template>
            <template v-if="canApprove && row.status === 'pending'">
              <el-button link type="success" size="small" @click="act(row, 'approve')">通过</el-button>
              <el-button link type="danger" size="small" @click="act(row, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="canManage && ['approved', 'receiving'].includes(row.status)" link type="primary" size="small" @click="openReceive(row.id)">收货入库</el-button>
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

    <!-- 新建/编辑 -->
    <el-dialog v-model="editVisible" :title="editForm.id ? '编辑采购单' : '新建采购单'" width="860px" :close-on-click-modal="false">
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="供应商" prop="supplierId">
            <el-select v-model="editForm.supplierId" placeholder="请选择供应商" filterable style="width: 100%">
              <el-option v-for="s in activeSuppliers" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="收货仓库" prop="warehouseId">
            <el-select v-model="editForm.warehouseId" placeholder="请选择收货仓库" style="width: 100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="采购商品" required>
          <div class="item-editor">
            <el-table :data="editForm.items" size="small" border style="width: 100%">
              <el-table-column label="商品" min-width="240">
                <template #default="{ row }">
                  <el-select v-model="row.skuId" filterable placeholder="搜索商品名称 / 编码" style="width: 100%" @change="onSkuPick(row)">
                    <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="采购数量" width="140">
                <template #default="{ row }">
                  <el-input-number v-model="row.qty" :min="0.001" :precision="3" :controls="false" style="width: 110px" />
                </template>
              </el-table-column>
              <el-table-column label="采购单价（元）" width="150">
                <template #default="{ row }">
                  <el-input-number v-model="row.unitCost" :min="0" :precision="2" :controls="false" style="width: 120px" />
                </template>
              </el-table-column>
              <el-table-column label="小计" width="100" align="right">
                <template #default="{ row }"><span class="money">¥{{ money(Number(row.qty || 0) * Number(row.unitCost || 0)) }}</span></template>
              </el-table-column>
              <el-table-column width="56" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" :icon="Delete" @click="editForm.items.splice($index, 1)" />
                </template>
              </el-table-column>
            </el-table>
            <el-button plain size="small" :icon="Plus" @click="addEditItem">添加采购商品</el-button>
          </div>
        </el-form-item>
        <div class="flex-between" style="padding: 0 0 12px 92px">
          <span class="muted">合计数量 {{ qty(editTotalQty) }}，预计采购金额</span>
          <b class="money" style="font-size: 18px">¥{{ money(editTotalAmount) }}</b>
        </div>
        <el-form-item label="备注">
          <el-input v-model="editForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEdit">保存草稿</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" :title="detail ? `采购单 ${detail.header.orderNo}` : '采购单详情'" size="760px">
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <template v-else-if="detail">
        <div class="flex-between mb12">
          <div class="flex">
            <el-tag :type="statusOf(PURCHASE_STATUS, detail.header.status)[1]">{{ statusOf(PURCHASE_STATUS, detail.header.status)[0] }}</el-tag>
            <el-tag v-if="detail.header.source === 'ai_replenish'" type="primary" effect="plain">来源：AI 智能补货</el-tag>
          </div>
          <div class="flex wrap">
            <el-button v-if="canManage && detail.header.status === 'draft'" size="small" @click="openEdit(detail.header)">编辑</el-button>
            <el-button v-if="canManage && detail.header.status === 'draft'" size="small" type="primary" @click="act(detail.header, 'submit')">提交审批</el-button>
            <template v-if="canApprove && detail.header.status === 'pending'">
              <el-button size="small" type="success" @click="act(detail.header, 'approve')">审批通过</el-button>
              <el-button size="small" type="danger" plain @click="act(detail.header, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="canManage && ['approved', 'receiving'].includes(detail.header.status)" size="small" type="primary" @click="openReceive(detail.header.id)">收货入库</el-button>
            <el-button v-if="canManage && ['draft', 'pending', 'approved'].includes(detail.header.status)" size="small" type="danger" plain @click="act(detail.header, 'cancel')">取消</el-button>
          </div>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">供应商</div><div class="v">{{ detail.header.supplierName }}</div></div>
          <div class="desc-item"><div class="k">收货仓库</div><div class="v">{{ detail.header.storeName }} · {{ detail.header.warehouseName }}</div></div>
          <div class="desc-item"><div class="k">创建人 / 时间</div><div class="v">{{ detail.header.createdByName }} · {{ dt(detail.header.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">提交时间</div><div class="v">{{ detail.header.submittedAt ? dt(detail.header.submittedAt) : '—' }}</div></div>
          <div class="desc-item"><div class="k">审批人 / 时间</div><div class="v">{{ detail.header.approvedByName || '—' }} {{ detail.header.approvedAt ? '· ' + dt(detail.header.approvedAt) : '' }}</div></div>
          <div class="desc-item"><div class="k">完成时间</div><div class="v">{{ detail.header.completedAt ? dt(detail.header.completedAt) : '—' }}</div></div>
          <div class="desc-item"><div class="k">采购数量 / 已入库</div><div class="v">{{ qty(detail.header.totalQty) }} / {{ qty(detail.header.receivedQty) }}</div></div>
          <div class="desc-item"><div class="k">采购金额</div><div class="v money">¥{{ money(detail.header.totalAmount) }}</div></div>
          <div v-if="detail.header.rejectReason" class="desc-item"><div class="k">驳回原因</div><div class="v red">{{ detail.header.rejectReason }}</div></div>
          <div v-if="detail.header.remark" class="desc-item"><div class="k">备注</div><div class="v">{{ detail.header.remark }}</div></div>
        </div>
        <div class="section-title">采购明细</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="190">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="采购数量" width="96" align="right"><template #default="{ row }">{{ qty(row.qty) }} {{ row.unit }}</template></el-table-column>
          <el-table-column label="已入库" width="86" align="right"><template #default="{ row }"><span :class="Number(row.receivedQty) >= Number(row.qty) ? 'green' : 'orange'">{{ qty(row.receivedQty) }}</span></template></el-table-column>
          <el-table-column label="采购单价" width="92" align="right"><template #default="{ row }">¥{{ money(row.unitCost) }}</template></el-table-column>
          <el-table-column label="小计" width="96" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template></el-table-column>
        </el-table>
        <div class="section-title">入库记录（{{ detail.receipts?.length || 0 }}）</div>
        <el-table :data="detail.receipts || []" size="small" border empty-text="尚未入库">
          <el-table-column label="入库单号" width="180"><template #default="{ row }"><span class="mono">{{ row.receiptNo }}</span></template></el-table-column>
          <el-table-column label="数量" width="86" align="right"><template #default="{ row }">{{ qty(row.totalQty) }}</template></el-table-column>
          <el-table-column label="金额" width="100" align="right"><template #default="{ row }">¥{{ money(row.totalAmount) }}</template></el-table-column>
          <el-table-column prop="receivedByName" label="收货人" width="90" />
          <el-table-column label="入库时间" min-width="130"><template #default="{ row }">{{ dt(row.receivedAt) }}</template></el-table-column>
        </el-table>
      </template>
    </el-drawer>

    <!-- 收货 -->
    <el-dialog v-model="receiveVisible" title="采购收货入库" width="680px" :close-on-click-modal="false">
      <el-skeleton v-if="receiveLoading" :rows="5" animated />
      <template v-else-if="receiveDetail">
        <div class="tip-box mb12">
          填写本次实际收货数量（可小于剩余待收数量以支持部分收货）。确认后立即生成入库单、增加库存并写入「采购入库」流水；提交带幂等键，重复提交不会重复入库。
        </div>
        <el-table :data="receiveRows" size="small" border>
          <el-table-column label="商品" min-width="180">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="采购数量" width="86" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
          <el-table-column label="已入库" width="80" align="right"><template #default="{ row }">{{ qty(row.receivedQty) }}</template></el-table-column>
          <el-table-column label="本次收货" width="140" align="center">
            <template #default="{ row }">
              <el-input-number v-model="row.receiveQty" :min="0" :max="Number(row.qty) - Number(row.receivedQty)" :precision="3" :controls="false" size="small" style="width: 108px" />
            </template>
          </el-table-column>
        </el-table>
        <el-form label-width="72px" class="mt12">
          <el-form-item label="入库备注">
            <el-input v-model="receiveRemark" placeholder="可选，如 实收数量与订单一致" maxlength="200" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="receiveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitReceive">确认收货入库</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Download, Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { orgApi, productApi, purchaseApi, supplierApi } from '@/api'
import { download } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { PURCHASE_STATUS, dt, money, qty, statusOf } from '@/utils/format'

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
const dates = ref<[string, string] | null>(null)
const query = reactive<any>({ keyword: '', supplierId: undefined, status: undefined, page: 1, pageSize: 10 })
const activeSuppliers = computed(() => suppliers.value.filter((s) => s.status === 'active'))

function filterParams() {
  const p: any = {}
  if (auth.storeId) p.storeId = auth.storeId
  if (query.keyword) p.keyword = query.keyword
  if (query.supplierId) p.supplierId = query.supplierId
  if (query.status) p.status = query.status
  if (dates.value?.length === 2) {
    p.startDate = dates.value[0]
    p.endDate = dates.value[1]
  }
  return p
}

async function load() {
  loading.value = true
  try {
    const res: any = await purchaseApi.orders({ ...filterParams(), page: query.page, pageSize: query.pageSize })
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
  dates.value = null
  load()
}

const exporting = ref(false)
async function exportCsv() {
  exporting.value = true
  try {
    await download('/purchase/export', filterParams(), '采购订单.csv')
  } finally {
    exporting.value = false
  }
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

// ---------------- 新建 / 编辑 ----------------
const editVisible = ref(false)
const saving = ref(false)
const editFormRef = ref()
const editForm = reactive<any>({ id: null, supplierId: null, warehouseId: null, remark: '', items: [] })
const editRules = {
  supplierId: [{ required: true, message: '请选择供应商', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择收货仓库', trigger: 'change' }]
}
const editTotalQty = computed(() => editForm.items.reduce((s: number, it: any) => s + Number(it.qty || 0), 0))
const editTotalAmount = computed(() => editForm.items.reduce((s: number, it: any) => s + Number(it.qty || 0) * Number(it.unitCost || 0), 0))

function addEditItem() {
  editForm.items.push({ skuId: null, qty: 1, unitCost: 0 })
}
function onSkuPick(row: any) {
  const s = skuOptions.value.find((x) => x.id === row.skuId)
  if (s && (!row.unitCost || Number(row.unitCost) === 0)) row.unitCost = Number(s.purchasePrice || 0)
}

async function openEdit(row?: any) {
  if (!suppliers.value.length && !warehouses.value.length) await loadOptions()
  Object.assign(editForm, { id: null, supplierId: null, warehouseId: warehouses.value[0]?.id ?? null, remark: '', items: [{ skuId: null, qty: 1, unitCost: 0 }] })
  if (row) {
    const d: any = await purchaseApi.order(row.id)
    Object.assign(editForm, {
      id: d.header.id,
      supplierId: d.header.supplierId,
      warehouseId: d.header.warehouseId,
      remark: d.header.remark || '',
      items: (d.items || []).map((it: any) => ({ skuId: it.skuId, qty: Number(it.qty), unitCost: Number(it.unitCost) }))
    })
    if (!editForm.items.length) addEditItem()
  }
  editVisible.value = true
}

async function saveEdit() {
  await editFormRef.value.validate()
  const items = editForm.items.filter((it: any) => it.skuId && Number(it.qty) > 0)
  if (!items.length) {
    ElMessage.warning('请至少添加一个采购商品')
    return
  }
  if (new Set(items.map((it: any) => it.skuId)).size !== items.length) {
    ElMessage.warning('同一商品请合并为一行')
    return
  }
  saving.value = true
  try {
    const payload = { supplierId: editForm.supplierId, warehouseId: editForm.warehouseId, remark: editForm.remark || null, items }
    if (editForm.id) await purchaseApi.update(editForm.id, payload)
    else await purchaseApi.create(payload)
    ElMessage.success('采购单已保存为草稿')
    editVisible.value = false
    load()
    if (detailVisible.value && detail.value?.header?.id === editForm.id) await openDetail(editForm.id)
  } finally {
    saving.value = false
  }
}

// ---------------- 详情 ----------------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await purchaseApi.order(id)
  } finally {
    detailLoading.value = false
  }
}

async function act(row: any, action: string) {
  const id = row.id
  let reason = ''
  if (action === 'reject') {
    try {
      const r: any = await ElMessageBox.prompt('请填写驳回原因', '驳回采购单', { inputPlaceholder: '驳回原因' })
      reason = r.value || ''
    } catch {
      return
    }
  } else {
    const tips: Record<string, string> = {
      submit: '提交后采购单进入待审批状态，期间不可编辑。确定提交审批吗？',
      approve: '审批通过后即可执行收货入库操作，确定通过吗？',
      cancel: '取消后采购单终止，无法继续收货。确定取消吗？',
      delete: '删除后草稿采购单不可恢复，确定删除吗？'
    }
    try {
      await ElMessageBox.confirm(tips[action], '采购单操作', { type: 'warning', confirmButtonClass: action === 'delete' ? 'el-button--danger' : '' })
    } catch {
      return
    }
  }
  try {
    if (action === 'submit') await purchaseApi.submit(id)
    else if (action === 'approve') await purchaseApi.approve(id)
    else if (action === 'reject') await purchaseApi.reject(id, reason)
    else if (action === 'cancel') await purchaseApi.cancel(id)
    else if (action === 'delete') await purchaseApi.remove(id)
    ElMessage.success('操作成功')
    if (detailVisible.value && detail.value?.header?.id === id) {
      if (['delete', 'cancel'].includes(action)) detailVisible.value = false
      else detail.value = await purchaseApi.order(id)
    }
    load()
  } catch {
    /* 已提示 */
  }
}

// ---------------- 收货 ----------------
const receiveVisible = ref(false)
const receiveLoading = ref(false)
const receiveDetail = ref<any>(null)
const receiveRows = ref<any[]>([])
const receiveRemark = ref('')
let receiveIdemKey = ''

function newIdemKey() {
  try {
    return crypto.randomUUID()
  } catch {
    return 'purchase-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10)
  }
}

async function openReceive(id: number) {
  receiveVisible.value = true
  receiveLoading.value = true
  receiveIdemKey = newIdemKey()
  receiveRemark.value = ''
  try {
    const d: any = await purchaseApi.order(id)
    receiveDetail.value = d
    receiveRows.value = (d.items || [])
      .filter((it: any) => Number(it.qty) - Number(it.receivedQty) > 0)
      .map((it: any) => ({
        orderItemId: it.id,
        skuId: it.skuId,
        skuCode: it.skuCode,
        skuName: it.skuName,
        qty: Number(it.qty),
        receivedQty: Number(it.receivedQty),
        receiveQty: Math.round((Number(it.qty) - Number(it.receivedQty)) * 1000) / 1000
      }))
  } finally {
    receiveLoading.value = false
  }
}

async function submitReceive() {
  const items = receiveRows.value.filter((r: any) => Number(r.receiveQty) > 0).map((r: any) => ({ orderItemId: r.orderItemId, qty: Number(r.receiveQty) }))
  if (!items.length) {
    ElMessage.warning('请至少填写一个商品的本次收货数量')
    return
  }
  saving.value = true
  try {
    await purchaseApi.receive(receiveDetail.value.header.id, { items, remark: receiveRemark.value || undefined, idempotencyKey: receiveIdemKey })
    ElMessage.success('收货成功，库存已入库')
    receiveVisible.value = false
    load()
    if (detailVisible.value && detail.value?.header?.id === receiveDetail.value.header.id) await openDetail(receiveDetail.value.header.id)
  } finally {
    saving.value = false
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
