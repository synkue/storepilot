<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>会员管理</h2>
        <p>会员手机号在租户内唯一；积分、储值余额的每一次变动都会生成可追溯流水</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新增会员</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="姓名 / 手机号 / 会员号" clearable style="width: 230px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.levelId" placeholder="全部等级" clearable style="width: 140px" @change="search">
          <el-option v-for="l in levels" :key="l.id" :label="l.name" :value="l.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
          <el-option label="正常" value="active" />
          <el-option label="已禁用" value="disabled" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无会员" style="width: 100%">
        <el-table-column label="会员" min-width="190">
          <template #default="{ row }">
            <div class="flex">
              <div class="m-avatar">{{ (row.name || '会').slice(0, 1) }}</div>
              <div>
                <b>{{ row.name }}</b>
                <div class="muted" style="font-size: 12px">{{ maskPhone(row.phone) }} · {{ row.memberNo }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="等级" width="110">
          <template #default="{ row }">
            <el-tag size="small" type="warning" effect="light">{{ row.levelName }}</el-tag>
            <div class="muted" style="font-size: 11px; margin-top: 2px">{{ Number(row.levelDiscount || 1) < 1 ? (Number(row.levelDiscount) * 10).toFixed(1) + ' 折' : '无折扣' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="points" label="积分" width="80" align="right" />
        <el-table-column label="储值余额" width="96" align="right"><template #default="{ row }">¥{{ money(row.balance) }}</template></el-table-column>
        <el-table-column label="累计消费 / 订单" width="140" align="right">
          <template #default="{ row }">¥{{ money(row.totalConsumed) }}<div class="muted" style="font-size: 12px">{{ row.orderCount }} 单</div></template>
        </el-table-column>
        <el-table-column label="最近消费" width="140"><template #default="{ row }">{{ row.lastVisitAt ? dt(row.lastVisitAt) : '—' }}</template></el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }"><el-tag size="small" :type="row.status === 'active' ? 'success' : 'danger'">{{ row.status === 'active' ? '正常' : '禁用' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
            <template v-if="canManage">
              <el-button link type="primary" size="small" @click="openForm(row)">编辑</el-button>
              <el-button link :type="row.status === 'active' ? 'danger' : 'success'" size="small" @click="toggleStatus(row)">{{ row.status === 'active' ? '禁用' : '启用' }}</el-button>
            </template>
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

    <!-- 新增/编辑 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑会员' : '新增会员'" width="560px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="86px">
        <div class="grid grid-2">
          <el-form-item label="姓名" prop="name">
            <el-input v-model.trim="form.name" maxlength="60" />
          </el-form-item>
          <el-form-item label="手机号" prop="phone">
            <el-input v-model.trim="form.phone" maxlength="11" placeholder="11 位手机号，租户内唯一" />
          </el-form-item>
          <el-form-item label="性别">
            <el-select v-model="form.gender" style="width: 100%">
              <el-option label="男" value="male" />
              <el-option label="女" value="female" />
              <el-option label="未知" value="unknown" />
            </el-select>
          </el-form-item>
          <el-form-item label="生日">
            <el-date-picker v-model="form.birthday" type="date" value-format="YYYY-MM-DD" placeholder="选择生日" style="width: 100%" />
          </el-form-item>
          <el-form-item label="会员等级">
            <el-select v-model="form.levelId" placeholder="默认使用普通会员" clearable style="width: 100%">
              <el-option v-for="l in levels" :key="l.id" :label="l.name" :value="l.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="标签">
            <el-select v-model="form.tags" multiple filterable allow-create default-first-option placeholder="输入后回车，如 高频 / 宝妈" style="width: 100%" />
          </el-form-item>
          <el-form-item label="备注" class="span-2">
            <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveForm">保存</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" :title="detail ? `会员 ${detail.name}` : '会员详情'" size="760px">
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <template v-else-if="detail">
        <div class="member-head">
          <div class="m-avatar big">{{ (detail.name || '会').slice(0, 1) }}</div>
          <div class="grow">
            <div class="flex wrap">
              <b style="font-size: 18px">{{ detail.name }}</b>
              <el-tag size="small" type="warning" effect="light">{{ detail.levelName }}</el-tag>
              <el-tag size="small" :type="detail.status === 'active' ? 'success' : 'danger'">{{ detail.status === 'active' ? '正常' : '已禁用' }}</el-tag>
              <el-tag v-for="t in detail.tags || []" :key="t" size="small" effect="plain">{{ t }}</el-tag>
            </div>
            <div class="muted mt8" style="font-size: 12.5px">
              会员号 {{ detail.memberNo }} · 手机 {{ maskPhone(detail.phone) }} · {{ GENDER[detail.gender] || '未知' }}
              <template v-if="detail.birthday"> · 生日 {{ detail.birthday }}</template>
              · 注册于 {{ d(detail.createdAt) }}
            </div>
            <div v-if="detail.remark" class="muted" style="font-size: 12.5px; margin-top: 4px">备注：{{ detail.remark }}</div>
          </div>
        </div>
        <div class="stat-pills mt12">
          <div class="stat-pill"><div class="k">积分余额</div><div class="v">{{ detail.points }}</div></div>
          <div class="stat-pill"><div class="k">储值余额</div><div class="v">¥{{ money(detail.balance) }}</div></div>
          <div class="stat-pill"><div class="k">累计消费</div><div class="v">¥{{ money(detail.totalConsumed) }}</div></div>
          <div class="stat-pill"><div class="k">消费次数</div><div class="v">{{ detail.orderCount }}</div></div>
          <div class="stat-pill"><div class="k">最近消费</div><div class="v" style="font-size: 13px">{{ detail.lastVisitAt ? dt(detail.lastVisitAt) : '—' }}</div></div>
        </div>
        <div v-if="canManage" class="flex wrap mt12">
          <el-button type="primary" plain size="small" :icon="EditPen" @click="openAdjust('points')">积分调整</el-button>
          <el-button type="primary" plain size="small" :icon="Wallet" @click="openAdjust('balance')">余额调整</el-button>
          <el-button type="success" plain size="small" :icon="Money" @click="openRecharge">储值充值</el-button>
          <el-button plain size="small" :icon="Edit" @click="openForm(detail)">编辑资料</el-button>
        </div>

        <el-tabs v-model="tab" class="mt12" @tab-change="onTabChange">
          <el-tab-pane label="积分流水" name="points">
            <el-table v-loading="logLoading" :data="pointsLogs" size="small" empty-text="暂无积分流水">
              <el-table-column label="时间" width="140"><template #default="{ row }">{{ dt(row.createdAt) }}</template></el-table-column>
              <el-table-column label="类型" width="96"><template #default="{ row }"><el-tag size="small" effect="plain">{{ POINTS_TYPE[row.type] || row.type }}</el-tag></template></el-table-column>
              <el-table-column label="变动" width="86" align="right"><template #default="{ row }"><span class="money" :class="row.points >= 0 ? 'green' : 'red'">{{ row.points > 0 ? '+' : '' }}{{ row.points }}</span></template></el-table-column>
              <el-table-column label="变动前 → 后" width="120" align="center"><template #default="{ row }">{{ row.beforePoints }} → {{ row.afterPoints }}</template></el-table-column>
              <el-table-column prop="remark" label="说明" min-width="140" show-overflow-tooltip />
              <el-table-column prop="operatorName" label="操作人" width="86" />
            </el-table>
            <div class="pager"><el-pagination v-model:current-page="pointsPage.page" :page-size="pointsPage.pageSize" :total="pointsPage.total" layout="total, prev, pager, next" small background @current-change="loadPointsLogs" /></div>
          </el-tab-pane>
          <el-tab-pane label="余额流水" name="balance">
            <el-table v-loading="logLoading" :data="balanceLogs" size="small" empty-text="暂无余额流水">
              <el-table-column label="时间" width="140"><template #default="{ row }">{{ dt(row.createdAt) }}</template></el-table-column>
              <el-table-column label="类型" width="96"><template #default="{ row }"><el-tag size="small" effect="plain">{{ BALANCE_TYPE[row.type] || row.type }}</el-tag></template></el-table-column>
              <el-table-column label="变动" width="100" align="right"><template #default="{ row }"><span class="money" :class="row.amount >= 0 ? 'green' : 'red'">{{ row.amount > 0 ? '+' : '' }}¥{{ money(row.amount) }}</span></template></el-table-column>
              <el-table-column label="变动前 → 后" width="150" align="center"><template #default="{ row }">¥{{ money(row.beforeBalance) }} → ¥{{ money(row.afterBalance) }}</template></el-table-column>
              <el-table-column prop="remark" label="说明" min-width="130" show-overflow-tooltip />
              <el-table-column prop="operatorName" label="操作人" width="80" />
            </el-table>
            <div class="pager"><el-pagination v-model:current-page="balancePage.page" :page-size="balancePage.pageSize" :total="balancePage.total" layout="total, prev, pager, next" small background @current-change="loadBalanceLogs" /></div>
          </el-tab-pane>
          <el-tab-pane :label="`优惠券（${coupons.length}）`" name="coupons">
            <el-table :data="coupons" size="small" empty-text="该会员暂无优惠券">
              <el-table-column prop="couponName" label="优惠券" min-width="140" />
              <el-table-column label="面值" width="96"><template #default="{ row }">{{ row.couponType === 'cash' ? '减 ¥' + money(row.couponFaceValue) : (Number(row.couponFaceValue) * 10).toFixed(1) + ' 折' }}<span v-if="Number(row.couponMinAmount) > 0" class="muted">（满{{ money(row.couponMinAmount) }}）</span></template></el-table-column>
              <el-table-column label="状态" width="84" align="center"><template #default="{ row }"><el-tag size="small" :type="statusOf(COUPON_STATUS, row.status)[1]">{{ statusOf(COUPON_STATUS, row.status)[0] }}</el-tag></template></el-table-column>
              <el-table-column label="有效期至" width="140"><template #default="{ row }">{{ dt(row.expireAt) }}</template></el-table-column>
              <el-table-column label="使用时间" min-width="130"><template #default="{ row }">{{ row.usedAt ? dt(row.usedAt) : '—' }}</template></el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </template>
    </el-drawer>

    <!-- 积分/余额调整 -->
    <el-dialog v-model="adjustVisible" :title="adjustType === 'points' ? '积分调整' : '余额调整'" width="460px" :close-on-click-modal="false">
      <el-form ref="adjustFormRef" :model="adjustForm" :rules="adjustRules" label-width="92px">
        <el-form-item :label="adjustType === 'points' ? '调整积分' : '调整金额（元）'">
          <el-input-number v-model="adjustForm.value" :precision="adjustType === 'points' ? 0 : 2" :step="adjustType === 'points' ? 10 : 1" :min="adjustType === 'points' ? -10000000 : -1000000" :max="adjustType === 'points' ? 10000000 : 1000000" controls-position="right" style="width: 100%" />
        </el-form-item>
        <div class="tip-box mb12">{{ adjustType === 'points' ? '正数为增加积分，负数为扣减积分；积分余额不允许为负。' : '正数为增加余额，负数为扣减余额；余额不允许为负。' }}</div>
        <el-form-item label="调整原因" prop="remark">
          <el-input v-model="adjustForm.remark" type="textarea" :rows="2" maxlength="200" placeholder="必填，将记录到流水与操作审计" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitAdjust">确认调整</el-button>
      </template>
    </el-dialog>

    <!-- 充值 -->
    <el-dialog v-model="rechargeVisible" title="储值充值" width="480px" :close-on-click-modal="false">
      <el-form ref="rechargeFormRef" :model="rechargeForm" :rules="rechargeRules" label-width="92px">
        <el-form-item label="当前余额">
          <span class="money">¥{{ money(detail?.balance) }}</span>
        </el-form-item>
        <el-form-item label="充值金额" prop="amount">
          <el-input-number v-model="rechargeForm.amount" :min="0.01" :max="1000000" :precision="2" :step="50" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="收款方式">
          <el-radio-group v-model="rechargeForm.method">
            <el-radio-button value="cash">现金</el-radio-button>
            <el-radio-button value="wechat">微信</el-radio-button>
            <el-radio-button value="alipay">支付宝</el-radio-button>
            <el-radio-button value="bank_card">银行卡</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="rechargeForm.remark" maxlength="200" placeholder="可选，如 充 500 送 50 活动" />
        </el-form-item>
        <div class="tip-box">充值属于预收款，会写入会员余额流水与财务支付记录（recharge），不产生销售收入，消费时再确认收入。</div>
      </el-form>
      <template #footer>
        <el-button @click="rechargeVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitRecharge">确认充值</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, EditPen, Money, Plus, Refresh, RefreshLeft, Search, Wallet } from '@element-plus/icons-vue'
import { marketingApi, memberApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { COUPON_STATUS, d, dt, money, statusOf } from '@/utils/format'

const POINTS_TYPE: Record<string, string> = { earn: '消费获得', redeem: '积分抵扣', refund: '退款退回', revoke: '退款扣回', adjust: '手工调整', expire: '积分过期' }
const BALANCE_TYPE: Record<string, string> = { recharge: '储值充值', consume: '消费扣款', refund: '退款退回', adjust: '手工调整' }
const GENDER: Record<string, string> = { male: '男', female: '女', unknown: '未知' }

const auth = useAuthStore()
const route = useRoute()
const canManage = computed(() => auth.hasPerm('member:manage'))
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const levels = ref<any[]>([])
const query = reactive<any>({ keyword: '', levelId: undefined, status: undefined, page: 1, pageSize: 10 })

function maskPhone(p?: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.levelId) params.levelId = query.levelId
    if (query.status) params.status = query.status
    const res: any = await memberApi.list(params)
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
  Object.assign(query, { keyword: '', levelId: undefined, status: undefined, page: 1 })
  load()
}
async function loadLevels() {
  try {
    levels.value = (await memberApi.levels()) || []
  } catch {
    levels.value = []
  }
}

// ---------------- 表单 ----------------
const formVisible = ref(false)
const formRef = ref()
const emptyForm = () => ({ id: null, name: '', phone: '', gender: 'unknown', birthday: null, levelId: null, tags: [], remark: '' })
const form = reactive<any>(emptyForm())
const formRules = {
  name: [{ required: true, message: '请输入会员姓名', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入 11 位有效手机号', trigger: 'blur' }
  ]
}
function openForm(row?: any) {
  Object.assign(form, emptyForm())
  if (row) {
    Object.assign(form, { id: row.id, name: row.name, phone: row.phone, gender: row.gender || 'unknown', birthday: row.birthday || null, levelId: row.levelId || null, tags: row.tags || [], remark: row.remark || '' })
  }
  formVisible.value = true
}
async function saveForm() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = { name: form.name, phone: form.phone, gender: form.gender, birthday: form.birthday || null, levelId: form.levelId || null, tags: form.tags, remark: form.remark || null }
    if (form.id) await memberApi.update(form.id, payload)
    else await memberApi.create(payload)
    ElMessage.success('会员已保存')
    formVisible.value = false
    load()
    if (detailVisible.value && detail.value?.id === form.id) await openDetail(form.id)
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: any) {
  const next = row.status === 'active' ? 'disabled' : 'active'
  try {
    await ElMessageBox.confirm(`确定${next === 'disabled' ? '禁用' : '启用'}会员「${row.name}」吗？${next === 'disabled' ? '禁用后该会员无法在收银台享受会员权益。' : ''}`, '会员状态', { type: 'warning' })
  } catch {
    return
  }
  await memberApi.changeStatus(row.id, next)
  ElMessage.success('会员状态已更新')
  load()
  if (detailVisible.value && detail.value?.id === row.id) detail.value = await memberApi.get(row.id)
}

// ---------------- 详情 ----------------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
const tab = ref('points')
const logLoading = ref(false)
const pointsLogs = ref<any[]>([])
const balanceLogs = ref<any[]>([])
const coupons = ref<any[]>([])
const pointsPage = reactive({ page: 1, pageSize: 10, total: 0 })
const balancePage = reactive({ page: 1, pageSize: 10, total: 0 })

async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await memberApi.get(id)
    tab.value = 'points'
    pointsPage.page = 1
    balancePage.page = 1
    await Promise.all([loadPointsLogs(), loadBalanceLogs(), loadCoupons()])
  } finally {
    detailLoading.value = false
  }
}
async function loadPointsLogs() {
  if (!detail.value) return
  logLoading.value = true
  try {
    const res: any = await memberApi.pointsLogs(detail.value.id, { page: pointsPage.page, pageSize: pointsPage.pageSize })
    pointsLogs.value = res.items || []
    pointsPage.total = res.total || 0
  } finally {
    logLoading.value = false
  }
}
async function loadBalanceLogs() {
  if (!detail.value) return
  logLoading.value = true
  try {
    const res: any = await memberApi.balanceLogs(detail.value.id, { page: balancePage.page, pageSize: balancePage.pageSize })
    balanceLogs.value = res.items || []
    balancePage.total = res.total || 0
  } finally {
    logLoading.value = false
  }
}
async function loadCoupons() {
  if (!detail.value) return
  try {
    coupons.value = (await marketingApi.memberCoupons(detail.value.id)) || []
  } catch {
    coupons.value = []
  }
}
function onTabChange() {
  if (!detail.value) return
  if (tab.value === 'points') loadPointsLogs()
  if (tab.value === 'balance') loadBalanceLogs()
  if (tab.value === 'coupons') loadCoupons()
}

