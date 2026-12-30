<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>供应商</h2>
        <p>维护供应商档案、联系人与结算信息；停用后的供应商不可在新采购单中选择</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新增供应商</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="编码 / 名称 / 联系人 / 电话" clearable style="width: 250px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option label="启用" value="active" />
          <el-option label="停用" value="disabled" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无供应商" style="width: 100%">
        <el-table-column label="供应商" min-width="200">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <div class="muted mono">{{ row.code }}</div>
          </template>
        </el-table-column>
        <el-table-column label="联系人" width="130">
          <template #default="{ row }">
            <div>{{ row.contactName || '-' }}</div>
            <div class="muted" style="font-size: 12px">{{ row.phone || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="email" label="邮箱" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.email || '-' }}</template>
        </el-table-column>
        <el-table-column label="结算方式" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ SETTLE[row.settlementType] || row.settlementType || '-' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="orderCount" label="历史采购单" width="96" align="center" />
        <el-table-column label="状态" width="82" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column v-if="canManage" label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openForm(row)">编辑</el-button>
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

    <el-dialog v-model="formVisible" :title="form.id ? '编辑供应商' : '新增供应商'" width="640px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <div class="grid grid-2">
          <el-form-item label="供应商编码" prop="code">
            <el-input v-model.trim="form.code" placeholder="如 SUP004" maxlength="30" />
          </el-form-item>
          <el-form-item label="供应商名称" prop="name">
            <el-input v-model.trim="form.name" maxlength="100" />
          </el-form-item>
          <el-form-item label="联系人">
            <el-input v-model.trim="form.contactName" maxlength="40" />
          </el-form-item>
          <el-form-item label="联系电话" prop="phone">
            <el-input v-model.trim="form.phone" maxlength="20" />
          </el-form-item>
          <el-form-item label="邮箱" prop="email">
            <el-input v-model.trim="form.email" maxlength="100" />
          </el-form-item>
          <el-form-item label="结算方式">
            <el-select v-model="form.settlementType" style="width: 100%">
              <el-option label="现结" value="cash" />
              <el-option label="周结" value="weekly" />
              <el-option label="月结" value="monthly" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="form.status">
              <el-radio value="active">启用</el-radio>
              <el-radio value="disabled">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="税号">
            <el-input v-model.trim="form.taxNo" maxlength="40" />
          </el-form-item>
          <el-form-item label="开户行">
            <el-input v-model.trim="form.bankName" maxlength="80" />
          </el-form-item>
          <el-form-item label="银行账号">
            <el-input v-model.trim="form.bankAccount" maxlength="40" />
          </el-form-item>
          <el-form-item label="地址" class="span-2">
            <el-input v-model.trim="form.address" maxlength="200" />
          </el-form-item>
          <el-form-item label="备注" class="span-2">
            <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" />
          </el-form-item>
        </div>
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
import { supplierApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const SETTLE: Record<string, string> = { cash: '现结', weekly: '周结', monthly: '月结' }
const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('purchase:manage'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive<any>({ keyword: '', status: undefined, page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.status) params.status = query.status
    const res: any = await supplierApi.list(params)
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
  Object.assign(query, { keyword: '', status: undefined, page: 1 })
  load()
}

const formVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const emptyForm = () => ({
  id: null,
  code: '',
  name: '',
  contactName: '',
  phone: '',
  email: '',
  address: '',
  bankName: '',
  bankAccount: '',
  taxNo: '',
  settlementType: 'monthly',
  status: 'active',
  remark: ''
})
const form = reactive<any>(emptyForm())
const rules = {
  code: [
    { required: true, message: '请输入供应商编码', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_-]{2,30}$/, message: '编码需为 2-30 位字母、数字、下划线或短横线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入供应商名称', trigger: 'blur' }],
  phone: [{ pattern: /^[0-9+\- ]{6,20}$/, message: '联系电话格式不正确', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}

function openForm(row?: any) {
  Object.assign(form, emptyForm())
  if (row) Object.assign(form, { ...row, email: row.email || '', phone: row.phone || '' })
  formVisible.value = true
}

async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = {
      code: form.code,
      name: form.name,
      contactName: form.contactName || null,
      phone: form.phone || null,
      email: form.email || null,
      address: form.address || null,
      bankName: form.bankName || null,
      bankAccount: form.bankAccount || null,
      taxNo: form.taxNo || null,
      settlementType: form.settlementType,
      status: form.status,
      remark: form.remark || null
    }
    if (form.id) await supplierApi.update(form.id, payload)
    else await supplierApi.create(payload)
    ElMessage.success('供应商已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除供应商「${row.name}」吗？存在采购单据引用时不可删除。`, '删除供应商', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await supplierApi.remove(row.id)
  ElMessage.success('供应商已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.span-2 {
  grid-column: span 2;
}
</style>
