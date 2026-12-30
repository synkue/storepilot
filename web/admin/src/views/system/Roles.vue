<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>角色权限</h2>
        <p>角色由「权限点 + 数据范围」组成；数据范围决定员工可见的门店与业务数据，系统内置角色不可删除</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新建角色</el-button>
      </div>
    </div>

    <div class="sp-card">
      <el-table v-loading="loading" :data="list" empty-text="暂无角色" style="width: 100%">
        <el-table-column label="角色" min-width="200">
          <template #default="{ row }">
            <div class="flex" style="gap: 8px">
              <b>{{ row.name }}</b>
              <el-tag v-if="row.isSystem" size="small" type="info" effect="plain" round>系统内置</el-tag>
            </div>
            <div class="muted mono">{{ row.code }}</div>
          </template>
        </el-table-column>
        <el-table-column label="数据范围" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="SCOPE_TAG[row.dataScope] || 'info'" effect="light">{{ SCOPE_LABEL[row.dataScope] || row.dataScope }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="权限点" min-width="300">
          <template #default="{ row }">
            <div class="perm-tags">
              <el-tag v-for="c in (row.permissionCodes || []).slice(0, 8)" :key="c" size="small" effect="plain" class="perm-tag">{{ permName(c) }}</el-tag>
              <el-tag v-if="(row.permissionCodes || []).length > 8" size="small" type="info" effect="plain">+{{ row.permissionCodes.length - 8 }}</el-tag>
              <span v-if="!(row.permissionCodes || []).length" class="muted">未分配权限</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="userCount" label="使用人数" width="90" align="center" />
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openForm(row)">编辑</el-button>
            <el-button link type="danger" size="small" :disabled="row.isSystem" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="formVisible" :title="form.id ? '编辑角色' : '新建角色'" width="760px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="角色编码" prop="code">
            <el-input v-model.trim="form.code" :disabled="!!form.id" maxlength="30" placeholder="2-30 位小写字母、数字或下划线" />
          </el-form-item>
          <el-form-item label="角色名称" prop="name">
            <el-input v-model.trim="form.name" maxlength="60" />
          </el-form-item>
          <el-form-item label="数据范围" prop="dataScope">
            <el-select v-model="form.dataScope" style="width: 100%">
              <el-option label="全部数据（租户内所有门店）" value="all" />
              <el-option label="授权门店（员工被授权的门店）" value="assigned" />
              <el-option label="仅本人（仅自己创建/负责的数据）" value="self" />
            </el-select>
          </el-form-item>
          <el-form-item label="描述">
            <el-input v-model.trim="form.description" maxlength="200" />
          </el-form-item>
        </div>
        <el-form-item label="权限点">
          <div class="perm-box">
            <div class="flex-between" style="margin-bottom: 8px">
              <span class="muted" style="font-size: 12px">已选 {{ form.permissionIds.length }} / {{ permissions.length }} 项</span>
              <div>
                <el-button link type="primary" size="small" @click="selectAll">全选</el-button>
                <el-button link size="small" @click="form.permissionIds = []">清空</el-button>
              </div>
            </div>
            <div v-for="g in groupedPermissions" :key="g.module" class="perm-group">
              <div class="perm-group-title">
                <el-checkbox
                  :model-value="groupChecked(g)"
                  :indeterminate="groupIndeterminate(g)"
                  @change="(v: boolean) => toggleGroup(g, v)"
                >
                  {{ MODULE_LABEL[g.module] || g.module }}
                </el-checkbox>
              </div>
              <div class="perm-group-items">
                <el-checkbox-group v-model="form.permissionIds">
                  <el-checkbox v-for="p in g.items" :key="p.id" :value="p.id">{{ p.name }}</el-checkbox>
                </el-checkbox-group>
              </div>
            </div>
          </div>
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
import { Plus, Refresh } from '@element-plus/icons-vue'
import { staffApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('staff:manage'))
const SCOPE_LABEL: Record<string, string> = { all: '全部数据', assigned: '授权门店', self: '仅本人' }
const SCOPE_TAG: Record<string, any> = { all: 'success', assigned: 'primary', self: 'info' }
const MODULE_LABEL: Record<string, string> = {
  dashboard: '经营看板', product: '商品', purchase: '采购', inventory: '库存', pos: '收银',
  sale: '销售', member: '会员', marketing: '营销', report: '报表', ai: 'AI 智能',
  staff: '员工与角色', store: '门店管理', audit: '审计', setting: '租户设置'
}

const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const permissions = ref<any[]>([])
const formVisible = ref(false)
const formRef = ref()
const form = reactive<any>({ id: null, code: '', name: '', description: '', dataScope: 'assigned', permissionIds: [] })
const rules = {
  code: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[a-z0-9_]{2,30}$/, message: '角色编码需为 2-30 位小写字母、数字或下划线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  dataScope: [{ required: true, message: '请选择数据范围', trigger: 'change' }]
}

const groupedPermissions = computed(() => {
  const map = new Map<string, any[]>()
  for (const p of permissions.value) {
    const m = p.module || 'other'
    if (!map.has(m)) map.set(m, [])
    map.get(m)!.push(p)
  }
  return Array.from(map.entries()).map(([module, items]) => ({ module, items }))
})
const permNameMap = computed(() => {
  const m: Record<string, string> = {}
  for (const p of permissions.value) m[p.code] = p.name
  return m
})
function permName(code: string) {
  return permNameMap.value[code] || code
}
function groupChecked(g: any) {
  return g.items.every((p: any) => form.permissionIds.includes(p.id))
}
function groupIndeterminate(g: any) {
  const n = g.items.filter((p: any) => form.permissionIds.includes(p.id)).length
  return n > 0 && n < g.items.length
}
function toggleGroup(g: any, checked: boolean) {
  const ids: number[] = g.items.map((p: any) => p.id)
  if (checked) form.permissionIds = Array.from(new Set([...form.permissionIds, ...ids]))
  else form.permissionIds = form.permissionIds.filter((id: number) => !ids.includes(id))
}
function selectAll() {
  form.permissionIds = permissions.value.map((p) => p.id)
}

async function load() {
  loading.value = true
  try {
    const [roles, perms]: any[] = await Promise.all([staffApi.roles(), staffApi.permissions()])
    list.value = roles || []
    permissions.value = perms || []
  } finally {
    loading.value = false
  }
}
function openForm(row?: any) {
  if (row) {
    Object.assign(form, {
      id: row.id, code: row.code, name: row.name, description: row.description || '',
      dataScope: row.dataScope || 'assigned', permissionIds: [...(row.permissionIds || [])]
    })
  } else {
    Object.assign(form, { id: null, code: '', name: '', description: '', dataScope: 'assigned', permissionIds: [] })
  }
  formVisible.value = true
}
async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = {
      code: form.code, name: form.name, description: form.description || null,
      dataScope: form.dataScope, permissionIds: form.permissionIds
    }
    if (form.id) await staffApi.updateRole(form.id, payload)
    else await staffApi.createRole(payload)
    ElMessage.success('角色已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}
async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除角色「${row.name}」吗？系统内置角色或仍有员工使用时不可删除。`, '删除角色', {
      type: 'warning',
      confirmButtonClass: 'el-button--danger'
    })
  } catch {
    return
  }
  await staffApi.deleteRole(row.id)
  ElMessage.success('角色已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.perm-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.perm-box {
  width: 100%;
  border: 1px solid var(--sp-border);
  border-radius: 10px;
  padding: 12px;
  background: #fbfcfe;
  max-height: 380px;
  overflow-y: auto;
}
.perm-group + .perm-group {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--sp-border);
}
.perm-group-title {
  font-weight: 600;
  margin-bottom: 2px;
}
.perm-group-items {
  padding-left: 24px;
}
</style>
