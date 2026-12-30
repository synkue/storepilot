<template>
  <div class="login-page">
    <div class="login-left">
      <div class="brand">
        <div class="logo">SP</div>
        <span>StorePilot 店航</span>
      </div>
      <div class="hero">
        <h1>智能门店<br />经营管理平台</h1>
        <p>从商品建档、采购入库、POS 收银到会员营销与经营分析，一套系统管理多门店、全链路零售业务。</p>
        <div class="features">
          <div class="feat">
            <el-icon><Shop /></el-icon>
            <div><b>多租户多门店</b><span>租户数据严格隔离，按门店授权与分级管控</span></div>
          </div>
          <div class="feat">
            <el-icon><Goods /></el-icon>
            <div><b>全链路进销存</b><span>采购、库存、收银、退款、盘点、调拨闭环</span></div>
          </div>
          <div class="feat">
            <el-icon><MagicStick /></el-icon>
            <div><b>AI 智能经营</b><span>智能补货、销量预测、自然语言问数</span></div>
          </div>
        </div>
      </div>
      <div class="copy">© 2026 StorePilot · 店航</div>
    </div>
    <div class="login-right">
      <div class="login-card">
        <h2>欢迎回来</h2>
        <p class="sub">登录您的 StorePilot 工作台</p>
        <el-alert v-if="errorMsg" :title="errorMsg" type="error" show-icon :closable="false" class="mb12" />
        <el-form ref="formRef" :model="form" :rules="rules" size="large" @keyup.enter="submit">
          <el-form-item prop="username">
            <el-input v-model.trim="form.username" placeholder="用户名 / 账号" :prefix-icon="User" autocomplete="username" clearable />
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="form.password" type="password" placeholder="登录密码" :prefix-icon="Lock" show-password autocomplete="current-password" />
          </el-form-item>
          <el-button type="primary" size="large" class="submit-btn" :loading="loading" @click="submit">登 录</el-button>
        </el-form>
        <div v-if="showDemo" class="demo-box">
          <div class="demo-title">本地演示账号（首次登录后请修改密码）</div>
          <div class="demo-list">
            <el-button size="small" plain @click="fill('demo_a_admin')">租户管理员 demo_a_admin</el-button>
            <el-button size="small" plain @click="fill('demo_a_manager')">店长 demo_a_manager</el-button>
            <el-button size="small" plain @click="fill('demo_a_cashier1')">收银员 demo_a_cashier1</el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock, Shop, Goods, MagicStick } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const formRef = ref()
const loading = ref(false)
const errorMsg = ref('')
const form = reactive({ username: '', password: '' })
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于 6 位', trigger: 'blur' }
  ]
}

// 本地开发便捷填充：仅开发模式且由环境变量 VITE_DEMO_PASSWORD 提供演示密码时显示，
// 源码与前端构建产物中不包含任何真实密码（scripts/dev.sh 会从 .env.local 注入）。
const demoPassword = (import.meta.env.VITE_DEMO_PASSWORD as string | undefined) || ''
const showDemo = import.meta.env.DEV && demoPassword.length > 0

function fill(u: string) {
  form.username = u
  form.password = demoPassword
  errorMsg.value = ''
}

async function submit() {
  if (loading.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  errorMsg.value = ''
  try {
    const user = await auth.login(form.username, form.password)
    ElMessage.success(`欢迎回来，${user.name || user.username}`)
    if (user.mustChangePassword) {
      ElMessage.warning('当前为初始密码，请尽快在右上角修改密码')
    }
    const redirect = route.query.redirect as string
    const fallback = user.platformAdmin ? '/platform' : '/dashboard'
    await router.replace(redirect && redirect !== '/' ? redirect : fallback)
  } catch (e: any) {
    errorMsg.value = e?.message || '登录失败，请检查账号或密码'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  background: #fff;
}
.login-left {
  flex: 1.15;
  background: radial-gradient(circle at 20% 20%, #312e81 0%, #0f172a 55%, #020617 100%);
  color: #fff;
  padding: 44px 56px;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}
.login-left::before {
  content: '';
  position: absolute;
  width: 520px;
  height: 520px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(99, 102, 241, 0.38), transparent 65%);
  top: -140px;
  right: -160px;
}
.login-left::after {
  content: '';
  position: absolute;
  width: 420px;
  height: 420px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(34, 211, 238, 0.22), transparent 65%);
  bottom: -140px;
  left: -100px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  font-weight: 700;
  font-size: 18px;
  letter-spacing: 0.5px;
  position: relative;
  z-index: 1;
}
.brand .logo {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: linear-gradient(135deg, #6366f1, #22d3ee);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 800;
  box-shadow: 0 8px 24px rgba(79, 70, 229, 0.45);
}
.hero {
  margin: auto 0;
  position: relative;
  z-index: 1;
  max-width: 520px;
}
.hero h1 {
  font-size: 44px;
  line-height: 1.2;
  margin: 0 0 18px;
  letter-spacing: 1px;
  font-weight: 800;
}
.hero p {
  color: #cbd5e1;
  font-size: 15px;
  line-height: 1.8;
  margin: 0 0 32px;
}
.features {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.feat {
  display: flex;
  gap: 14px;
  align-items: flex-start;
}
.feat .el-icon {
  width: 40px;
  height: 40px;
  border-radius: 11px;
  background: rgba(99, 102, 241, 0.22);
  border: 1px solid rgba(129, 140, 248, 0.35);
  font-size: 19px;
  flex-shrink: 0;
}
.feat b {
  display: block;
  font-size: 14.5px;
  margin-bottom: 2px;
}
.feat span {
  font-size: 12.5px;
  color: #94a3b8;
}
.copy {
  position: relative;
  z-index: 1;
  color: #64748b;
  font-size: 12px;
}
.login-right {
  flex: 0.85;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
  background: linear-gradient(180deg, #ffffff 0%, #f8fafc 100%);
}
.login-card {
  width: 100%;
  max-width: 400px;
}
.login-card h2 {
  font-size: 26px;
  margin: 0 0 6px;
  font-weight: 750;
}
.login-card .sub {
  color: #64748b;
  margin: 0 0 24px;
  font-size: 13.5px;
}
.submit-btn {
  width: 100%;
  margin-top: 6px;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 2px;
}
.demo-box {
  margin-top: 28px;
  border-top: 1px dashed #e2e8f0;
  padding-top: 16px;
}
.demo-title {
  font-size: 12px;
  color: #94a3b8;
  margin-bottom: 10px;
}
.demo-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.demo-list .el-button {
  margin-left: 0;
}
@media (max-width: 900px) {
  .login-left {
    display: none;
  }
}
</style>
