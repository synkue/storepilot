<template>
  <div class="app-shell">
    <aside class="sidebar" :class="{ collapsed }">
      <div class="sidebar-brand" @click="router.push(homePath)">
        <div class="logo">SP</div>
        <div v-show="!collapsed" class="brand-text">
          <div class="brand-name">StorePilot</div>
          <div class="brand-sub">店航 · 智能门店经营</div>
        </div>
      </div>
      <div class="sidebar-scroll">
        <template v-for="group in visibleMenus" :key="group.group">
          <div class="menu-group-title">{{ collapsed ? '·' : group.group }}</div>
          <el-menu class="side-menu" :default-active="activeMenu" :collapse="collapsed" :collapse-transition="false" @select="onSelect">
            <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path">
              <el-icon><component :is="item.icon" /></el-icon>
              <template #title>{{ item.title }}</template>
            </el-menu-item>
          </el-menu>
        </template>
      </div>
      <div v-show="!collapsed" class="sidebar-footer">
        <template v-if="auth.isPlatformAdmin">平台运营控制台 · v1.0.0</template>
        <template v-else>{{ auth.user?.tenantName || '租户工作台' }} · v1.0.0</template>
      </div>
    </aside>

    <div class="main-area">
      <header class="topbar">
        <div class="collapse-btn" @click="collapsed = !collapsed">
          <el-icon><Expand v-if="collapsed" /><Fold v-else /></el-icon>
        </div>
        <div class="crumb">
          <span>{{ route.meta.group || 'StorePilot' }}</span>
          <span>/</span>
          <b>{{ route.meta.title }}</b>
        </div>
        <div class="topbar-right">
          <el-tag v-if="auth.isPlatformAdmin" type="danger" effect="light" round>平台管理员</el-tag>
          <template v-else>
            <el-tag type="primary" effect="plain" round>{{ auth.user?.tenantName }}</el-tag>
            <el-select
              v-if="auth.stores.length > 1"
              :model-value="auth.storeId"
              placeholder="全部门店"
              style="width: 190px"
              @change="onStoreChange"
            >
              <el-option v-if="canAllStores" :value="null" label="全部门店" />
              <el-option v-for="s in auth.stores" :key="s.id" :value="s.id" :label="s.name" />
            </el-select>
            <el-tooltip v-else-if="auth.currentStore" content="当前门店" placement="bottom">
              <el-tag type="info" effect="plain" round>{{ auth.currentStore.name }}</el-tag>
            </el-tooltip>
          </template>
          <div v-if="!auth.isPlatformAdmin" class="icon-btn" @click="goMessages">
            <el-icon><Bell /></el-icon>
            <span v-if="unread > 0" class="badge">{{ unread > 99 ? '99+' : unread }}</span>
          </div>
          <el-dropdown trigger="click" @command="onCommand">
            <div class="user-chip">
              <div class="avatar">{{ initial }}</div>
              <div>
                <div class="uname">{{ auth.user?.name || auth.user?.username }}</div>
                <div class="urole">{{ auth.isPlatformAdmin ? '平台运营' : auth.user?.roleNames || '—' }}</div>
              </div>
              <el-icon style="color: #94a3b8"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="password" :icon="Key">修改密码</el-dropdown-item>
                <el-dropdown-item v-if="!auth.isPlatformAdmin" command="tenant" :icon="Setting">租户信息</el-dropdown-item>
                <el-dropdown-item divided command="logout" :icon="SwitchButton">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>
      <main class="page" :class="{ 'full-bleed': route.meta.fullBleed }">
        <router-view v-if="!route.meta.fullBleed" />
        <router-view v-else />
      </main>
    </div>

    <el-dialog v-model="pwdVisible" title="修改密码" width="460px" :close-on-click-modal="false">
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-width="92px">
        <el-form-item label="原密码" prop="oldPassword">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password autocomplete="off" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password autocomplete="off" placeholder="8-32 位，建议包含字母与数字" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirm">
          <el-input v-model="pwdForm.confirm" type="password" show-password autocomplete="off" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSaving" @click="submitPwd">确认修改</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Key, Setting, SwitchButton } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { tenantMenus, platformMenus } from './menu'
