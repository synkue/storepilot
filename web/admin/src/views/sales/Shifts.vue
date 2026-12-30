<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>交班管理</h2>
        <p>当班实时汇总订单、销售额、退款与现金；交班时登记实盘现金并自动计算现金差异</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="reloadAll">刷新</el-button>
      </div>
    </div>

    <!-- 当班 -->
    <div class="sp-card">
      <div class="card-title">
        当前班次 <span class="sub">实时汇总，仅统计本人当前未交班班次</span>
      </div>
      <template v-if="current">
        <div class="desc-grid mb12">
          <div class="desc-item"><div class="k">班次号</div><div class="v mono">{{ current.shiftNo }}</div></div>
          <div class="desc-item"><div class="k">门店 / 收银员</div><div class="v">{{ current.storeName }} · {{ current.cashierName }}</div></div>
          <div class="desc-item"><div class="k">开始时间</div><div class="v">{{ dt(current.startedAt) }}</div></div>
          <div class="desc-item"><div class="k">备用金</div><div class="v">¥{{ money(current.openingCash) }}</div></div>
        </div>
        <div class="stat-pills mb12">
          <div class="stat-pill"><div class="k">订单数</div><div class="v">{{ current.orderCount }}</div></div>
          <div class="stat-pill"><div class="k">销售额</div><div class="v">¥{{ money(current.salesAmount) }}</div></div>
          <div class="stat-pill"><div class="k">退款笔数</div><div class="v">{{ current.refundCount }}</div></div>
          <div class="stat-pill"><div class="k">退款金额</div><div class="v red">¥{{ money(current.refundAmount) }}</div></div>
          <div class="stat-pill"><div class="k">现金收款</div><div class="v">¥{{ money(current.cashSales) }}</div></div>
          <div class="stat-pill"><div class="k">现金退款</div><div class="v">¥{{ money(current.cashRefund) }}</div></div>
          <div class="stat-pill" style="background: #eef2ff; border-color: #c7d2fe"><div class="k">应有现金</div><div class="v" style="color: #4338ca">¥{{ money(current.expectedCash) }}</div></div>
        </div>
        <div class="close-form">
          <el-form label-width="96px" class="grow">
            <div class="grid grid-2">
              <el-form-item label="实盘现金">
                <el-input-number v-model="actualCash" :min="0" :precision="2" :controls="false" placeholder="清点钱箱后的实际现金" style="width: 100%" />
              </el-form-item>
              <el-form-item label="现金差异">
                <div class="money" :class="diff === 0 ? 'green' : diff > 0 ? 'orange' : 'red'" style="line-height: 32px">
                  ¥{{ money(diff) }} <span class="muted" style="font-weight: 400; font-size: 12px">（实盘 − 应有）</span>
                </div>
              </el-form-item>
            </div>
            <el-form-item label="交班备注">
              <el-input v-model="remark" type="textarea" :rows="2" maxlength="255" placeholder="如有现金差异请说明原因" />
            </el-form-item>
          </el-form>
          <el-button type="primary" size="large" :loading="closing" :disabled="actualCash === null || actualCash === undefined" @click="closeShift">确认交班</el-button>
        </div>
      </template>
      <el-empty v-else description="当前没有进行中的班次。收银员可在 POS 收银台或本页下方开班。" :image-size="80">
        <el-button type="primary" :icon="Plus" @click="openShiftDialog">开班</el-button>
      </el-empty>
    </div>

    <!-- 班次记录 -->
    <div class="sp-card mt12">
      <div class="card-title">班次记录</div>
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option label="当班中" value="open" />
          <el-option label="已交班" value="closed" />
        </el-select>
        <el-select v-model="query.storeId" placeholder="全部门店" clearable style="width: 180px" @change="search">
          <el-option v-for="s in auth.stores" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>
      <el-table v-loading="loading" :data="list" empty-text="暂无班次记录" style="width: 100%">
        <el-table-column label="班次号" width="185"><template #default="{ row }"><span class="mono">{{ row.shiftNo }}</span></template></el-table-column>
        <el-table-column prop="storeName" label="门店" min-width="150" show-overflow-tooltip />
        <el-table-column prop="cashierName" label="收银员" width="90" />
        <el-table-column label="状态" width="86" align="center">
          <template #default="{ row }"><el-tag size="small" :type="statusOf(SHIFT_STATUS, row.status)[1]">{{ statusOf(SHIFT_STATUS, row.status)[0] }}</el-tag></template>
        </el-table-column>
        <el-table-column label="开始 / 结束时间" width="190">
          <template #default="{ row }">
            <div>{{ dt(row.startedAt) }}</div>
            <div class="muted" style="font-size: 12px">{{ row.endedAt ? dt(row.endedAt) : '进行中' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="订单数" width="72" align="center"><template #default="{ row }">{{ row.orderCount }}</template></el-table-column>
        <el-table-column label="销售额" width="102" align="right"><template #default="{ row }">¥{{ money(row.salesAmount) }}</template></el-table-column>
        <el-table-column label="退款" width="96" align="right"><template #default="{ row }"><span class="red">¥{{ money(row.refundAmount) }}</span></template></el-table-column>
        <el-table-column label="备用金" width="92" align="right"><template #default="{ row }">¥{{ money(row.openingCash) }}</template></el-table-column>
        <el-table-column label="应有现金" width="96" align="right"><template #default="{ row }">¥{{ money(row.expectedCash) }}</template></el-table-column>
        <el-table-column label="实盘现金" width="96" align="right"><template #default="{ row }">{{ row.actualCash === null ? '—' : '¥' + money(row.actualCash) }}</template></el-table-column>
        <el-table-column label="现金差异" width="96" align="right">
          <template #default="{ row }">
            <span v-if="row.cashDiff === null || row.cashDiff === undefined" class="muted">—</span>
            <span v-else class="money" :class="Number(row.cashDiff) === 0 ? 'green' : Number(row.cashDiff) > 0 ? 'orange' : 'red'">¥{{ money(row.cashDiff) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="110" show-overflow-tooltip />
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

    <el-dialog v-model="openShiftVisible" title="开班" width="420px" :close-on-click-modal="false">
      <el-form label-width="96px">
        <el-form-item label="门店">
          <el-select v-model="openStoreId" placeholder="请选择门店" style="width: 100%">
            <el-option v-for="s in auth.stores" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="备用金（元）">
          <el-input-number v-model="openingCash" :min="0" :precision="2" :controls="false" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="openShiftVisible = false">取消</el-button>
        <el-button type="primary" :loading="opening" @click="openShift">确认开班</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { salesApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { SHIFT_STATUS, dt, money, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const current = ref<any>(null)
const actualCash = ref<number | null>(null)
const remark = ref('')
const closing = ref(false)
const query = reactive<any>({ status: undefined, storeId: undefined, page: 1, pageSize: 10 })

const diff = computed(() => Number(((actualCash.value ?? 0) - Number(current.value?.expectedCash || 0)).toFixed(2)))

async function loadCurrent() {
  try {
    const res: any = await salesApi.currentShift(auth.storeId)
    current.value = res || null
    if (res) {
      actualCash.value = Number(res.expectedCash || 0)
      remark.value = ''
    } else {
      actualCash.value = null
    }
  } catch {
    current.value = null
  }
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    const sid = query.storeId || auth.storeId
    if (sid) params.storeId = sid
    if (query.status) params.status = query.status
    const res: any = await salesApi.shifts(params)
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
  Object.assign(query, { status: undefined, storeId: undefined, page: 1 })
  load()
}
function reloadAll() {
  loadCurrent()
  load()
}

async function closeShift() {
  if (!current.value) return
  try {
    await ElMessageBox.confirm(
      `交班后本班次将关闭，实盘现金 ¥${money(actualCash.value)}，现金差异 ¥${money(diff.value)}。确定交班吗？`,
      '确认交班',
      { type: 'warning' }
    )
  } catch {
    return
  }
  closing.value = true
  try {
    const res: any = await salesApi.closeShift(current.value.id, { actualCash: Number(actualCash.value || 0), remark: remark.value || undefined })
    ElMessage.success(`交班成功，现金差异 ¥${money(res.cashDiff)}`)
    reloadAll()
  } finally {
    closing.value = false
  }
}

const openShiftVisible = ref(false)
const openStoreId = ref<number | null>(null)
const openingCash = ref(0)
const opening = ref(false)
function openShiftDialog() {
  openStoreId.value = auth.storeId || auth.stores[0]?.id || null
  openingCash.value = 0
  openShiftVisible.value = true
}
async function openShift() {
  if (!openStoreId.value) {
    ElMessage.warning('请选择门店')
    return
  }
  opening.value = true
  try {
    await salesApi.openShift({ storeId: openStoreId.value, openingCash: Number(openingCash.value || 0) })
    ElMessage.success('开班成功')
    openShiftVisible.value = false
    reloadAll()
  } finally {
    opening.value = false
  }
}

onMounted(reloadAll)
watch(() => [auth.storeId, route.query._t], reloadAll)
</script>

<style scoped>
.close-form {
  display: flex;
  gap: 16px;
  align-items: flex-start;
  background: #fafbff;
  border: 1px solid #eef1f8;
  border-radius: 12px;
  padding: 14px 16px 2px;
}
.close-form .el-button {
  margin-top: 4px;
  flex-shrink: 0;
}
</style>
