<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>库存盘点</h2>
        <p>创建盘点任务 → 录入实盘数量 → 提交复核 → 审批通过后按差异自动生成盘盈 / 盘亏库存流水</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新建盘点任务</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="盘点单号 / 任务名称" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="search">
          <el-option v-for="(v, k) in STOCKTAKE_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无盘点任务" style="width: 100%">
        <el-table-column label="盘点单号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.stocktakeNo }}</span></template>
        </el-table-column>
        <el-table-column prop="name" label="任务名称" min-width="160" show-overflow-tooltip />
        <el-table-column label="门店 / 仓库" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="进度" width="96" align="center">
          <template #default="{ row }"><span class="mono">{{ row.countedCount ?? 0 }}/{{ row.itemCount ?? 0 }}</span></template>
        </el-table-column>
        <el-table-column label="差异金额" width="110" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.diffAmount) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(STOCKTAKE_STATUS, row.status)[1]">{{ statusOf(STOCKTAKE_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="96" />
        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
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

    <!-- 新建盘点 -->
    <el-dialog v-model="createVisible" title="新建盘点任务" width="560px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="92px">
        <el-form-item label="盘点仓库" prop="warehouseId">
          <el-select v-model="createForm.warehouseId" placeholder="请选择盘点仓库" style="width: 100%">
            <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="任务名称" prop="name">
          <el-input v-model.trim="createForm.name" placeholder="如 12 月月末盘点" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="盘点范围">
          <el-select v-model="createForm.skuIds" multiple filterable placeholder="不选则默认纳入该仓库全部有库存商品" style="width: 100%">
            <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
          </el-select>
          <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px">创建后任务状态为「盘点中」，可继续追加商品；盘点期间仍可正常收银出库。</div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">创建盘点任务</el-button>
      </template>
    </el-dialog>

    <!-- 盘点详情 -->
    <el-drawer v-model="detailVisible" :title="detail ? `盘点单 ${detail.header.stocktakeNo}` : '盘点详情'" size="760px">
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <template v-else-if="detail">
        <div class="flex-between mb12">
          <div>
            <b style="font-size: 16px">{{ detail.header.name }}</b>
            <el-tag size="small" style="margin-left: 8px" :type="statusOf(STOCKTAKE_STATUS, detail.header.status)[1]">{{ statusOf(STOCKTAKE_STATUS, detail.header.status)[0] }}</el-tag>
          </div>
          <div class="flex wrap">
            <el-button v-if="canManage && detail.header.status === 'counting'" size="small" :icon="Plus" @click="addItemVisible = true">追加商品</el-button>
            <el-button v-if="canManage && detail.header.status === 'counting'" size="small" type="primary" :loading="saving" @click="saveAndSubmit(false)">保存盘点</el-button>
            <el-button v-if="canManage && detail.header.status === 'counting'" size="small" type="success" :loading="saving" @click="saveAndSubmit(true)">提交复核</el-button>
            <template v-if="canApprove && detail.header.status === 'pending_review'">
              <el-button size="small" type="success" :loading="saving" @click="approve">通过并调整库存</el-button>
              <el-button size="small" type="danger" plain :loading="saving" @click="reject">驳回</el-button>
            </template>
            <el-button v-if="canManage && detail.header.status === 'counting'" size="small" type="danger" plain :loading="saving" @click="cancel">取消盘点</el-button>
          </div>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">门店 / 仓库</div><div class="v">{{ detail.header.storeName }} · {{ detail.header.warehouseName }}</div></div>
          <div class="desc-item"><div class="k">创建人 / 时间</div><div class="v">{{ detail.header.createdByName || '-' }} · {{ dt(detail.header.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">复核人 / 时间</div><div class="v">{{ detail.header.reviewedByName || '—' }} {{ detail.header.reviewedAt ? '· ' + dt(detail.header.reviewedAt) : '' }} {{ detail.header.reviewRemark ? '（' + detail.header.reviewRemark + '）' : '' }}</div></div>
          <div class="desc-item"><div class="k">差异金额合计</div><div class="v money" :class="Number(liveDiff) > 0 ? 'green' : Number(liveDiff) < 0 ? 'red' : ''">¥{{ money(liveDiff) }}</div></div>
        </div>
        <div class="tip-box mt12">
          差异金额 =（实盘数量 − 账面数量）× 平均成本。审批通过后，盘盈写入「盘点盘盈」入库流水，盘亏写入「盘点盘亏」出库流水，并同步更新库存成本。
        </div>
        <div class="section-title">盘点明细（{{ detail.items?.length || 0 }}）</div>
        <el-table :data="detail.items || []" size="small" border empty-text="暂无盘点明细" max-height="460">
          <el-table-column label="商品" min-width="170">
            <template #default="{ row }">
              <b>{{ row.skuName }}</b>
              <div class="muted mono">{{ row.skuCode }}</div>
            </template>
          </el-table-column>
          <el-table-column label="账面数量" width="86" align="right">
            <template #default="{ row }">{{ qty(row.systemQty) }} {{ row.unit }}</template>
          </el-table-column>
          <el-table-column label="实盘数量" width="130" align="center">
            <template #default="{ row, $index }">
              <el-input-number
                v-if="detail.header.status === 'counting' && canManage"
                v-model="counts[$index]"
                :min="0"
                :precision="3"
                :controls="false"
                size="small"
                placeholder="未盘"
                style="width: 104px"
              />
              <span v-else>{{ row.actualQty === null || row.actualQty === undefined ? '未盘' : qty(row.actualQty) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="差异" width="110" align="right">
            <template #default="{ row, $index }">
              <span class="money" :class="diffOf(row, $index) > 0 ? 'green' : diffOf(row, $index) < 0 ? 'red' : 'muted'">{{ diffOf(row, $index) === null ? '—' : (diffOf(row, $index) > 0 ? '+' : '') + qty(diffOf(row, $index)) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="差异金额" width="106" align="right">
            <template #default="{ row, $index }">
              <span class="money" :class="diffAmt(row, $index) > 0 ? 'green' : diffAmt(row, $index) < 0 ? 'red' : 'muted'">{{ diffOf(row, $index) === null ? '—' : '¥' + money(diffAmt(row, $index)) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="100" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '-' }}</template>
          </el-table-column>
        </el-table>
      </template>
    </el-drawer>

    <el-dialog v-model="addItemVisible" title="追加盘点商品" width="440px" append-to-body>
      <el-select v-model="addSkuId" filterable placeholder="搜索商品名称或编码" style="width: 100%">
        <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
      </el-select>
      <template #footer>
        <el-button @click="addItemVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="addItem">添加</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { inventoryApi, orgApi, productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { STOCKTAKE_STATUS, dt, money, qty, statusOf } from '@/utils/format'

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

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (query.status) params.status = query.status
    const res: any = await inventoryApi.stocktakes(params)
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

// ---------- 新建 ----------
const createVisible = ref(false)
const creating = ref(false)
const createFormRef = ref()
const createForm = reactive<any>({ warehouseId: null, name: '', skuIds: [], remark: '' })
const createRules = {
  warehouseId: [{ required: true, message: '请选择盘点仓库', trigger: 'change' }],
  name: [{ required: true, message: '请输入任务名称', trigger: 'blur' }]
}
async function openCreate() {
  if (!warehouses.value.length) await loadOptions()
  const now = new Date()
  Object.assign(createForm, {
    warehouseId: warehouses.value[0]?.id ?? null,
    name: `${now.getMonth() + 1}月${now.getDate()}日盘点`,
    skuIds: [],
    remark: ''
  })
  createVisible.value = true
}
async function submitCreate() {
  await createFormRef.value.validate()
  creating.value = true
  try {
    const res: any = await inventoryApi.createStocktake({
      warehouseId: createForm.warehouseId,
      name: createForm.name,
      skuIds: createForm.skuIds.length ? createForm.skuIds : undefined,
      remark: createForm.remark || undefined
    })
    ElMessage.success('盘点任务已创建，状态：盘点中')
    createVisible.value = false
    load()
    if (res?.header?.id) openDetail(res.header.id)
  } finally {
    creating.value = false
  }
}

// ---------- 详情 ----------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
const counts = ref<Array<number | null | undefined>>([])
const saving = ref(false)

async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await inventoryApi.stocktake(id)
    counts.value = (detail.value.items || []).map((it: any) => (it.actualQty === null || it.actualQty === undefined ? undefined : Number(it.actualQty)))
  } finally {
    detailLoading.value = false
  }
}

function countValue(row: any, index: number): number | null {
  if (detail.value?.header?.status === 'counting' && canManage.value) {
    const v = counts.value[index]
    return v === undefined || v === null || (v as any) === '' ? null : Number(v)
  }
  return row.actualQty === null || row.actualQty === undefined ? null : Number(row.actualQty)
}
function diffOf(row: any, index: number): number | null {
  const c = countValue(row, index)
  if (c === null) return null
  return Math.round((c - Number(row.systemQty || 0)) * 1000) / 1000
}
function diffAmt(row: any, index: number): number {
  const d = diffOf(row, index)
  return d === null ? 0 : Math.round(d * Number(row.avgCost || 0) * 100) / 100
}
const liveDiff = computed(() => {
  if (!detail.value?.items) return 0
  return detail.value.items.reduce((s: number, row: any, i: number) => s + diffAmt(row, i), 0)
})

async function saveAndSubmit(submit: boolean) {
  if (!detail.value) return
  const items = detail.value.items || []
  const payload = items
    .map((it: any, i: number) => ({ itemId: it.id, actualQty: counts.value[i], remark: it.remark || undefined }))
    .filter((x: any) => x.actualQty !== undefined && x.actualQty !== null && x.actualQty !== ('' as any))
  if (!payload.length) {
    ElMessage.warning('请至少录入一个商品的实盘数量')
    return
  }
  saving.value = true
  try {
    const id = detail.value.header.id
    const res: any = await inventoryApi.countStocktake(id, { items: payload })
    detail.value = res
    if (submit) {
      const r2: any = await inventoryApi.submitStocktake(id)
      detail.value = r2
      counts.value = (r2.items || []).map((it: any) => (it.actualQty === null || it.actualQty === undefined ? undefined : Number(it.actualQty)))
      ElMessage.success('已提交复核，等待审批')
    } else {
      ElMessage.success('盘点数量已保存')
    }
    load()
  } finally {
    saving.value = false
  }
}

async function approve() {
  try {
    await ElMessageBox.confirm('审批通过后将按照盘点差异调整库存并生成盘盈/盘亏流水，且不可撤销。确定通过吗？', '审批盘点单', { type: 'warning' })
  } catch {
    return
  }
  saving.value = true
  try {
    detail.value = await inventoryApi.approveStocktake(detail.value.header.id, '')
    ElMessage.success('盘点单已通过，库存已按差异调整')
    load()
  } finally {
    saving.value = false
  }
}
async function reject() {
  let reason = ''
  try {
    const r: any = await ElMessageBox.prompt('请填写驳回原因。驳回后该盘点单终止且不会调整库存，如需继续盘点请重新创建任务。', '驳回盘点单', { inputPlaceholder: '驳回原因', confirmButtonText: '确认驳回' })
    reason = r.value || ''
  } catch {
    return
  }
  saving.value = true
  try {
    detail.value = await inventoryApi.rejectStocktake(detail.value.header.id, reason)
    counts.value = (detail.value.items || []).map((it: any) => (it.actualQty === null || it.actualQty === undefined ? undefined : Number(it.actualQty)))
    ElMessage.success('盘点单已驳回')
    load()
  } finally {
    saving.value = false
  }
}
async function cancel() {
  try {
    await ElMessageBox.confirm('取消后该盘点任务将终止，不产生任何库存调整。确定取消吗？', '取消盘点', { type: 'warning' })
  } catch {
    return
  }
  saving.value = true
  try {
    await inventoryApi.cancelStocktake(detail.value.header.id)
    ElMessage.success('盘点任务已取消')
    detailVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

const addItemVisible = ref(false)
const addSkuId = ref<number | null>(null)
async function addItem() {
  if (!addSkuId.value) {
    ElMessage.warning('请选择商品')
    return
  }
  saving.value = true
  try {
    await inventoryApi.addStocktakeItem(detail.value.header.id, addSkuId.value)
    ElMessage.success('商品已追加到盘点单')
    addItemVisible.value = false
    addSkuId.value = null
    await openDetail(detail.value.header.id)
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