// ---------------- 调整 / 充值 ----------------
const adjustVisible = ref(false)
const adjustType = ref<'points' | 'balance'>('points')
const adjustFormRef = ref()
const adjustForm = reactive<any>({ value: 0, remark: '' })
const adjustRules = { remark: [{ required: true, message: '请填写调整原因', trigger: 'blur' }] }
function openAdjust(type: 'points' | 'balance') {
  adjustType.value = type
  Object.assign(adjustForm, { value: 0, remark: '' })
  adjustVisible.value = true
}
async function submitAdjust() {
  await adjustFormRef.value.validate()
  if (!adjustForm.value) {
    ElMessage.warning('调整数值不能为 0')
    return
  }
  saving.value = true
  try {
    const id = detail.value.id
    if (adjustType.value === 'points') {
      detail.value = await memberApi.adjustPoints(id, { points: Math.round(Number(adjustForm.value)), remark: adjustForm.remark })
      ElMessage.success('积分调整成功')
      loadPointsLogs()
    } else {
      detail.value = await memberApi.adjustBalance(id, { amount: Number(adjustForm.value), remark: adjustForm.remark })
      ElMessage.success('余额调整成功')
      loadBalanceLogs()
    }
    adjustVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

const rechargeVisible = ref(false)
const rechargeFormRef = ref()
const rechargeForm = reactive<any>({ amount: 100, method: 'cash', remark: '' })
const rechargeRules = { amount: [{ required: true, message: '请输入充值金额', trigger: 'blur' }] }
function openRecharge() {
  Object.assign(rechargeForm, { amount: 100, method: 'cash', remark: '' })
  rechargeVisible.value = true
}
async function submitRecharge() {
  await rechargeFormRef.value.validate()
  saving.value = true
  try {
    detail.value = await memberApi.recharge(detail.value.id, { amount: Number(rechargeForm.amount), method: rechargeForm.method, remark: rechargeForm.remark || undefined })
    ElMessage.success('充值成功')
    rechargeVisible.value = false
    loadBalanceLogs()
    load()
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  loadLevels()
  load()
})
watch(() => route.query._t, load)
</script>

<style scoped>
.m-avatar {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: linear-gradient(135deg, #f59e0b, #fb7185);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  flex-shrink: 0;
}
.m-avatar.big {
  width: 54px;
  height: 54px;
  border-radius: 14px;
  font-size: 22px;
}
.member-head {
  display: flex;
  gap: 14px;
  align-items: center;
  background: #fafbff;
  border: 1px solid #eef1f8;
  border-radius: 12px;
  padding: 14px 16px;
}
.span-2 {
  grid-column: span 2;
}
</style>
