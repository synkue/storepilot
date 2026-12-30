<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>优惠券</h2>
        <p>支持满减券与折扣券，可按分类 / 商品限定适用范围；发券时校验库存与每人限领，核销在 POS 收银计价中由服务端完成</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新建优惠券</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="优惠券名称" clearable style="width: 200px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 120px" @change="search">
          <el-option label="满减券" value="cash" />
          <el-option label="折扣券" value="discount" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
          <el-option label="启用" value="active" />
          <el-option label="停用" value="inactive" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无优惠券" style="width: 100%">
        <el-table-column label="优惠券" min-width="180">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <div class="muted" style="font-size: 12px">{{ row.description || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="类型 / 面值" width="150">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'cash' ? 'danger' : 'warning'" effect="light">{{ row.type === 'cash' ? '满减券' : '折扣券' }}</el-tag>
            <div style="margin-top: 4px; font-weight: 600">
              {{ row.type === 'cash' ? '减 ¥' + money(row.faceValue) : (Number(row.faceValue) * 10).toFixed(1) + ' 折' }}
              <span v-if="Number(row.minAmount) > 0" class="muted" style="font-weight: 400; font-size: 12px">满 ¥{{ money(row.minAmount) }} 可用</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="适用范围" width="110">
          <template #default="{ row }">{{ SCOPE[row.scopeType] || row.scopeType || '全场' }}</template>
        </el-table-column>
        <el-table-column label="发放 / 已用 / 剩余" width="160" align="center">
          <template #default="{ row }">
            <span class="mono">{{ row.issuedQty }} / {{ row.usedQty }} / {{ row.remainingQty }}</span>
            <div class="muted" style="font-size: 12px">总量 {{ row.totalQty }} · 每人限领 {{ row.perMemberLimit }}</div>
          </template>
        </el-table-column>
        <el-table-column label="有效期" width="200">
          <template #default="{ row }">
            <div style="font-size: 12px">{{ dt(row.validFrom) }}</div>
            <div class="muted" style="font-size: 12px">至 {{ dt(row.validTo) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="$router.push({ path: '/marketing/grants', query: { couponId: row.id } })">券码</el-button>
            <el-button v-if="canManage" link type="success" size="small" :disabled="row.status !== 'active' || Number(row.remainingQty) <= 0" @click="openGrant(row)">发券</el-button>
            <el-button v-if="canManage" link type="primary" size="small" @click="openForm(row)">编辑</el-button>
            <el-button v-if="canManage" link type="danger" size="small" @click="remove(row)">删除</el-button>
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
    <el-dialog v-model="formVisible" :title="form.id ? '编辑优惠券' : '新建优惠券'" width="720px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <div class="grid grid-2">
          <el-form-item label="券名称" prop="name" class="span-2">
            <el-input v-model.trim="form.name" maxlength="80" placeholder="如 满50减8 / 饮品零食9折" show-word-limit />
          </el-form-item>
          <el-form-item label="券类型" prop="type">
            <el-radio-group v-model="form.type">
              <el-radio-button value="cash">满减券</el-radio-button>
              <el-radio-button value="discount">折扣券</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item :label="form.type === 'cash' ? '减免金额（元）' : '折扣率'" prop="faceValue">
            <el-input-number v-model="form.faceValue" :min="form.type === 'cash' ? 0.01 : 0.1" :max="form.type === 'cash' ? 100000 : 0.99" :step="form.type === 'cash' ? 1 : 0.05" :precision="2" controls-position="right" style="width: 100%" />
            <div class="muted" style="font-size: 12px; line-height: 1.4; margin-top: 2px">{{ form.type === 'cash' ? '满足门槛时直接抵扣的金额' : '0.90 表示 9 折，作用于适用商品金额' }}</div>
          </el-form-item>
          <el-form-item label="使用门槛（元）">
            <el-input-number v-model="form.minAmount" :min="0" :precision="2" :step="10" controls-position="right" style="width: 100%" />
            <div class="muted" style="font-size: 12px; line-height: 1.4; margin-top: 2px">订单适用商品金额需达到该门槛，0 表示无门槛</div>
          </el-form-item>
          <el-form-item label="发放总量" prop="totalQty">
            <el-input-number v-model="form.totalQty" :min="1" :max="1000000" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="每人限领">
            <el-input-number v-model="form.perMemberLimit" :min="1" :max="100" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="是否启用">
            <el-radio-group v-model="form.status">
              <el-radio value="active">启用</el-radio>
              <el-radio value="inactive">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="适用范围">
            <el-select v-model="form.scopeType" style="width: 100%">
              <el-option label="全场通用" value="all" />
              <el-option label="指定分类" value="category" />
              <el-option label="指定商品" value="product" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.scopeType !== 'all'" :label="form.scopeType === 'category' ? '选择分类' : '选择商品'" prop="scopeIds" class="span-2">
            <el-select v-model="form.scopeIds" multiple filterable placeholder="可多选" style="width: 100%">
              <template v-if="form.scopeType === 'category'">
                <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
              </template>
              <template v-else>
                <el-option v-for="s in skus" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
              </template>
            </el-select>
          </el-form-item>
          <el-form-item label="生效时间" prop="validRange" class="span-2">
            <el-date-picker v-model="form.validRange" type="datetimerange" value-format="YYYY-MM-DDTHH:mm:ss" range-separator="至" start-placeholder="生效时间" end-placeholder="失效时间" style="width: 100%" />
          </el-form-item>
          <el-form-item label="使用说明" class="span-2">
            <el-input v-model="form.description" type="textarea" :rows="2" maxlength="255" placeholder="展示给顾客的使用说明，可选" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 发券 -->
    <el-dialog v-model="grantVisible" :title="`发放优惠券：${grantCoupon?.name || ''}`" width="560px" :close-on-click-modal="false" @closed="grantResult = []">
      <template v-if="!grantResult.length">
        <el-form ref="grantFormRef" :model="grantForm" :rules="grantRules" label-width="86px">
          <el-form-item label="选择会员" prop="memberId">
            <el-select v-model="grantForm.memberId" filterable remote :remote-method="lookupMembers" :loading="memberLoading" placeholder="输入手机号 / 姓名搜索会员" style="width: 100%">
              <el-option v-for="m in memberOptions" :key="m.id" :label="`${m.name}（${maskPhone(m.phone)}）`" :value="m.id">
                <span>{{ m.name }} · {{ maskPhone(m.phone) }}</span>
                <span class="muted" style="float: right; font-size: 12px">{{ m.levelName }} · {{ m.points }} 分</span>
              </el-option>
            </el-select>
          </el-form-item>
          <el-form-item label="发放数量" prop="count">
            <el-input-number v-model="grantForm.count" :min="1" :max="50" controls-position="right" />
            <span class="muted" style="margin-left: 10px; font-size: 12px">每人限领 {{ grantCoupon?.perMemberLimit }} 张，超出会被服务端拒绝</span>
          </el-form-item>
        </el-form>
        <div class="tip-box">发放后立即生成券码并占用券库存，会员可在收银台选择使用；未使用前管理员可撤销。</div>
      </template>
      <template v-else>
        <el-alert type="success" :closable="false" show-icon :title="`发放成功，共生成 ${grantResult.length} 张券码`" class="mb12" />
        <el-table :data="grantResult" size="small" border max-height="260">
          <el-table-column label="券码" min-width="160"><template #default="{ row }"><span class="mono">{{ row.code }}</span></template></el-table-column>
          <el-table-column label="会员" min-width="120"><template #default="{ row }">{{ row.memberName }}（{{ maskPhone(row.memberPhone) }}）</template></el-table-column>
          <el-table-column label="有效期至" min-width="140"><template #default="{ row }">{{ dt(row.expireAt) }}</template></el-table-column>
        </el-table>
      </template>
      <template #footer>
        <template v-if="!grantResult.length">
          <el-button @click="grantVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitGrant">确认发放</el-button>
        </template>
        <el-button v-else type="primary" @click="grantVisible = false">完成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { marketingApi, memberApi, productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt, money } from '@/utils/format'

const SCOPE: Record<string, string> = { all: '全场通用', category: '指定分类', product: '指定商品' }
const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('marketing:manage'))
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const categories = ref<any[]>([])
const skus = ref<any[]>([])
const query = reactive<any>({ keyword: '', type: undefined, status: undefined, page: 1, pageSize: 10 })

function maskPhone(p?: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.type) params.type = query.type
    if (query.status) params.status = query.status
    const res: any = await marketingApi.coupons(params)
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
const form = reactive<any>({ id: null, name: '', type: 'cash', faceValue: 5, minAmount: 0, totalQty: 100, perMemberLimit: 1, validRange: null, scopeType: 'all', scopeIds: [], status: 'active', description: '' })
const rules = {
  name: [{ required: true, message: '请输入优惠券名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择券类型', trigger: 'change' }],
  faceValue: [{ required: true, message: '请输入面值/折扣', trigger: 'blur' }],
  totalQty: [{ required: true, message: '请输入发放总量', trigger: 'blur' }],
  scopeIds: [{ type: 'array', required: true, min: 1, message: '请至少选择一个适用范围', trigger: 'change' }],
  validRange: [{ required: true, message: '请选择生效时间', trigger: 'change' }]
}

function defaultRange() {
  const now = new Date()
  const end = new Date(now.getTime() + 30 * 24 * 3600 * 1000)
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
      faceValue: Number(row.faceValue),
      minAmount: Number(row.minAmount || 0),
      totalQty: row.totalQty,
      perMemberLimit: row.perMemberLimit,
      validRange: [String(row.validFrom).replace(' ', 'T'), String(row.validTo).replace(' ', 'T')],
      scopeType: row.scopeType || 'all',
      scopeIds: row.scopeIds || [],
      status: row.status || 'active',
      description: row.description || ''
    })
  } else {
    Object.assign(form, { id: null, name: '', type: 'cash', faceValue: 5, minAmount: 0, totalQty: 100, perMemberLimit: 1, validRange: defaultRange(), scopeType: 'all', scopeIds: [], status: 'active', description: '' })
  }
  formVisible.value = true
}

