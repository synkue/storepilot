<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>门店与仓库</h2>
        <p>维护租户下的门店与仓库档案；新建门店会自动创建一个门店仓，门店数量受当前套餐上限约束</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openStoreForm()">新建门店</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="门店编码 / 名称" clearable style="width: 240px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option label="启用" value="active" />
          <el-option label="停用" value="disabled" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div class="right muted">共 {{ total }} 家门店</div>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无门店" style="width: 100%">
        <el-table-column label="门店" min-width="190">
          <template #default="{ row }">
            <div class="flex" style="gap: 8px">
              <b>{{ row.name }}</b>
              <el-tag v-if="row.isMain" size="small" type="primary" effect="light" round>主门店</el-tag>
            </div>
            <div class="muted mono">{{ row.code }}</div>
          </template>
        </el-table-column>
        <el-table-column label="地址与联系方式" min-width="180">
          <template #default="{ row }">
            <div>{{ row.address || '-' }}</div>
            <div class="muted" style="font-size: 12px">
              {{ row.managerName ? '负责人：' + row.managerName : '未设置负责人' }}
              <span v-if="row.phone"> · {{ row.phone }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="营业时间" width="110">
          <template #default="{ row }">{{ row.businessHours || '-' }}</template>
        </el-table-column>
        <el-table-column label="仓库" width="96">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openWarehouses(row)">
              {{ (row.warehouses || []).length }} 个仓库
            </el-button>
          </template>
        </el-table-column>
        <el-table-column label="开业日期" width="104">
          <template #default="{ row }">{{ row.openedAt || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="76" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openWarehouses(row)">仓库</el-button>
            <el-button link type="primary" size="small" @click="openStoreForm(row)">编辑</el-button>
            <el-button link :type="row.status === 'active' ? 'warning' : 'success'" size="small" @click="toggleStore(row)">
              {{ row.status === 'active' ? '停用' : '启用' }}
            </el-button>
            <el-button link type="danger" size="small" :disabled="row.isMain" @click="removeStore(row)">删除</el-button>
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

    <el-dialog v-model="storeVisible" :title="storeForm.id ? '编辑门店' : '新建门店'" width="680px" :close-on-click-modal="false">
      <el-form ref="storeFormRef" :model="storeForm" :rules="storeRules" label-width="96px">
        <div class="grid grid-2">
          <el-form-item label="门店编码" prop="code">
            <el-input v-model.trim="storeForm.code" maxlength="20" placeholder="字母、数字、下划线或短横线" />
          </el-form-item>
          <el-form-item label="门店名称" prop="name">
            <el-input v-model.trim="storeForm.name" maxlength="100" placeholder="如 人民广场店" />
          </el-form-item>
          <el-form-item label="负责人">
            <el-input v-model.trim="storeForm.managerName" maxlength="40" />
          </el-form-item>
          <el-form-item label="联系电话">
            <el-input v-model.trim="storeForm.phone" maxlength="30" />
          </el-form-item>
          <el-form-item label="营业时间">
            <el-input v-model.trim="storeForm.businessHours" maxlength="60" placeholder="如 08:00-22:00" />
          </el-form-item>
          <el-form-item label="开业日期">
            <el-date-picker v-model="storeForm.openedAt" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" style="width: 100%" />
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="storeForm.status">
              <el-radio value="active">启用</el-radio>
              <el-radio value="disabled">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="设为主门店">
            <el-switch v-model="storeForm.isMain" :disabled="!!storeForm.isMain && storeForm.id && isCurrentMain" />
            <span class="muted" style="margin-left: 8px; font-size: 12px">主门店用于默认展示，同一租户仅一个</span>
          </el-form-item>
        </div>
        <el-form-item label="门店地址">
          <el-input v-model.trim="storeForm.address" maxlength="200" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="storeForm.remark" type="textarea" :rows="2" maxlength="300" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="storeVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveStore">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="whVisible" :title="`${currentStore?.name || ''} · 仓库管理`" size="640px">
      <div class="flex-between" style="margin-bottom: 12px">
        <div class="muted">门店仓用于门店零售库存；中心仓可用于集中采购与向门店调拨</div>
        <el-button type="primary" size="small" :icon="Plus" @click="openWhForm()">新增仓库</el-button>
      </div>
      <el-table :data="currentStore?.warehouses || []" empty-text="暂无仓库" style="width: 100%">
        <el-table-column label="仓库" min-width="160">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <div class="muted mono">{{ row.code }}</div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'central' ? 'warning' : 'primary'" effect="plain">{{ row.type === 'central' ? '中心仓' : '门店仓' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="100" show-overflow-tooltip />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openWhForm(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="removeWh(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <el-dialog v-model="whFormVisible" :title="whForm.id ? '编辑仓库' : '新增仓库'" width="520px" :close-on-click-modal="false" append-to-body>
      <el-form ref="whFormRef" :model="whForm" :rules="whRules" label-width="92px">
        <el-form-item label="所属门店">
          <el-input :model-value="currentStore?.name || ''" disabled />
        </el-form-item>
        <el-form-item label="仓库编码" prop="code">
          <el-input v-model.trim="whForm.code" maxlength="20" placeholder="如 WH001C" />
        </el-form-item>
        <el-form-item label="仓库名称" prop="name">
          <el-input v-model.trim="whForm.name" maxlength="60" />
        </el-form-item>
        <el-form-item label="仓库类型">
          <el-radio-group v-model="whForm.type">
            <el-radio value="store">门店仓</el-radio>
            <el-radio value="central">中心仓</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="whForm.status">
            <el-radio value="active">启用</el-radio>
            <el-radio value="disabled">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="whForm.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="whFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveWh">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { orgApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('store:manage'))

const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ keyword: '', status: '', page: 1, pageSize: 10 })

