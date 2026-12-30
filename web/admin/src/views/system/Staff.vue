<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>员工管理</h2>
        <p>维护员工账号、角色与门店授权；禁用员工或重置密码会使其旧会话立即失效</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新建员工</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="用户名 / 姓名 / 手机号" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.roleId" placeholder="全部角色" clearable style="width: 150px" @change="search">
          <el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" />
        </el-select>
        <el-select v-model="query.storeId" placeholder="全部门店" clearable style="width: 160px" @change="search">
          <el-option v-for="s in stores" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
          <el-option label="启用" value="active" />
          <el-option label="禁用" value="disabled" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无员工" style="width: 100%">
        <el-table-column label="员工" min-width="180">
          <template #default="{ row }">
            <div class="flex" style="gap: 8px">
              <b>{{ row.name }}</b>
              <el-tag v-if="row.mustChangePassword" size="small" type="warning" effect="plain">需改密</el-tag>
            </div>
            <div class="muted mono">{{ row.username }}</div>
          </template>
        </el-table-column>
        <el-table-column label="角色" min-width="190">
          <template #default="{ row }">
            <el-tag v-for="r in row.roles || []" :key="r.id" size="small" effect="light" style="margin: 2px 4px 2px 0">{{ r.name }}</el-tag>
            <span v-if="!(row.roles || []).length" class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="授权门店" min-width="180">
          <template #default="{ row }">
            <span>{{ (row.storeNames || []).join('、') || '-' }}</span>
            <el-tag v-if="row.defaultStoreId" size="small" type="info" effect="plain" style="margin-left: 6px">默认</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="联系方式" min-width="160">
          <template #default="{ row }">
            <div>{{ row.phone || '-' }}</div>
            <div class="muted" style="font-size: 12px">{{ row.email || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="最后登录" width="160">
          <template #default="{ row }">
            <div>{{ dt(row.lastLoginAt) }}</div>
            <div class="muted" style="font-size: 12px">{{ row.lastLoginIp || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'danger'">{{ row.status === 'active' ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openForm(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="resetPwd(row)">重置密码</el-button>
            <el-button link :type="row.status === 'active' ? 'warning' : 'success'" size="small" @click="toggleStatus(row)">
              {{ row.status === 'active' ? '禁用' : '启用' }}
            </el-button>
            <el-button link type="danger" size="small" @click="removeUser(row)">删除</el-button>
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

    <el-dialog v-model="formVisible" :title="form.id ? '编辑员工' : '新建员工'" width="680px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <div class="grid grid-2">
          <el-form-item label="用户名" prop="username">
            <el-input v-model.trim="form.username" :disabled="!!form.id" maxlength="30" placeholder="3-30 位字母、数字或下划线" />
          </el-form-item>
          <el-form-item label="姓名" prop="name">
            <el-input v-model.trim="form.name" maxlength="60" />
          </el-form-item>
          <el-form-item label="手机号" prop="phone">
            <el-input v-model.trim="form.phone" maxlength="11" />
          </el-form-item>
          <el-form-item label="邮箱" prop="email">
            <el-input v-model.trim="form.email" maxlength="100" />
          </el-form-item>
        </div>
        <el-form-item v-if="!form.id" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password maxlength="32" placeholder="8-32 位；留空则自动生成随机初始密码" />
          <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px">首次登录后系统会提示修改密码；初始密码仅创建成功时展示一次</div>
        </el-form-item>
        <el-form-item label="角色" prop="roleIds">
          <el-select v-model="form.roleIds" multiple placeholder="请选择角色" style="width: 100%">
            <el-option v-for="r in roles" :key="r.id" :label="`${r.name}（${SCOPE_LABEL[r.dataScope] || r.dataScope}）`" :value="r.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="授权门店" prop="storeIds">
          <el-select v-model="form.storeIds" multiple placeholder="请选择可访问的门店" style="width: 100%" @change="onStoresChange">
            <el-option v-for="s in stores" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="默认门店">
          <el-select v-model="form.defaultStoreId" clearable placeholder="登录后默认进入的门店" style="width: 100%">
            <el-option v-for="s in stores.filter((x) => form.storeIds.includes(x.id))" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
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
import { staffApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt } from '@/utils/format'

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('staff:manage'))
const stores = computed<any[]>(() => auth.stores || [])
const SCOPE_LABEL: Record<string, string> = { all: '全部数据', assigned: '授权门店', self: '仅本人' }

const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const roles = ref<any[]>([])
const query = reactive<any>({ keyword: '', status: '', roleId: null, storeId: null, page: 1, pageSize: 10 })

const formVisible = ref(false)
const formRef = ref()
const form = reactive<any>({ id: null, username: '', name: '', phone: '', email: '', password: '', roleIds: [], storeIds: [], defaultStoreId: null, remark: '' })
const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,30}$/, message: '用户名需为 3-30 位字母、数字或下划线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  phone: [{ pattern: /^$|^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  password: [{ min: 8, max: 32, message: '密码长度需为 8-32 位', trigger: 'blur' }],
  roleIds: [{ type: 'array', required: true, min: 1, message: '请至少选择一个角色', trigger: 'change' }],
  storeIds: [{ type: 'array', required: true, min: 1, message: '请至少授权一个门店', trigger: 'change' }]
}

async function load() {
  loading.value = true
  try {
    const res: any = await staffApi.users({
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      roleId: query.roleId || undefined,
      storeId: query.storeId || undefined,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = res?.items || []
    total.value = res?.total || 0
  } finally {
    loading.value = false
  }
}
async function loadRoles() {
  try {
    roles.value = (await staffApi.roles()) || []
  } catch {
    roles.value = []
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', status: '', roleId: null, storeId: null, page: 1 })
  load()
}

function openForm(row?: any) {
  if (row) {
    Object.assign(form, {
      id: row.id, username: row.username, name: row.name, phone: row.phone || '', email: row.email || '',
      password: '', roleIds: (row.roles || []).map((r: any) => r.id), storeIds: [...(row.storeIds || [])],
      defaultStoreId: row.defaultStoreId || null, remark: row.remark || ''
    })
  } else {
    Object.assign(form, { id: null, username: '', name: '', phone: '', email: '', password: '', roleIds: [], storeIds: [], defaultStoreId: null, remark: '' })
  }
  formVisible.value = true
}
function onStoresChange(ids: number[]) {
  if (form.defaultStoreId && !ids.includes(form.defaultStoreId)) form.defaultStoreId = ids.length ? ids[0] : null
  if (!form.defaultStoreId && ids.length) form.defaultStoreId = ids[0]
}
async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    if (form.id) {
      const payload = {
        name: form.name, phone: form.phone || null, email: form.email || null,
        roleIds: form.roleIds, storeIds: form.storeIds, defaultStoreId: form.defaultStoreId, remark: form.remark || null
      }
      await staffApi.updateUser(form.id, payload)
      ElMessage.success('员工信息已更新')
      formVisible.value = false
      load()
    } else {
      const payload = {
        username: form.username, name: form.name, phone: form.phone || null, email: form.email || null,
        password: form.password || null, roleIds: form.roleIds, storeIds: form.storeIds,
        defaultStoreId: form.defaultStoreId, remark: form.remark || null
      }
      const res: any = await staffApi.createUser(payload)
      formVisible.value = false
      showPassword(`员工「${form.name}」已创建，用户名：${form.username}`, res?.initialPassword)
      load()
    }
  } finally {
    saving.value = false
  }
}
function showPassword(title: string, pwd?: string) {
  if (!pwd) {
    ElMessage.success('操作成功')
    return
  }
  ElMessageBox.alert(`初始密码：${pwd}（仅展示一次，请妥善转交员工并提醒首次登录后修改）`, title, {
    confirmButtonText: '我已保存',
    type: 'success'
  })
}
async function resetPwd(row: any) {
  let value = ''
  try {
    const res: any = await ElMessageBox.prompt(`为员工「${row.name}（${row.username}）」重置密码，重置后其已登录会话将立即失效。`, '重置密码', {
      confirmButtonText: '确认重置',
      cancelButtonText: '取消',
      inputPlaceholder: '留空则自动生成随机初始密码（8-32 位）',
      inputValidator: (v: string) => !v || (v.length >= 8 && v.length <= 32) || '密码长度需为 8-32 位'
    })
    value = res.value || ''
  } catch {
    return
  }
  const res: any = await staffApi.resetPassword(row.id, value || undefined)
  showPassword(`员工「${row.name}」密码已重置`, res?.initialPassword)
}
async function toggleStatus(row: any) {
  const target = row.status === 'active' ? 'disabled' : 'active'
  const text = target === 'active' ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(
      target === 'disabled' ? `确定禁用员工「${row.name}」吗？禁用后其所有已登录会话将立即失效。` : `确定启用员工「${row.name}」吗？`,
      `${text}员工`,
      { type: 'warning' }
    )
  } catch {
    return
  }
  await staffApi.changeStatus(row.id, target)
  ElMessage.success(`员工已${text}`)
  load()
}
async function removeUser(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除员工「${row.name}（${row.username}）」吗？删除后该账号无法登录。`, '删除员工', {
      type: 'warning',
      confirmButtonClass: 'el-button--danger'
    })
  } catch {
    return
  }
  await staffApi.deleteUser(row.id)
  ElMessage.success('员工已删除')
  load()
}

onMounted(async () => {
  await loadRoles()
  await load()
})
</script>