async function save() {
  await formRef.value.validate()
  if (!form.validRange || form.validRange[0] >= form.validRange[1]) {
    ElMessage.warning('失效时间必须晚于生效时间')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name,
      type: form.type,
      faceValue: form.faceValue,
      minAmount: form.minAmount || 0,
      totalQty: form.totalQty,
      perMemberLimit: form.perMemberLimit,
      validFrom: form.validRange[0],
      validTo: form.validRange[1],
      scopeType: form.scopeType,
      scopeIds: form.scopeType === 'all' ? [] : form.scopeIds,
      status: form.status,
      description: form.description || null
    }
    if (form.id) await marketingApi.updateCoupon(form.id, payload)
    else await marketingApi.createCoupon(payload)
    ElMessage.success('优惠券已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`删除优惠券「${row.name}」后不可恢复；已发放的券码仍会保留。确定删除吗？`, '删除优惠券', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await marketingApi.deleteCoupon(row.id)
  ElMessage.success('优惠券已删除')
  load()
}

// ---------------- 发券 ----------------
const grantVisible = ref(false)
const grantCoupon = ref<any>(null)
const grantFormRef = ref()
const grantForm = reactive<any>({ memberId: null, count: 1 })
const grantRules = {
  memberId: [{ required: true, message: '请选择会员', trigger: 'change' }],
  count: [{ required: true, message: '请输入发放数量', trigger: 'blur' }]
}
const memberOptions = ref<any[]>([])
const memberLoading = ref(false)
const grantResult = ref<any[]>([])

async function lookupMembers(q: string) {
  memberLoading.value = true
  try {
    memberOptions.value = (await memberApi.lookup(q || '')) || []
  } catch {
    memberOptions.value = []
  } finally {
    memberLoading.value = false
  }
}
async function openGrant(row: any) {
  grantCoupon.value = row
  Object.assign(grantForm, { memberId: null, count: 1 })
  grantResult.value = []
  memberOptions.value = []
  grantVisible.value = true
  await lookupMembers('')
}
async function submitGrant() {
  await grantFormRef.value.validate()
  saving.value = true
  try {
    const res: any = await marketingApi.grant(grantCoupon.value.id, { memberId: grantForm.memberId, count: grantForm.count })
    grantResult.value = res || []
    ElMessage.success(`成功发放 ${grantResult.value.length} 张优惠券`)
    load()
  } finally {
    saving.value = false
  }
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
