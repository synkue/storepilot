<template>
  <div class="page-scroll with-tab">
    <div class="card" style="padding: 18px 16px">
      <div class="me-head">
        <div class="me-avatar">{{ (auth.user?.name || auth.user?.username || 'U').slice(0, 1).toUpperCase() }}</div>
        <div class="grow">
          <div class="row" style="gap: 8px; flex-wrap: wrap">
            <span style="font-size: 18px; font-weight: 700">{{ auth.user?.name || auth.user?.username }}</span>
            <span class="tag tag-indigo">{{ auth.user?.username }}</span>
          </div>
          <div class="small muted" style="margin-top: 4px">
            角色：{{ roleNames || '-' }}
          </div>
          <div class="small faint" style="margin-top: 2px">
            数据范围：{{ SCOPE_LABEL[auth.user?.dataScope || ''] || '-' }} · 授权门店 {{ auth.stores.length }} 家
          </div>
        </div>
      </div>
      <div v-if="auth.user?.mustChangePassword" class="notice-box" style="margin-top: 12px">
        <span>⚠️</span>
        <span>您的账号正在使用初始密码，请尽快点击下方「修改密码」更换为个人密码。</span>
      </div>
    </div>

    <div class="section-title"><span>当前租户</span></div>
    <div v-if="tenant" class="card">
      <div class="row-between">
        <div class="grow">
          <div class="bold" style="font-size: 16px">{{ tenant.name }}</div>
          <div class="small faint mono">{{ tenant.code }} · {{ tenant.industry || '零售' }}</div>
        </div>
        <span class="tag" :class="tagClass(statusOf(ACTIVE_STATUS, tenant.effectiveStatus || tenant.status)[1])">
          {{ statusOf(ACTIVE_STATUS, tenant.effectiveStatus || tenant.status)[0] }}
        </span>
      </div>
      <div class="doc-meta" style="grid-template-columns: 1fr 1fr; margin-top: 12px">
        <div><span class="k">当前套餐</span>{{ tenant.planName || '-' }}</div>
        <div><span class="k">到期时间</span>{{ tenant.planExpiresAt ? d(tenant.planExpiresAt) : tenant.trialEndsAt ? '试用至 ' + d(tenant.trialEndsAt) : '-' }}</div>
        <div><span class="k">门店用量</span>{{ tenant.usage?.stores ?? 0 }} / {{ tenant.usage?.maxStores ?? '-' }} 家</div>
        <div><span class="k">员工用量</span>{{ tenant.usage?.users ?? 0 }} / {{ tenant.usage?.maxUsers ?? '-' }} 人</div>
      </div>
      <div v-if="tenant.daysLeft !== null && tenant.daysLeft !== undefined && tenant.daysLeft <= 7" class="notice-box" style="margin-top: 10px">
        <span>⏰</span>
        <span>当前套餐剩余 {{ tenant.daysLeft }} 天，请联系租户管理员及时续费，避免到期后影响使用。</span>
      </div>
    </div>
    <div v-else class="card">
      <div class="row-between">
        <span class="muted small">加载租户信息失败</span>
        <button class="btn btn-sm btn-soft" @click="loadTenant">重试</button>
      </div>
    </div>

    <div class="section-title">
      <span>我的门店</span>
      <span class="more">点击切换</span>
    </div>
    <div class="list-card">
      <button v-for="s in auth.stores" :key="s.id" class="list-item" style="width: 100%; text-align: left" @click="switchStore(s)">
        <div class="avatar">{{ (s.name || '店').slice(0, 1) }}</div>
        <div class="grow">
          <div class="item-title">{{ s.name }}</div>
          <div class="item-sub">{{ s.code }}<span v-if="s.address"> · {{ s.address }}</span></div>
        </div>
        <span v-if="s.id === auth.storeId" class="tag tag-indigo">当前门店</span>
        <span v-else class="chevron">›</span>
      </button>
      <div v-if="!auth.stores.length" class="empty" style="padding: 24px">
        <div class="empty-title">暂无授权门店</div>
        <div class="empty-desc">请联系租户管理员为您的账号授权门店</div>
      </div>
    </div>

    <div class="section-title"><span>账号与安全</span></div>
    <div class="list-card">
      <button class="setting-row" @click="openPwd">
        <span class="icon">🔑</span>
        <span class="grow">修改密码</span>
        <span class="chevron">›</span>
      </button>
      <button class="setting-row" @click="logout">
        <span class="icon" style="background: var(--danger-soft); color: var(--danger)">⏻</span>
        <span class="grow red">退出登录</span>
        <span class="chevron">›</span>
      </button>
    </div>

    <div class="notice-box info" style="margin-top: 16px">
      <span>ℹ️</span>
      <span>移动端提供经营看板、库存查询与扫码、盘点录入与审批、单据审批；商品建档、采购下单、收银与报表分析请使用 PC 管理端。</span>
    </div>
    <div style="text-align: center; color: var(--text-3); font-size: 12px; margin-top: 16px">StorePilot 店航 · 移动端 v1.0.0</div>

    <Sheet v-model="pwdVisible" title="修改密码">
      <div class="field">
        <label class="field-label">当前密码</label>
        <input v-model="pwdForm.oldPassword" class="input" type="password" autocomplete="current-password" placeholder="请输入当前密码" />
      </div>
      <div class="field">
        <label class="field-label">新密码</label>
        <input v-model="pwdForm.newPassword" class="input" type="password" autocomplete="new-password" placeholder="8-32 位，建议包含字母与数字" />
      </div>
      <div class="field">
        <label class="field-label">确认新密码</label>
        <input v-model="pwdForm.confirm" class="input" type="password" autocomplete="new-password" placeholder="请再次输入新密码" />
      </div>
      <div v-if="pwdError" class="error-box">
        <span>⚠️</span>
        <span>{{ pwdError }}</span>
      </div>
      <div class="notice-box info">
        <span>ℹ️</span>
        <span>修改成功后需要使用新密码重新登录。</span>
      </div>
      <template #footer>
        <button class="btn" @click="pwdVisible = false">取消</button>
        <button class="btn btn-primary" :disabled="pwdSaving" @click="savePwd">{{ pwdSaving ? '提交中…' : '确认修改' }}</button>
      </template>
    </Sheet>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import Sheet from '@/components/Sheet.vue'
