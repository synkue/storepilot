<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>租户设置</h2>
        <p>查看当前租户套餐、用量与到期时间，维护企业基本信息与业务参数；套餐续费请联系平台运营</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div v-loading="loading">
      <div v-if="info" class="grid grid-4">
        <div class="kpi indigo">
          <div class="kpi-label">当前套餐</div>
          <div class="kpi-value" style="font-size: 22px">{{ info.planName || '-' }}</div>
          <div class="kpi-sub">
            {{ info.planExpiresAt ? '套餐到期：' + d(info.planExpiresAt) : info.trialEndsAt ? '试用到期：' + d(info.trialEndsAt) : '长期有效' }}
            <span v-if="info.daysLeft !== null && info.daysLeft !== undefined" :class="info.daysLeft <= 7 ? 'red' : ''">（剩余 {{ info.daysLeft }} 天）</span>
          </div>
        </div>
        <div class="kpi green">
          <div class="kpi-label">门店用量</div>
          <div class="kpi-value">{{ info.usage?.stores ?? 0 }}<small> / {{ info.usage?.maxStores ?? '-' }} 家</small></div>
          <el-progress :percentage="pct(info.usage?.stores, info.usage?.maxStores)" :stroke-width="6" :show-text="false" style="margin-top: 8px" />
        </div>
        <div class="kpi cyan">
          <div class="kpi-label">员工用量</div>
          <div class="kpi-value">{{ info.usage?.users ?? 0 }}<small> / {{ info.usage?.maxUsers ?? '-' }} 人</small></div>
          <el-progress :percentage="pct(info.usage?.users, info.usage?.maxUsers)" :stroke-width="6" :show-text="false" style="margin-top: 8px" />
        </div>
        <div class="kpi orange">
          <div class="kpi-label">租户状态</div>
          <div class="kpi-value" style="font-size: 22px">
            <el-tag :type="statusType(info.effectiveStatus || info.status)" size="large" effect="light">
              {{ statusLabel(info.effectiveStatus || info.status) }}
            </el-tag>
          </div>
          <div class="kpi-sub">租户编码：{{ info.code }} · 开通于 {{ d(info.createdAt) }}</div>
        </div>
      </div>

      <div v-if="info?.features?.length" class="sp-card mt16" style="padding: 14px 18px">
        <div class="flex" style="gap: 8px; flex-wrap: wrap; align-items: center">
          <span class="muted" style="font-size: 13px">套餐包含功能：</span>
          <el-tag v-for="f in info.features" :key="f" size="small" effect="plain" type="primary">{{ f }}</el-tag>
        </div>
      </div>

      <div class="grid grid-2 mt16" style="align-items: start">
        <div class="sp-card">
          <div class="card-title">企业基本信息</div>
          <el-form ref="infoFormRef" :model="infoForm" :rules="infoRules" label-width="96px">
            <el-form-item label="企业名称" prop="name">
              <el-input v-model.trim="infoForm.name" maxlength="100" />
            </el-form-item>
            <el-form-item label="所属行业">
              <el-input v-model.trim="infoForm.industry" maxlength="60" placeholder="如 连锁零售 / 便利店 / 生鲜" />
            </el-form-item>
            <div class="grid grid-2">
              <el-form-item label="联系人">
                <el-input v-model.trim="infoForm.contactName" maxlength="40" />
              </el-form-item>
              <el-form-item label="联系电话" prop="contactPhone">
                <el-input v-model.trim="infoForm.contactPhone" maxlength="11" />
              </el-form-item>
            </div>
            <el-form-item label="联系邮箱" prop="contactEmail">
              <el-input v-model.trim="infoForm.contactEmail" maxlength="100" />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="infoForm.remark" type="textarea" :rows="2" maxlength="300" show-word-limit />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="savingInfo" :icon="Check" @click="saveInfo">保存基本信息</el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="sp-card">
          <div class="card-title">业务参数<span class="sub">按租户生效，保存后即时刷新缓存</span></div>
          <el-form label-width="128px">
            <el-form-item label="允许负库存">
              <el-switch v-model="settingsForm.allowNegative" active-text="允许" inactive-text="禁止" />
              <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px; width: 100%">
                默认禁止。开启后收银出库时库存不足仍可成交，库存允许为负，请谨慎使用。
              </div>
            </el-form-item>
            <div class="grid grid-2">
              <el-form-item label="AI 补货提前期">
                <el-input-number v-model="settingsForm.ai_lead_days" :min="0" :max="60" controls-position="right" style="width: 100%" />
              </el-form-item>
              <el-form-item label="AI 复核周期">
                <el-input-number v-model="settingsForm.ai_review_days" :min="0" :max="30" controls-position="right" style="width: 100%" />
              </el-form-item>
              <el-form-item label="AI 安全库存天数">
                <el-input-number v-model="settingsForm.ai_safety_days" :min="0" :max="60" controls-position="right" style="width: 100%" />
              </el-form-item>
              <el-form-item label="AI 季节系数">
                <el-input-number v-model="settingsForm.ai_season_factor" :min="0.1" :max="5" :step="0.1" :precision="2" controls-position="right" style="width: 100%" />
              </el-form-item>
              <el-form-item label="积分抵扣比例">
                <el-input-number v-model="settingsForm.points_redeem_rate" :min="1" :max="10000" controls-position="right" style="width: 100%" />
              </el-form-item>
              <el-form-item label="默认预警阈值">
                <el-input-number v-model="settingsForm.low_stock_default_min" :min="0" :max="100000" controls-position="right" style="width: 100%" />
              </el-form-item>
            </div>
            <div class="tip-box" style="margin-bottom: 14px">
              积分抵扣比例表示「多少积分抵扣 1 元」（默认 100 积分 = 1 元）；默认预警阈值用于未单独设置预警规则的商品；AI 补货参数用于建议订货量计算。
            </div>
            <el-form-item>
              <el-button type="primary" :loading="savingSettings" :icon="Check" @click="saveSettings">保存业务参数</el-button>
              <el-button @click="loadSettings">还原为已保存值</el-button>
            </el-form-item>
          </el-form>
        </div>
      </div>

      <div class="sp-card mt16">
        <div class="card-title">订阅与续费记录</div>
        <el-table :data="subscriptions" empty-text="暂无订阅记录" style="width: 100%">
          <el-table-column prop="planName" label="套餐" min-width="140" />
          <el-table-column label="订阅周期" min-width="260">
            <template #default="{ row }">{{ dt(row.startAt) }} ~ {{ dt(row.endAt) }}</template>
          </el-table-column>
          <el-table-column label="金额" width="120" align="right">
            <template #default="{ row }"><span class="money">¥{{ money(row.amount) }}</span></template>
          </el-table-column>
          <el-table-column label="支付状态" width="120" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="statusOf(PAYMENT_STATUS, row.paymentStatus)[1]">{{ statusOf(PAYMENT_STATUS, row.paymentStatus)[0] }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="支付渠道" width="120">
            <template #default="{ row }">{{ METHOD_LABEL[row.paymentChannel] || row.paymentChannel || '-' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '生效中' : row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
          <el-table-column label="创建时间" width="150">
            <template #default="{ row }">{{ dt(row.createdAt) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Check, Refresh } from '@element-plus/icons-vue'
import { tenantApi } from '@/api'
import { d, dt, money, METHOD_LABEL, PAYMENT_STATUS, statusOf } from '@/utils/format'

const loading = ref(false)
const savingInfo = ref(false)
const savingSettings = ref(false)
const info = ref<any>(null)
const subscriptions = ref<any[]>([])
const infoFormRef = ref()
const infoForm = reactive<any>({ name: '', industry: '', contactName: '', contactPhone: '', contactEmail: '', remark: '' })
const infoRules = {
  name: [{ required: true, message: '请输入企业名称', trigger: 'blur' }],
  contactPhone: [{ pattern: /^$|^1[3-9]\d{9}$/, message: '联系电话格式不正确', trigger: 'blur' }],
  contactEmail: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}
const settingsForm = reactive<any>({
  allowNegative: false,
  ai_lead_days: 7,
  ai_review_days: 3,
  ai_safety_days: 3,
  ai_season_factor: 1,
  points_redeem_rate: 100,
  low_stock_default_min: 5
})

function statusLabel(s: string) {
  return ({ active: '正常服务中', trial: '试用中', suspended: '已暂停', expired: '已到期' } as any)[s] || s || '-'
}
function statusType(s: string): any {
  return ({ active: 'success', trial: 'warning', suspended: 'danger', expired: 'info' } as any)[s] || 'info'
}
function pct(a: any, b: any) {
  const n = Number(a || 0)
  const m = Number(b || 0)
  if (!m) return 0
  return Math.min(100, Math.round((n / m) * 100))
}

function fillInfo() {
  const i = info.value
  if (!i) return
  Object.assign(infoForm, {
    name: i.name || '', industry: i.industry || '', contactName: i.contactName || '',
    contactPhone: i.contactPhone || '', contactEmail: i.contactEmail || '', remark: i.remark || ''
  })
}
async function loadInfo() {
  info.value = await tenantApi.info()
  fillInfo()
}
async function loadSettings() {
  const s: any = await tenantApi.settings()
  settingsForm.allowNegative = String(s?.allow_negative_stock) === 'true'
  settingsForm.ai_lead_days = Number(s?.ai_lead_days ?? 7)
  settingsForm.ai_review_days = Number(s?.ai_review_days ?? 3)
  settingsForm.ai_safety_days = Number(s?.ai_safety_days ?? 3)
  settingsForm.ai_season_factor = Number(s?.ai_season_factor ?? 1)
  settingsForm.points_redeem_rate = Number(s?.points_redeem_rate ?? 100)
  settingsForm.low_stock_default_min = Number(s?.low_stock_default_min ?? 5)
}
async function load() {
  loading.value = true
  try {
    const [, , subs]: any[] = await Promise.all([loadInfo(), loadSettings(), tenantApi.subscriptions()])
    subscriptions.value = subs || []
  } finally {
    loading.value = false
  }
}
async function saveInfo() {
  await infoFormRef.value.validate()
  savingInfo.value = true
  try {
    info.value = await tenantApi.updateInfo({
      name: infoForm.name, industry: infoForm.industry || null, contactName: infoForm.contactName || null,
      contactPhone: infoForm.contactPhone || null, contactEmail: infoForm.contactEmail || null, remark: infoForm.remark || null
    })
    fillInfo()
    ElMessage.success('企业信息已保存')
  } finally {
    savingInfo.value = false
  }
}
async function saveSettings() {
  savingSettings.value = true
  try {
    await tenantApi.updateSettings({
      allow_negative_stock: String(settingsForm.allowNegative),
      ai_lead_days: String(settingsForm.ai_lead_days),
      ai_review_days: String(settingsForm.ai_review_days),
      ai_safety_days: String(settingsForm.ai_safety_days),
      ai_season_factor: String(settingsForm.ai_season_factor),
      points_redeem_rate: String(settingsForm.points_redeem_rate),
      low_stock_default_min: String(settingsForm.low_stock_default_min)
    })
    ElMessage.success('业务参数已保存并生效')
    loadSettings()
  } finally {
    savingSettings.value = false
  }
}

onMounted(load)
</script>