import { authApi, messageApi } from '@/api'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const collapsed = ref(localStorage.getItem('sp_sidebar') === '1')
const unread = ref(0)
let timer: number | undefined

const visibleMenus = computed(() => {
  const source = auth.isPlatformAdmin ? platformMenus : tenantMenus
  return source
    .map((g) => ({ group: g.group, items: g.items.filter((it) => (auth.isPlatformAdmin ? true : !it.perm || auth.hasPerm(it.perm))) }))
    .filter((g) => g.items.length > 0)
})

const activeMenu = computed(() => (route.meta.activeMenu as string) || route.path)
const homePath = computed(() => (auth.isPlatformAdmin ? '/platform' : '/dashboard'))
const initial = computed(() => (auth.user?.name || auth.user?.username || 'U').slice(0, 1).toUpperCase())
const canAllStores = computed(() => auth.user?.dataScope === 'all')
const storeId = computed(() => (route.query.storeId ? Number(route.query.storeId) : auth.storeId))

watch(collapsed, (v) => localStorage.setItem('sp_sidebar', v ? '1' : '0'))

function onSelect(path: string) {
  if (path !== route.path) router.push(path)
}

function onStoreChange(v: any) {
  auth.setStore(v === '' || v === null || v === undefined ? null : Number(v))
  // 触发当前页面重新加载数据
  const current = router.currentRoute.value
  router.replace({ path: current.path, query: { ...current.query, _t: Date.now() } })
}

function goMessages() {
  router.push('/system/messages')
}

async function refreshUnread() {
  if (auth.isPlatformAdmin || !auth.token) return
  try {
    const res: any = await messageApi.unreadCount()
    unread.value = res?.count || 0
  } catch {
    /* 静默失败，不打断页面 */
  }
}

onMounted(() => {
  refreshUnread()
  timer = window.setInterval(refreshUnread, 45000)
  window.addEventListener('sp:unread-changed', refreshUnread)
})
onBeforeUnmount(() => {
  if (timer) window.clearInterval(timer)
  window.removeEventListener('sp:unread-changed', refreshUnread)
})

const pwdVisible = ref(false)
const pwdSaving = ref(false)
const pwdFormRef = ref()
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 32, message: '密码长度需为 8-32 位', trigger: 'blur' }
  ],
  confirm: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_r: any, v: string, cb: any) => (v === pwdForm.newPassword ? cb() : cb(new Error('两次输入的密码不一致'))),
      trigger: 'blur'
    }
  ]
}

async function submitPwd() {
  await pwdFormRef.value.validate()
  pwdSaving.value = true
  try {
    const res: any = await authApi.changePassword(pwdForm.oldPassword, pwdForm.newPassword)
    if (res?.token) {
      auth.token = res.token
      auth.persist()
    }
    ElMessage.success('密码修改成功')
    pwdVisible.value = false
    Object.assign(pwdForm, { oldPassword: '', newPassword: '', confirm: '' })
  } finally {
    pwdSaving.value = false
  }
}

async function onCommand(cmd: string) {
  if (cmd === 'password') {
    Object.assign(pwdForm, { oldPassword: '', newPassword: '', confirm: '' })
    pwdVisible.value = true
  } else if (cmd === 'tenant') {
    router.push('/system/tenant')
  } else if (cmd === 'logout') {
    try {
      await ElMessageBox.confirm('确定退出当前账号吗？', '退出登录', { type: 'warning', confirmButtonText: '退出', cancelButtonText: '取消' })
    } catch {
      return
    }
    try {
      await authApi.logout()
    } catch {
      /* 忽略退出接口异常 */
    }
    auth.reset()
    router.replace('/login')
  }
}
</script>

<style scoped>
.page.full-bleed {
  padding: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