import { authApi, tenantApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { ACTIVE_STATUS, d, statusOf, tagClass } from '@/utils/format'
import { confirmAction, errMsg, toast } from '@/utils/ui'

const router = useRouter()
const auth = useAuthStore()

const SCOPE_LABEL: Record<string, string> = { all: '全部门店', assigned: '授权门店', self: '仅本人' }
const roleNames = computed(() => {
  const r: any = auth.user?.roleNames
  if (!r) return '-'
  return Array.isArray(r) ? r.join(' / ') : String(r)
})

const tenant = ref<any>(null)
const pwdVisible = ref(false)
const pwdSaving = ref(false)
const pwdError = ref('')
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })

async function loadTenant() {
  try {
    tenant.value = await tenantApi.info()
  } catch {
    tenant.value = null
  }
}

async function switchStore(s: any) {
  if (s.id === auth.storeId) return
  auth.setStore(s.id)
  toast(`已切换至 ${s.name}`, 'success')
}

function openPwd() {
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdForm.confirm = ''
  pwdError.value = ''
  pwdVisible.value = true
}

async function savePwd() {
  pwdError.value = ''
  if (!pwdForm.oldPassword) {
    pwdError.value = '请输入当前密码'
    return
  }
  if (!pwdForm.newPassword || pwdForm.newPassword.length < 8 || pwdForm.newPassword.length > 32) {
    pwdError.value = '新密码长度需为 8-32 位'
    return
  }
  if (pwdForm.newPassword !== pwdForm.confirm) {
    pwdError.value = '两次输入的新密码不一致'
    return
  }
  if (pwdForm.newPassword === pwdForm.oldPassword) {
    pwdError.value = '新密码不能与当前密码相同'
    return
  }
  if (pwdSaving.value) return
  pwdSaving.value = true
  try {
    await authApi.changePassword(pwdForm.oldPassword, pwdForm.newPassword)
    pwdVisible.value = false
    toast('密码修改成功，请使用新密码重新登录', 'success', 2600)
    auth.reset()
    router.replace('/login')
  } catch (e: any) {
    pwdError.value = errMsg(e, '密码修改失败，请检查当前密码是否正确')
  } finally {
    pwdSaving.value = false
  }
}

async function logout() {
  const ok = await confirmAction({ title: '退出登录', message: '确定退出当前账号吗？', confirmText: '退出登录', danger: true })
  if (!ok) return
  try {
    await authApi.logout()
  } catch {
    /* 忽略登出接口异常，本地会话仍清除 */
  }
  auth.reset()
  router.replace('/login')
  toast('已退出登录')
}

onMounted(loadTenant)
</script>