const storeVisible = ref(false)
const storeFormRef = ref()
const storeForm = reactive<any>({
  id: null, code: '', name: '', address: '', phone: '', managerName: '', businessHours: '',
  status: 'active', isMain: false, openedAt: '', remark: ''
})
const storeRules = {
  code: [
    { required: true, message: '请输入门店编码', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_-]{2,20}$/, message: '门店编码需为 2-20 位字母、数字、下划线或短横线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入门店名称', trigger: 'blur' }]
}
const isCurrentMain = computed(() => !!list.value.find((s) => s.id === storeForm.id)?.isMain)

const whVisible = ref(false)
const currentStore = ref<any>(null)
const whFormVisible = ref(false)
const whFormRef = ref()
const whForm = reactive<any>({ id: null, storeId: null, code: '', name: '', type: 'store', status: 'active', remark: '' })
const whRules = {
  code: [
    { required: true, message: '请输入仓库编码', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_-]{2,20}$/, message: '仓库编码需为 2-20 位字母、数字、下划线或短横线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入仓库名称', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    const res: any = await orgApi.stores({ keyword: query.keyword || undefined, status: query.status || undefined, page: query.page, pageSize: query.pageSize })
    list.value = res?.items || []
    total.value = res?.total || 0
    if (currentStore.value) {
      const fresh = list.value.find((s) => s.id === currentStore.value.id)
      if (fresh) currentStore.value = fresh
    }
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  query.keyword = ''
  query.status = ''
  query.page = 1
  load()
}

function openStoreForm(row?: any) {
  if (row) {
    Object.assign(storeForm, {
      id: row.id, code: row.code, name: row.name, address: row.address || '', phone: row.phone || '',
      managerName: row.managerName || '', businessHours: row.businessHours || '', status: row.status || 'active',
      isMain: !!row.isMain, openedAt: row.openedAt || '', remark: row.remark || ''
    })
  } else {
    Object.assign(storeForm, {
      id: null, code: '', name: '', address: '', phone: '', managerName: '', businessHours: '',
      status: 'active', isMain: false, openedAt: '', remark: ''
    })
  }
  storeVisible.value = true
}
async function saveStore() {
  await storeFormRef.value.validate()
  saving.value = true
  try {
    const payload = {
      code: storeForm.code,
      name: storeForm.name,
      address: storeForm.address || null,
      phone: storeForm.phone || null,
      managerName: storeForm.managerName || null,
      businessHours: storeForm.businessHours || null,
      status: storeForm.status,
      isMain: storeForm.isMain,
      openedAt: storeForm.openedAt || null,
      remark: storeForm.remark || null
    }
    if (storeForm.id) await orgApi.updateStore(storeForm.id, payload)
    else await orgApi.createStore(payload)
    ElMessage.success('门店已保存')
    storeVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}
async function toggleStore(row: any) {
  const target = row.status === 'active' ? 'disabled' : 'active'
  const text = target === 'active' ? '启用' : '停用'
  try {
    await ElMessageBox.confirm(`确定${text}门店「${row.name}」吗？停用后该门店无法在收银与业务中选择。`, `${text}门店`, { type: 'warning' })
  } catch {
    return
  }
  await orgApi.changeStoreStatus(row.id, target)
  ElMessage.success(`门店已${text}`)
  load()
}
async function removeStore(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除门店「${row.name}」吗？主门店或存在库存的门店不可删除。`, '删除门店', {
      type: 'warning',
      confirmButtonClass: 'el-button--danger'
    })
  } catch {
    return
  }
  await orgApi.deleteStore(row.id)
  ElMessage.success('门店已删除')
  load()
}

function openWarehouses(row: any) {
  currentStore.value = row
  whVisible.value = true
}
function openWhForm(row?: any) {
  if (row) {
    Object.assign(whForm, { id: row.id, storeId: row.storeId, code: row.code, name: row.name, type: row.type || 'store', status: row.status || 'active', remark: row.remark || '' })
  } else {
    Object.assign(whForm, { id: null, storeId: currentStore.value?.id, code: '', name: '', type: 'store', status: 'active', remark: '' })
  }
  whFormVisible.value = true
}
async function saveWh() {
  await whFormRef.value.validate()
  saving.value = true
  try {
    const payload = {
      storeId: currentStore.value?.id,
      code: whForm.code,
      name: whForm.name,
      type: whForm.type,
      status: whForm.status,
      remark: whForm.remark || null
    }
    if (whForm.id) await orgApi.updateWarehouse(whForm.id, payload)
    else await orgApi.createWarehouse(payload)
    ElMessage.success('仓库已保存')
    whFormVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}
async function removeWh(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除仓库「${row.name}」吗？存在库存或为门店唯一仓库时不可删除。`, '删除仓库', {
      type: 'warning',
      confirmButtonClass: 'el-button--danger'
    })
  } catch {
    return
  }
  await orgApi.deleteWarehouse(row.id)
  ElMessage.success('仓库已删除')
  await load()
}

onMounted(load)
</script>
