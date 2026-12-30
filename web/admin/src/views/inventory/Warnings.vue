<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>库存预警</h2>
        <p>按 SKU / 门店设置最低与最高库存阈值，低于下限或高于上限时自动生成预警并推送站内消息</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openRule()">新增预警规则</el-button>
      </div>
    </div>

    <div class="sp-card">
      <el-tabs v-model="tab">
        <el-tab-pane :label="`预警商品（${warnings.length}）`" name="warnings">
          <div class="toolbar">
            <el-input v-model="warnKeyword" placeholder="商品名称 / 编码" clearable style="width: 230px" @keyup.enter="loadWarnings" @clear="loadWarnings" />
            <el-checkbox v-model="warnLow" label="仅看低于下限" @change="loadWarnings" />
            <el-checkbox v-model="warnHigh" label="仅看高于上限" @change="loadWarnings" />
            <el-button type="primary" :icon="Search" @click="loadWarnings">查询</el-button>
          </div>
          <el-table v-loading="loading" :data="filteredWarnings" empty-text="暂无库存预警，库存水位健康" style="width: 100%">
            <el-table-column label="预警类型" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="row.type === 'low' ? 'danger' : 'warning'" effect="light">{{ row.type === 'low' ? '低库存' : '高库存' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="商品" min-width="200">
              <template #default="{ row }">
                <b>{{ row.skuName }}</b>
                <div class="muted mono">{{ row.skuCode }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="storeName" label="门店" min-width="150" show-overflow-tooltip />
            <el-table-column label="当前库存" width="110" align="right">
              <template #default="{ row }"><span class="money">{{ qty(row.qty) }}</span> <span class="muted">{{ row.unit }}</span></template>
            </el-table-column>
            <el-table-column label="预警下限" width="96" align="right">
              <template #default="{ row }">{{ qty(row.minQty) }}</template>
            </el-table-column>
            <el-table-column label="预警上限" width="96" align="right">
              <template #default="{ row }">{{ row.maxQty === null ? '—' : qty(row.maxQty) }}</template>
            </el-table-column>
            <el-table-column label="库存金额" width="110" align="right">
              <template #default="{ row }"><span class="money">¥{{ money(row.stockAmount) }}</span></template>
            </el-table-column>
            <el-table-column v-if="canManage" label="操作" width="170" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openRule(row)">调整阈值</el-button>
                <el-button v-if="auth.hasPerm('purchase:view')" link type="primary" size="small" @click="$router.push('/purchase/orders')">去采购</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="`预警规则（${rules.length}）`" name="rules">
          <div class="toolbar">
            <el-input v-model="ruleKeyword" placeholder="商品名称 / 编码" clearable style="width: 230px" @keyup.enter="loadRules" @clear="loadRules" />
            <el-button type="primary" :icon="Search" @click="loadRules">查询</el-button>
            <div class="right">
              <el-button v-if="canManage" type="primary" plain :icon="Plus" @click="openRule()">新增规则</el-button>
            </div>
          </div>
          <el-table v-loading="ruleLoading" :data="rules" empty-text="尚未配置预警规则" style="width: 100%">
            <el-table-column label="商品" min-width="200">
              <template #default="{ row }">
                <b>{{ row.skuName }}</b>
                <div class="muted mono">{{ row.skuCode }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="storeName" label="门店" min-width="150" show-overflow-tooltip />
            <el-table-column label="当前库存" width="110" align="right">
              <template #default="{ row }">{{ qty(row.currentQty) }} {{ row.unit }}</template>
            </el-table-column>
            <el-table-column label="最低库存" width="100" align="right">
              <template #default="{ row }">{{ qty(row.minQty) }}</template>
            </el-table-column>
            <el-table-column label="最高库存" width="100" align="right">
              <template #default="{ row }">{{ row.maxQty === null ? '—' : qty(row.maxQty) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="86" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.isActive ? 'success' : 'info'">{{ row.isActive ? '启用' : '停用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column v-if="canManage" label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openRule(row)">编辑</el-button>
                <el-button link type="danger" size="small" @click="removeRule(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="ruleVisible" :title="ruleForm.id ? '编辑预警规则' : '新增预警规则'" width="500px" :close-on-click-modal="false">
      <el-form ref="ruleFormRef" :model="ruleForm" :rules="ruleRules" label-width="92px">
        <el-form-item label="门店" prop="storeId">
          <el-select v-model="ruleForm.storeId" placeholder="请选择门店" style="width: 100%" :disabled="!!ruleForm.id">
            <el-option v-for="s in auth.stores" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="商品 SKU" prop="skuId">
          <el-select v-model="ruleForm.skuId" placeholder="搜索商品名称或编码" filterable style="width: 100%" :disabled="!!ruleForm.id">
            <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="最低库存" prop="minQty">
          <el-input-number v-model="ruleForm.minQty" :min="0" :precision="3" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="最高库存">
          <el-input-number v-model="ruleForm.maxQty" :min="0" :precision="3" :controls="false" placeholder="可选，不填则不检查高库存" style="width: 100%" />
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch v-model="ruleForm.isActive" />
        </el-form-item>
        <div class="tip-box">库存低于最低库存将触发“低库存”预警，高于最高库存将触发“高库存”预警；预警在每次库存变动后重新计算。</div>
      </el-form>
      <template #footer>
        <el-button @click="ruleVisible = false">取消</el-button>
        <el-button type="primary" :loading="ruleSaving" @click="saveRule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { inventoryApi, productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { money, qty } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const canManage = computed(() => auth.hasPerm('inventory:manage'))
const tab = ref('warnings')
const loading = ref(false)
const ruleLoading = ref(false)
const warnings = ref<any[]>([])
const rules = ref<any[]>([])
const warnKeyword = ref('')
const warnLow = ref(false)
const warnHigh = ref(false)
const ruleKeyword = ref('')
const skuOptions = ref<any[]>([])

const filteredWarnings = computed(() =>
  warnings.value.filter((w) => {
    if (warnLow.value && !warnHigh.value && w.type !== 'low') return false
    if (warnHigh.value && !warnLow.value && w.type !== 'high') return false
    return true
  })
)

async function loadWarnings() {
  loading.value = true
  try {
    const p: any = {}
    if (auth.storeId) p.storeId = auth.storeId
    if (warnKeyword.value) p.keyword = warnKeyword.value
    warnings.value = (await inventoryApi.warnings(p)) || []
  } finally {
    loading.value = false
  }
}
async function loadRules() {
  ruleLoading.value = true
  try {
    const p: any = {}
    if (auth.storeId) p.storeId = auth.storeId
    if (ruleKeyword.value) p.keyword = ruleKeyword.value
    rules.value = (await inventoryApi.rules(p)) || []
  } finally {
    ruleLoading.value = false
  }
}
function reload() {
  loadWarnings()
  loadRules()
}

const ruleVisible = ref(false)
const ruleSaving = ref(false)
const ruleFormRef = ref()
const ruleForm = reactive<any>({ id: null, storeId: null, skuId: null, minQty: 5, maxQty: null, isActive: true })
const ruleRules = {
  storeId: [{ required: true, message: '请选择门店', trigger: 'change' }],
  skuId: [{ required: true, message: '请选择商品 SKU', trigger: 'change' }],
  minQty: [{ required: true, message: '请输入最低库存', trigger: 'blur' }]
}

async function ensureSkuOptions() {
  if (skuOptions.value.length) return
  try {
    skuOptions.value = (await productApi.skuOptions({ limit: 100 })) || []
  } catch {
    skuOptions.value = []
  }
}

async function openRule(row?: any) {
  await ensureSkuOptions()
  if (row && row.ruleId) {
    const r = rules.value.find((x) => x.id === row.ruleId)
    if (r) {
      Object.assign(ruleForm, { id: r.id, storeId: r.storeId, skuId: r.skuId, minQty: Number(r.minQty), maxQty: r.maxQty === null ? null : Number(r.maxQty), isActive: !!r.isActive })
    } else {
      Object.assign(ruleForm, { id: null, storeId: row.storeId, skuId: row.skuId, minQty: Number(row.minQty) || 5, maxQty: row.maxQty === null ? null : Number(row.maxQty), isActive: true })
    }
  } else if (row) {
    Object.assign(ruleForm, { id: row.id, storeId: row.storeId, skuId: row.skuId, minQty: Number(row.minQty), maxQty: row.maxQty === null ? null : Number(row.maxQty), isActive: !!row.isActive })
  } else {
    Object.assign(ruleForm, { id: null, storeId: auth.storeId || auth.stores[0]?.id || null, skuId: null, minQty: 5, maxQty: null, isActive: true })
  }
  ruleVisible.value = true
}

async function saveRule() {
  await ruleFormRef.value.validate()
  ruleSaving.value = true
  try {
    const payload = { storeId: ruleForm.storeId, skuId: ruleForm.skuId, minQty: ruleForm.minQty, maxQty: ruleForm.maxQty ?? null, isActive: ruleForm.isActive }
    if (ruleForm.id) await inventoryApi.updateRule(ruleForm.id, payload)
    else await inventoryApi.createRule(payload)
    ElMessage.success('预警规则已保存')
    ruleVisible.value = false
    reload()
  } finally {
    ruleSaving.value = false
  }
}

async function removeRule(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除「${row.skuName}」在「${row.storeName}」的预警规则吗？`, '删除规则', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await inventoryApi.deleteRule(row.id)
  ElMessage.success('规则已删除')
  reload()
}

onMounted(() => {
  reload()
  ensureSkuOptions()
})
watch(() => [auth.storeId, route.query._t], reload)
</script>
