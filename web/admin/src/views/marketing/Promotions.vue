<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>促销活动</h2>
        <p>满减、整单折扣、品类折扣与单品折扣由服务端统一计算；叠加顺序：单品/品类促销 → 会员等级折扣 → 整单促销 → 手工优惠 → 优惠券 → 积分</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新建促销活动</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="活动名称" clearable style="width: 200px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 140px" @change="search">
          <el-option v-for="(v, k) in TYPE_LABEL" :key="k" :label="v" :value="k" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
          <el-option label="启用" value="active" />
          <el-option label="停用" value="inactive" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无促销活动" style="width: 100%">
        <el-table-column label="活动名称" min-width="170">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <div class="muted" style="font-size: 12px">{{ row.remark || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="100">
          <template #default="{ row }"><el-tag size="small" effect="light" :type="tagOf(row.type)">{{ TYPE_LABEL[row.type] || row.type }}</el-tag></template>
        </el-table-column>
        <el-table-column label="优惠规则" min-width="170">
          <template #default="{ row }">{{ ruleText(row) }}</template>
        </el-table-column>
        <el-table-column label="适用范围" width="130">
          <template #default="{ row }">
            {{ SCOPE[row.scopeType] || '全场' }}
            <span v-if="row.memberOnly" class="muted" style="font-size: 12px"> · 仅会员</span>
          </template>
        </el-table-column>
        <el-table-column label="活动时间" width="200">
          <template #default="{ row }">
            <div style="font-size: 12px">{{ dt(row.startAt) }}</div>
            <div class="muted" style="font-size: 12px">至 {{ dt(row.endAt) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="stateTag(row.state)">{{ STATE_LABEL[row.state] || row.state }}</el-tag>
            <div v-if="row.status === 'inactive'" class="muted" style="font-size: 11px">已停用</div>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="74" align="center" />
        <el-table-column v-if="canManage" label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openForm(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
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

    <el-dialog v-model="formVisible" :title="form.id ? '编辑促销活动' : '新建促销活动'" width="720px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <div class="grid grid-2">
          <el-form-item label="活动名称" prop="name" class="span-2">
            <el-input v-model.trim="form.name" maxlength="80" show-word-limit placeholder="如 周末满100减10" />
          </el-form-item>
          <el-form-item label="活动类型" prop="type">
            <el-select v-model="form.type" style="width: 100%">
              <el-option v-for="(v, k) in TYPE_LABEL" :key="k" :label="v" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="优先级">
            <el-input-number v-model="form.priority" :min="0" :max="999" controls-position="right" style="width: 100%" />
            <div class="muted" style="font-size: 12px; line-height: 1.4; margin-top: 2px">数值越小越优先，同类型活动按优先级取最优</div>
          </el-form-item>
          <template v-if="form.type === 'full_reduce'">
            <el-form-item label="满减门槛（元）" prop="thresholdAmount">
              <el-input-number v-model="form.thresholdAmount" :min="0" :precision="2" :step="10" controls-position="right" style="width: 100%" />
            </el-form-item>
            <el-form-item label="减免金额（元）" prop="discountAmount">
              <el-input-number v-model="form.discountAmount" :min="0" :precision="2" :step="1" controls-position="right" style="width: 100%" />
            </el-form-item>
          </template>
          <el-form-item v-else label="折扣率" prop="discountRate">
            <el-input-number v-model="form.discountRate" :min="0.01" :max="0.99" :precision="2" :step="0.05" controls-position="right" style="width: 100%" />
            <div class="muted" style="font-size: 12px; line-height: 1.4; margin-top: 2px">0.90 表示 9 折（作用于整单或指定分类/商品金额）</div>
          </el-form-item>
          <template v-if="form.type === 'category_discount' || form.type === 'product_discount'">
            <el-form-item label="选择范围" prop="scopeIds" class="span-2">
              <el-select v-model="form.scopeIds" multiple filterable :placeholder="form.type === 'category_discount' ? '选择参与活动的分类' : '选择参与活动的商品'" style="width: 100%">
                <template v-if="form.type === 'category_discount'">
                  <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
                </template>
                <template v-else>
                  <el-option v-for="s in skus" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
                </template>
              </el-select>
            </el-form-item>
          </template>
          <el-form-item label="活动时间" prop="timeRange" class="span-2">
            <el-date-picker v-model="form.timeRange" type="datetimerange" value-format="YYYY-MM-DDTHH:mm:ss" range-separator="至" start-placeholder="开始时间" end-placeholder="结束时间" style="width: 100%" />
          </el-form-item>
          <el-form-item label="仅会员参与">
            <el-switch v-model="form.memberOnly" />
          </el-form-item>
          <el-form-item label="是否启用">
            <el-radio-group v-model="form.status">
              <el-radio value="active">启用</el-radio>
              <el-radio value="inactive">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="备注" class="span-2">
            <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { marketingApi, productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt, money } from '@/utils/format'

const TYPE_LABEL: Record<string, string> = {
  full_reduce: '满减',
  order_discount: '整单折扣',
  category_discount: '品类折扣',
  product_discount: '单品折扣'
}
const STATE_LABEL: Record<string, string> = { pending: '未开始', running: '进行中', ended: '已结束', inactive: '已停用' }
const SCOPE: Record<string, string> = { all: '全场', category: '指定分类', product: '指定商品' }

function tagOf(t: string) {
  return ({ full_reduce: 'danger', order_discount: 'primary', category_discount: 'warning', product_discount: 'success' } as any)[t] || 'info'
}
function stateTag(s: string) {
  return ({ pending: 'info', running: 'success', ended: 'info', inactive: 'danger' } as any)[s] || 'info'
}
function ruleText(row: any) {
  if (row.type === 'full_reduce') return `满 ¥${money(row.thresholdAmount)} 减 ¥${money(row.discountAmount)}`
  return `折扣率 ${(Number(row.discountRate) * 10).toFixed(1)} 折`
}

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('marketing:manage'))
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const categories = ref<any[]>([])
const skus = ref<any[]>([])
const query = reactive<any>({ keyword: '', type: undefined, status: undefined, page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.type) params.type = query.type
    if (query.status) params.status = query.status
    const res: any = await marketingApi.promotions(params)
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
    categories.value = (await productApi.categoriesFlat()) || []
  } catch {
    categories.value = []
  }
  try {
    skus.value = (await productApi.skuOptions({ limit: 100 })) || []
  } catch {
    skus.value = []
  }
}

const formVisible = ref(false)
const formRef = ref()
const form = reactive<any>({ id: null, name: '', type: 'full_reduce', thresholdAmount: 100, discountAmount: 10, discountRate: 0.9, scopeIds: [], timeRange: null, memberOnly: false, status: 'active', priority: 10, remark: '' })
const rules = {
  name: [{ required: true, message: '请输入活动名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择活动类型', trigger: 'change' }],
  thresholdAmount: [{ required: true, message: '请输入满减门槛', trigger: 'blur' }],
  discountAmount: [
    { required: true, message: '请输入减免金额', trigger: 'blur' },
    {
      validator: (_r: any, v: any, cb: any) => {
        if (form.type === 'full_reduce' && Number(v) > Number(form.thresholdAmount)) cb(new Error('减免金额不能大于门槛金额'))
        else cb()
      },
      trigger: 'blur'
    }
  ],
  discountRate: [{ required: true, message: '请输入折扣率', trigger: 'blur' }],
  scopeIds: [{ type: 'array', required: true, min: 1, message: '请至少选择一个适用范围', trigger: 'change' }],
  timeRange: [{ required: true, message: '请选择活动时间', trigger: 'change' }]
}

function defaultRange() {
  const now = new Date()
  const end = new Date(now.getTime() + 14 * 24 * 3600 * 1000)
  const fmt = (x: Date) => {
    const p = (n: number) => String(n).padStart(2, '0')
    return `${x.getFullYear()}-${p(x.getMonth() + 1)}-${p(x.getDate())}T${p(x.getHours())}:${p(x.getMinutes())}:${p(x.getSeconds())}`
  }
  return [fmt(now), fmt(end)]
}

function openForm(row?: any) {
  if (row) {
    Object.assign(form, {
      id: row.id,
      name: row.name,
      type: row.type,
      thresholdAmount: Number(row.thresholdAmount || 0),
      discountAmount: Number(row.discountAmount || 0),
      discountRate: row.discountRate === null || row.discountRate === undefined ? 0.9 : Number(row.discountRate),
      scopeIds: row.scopeIds || [],
      timeRange: [String(row.startAt).replace(' ', 'T'), String(row.endAt).replace(' ', 'T')],
      memberOnly: !!row.memberOnly,
      status: row.status || 'active',
      priority: row.priority ?? 10,
      remark: row.remark || ''
    })
  } else {
    Object.assign(form, { id: null, name: '', type: 'full_reduce', thresholdAmount: 100, discountAmount: 10, discountRate: 0.9, scopeIds: [], timeRange: defaultRange(), memberOnly: false, status: 'active', priority: 10, remark: '' })
  }
  formVisible.value = true
}

async function save() {
  await formRef.value.validate()
  if (!form.timeRange || form.timeRange[0] >= form.timeRange[1]) {
    ElMessage.warning('结束时间必须晚于开始时间')
    return
  }
  if (form.type === 'full_reduce' && Number(form.discountAmount) <= 0) {
    ElMessage.warning('减免金额必须大于 0')
    return
  }
  const scopeType = form.type === 'category_discount' ? 'category' : form.type === 'product_discount' ? 'product' : 'all'
  if (scopeType !== 'all' && !form.scopeIds.length) {
    ElMessage.warning('请至少选择一个适用范围')
    return
  }
  const payload: any = {
    name: form.name,
    type: form.type,
    thresholdAmount: form.type === 'full_reduce' ? form.thresholdAmount : 0,
    discountAmount: form.type === 'full_reduce' ? form.discountAmount : 0,
    discountRate: form.type === 'full_reduce' ? null : form.discountRate,
    scopeType,
    scopeIds: scopeType === 'all' ? [] : form.scopeIds,
    startAt: form.timeRange[0],
    endAt: form.timeRange[1],
    status: form.status,
    priority: form.priority,
    memberOnly: form.memberOnly,
    remark: form.remark || null
  }
  saving.value = true
  try {
    if (form.id) await marketingApi.updatePromotion(form.id, payload)
    else await marketingApi.createPromotion(payload)
    ElMessage.success('促销活动已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除促销活动「${row.name}」吗？删除后立即停止生效。`, '删除促销活动', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await marketingApi.deletePromotion(row.id)
  ElMessage.success('促销活动已删除')
  load()
}

onMounted(() => {
  loadOptions()
  load()
})
</script>

<style scoped>
.span-2 {
  grid-column: span 2;
}
</style>
