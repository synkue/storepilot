<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>租户管理</h2>
        <p>管理平台入驻租户、套餐订阅、状态与续费；续费按线下记账口径记录，不伪造在线支付</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建租户</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="企业名称 / 编码 / 联系人" clearable style="width: 240px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部有效状态" clearable style="width: 150px" @change="search">
          <el-option label="正常服务" value="active" />
          <el-option label="试用中" value="trial" />
          <el-option label="已暂停" value="suspended" />
          <el-option label="已到期" value="expired" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div class="right muted">共 {{ total }} 家租户</div>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无租户" style="width: 100%">
        <el-table-column label="租户" min-width="180">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <div class="muted mono">{{ row.code }}</div>
          </template>
        </el-table-column>
        <el-table-column label="套餐" min-width="96">
          <template #default="{ row }">{{ row.planName || '-' }}</template>
        </el-table-column>
        <el-table-column label="有效状态" width="92" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(ACTIVE_STATUS, row.effectiveStatus || row.status)[1]" effect="light">
              {{ statusOf(ACTIVE_STATUS, row.effectiveStatus || row.status)[0] }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="用量（门店 / 员工）" width="160">
          <template #default="{ row }">
            <div class="usage-line">
              <span class="muted">门店</span>
              <b>{{ row.usage?.stores ?? 0 }}/{{ row.usage?.maxStores ?? '-' }}</b>
              <el-progress :percentage="pct(row.usage?.stores, row.usage?.maxStores)" :stroke-width="5" :show-text="false" style="flex: 1" />
            </div>
            <div class="usage-line" style="margin-top: 4px">
              <span class="muted">员工</span>
              <b>{{ row.usage?.users ?? 0 }}/{{ row.usage?.maxUsers ?? '-' }}</b>
              <el-progress :percentage="pct(row.usage?.users, row.usage?.maxUsers)" :stroke-width="5" :show-text="false" style="flex: 1" />
            </div>
          </template>
        </el-table-column>
        <el-table-column label="到期时间" width="150">
          <template #default="{ row }">
            <template v-if="row.planExpiresAt">
              <div>{{ d(row.planExpiresAt) }}</div>
              <div class="muted" style="font-size: 12px" :class="{ red: row.daysLeft !== null && row.daysLeft !== undefined && row.daysLeft <= 7 }">
                剩余 {{ row.daysLeft ?? '-' }} 天
              </div>
            </template>
            <template v-else-if="row.trialEndsAt">
              <div>试用至 {{ d(row.trialEndsAt) }}</div>
              <div class="muted" style="font-size: 12px" :class="{ red: row.daysLeft !== null && row.daysLeft !== undefined && row.daysLeft <= 3 }">
                剩余 {{ row.daysLeft ?? '-' }} 天
              </div>
            </template>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="联系人" min-width="120">
          <template #default="{ row }">
            <div>{{ row.contactName || '-' }}</div>
            <div class="muted" style="font-size: 12px">{{ row.contactPhone || row.contactEmail || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            <el-button link type="primary" size="small" @click="openRenew(row)">续费</el-button>
            <el-button link type="primary" size="small" @click="openStatus(row)">状态</el-button>
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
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

    <el-dialog v-model="createVisible" title="新建租户" width="760px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="104px">
        <div class="section-title">企业信息</div>
        <div class="grid grid-2">
          <el-form-item label="租户编码" prop="code">
            <el-input v-model.trim="createForm.code" maxlength="30" placeholder="2-30 位小写字母、数字或下划线" />
          </el-form-item>
          <el-form-item label="企业名称" prop="name">
            <el-input v-model.trim="createForm.name" maxlength="100" />
          </el-form-item>
          <el-form-item label="所属行业">
            <el-input v-model.trim="createForm.industry" maxlength="60" />
          </el-form-item>
          <el-form-item label="联系人">
            <el-input v-model.trim="createForm.contactName" maxlength="40" />
          </el-form-item>
          <el-form-item label="联系电话" prop="contactPhone">
            <el-input v-model.trim="createForm.contactPhone" maxlength="11" />
          </el-form-item>
          <el-form-item label="联系邮箱" prop="contactEmail">
            <el-input v-model.trim="createForm.contactEmail" maxlength="100" />
          </el-form-item>
        </div>
        <div class="section-title">套餐与首店</div>
        <div class="grid grid-2">
          <el-form-item label="订阅套餐" prop="planId">
            <el-select v-model="createForm.planId" style="width: 100%" placeholder="请选择套餐" @change="onCreatePlanChange">
              <el-option v-for="p in plans" :key="p.id" :label="`${p.name}（¥${money(p.priceMonthly)}/月 · ${p.maxStores} 店 ${p.maxUsers} 人）`" :value="p.id" :disabled="!p.isActive" />
            </el-select>
          </el-form-item>
          <el-form-item label="首店名称">
            <el-input v-model.trim="createForm.storeName" maxlength="100" placeholder="留空则使用默认门店名称" />
          </el-form-item>
          <el-form-item label="订阅月数">
            <el-input-number v-model="createForm.durationMonths" :min="1" :max="120" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="是否已收款">
            <el-switch v-model="createForm.paid" active-text="已线下收款" inactive-text="待收款" />
          </el-form-item>
          <el-form-item v-if="createForm.paid" label="收款渠道">
            <el-select v-model="createForm.paymentChannel" style="width: 100%">
              <el-option label="线下银行转账" value="offline_bank_transfer" />
              <el-option label="线下现金" value="offline_cash" />
              <el-option label="线下支付" value="offline_payment" />
            </el-select>
          </el-form-item>
        </div>
        <div class="section-title">租户管理员</div>
        <div class="grid grid-2">
          <el-form-item label="管理员用户名" prop="adminUsername">
            <el-input v-model.trim="createForm.adminUsername" maxlength="30" placeholder="3-30 位字母、数字或下划线" />
          </el-form-item>
          <el-form-item label="管理员姓名" prop="adminName">
            <el-input v-model.trim="createForm.adminName" maxlength="60" />
          </el-form-item>
          <el-form-item label="初始密码" prop="adminPassword">
            <el-input v-model="createForm.adminPassword" type="password" show-password maxlength="32" placeholder="留空则自动生成随机初始密码" />
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="300" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">创建租户</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detail ? `租户详情 · ${detail.name}` : '租户详情'" size="720px">
      <div v-if="detail">
        <div class="flex" style="gap: 8px; margin-bottom: 12px; flex-wrap: wrap">
          <el-tag :type="statusOf(ACTIVE_STATUS, detail.effectiveStatus || detail.status)[1]" effect="light">
            {{ statusOf(ACTIVE_STATUS, detail.effectiveStatus || detail.status)[0] }}
          </el-tag>
          <el-tag type="primary" effect="plain">{{ detail.planName || '-' }}</el-tag>
          <el-tag v-if="detail.daysLeft !== null && detail.daysLeft !== undefined" :type="detail.daysLeft <= 7 ? 'danger' : 'info'" effect="plain">
            剩余 {{ detail.daysLeft }} 天
          </el-tag>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">租户编码</div><div class="v mono">{{ detail.code }}</div></div>
          <div class="desc-item"><div class="k">企业名称</div><div class="v">{{ detail.name }}</div></div>
          <div class="desc-item"><div class="k">所属行业</div><div class="v">{{ detail.industry || '-' }}</div></div>
          <div class="desc-item"><div class="k">联系人</div><div class="v">{{ detail.contactName || '-' }}</div></div>
          <div class="desc-item"><div class="k">联系电话</div><div class="v">{{ detail.contactPhone || '-' }}</div></div>
          <div class="desc-item"><div class="k">联系邮箱</div><div class="v">{{ detail.contactEmail || '-' }}</div></div>
          <div class="desc-item"><div class="k">套餐到期</div><div class="v">{{ dt(detail.planExpiresAt) }}</div></div>
          <div class="desc-item"><div class="k">试用到期</div><div class="v">{{ dt(detail.trialEndsAt) }}</div></div>
          <div class="desc-item"><div class="k">门店用量</div><div class="v">{{ detail.usage?.stores ?? 0 }} / {{ detail.usage?.maxStores ?? '-' }}</div></div>
          <div class="desc-item"><div class="k">员工用量</div><div class="v">{{ detail.usage?.users ?? 0 }} / {{ detail.usage?.maxUsers ?? '-' }}</div></div>
          <div class="desc-item"><div class="k">开通时间</div><div class="v">{{ dt(detail.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">备注</div><div class="v">{{ detail.remark || '-' }}</div></div>
        </div>
        <div v-if="detail.features?.length" class="mt12">
          <div class="section-title">套餐功能</div>
          <div class="flex" style="gap: 6px; flex-wrap: wrap">
            <el-tag v-for="f in detail.features" :key="f" size="small" effect="plain" type="primary">{{ f }}</el-tag>
          </div>
        </div>
        <div class="flex mt16" style="gap: 8px; flex-wrap: wrap">
          <el-button type="primary" :icon="Wallet" @click="openRenew(detail)">续费 / 变更套餐</el-button>
          <el-button :icon="Switch" @click="openStatus(detail)">变更状态</el-button>
          <el-button :icon="Edit" @click="openEdit(detail)">编辑信息</el-button>
        </div>

        <div class="section-title mt16">订阅记录</div>
        <el-table v-loading="subLoading" :data="subscriptions" empty-text="暂无订阅记录" style="width: 100%">
          <el-table-column prop="planName" label="套餐" min-width="100" />
          <el-table-column label="订阅周期" min-width="200">
            <template #default="{ row }">{{ d(row.startAt) }} ~ {{ d(row.endAt) }}</template>
          </el-table-column>
          <el-table-column label="金额" width="100" align="right">
            <template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template>
          </el-table-column>
          <el-table-column label="支付" width="110" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="statusOf(PAYMENT_STATUS, row.paymentStatus)[1]">{{ statusOf(PAYMENT_STATUS, row.paymentStatus)[0] }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="82" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '生效中' : row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" width="150">
            <template #default="{ row }">{{ dt(row.createdAt) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </el-drawer>

    <el-dialog v-model="editVisible" title="编辑租户信息" width="640px" :close-on-click-modal="false" append-to-body>
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="96px">
        <div class="grid grid-2">
          <el-form-item label="企业名称" prop="name">
            <el-input v-model.trim="editForm.name" maxlength="100" />
          </el-form-item>
          <el-form-item label="所属行业">
            <el-input v-model.trim="editForm.industry" maxlength="60" />
          </el-form-item>
          <el-form-item label="联系人">
            <el-input v-model.trim="editForm.contactName" maxlength="40" />
          </el-form-item>
          <el-form-item label="联系电话" prop="contactPhone">
            <el-input v-model.trim="editForm.contactPhone" maxlength="11" />
          </el-form-item>
        </div>
        <el-form-item label="联系邮箱" prop="contactEmail">
          <el-input v-model.trim="editForm.contactEmail" maxlength="100" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editForm.remark" type="textarea" :rows="2" maxlength="300" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="statusVisible" :title="`变更租户状态 · ${statusTarget?.name || ''}`" width="480px" :close-on-click-modal="false" append-to-body>
      <el-form label-width="84px">
        <el-form-item label="目标状态">
          <el-select v-model="statusForm.status" style="width: 100%">
            <el-option label="正常服务（active）" value="active" />
            <el-option label="试用中（trial）" value="trial" />
            <el-option label="已暂停（suspended，禁止登录）" value="suspended" />
            <el-option label="已到期（expired）" value="expired" />
          </el-select>
        </el-form-item>
        <el-form-item label="变更说明">
          <el-input v-model="statusForm.remark" type="textarea" :rows="2" maxlength="200" placeholder="如：客户申请暂停服务 / 已完成续费恢复" />
        </el-form-item>
        <div class="tip-box">暂停（suspended）后该租户下所有非平台账号将无法登录；恢复正常服务后立即生效。</div>
      </el-form>
      <template #footer>
        <el-button @click="statusVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitStatus">确认变更</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="renewVisible" :title="`租户续费 / 变更套餐 · ${renewTarget?.name || ''}`" width="600px" :close-on-click-modal="false" append-to-body>
      <el-form label-width="96px">
        <el-form-item label="当前套餐">
          <span>{{ renewTarget?.planName || '-' }}，{{ renewTarget?.planExpiresAt ? '到期时间 ' + d(renewTarget.planExpiresAt) : '暂无到期时间' }}</span>
        </el-form-item>
        <el-form-item label="续费套餐" required>
          <el-select v-model="renewForm.planId" style="width: 100%" @change="calcRenewAmount">
            <el-option v-for="p in plans" :key="p.id" :label="`${p.name}（¥${money(p.priceMonthly)}/月 · ¥${money(p.priceYearly)}/年）`" :value="p.id" :disabled="!p.isActive" />
          </el-select>
        </el-form-item>
        <el-form-item label="续费月数" required>
          <el-input-number v-model="renewForm.months" :min="1" :max="120" controls-position="right" style="width: 100%" @change="calcRenewAmount" />
        </el-form-item>
        <el-form-item label="应收金额">
          <el-input-number v-model="renewForm.amount" :min="0" :precision="2" :step="100" controls-position="right" style="width: 100%" />
          <div class="muted" style="font-size: 12px; margin-top: 4px">默认按套餐月付价 × 月数计算，可手动调整（如折扣、赠送月数）</div>
        </el-form-item>
        <el-form-item label="收款状态">
          <el-radio-group v-model="renewForm.paymentStatus">
            <el-radio value="offline_paid">已线下收款</el-radio>
            <el-radio value="pending">待收款</el-radio>
            <el-radio value="waived">减免</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="renewForm.paymentStatus === 'offline_paid'" label="收款渠道">
          <el-select v-model="renewForm.paymentChannel" style="width: 100%">
            <el-option label="线下银行转账" value="offline_bank_transfer" />
            <el-option label="线下现金" value="offline_cash" />
            <el-option label="线下支付" value="offline_payment" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="renewForm.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
        <div class="tip-box">续费后有效期从「当前到期时间与当前时间的较晚者」顺延对应月数，并生成一条订阅记录。</div>
      </el-form>
      <template #footer>
        <el-button @click="renewVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitRenew">确认续费</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Plus, Refresh, RefreshLeft, Search, Switch, Wallet } from '@element-plus/icons-vue'
import { platformApi } from '@/api'
import { ACTIVE_STATUS, d, dt, money, PAYMENT_STATUS, statusOf } from '@/utils/format'

const loading = ref(false)
const saving = ref(false)
const subLoading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const plans = ref<any[]>([])
const query = reactive<any>({ keyword: '', status: '', page: 1, pageSize: 10 })

function pct(a: any, b: any) {
  const n = Number(a || 0)
  const m = Number(b || 0)
  return m ? Math.min(100, Math.round((n / m) * 100)) : 0
}

async function loadPlans() {
  plans.value = (await platformApi.plans()) || []
}
async function load() {
  loading.value = true
  try {
    const res: any = await platformApi.tenants({ keyword: query.keyword || undefined, status: query.status || undefined, page: query.page, pageSize: query.pageSize })
    list.value = res?.items || []
    total.value = res?.total || 0
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', status: '', page: 1 })
  load()
}

const createVisible = ref(false)
const createFormRef = ref()
const createForm = reactive<any>({
  code: '', name: '', industry: '', contactName: '', contactPhone: '', contactEmail: '',
  planId: null, adminUsername: '', adminName: '', adminPassword: '', storeName: '',
  durationMonths: 12, paid: true, paymentChannel: 'offline_bank_transfer', remark: ''
})
const createRules = {
  code: [
    { required: true, message: '请输入租户编码', trigger: 'blur' },
    { pattern: /^[a-z0-9_]{2,30}$/, message: '租户编码只能包含 2-30 位小写字母、数字、下划线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入企业名称', trigger: 'blur' }],
  contactPhone: [{ pattern: /^$|^1[3-9]\d{9}$/, message: '联系电话格式不正确', trigger: 'blur' }],
  contactEmail: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  planId: [{ required: true, message: '请选择订阅套餐', trigger: 'change' }],
  adminUsername: [
    { required: true, message: '请输入管理员用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,30}$/, message: '用户名需为 3-30 位字母、数字或下划线', trigger: 'blur' }
  ],
  adminName: [{ required: true, message: '请输入管理员姓名', trigger: 'blur' }],
  adminPassword: [{ min: 8, max: 32, message: '密码长度需为 8-32 位', trigger: 'blur' }]
}
function openCreate() {
  Object.assign(createForm, {
    code: '', name: '', industry: '', contactName: '', contactPhone: '', contactEmail: '',
    planId: null, adminUsername: '', adminName: '', adminPassword: '', storeName: '',
    durationMonths: 12, paid: true, paymentChannel: 'offline_bank_transfer', remark: ''
  })
  createVisible.value = true
}
function onCreatePlanChange(id: number) {
  const p = plans.value.find((x) => x.id === id)
  if (p && createForm.durationMonths < p.trialDays && p.trialDays > 0 && p.priceMonthly === 0) {
    // 免费套餐无需额外处理
  }
}
async function submitCreate() {
  await createFormRef.value.validate()
  saving.value = true
  try {
    const payload = {
      code: createForm.code,
      name: createForm.name,
      industry: createForm.industry || null,
      contactName: createForm.contactName || null,
      contactPhone: createForm.contactPhone || null,
      contactEmail: createForm.contactEmail || null,
      planId: createForm.planId,
      adminUsername: createForm.adminUsername,
      adminName: createForm.adminName,
      adminPassword: createForm.adminPassword || null,
      storeName: createForm.storeName || null,
      durationMonths: createForm.durationMonths,
      paid: createForm.paid,
      paymentChannel: createForm.paid ? createForm.paymentChannel : null,
      remark: createForm.remark || null
    }
    const res: any = await platformApi.createTenant(payload)
    createVisible.value = false
    load()
    const pwd = res?.initialPassword
    await ElMessageBox.alert(
      `租户「${createForm.name}」已创建。\n管理员用户名：${res?.adminUsername || createForm.adminUsername}\n初始密码：${pwd || '（已按您设置的密码创建）'}\n初始门店 ID：${res?.storeId ?? '-'}\n\n初始密码仅展示一次，请妥善转交租户管理员。`,
      '租户创建成功',
      { confirmButtonText: '我已保存', type: 'success', customClass: 'pre-wrap-box' }
    )
  } finally {
    saving.value = false
  }
}

const detailVisible = ref(false)
const detail = ref<any>(null)
const subscriptions = ref<any[]>([])
async function openDetail(row: any) {
  detail.value = row
  detailVisible.value = true
  await refreshDetail(row.id)
}
async function refreshDetail(id: number) {
  subLoading.value = true
  try {
    const [info, subs]: any[] = await Promise.all([platformApi.tenant(id), platformApi.subscriptions(id)])
    detail.value = info
    subscriptions.value = subs || []
  } finally {
    subLoading.value = false
  }
}

const editVisible = ref(false)
const editFormRef = ref()
const editForm = reactive<any>({ id: null, name: '', industry: '', contactName: '', contactPhone: '', contactEmail: '', remark: '' })
const editRules = {
  name: [{ required: true, message: '请输入企业名称', trigger: 'blur' }],
  contactPhone: [{ pattern: /^$|^1[3-9]\d{9}$/, message: '联系电话格式不正确', trigger: 'blur' }],
  contactEmail: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}
function openEdit(row: any) {
  Object.assign(editForm, {
    id: row.id, name: row.name, industry: row.industry || '', contactName: row.contactName || '',
    contactPhone: row.contactPhone || '', contactEmail: row.contactEmail || '', remark: row.remark || ''
  })
  editVisible.value = true
}
async function submitEdit() {
  await editFormRef.value.validate()
  saving.value = true
  try {
    const updated: any = await platformApi.updateTenant(editForm.id, {
      name: editForm.name, industry: editForm.industry || null, contactName: editForm.contactName || null,
      contactPhone: editForm.contactPhone || null, contactEmail: editForm.contactEmail || null, remark: editForm.remark || null
    })
    ElMessage.success('租户信息已更新')
    editVisible.value = false
    await load()
    if (detailVisible.value && detail.value?.id === editForm.id) detail.value = updated
  } finally {
    saving.value = false
  }
}

const statusVisible = ref(false)
const statusTarget = ref<any>(null)
const statusForm = reactive<any>({ status: 'active', remark: '' })
function openStatus(row: any) {
  statusTarget.value = row
  statusForm.status = row.status || 'active'
  statusForm.remark = ''
  statusVisible.value = true
}
async function submitStatus() {
  saving.value = true
  try {
    const updated: any = await platformApi.changeTenantStatus(statusTarget.value.id, { status: statusForm.status, remark: statusForm.remark || null })
    ElMessage.success('租户状态已变更')
    statusVisible.value = false
    await load()
    if (detailVisible.value && detail.value?.id === updated.id) {
      detail.value = updated
      refreshDetail(updated.id)
    }
  } finally {
    saving.value = false
  }
}

const renewVisible = ref(false)
const renewTarget = ref<any>(null)
const renewForm = reactive<any>({ planId: null, months: 12, amount: 0, paymentStatus: 'offline_paid', paymentChannel: 'offline_bank_transfer', remark: '' })
function calcRenewAmount() {
  const p = plans.value.find((x) => x.id === renewForm.planId)
  if (!p) return
  const months = Number(renewForm.months || 0)
  renewForm.amount = Number((Number(p.priceMonthly || 0) * months).toFixed(2))
}
function openRenew(row: any) {
  renewTarget.value = row
  Object.assign(renewForm, {
    planId: row.planId || plans.value.find((p) => p.isActive)?.id || null,
    months: 12, amount: 0, paymentStatus: 'offline_paid', paymentChannel: 'offline_bank_transfer', remark: ''
  })
  calcRenewAmount()
  renewVisible.value = true
}
async function submitRenew() {
  if (!renewForm.planId) {
    ElMessage.warning('请选择续费套餐')
    return
  }
  saving.value = true
  try {
    const updated: any = await platformApi.renewTenant(renewTarget.value.id, {
      planId: renewForm.planId,
      months: renewForm.months,
      amount: renewForm.amount,
      paymentStatus: renewForm.paymentStatus,
      paymentChannel: renewForm.paymentStatus === 'offline_paid' ? renewForm.paymentChannel : null,
      remark: renewForm.remark || null
    })
    ElMessage.success('续费成功，订阅记录已生成')
    renewVisible.value = false
    await load()
    if (detailVisible.value && detail.value?.id === updated.id) {
      detail.value = updated
      refreshDetail(updated.id)
    }
  } finally {
    saving.value = false
  }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定删除租户「${row.name}」吗？删除后该租户将被软删除且其全部账号被禁用，操作不可恢复。`,
      '删除租户',
      { type: 'warning', confirmButtonClass: 'el-button--danger', confirmButtonText: '确认删除' }
    )
  } catch {
    return
  }
  await platformApi.deleteTenant(row.id)
  ElMessage.success('租户已删除')
  if (detailVisible.value && detail.value?.id === row.id) detailVisible.value = false
  load()
}

onMounted(async () => {
  await loadPlans()
  await load()
})
</script>

<style scoped>
.usage-line {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}
.usage-line b {
  min-width: 44px;
  font-weight: 600;
}
</style>
