<template>
  <div class="login-page">
    <div class="login-brand">
      <div class="login-logo">SP</div>
      <div>
        <h1>StorePilot 店航</h1>
        <p>智能门店经营管理平台 · 移动工作台</p>
      </div>
    </div>

    <div class="login-card">
      <h2>欢迎回来</h2>
      <p class="lead">登录后即可查看经营看板、查询库存、盘点与移动审批</p>

      <div v-if="error" class="error-box">
        <span>⚠️</span>
        <span>{{ error }}</span>
      </div>

      <div class="field">
        <label class="field-label">账号</label>
        <input
          v-model.trim="form.username"
          class="input"
          placeholder="用户名 / 账号"
          autocomplete="username"
          autocapitalize="off"
          spellcheck="false"
          @keyup.enter="focusPassword"
        />
      </div>
      <div class="field">
        <label class="field-label">密码</label>
        <input
          ref="pwdRef"
          v-model="form.password"
          class="input"
          type="password"
          placeholder="登录密码"
          autocomplete="current-password"
          @keyup.enter="submit"
        />
      </div>
      <button class="btn btn-primary btn-lg btn-block" :disabled="loading" @click="submit">
        {{ loading ? '登录中…' : '登 录' }}
      </button>

      <template v-if="showDemo">
        <div class="demo-title">本地演示账号（首次登录后请修改密码）</div>
        <div class="demo-grid">
          <button v-for="a in demos" :key="a.username" class="demo-btn" @click="fill(a)">{{ a.label }}</button>
        </div>
      </template>
      <div class="notice-box info" style="margin-top: 14px">
        <span>ℹ️</span>
        <span>首次登录后建议在「我的 → 修改密码」中更换初始密码；平台管理员请使用 PC 管理端登录。</span>
      </div>
    </div>

    <div style="text-align: center; color: #94a3b8; font-size: 12px; margin-top: 18px">StorePilot 店航 · 移动端 v1.0.0</div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { errMsg, toast } from '@/utils/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const form = reactive({ username: '', password: '' })
const loading = ref(false)
const error = ref('')
const pwdRef = ref<HTMLInputElement>()

// 本地开发便捷填充：仅开发模式且由环境变量 VITE_DEMO_PASSWORD 提供演示密码时显示，
// 源码与前端构建产物中不包含任何真实密码（scripts/dev.sh 会从 .env.local 注入）。
const demoPassword = (import.meta.env.VITE_DEMO_PASSWORD as string | undefined) || ''
const showDemo = import.meta.env.DEV && demoPassword.length > 0

const demos = [
  { label: '店长（可审批/盘点）', username: 'demo_a_manager' },
  { label: '库管（盘点/审批）', username: 'demo_a_keeper' },
  { label: '收银员（只读查询）', username: 'demo_a_cashier1' },
  { label: '租户管理员（全权限）', username: 'demo_a_admin' }
]

function fill(a: { username: string }) {
  form.username = a.username
  form.password = demoPassword
  error.value = ''
}
function focusPassword() {
  pwdRef.value?.focus()
}

async function submit() {
  error.value = ''
  if (!form.username) {
    error.value = '请输入账号'
    return
  }
  if (!form.password) {
    error.value = '请输入密码'
    return
  }
  if (loading.value) return
  loading.value = true
  try {
    const u = await auth.login(form.username, form.password)
    toast(`欢迎回来，${u?.name || form.username}`, 'success')
    const redirect = typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/') ? route.query.redirect : '/dashboard'
    router.replace(redirect)
  } catch (e: any) {
    error.value = errMsg(e, '登录失败，请检查账号或密码')
  } finally {
    loading.value = false
  }
}
</script>
