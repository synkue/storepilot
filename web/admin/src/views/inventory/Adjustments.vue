<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>报损报溢</h2>
        <p>商品破损、过期、丢失等做报损出库，盘盈或历史差异做报溢入库；单据审批通过后才会调整库存并生成流水</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新建报损/报溢单</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="单号 / 原因" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 130px" @change="search">
          <el-option label="报损出库" value="loss" />
          <el-option label="报溢入库" value="profit" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option v-for="(v, k) in ADJUST_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无报损报溢单" style="width: 100%">
        <el-table-column label="单据编号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.adjNo }}</span></template>
        </el-table-column>
        <el-table-column label="类型" width="96" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'loss' ? 'danger' : 'success'" effect="light">{{ row.type === 'loss' ? '报损' : '报溢' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="门店 / 仓库" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.storeName }}<div class="muted" style="font-size: 12px">{{ row.warehouseName }}</div></template>
        </el-table-column>
        <el-table-column label="数量" width="86" align="right">
          <template #default="{ row }">{{ qty(row.totalQty) }}</template>
        </el-table-column>
        <el-table-column label="成本金额" width="106" align="right">
          <template #default="{ row }"><span class="money">¥{{ money(row.totalAmount) }}</span></template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(ADJUST_STATUS, row.status)[1]">{{ statusOf(ADJUST_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="92" />
        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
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

    <el-dialog v-model="createVisible" title="新建报损 / 报溢单" width="680px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="仓库" prop="warehouseId">
            <el-select v-model="createForm.warehouseId" placeholder="请选择仓库" style="width: 100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="单据类型" prop="type">
            <el-radio-group v-model="createForm.type">
              <el-radio value="loss">报损出库</el-radio>
              <el-radio value="profit">报溢入库</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>
        <el-form-item label="调整原因" prop="reason">
          <el-input v-model="createForm.reason" placeholder="如 商品过期报损 / 仓库盘点外差异" maxlength="300" show-word-limit />
        </el-form-item>
        <el-form-item label="调整商品" required>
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
        <div class="tip-box">报损按移动加权平均成本扣减库存；报溢按当前平均成本（无库存时按参考进价）增加库存。</div>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">提交审批</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detail ? `报损报溢单 ${detail.header.adjNo}` : '单据详情'" size="600px">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <template v-else-if="detail">
        <div class="flex-between mb12">
          <el-tag :type="detail.header.type === 'loss' ? 'danger' : 'success'" effect="dark">{{ detail.header.type === 'loss' ? '报损出库' : '报溢入库' }}</el-tag>
          <div class="flex">
            <template v-if="detail.header.status === 'pending' && canApprove">
              <el-button size="small" type="success" @click="act(detail.header, 'approve')">审批通过</el-button>
              <el-button size="small" type="danger" plain @click="act(detail.header, 'reject')">驳回</el-button>
            </template>
            <el-button v-if="detail.header.status === 'pending' && canManage" size="small" type="danger" plain @click="act(detail.header, 'cancel')">取消单据</el-button>
          </div>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">状态</div><div class="v"><el-tag size="small" :type="statusOf(ADJUST_STATUS, detail.header.status)[1]">{{ statusOf(ADJUST_STATUS, detail.header.status)[0] }}</el-tag></div></div>
          <div class="desc-item"><div class="k">门店 / 仓库</div><div class="v">{{ detail.header.storeName }} · {{ detail.header.warehouseName }}</div></div>
          <div class="desc-item"><div class="k">创建人 / 时间</div><div class="v">{{ detail.header.createdByName }} · {{ dt(detail.header.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">审批人 / 时间</div><div class="v">{{ detail.header.approvedByName || '—' }} {{ detail.header.approvedAt ? '· ' + dt(detail.header.approvedAt) : '' }}</div></div>
          <div class="desc-item"><div class="k">成本金额合计</div><div class="v money">¥{{ money(detail.header.totalAmount) }}</div></div>
          <div class="desc-item"><div class="k">原因</div><div class="v">{{ detail.header.reason }}</div></div>
          <div v-if="detail.header.rejectReason" class="desc-item"><div class="k">驳回原因</div><div class="v red">{{ detail.header.rejectReason }}</div></div>
        </div>
        <div class="section-title">商品明细</div>
        <el-table :data="detail.items || []" size="small" border>
          <el-table-column label="商品" min-width="180">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="数量" width="96" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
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
import { ADJUST_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const canManage = computed(() => auth.hasPerm('inventory:manage'))
const canApprove = computed(() => auth.hasPerm('inventory:approve'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const warehouses = ref<any[]>([])
const skuOptions = ref<any[]>([])
const query = reactive<any>({ keyword: '', type: undefined, status: undefined, page: 1, pageSize: 10 })

function unitOf(skuId: number | null) {
  return skuOptions.value.find((s) => s.id === skuId)?.unit || ''
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (query.type) params.type = query.type
    if (query.status) params.status = query.status
    const res: any = await inventoryApi.adjustments(params)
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
  Object.assign(query, { keyword: '', type: undefined, status: undefined, page: 1 })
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

const createVisible = ref(false)
const creating = ref(false)
const createFormRef = ref()
const createForm = reactive<any>({ warehouseId: null, type: 'loss', reason: '', items: [{ skuId: null, qty: 1 }] })
const createRules = {
  warehouseId: [{ required: true, message: '请选择仓库', trigger: 'change' }],
  type: [{ required: true, message: '请选择单据类型', trigger: 'change' }],
  reason: [{ required: true, message: '请填写调整原因', trigger: 'blur' }]
}
async function openCreate() {
  if (!warehouses.value.length) await loadOptions()
  Object.assign(createForm, { warehouseId: warehouses.value[0]?.id ?? null, type: 'loss', reason: '', items: [{ skuId: null, qty: 1 }] })
  createVisible.value = true
}
async function submitCreate() {
  await createFormRef.value.validate()
  const items = createForm.items.filter((x: any) => x.skuId && Number(x.qty) > 0)
  if (!items.length) {
    ElMessage.warning('请至少添加一个商品')
    return
  }
  if (new Set(items.map((x: any) => x.skuId)).size !== items.length) {
    ElMessage.warning('同一商品请合并为一行')
    return
  }
  creating.value = true
  try {
    await inventoryApi.createAdjustment({ warehouseId: createForm.warehouseId, type: createForm.type, reason: createForm.reason, items })
    ElMessage.success('单据已提交，等待审批')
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
    detail.value = await inventoryApi.adjustment(id)
  } finally {
    detailLoading.value = false
  }
}

async function act(row: any, action: string) {
  const id = row.id
  let reason = ''
  const titles: Record<string, string> = { approve: '审批通过', reject: '驳回单据', cancel: '取消单据' }
  if (action === 'reject') {
    try {
      const r: any = await ElMessageBox.prompt('请填写驳回原因', titles[action], { inputPlaceholder: '驳回原因' })
      reason = r.value || ''
    } catch {
      return
    }
  } else {
    const tips: Record<string, string> = {
      approve: `审批通过后将立即${row.type === 'loss' ? '按成本扣减库存（报损出库）' : '增加库存（报溢入库）'}，确定通过吗？`,
      cancel: '取消后单据终止且不会产生库存变动，确定取消吗？'
    }
    try {
      await ElMessageBox.confirm(tips[action], titles[action], { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    if (action === 'approve') await inventoryApi.approveAdjustment(id)
    else if (action === 'reject') await inventoryApi.rejectAdjustment(id, reason)
    else if (action === 'cancel') await inventoryApi.cancelAdjustment(id)
    ElMessage.success('操作成功')
    if (detailVisible.value && detail.value?.header?.id === id) {
      if (action === 'cancel') detailVisible.value = false
      else detail.value = await inventoryApi.adjustment(id)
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
