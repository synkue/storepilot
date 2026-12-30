<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>套餐管理</h2>
        <p>维护 SaaS 订阅套餐的价格、试用期、门店与员工上限及功能清单；停用后的套餐不可用于新开租户或续费</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openForm()">新建套餐</el-button>
      </div>
    </div>

    <div class="grid grid-3">
      <div v-for="p in list" :key="p.id" class="sp-card plan-card" :class="{ inactive: !p.isActive }">
        <div class="flex-between">
          <div>
            <div class="flex" style="gap: 8px">
              <b style="font-size: 16px">{{ p.name }}</b>
              <el-tag v-if="!p.isActive" size="small" type="info" effect="plain">已停用</el-tag>
            </div>
            <div class="muted mono" style="font-size: 12px">{{ p.code }}</div>
          </div>
          <el-tag size="small" effect="light" type="primary" round>{{ p.tenantCount }} 家租户</el-tag>
        </div>

        <div class="plan-price">
          <span class="cur">¥</span><span class="amt">{{ money(p.priceMonthly, 0) }}</span><span class="unit">/ 月</span>
          <span class="muted" style="margin-left: 10px; font-size: 13px">年付 ¥{{ money(p.priceYearly, 0) }}</span>
        </div>
        <div class="muted" style="font-size: 13px; min-height: 20px; line-height: 1.6">{{ p.description || '暂无套餐描述' }}</div>

        <div class="plan-limits">
          <div><span class="muted">试用期</span><b>{{ p.trialDays }} 天</b></div>
          <div><span class="muted">门店上限</span><b>{{ p.maxStores }} 家</b></div>
          <div><span class="muted">员工上限</span><b>{{ p.maxUsers }} 人</b></div>
          <div><span class="muted">排序</span><b>{{ p.sort ?? 0 }}</b></div>
        </div>

        <div class="plan-features">
          <el-tag v-for="f in p.features || []" :key="f" size="small" effect="plain" type="info" style="margin: 0 4px 4px 0">{{ f }}</el-tag>
          <span v-if="!(p.features || []).length" class="muted" style="font-size: 12px">未配置功能清单</span>
        </div>

        <div class="flex-between" style="margin-top: 12px">
          <div class="flex" style="gap: 6px">
            <span class="muted" style="font-size: 12px">{{ p.isActive ? '启用中' : '已停用' }}</span>
            <el-switch :model-value="p.isActive" size="small" @change="(v: any) => toggle(p, !!v)" />
          </div>
          <el-button size="small" plain :icon="Edit" @click="openForm(p)">编辑</el-button>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="尚未配置套餐" />

    <el-dialog v-model="formVisible" :title="form.id ? '编辑套餐' : '新建套餐'" width="680px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <div class="grid grid-2">
          <el-form-item label="套餐编码" prop="code">
            <el-input v-model.trim="form.code" :disabled="!!form.id" maxlength="30" placeholder="2-30 位小写字母、数字或下划线" />
          </el-form-item>
          <el-form-item label="套餐名称" prop="name">
            <el-input v-model.trim="form.name" maxlength="60" />
          </el-form-item>
          <el-form-item label="月付价格" prop="priceMonthly">
            <el-input-number v-model="form.priceMonthly" :min="0" :precision="2" :step="100" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="年付价格" prop="priceYearly">
            <el-input-number v-model="form.priceYearly" :min="0" :precision="2" :step="1000" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="试用天数" prop="trialDays">
            <el-input-number v-model="form.trialDays" :min="0" :max="365" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="排序">
            <el-input-number v-model="form.sort" :min="0" :max="999" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="门店上限" prop="maxStores">
            <el-input-number v-model="form.maxStores" :min="1" :max="9999" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="员工上限" prop="maxUsers">
            <el-input-number v-model="form.maxUsers" :min="1" :max="99999" controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="套餐描述">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="功能清单">
          <el-input v-model="form.featuresText" type="textarea" :rows="4" placeholder="每行一项功能，例如：&#10;多门店管理&#10;库存盘点与调拨&#10;AI 智能补货" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-switch v-model="form.isActive" active-text="启用" inactive-text="停用" />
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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Plus, Refresh } from '@element-plus/icons-vue'
import { platformApi } from '@/api'
import { money } from '@/utils/format'

const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const formVisible = ref(false)
const formRef = ref()
const form = reactive<any>({
  id: null, code: '', name: '', description: '', priceMonthly: 0, priceYearly: 0,
  trialDays: 0, maxStores: 1, maxUsers: 10, featuresText: '', isActive: true, sort: 0
})
const rules = {
  code: [
    { required: true, message: '请输入套餐编码', trigger: 'blur' },
    { pattern: /^[a-z0-9_]{2,30}$/, message: '套餐编码只能包含 2-30 位小写字母、数字、下划线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入套餐名称', trigger: 'blur' }],
  priceMonthly: [{ required: true, message: '请输入月付价格', trigger: 'blur' }],
  priceYearly: [{ required: true, message: '请输入年付价格', trigger: 'blur' }],
  trialDays: [{ required: true, message: '请输入试用天数', trigger: 'blur' }],
  maxStores: [{ required: true, message: '请输入门店上限', trigger: 'blur' }],
  maxUsers: [{ required: true, message: '请输入员工上限', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    list.value = (await platformApi.plans()) || []
  } finally {
    loading.value = false
  }
}
function openForm(row?: any) {
  if (row) {
    Object.assign(form, {
      id: row.id, code: row.code, name: row.name, description: row.description || '',
      priceMonthly: Number(row.priceMonthly || 0), priceYearly: Number(row.priceYearly || 0),
      trialDays: Number(row.trialDays || 0), maxStores: Number(row.maxStores || 1), maxUsers: Number(row.maxUsers || 1),
      featuresText: (row.features || []).join('\n'), isActive: !!row.isActive, sort: Number(row.sort || 0)
    })
  } else {
    Object.assign(form, {
      id: null, code: '', name: '', description: '', priceMonthly: 0, priceYearly: 0,
      trialDays: 14, maxStores: 1, maxUsers: 10, featuresText: '', isActive: true, sort: list.value.length + 1
    })
  }
  formVisible.value = true
}
async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    const features = String(form.featuresText || '')
      .split('\n')
      .map((s: string) => s.trim())
      .filter((s: string) => s.length > 0)
    const payload = {
      code: form.code, name: form.name, description: form.description || null,
      priceMonthly: form.priceMonthly, priceYearly: form.priceYearly,
      trialDays: form.trialDays, maxStores: form.maxStores, maxUsers: form.maxUsers,
      features, isActive: form.isActive, sort: form.sort
    }
    if (form.id) await platformApi.updatePlan(form.id, payload)
    else await platformApi.createPlan(payload)
    ElMessage.success('套餐已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}
async function toggle(p: any, active: boolean) {
  const text = active ? '启用' : '停用'
  try {
    await ElMessageBox.confirm(
      active ? `确定启用套餐「${p.name}」吗？` : `确定停用套餐「${p.name}」吗？停用后不可用于新开租户或续费，已有租户不受影响。`,
      `${text}套餐`,
      { type: 'warning' }
    )
  } catch {
    return
  }
  await platformApi.togglePlan(p.id, active)
  ElMessage.success(`套餐已${text}`)
  load()
}

onMounted(load)
</script>

<style scoped>
.plan-card {
  display: flex;
  flex-direction: column;
  transition: box-shadow 0.15s;
}
.plan-card:hover {
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.08);
}
.plan-card.inactive {
  opacity: 0.72;
}
.plan-price {
  display: flex;
  align-items: baseline;
  margin: 14px 0 6px;
  color: var(--sp-primary);
}
.plan-price .cur {
  font-size: 16px;
  font-weight: 600;
}
.plan-price .amt {
  font-size: 30px;
  font-weight: 800;
  letter-spacing: -0.5px;
  line-height: 1;
}
.plan-price .unit {
  font-size: 13px;
  color: var(--sp-text-2);
  margin-left: 2px;
}
.plan-limits {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 12px;
  margin-top: 12px;
  background: #f8fafc;
  border-radius: 10px;
  padding: 10px 12px;
  font-size: 13px;
}
.plan-limits > div {
  display: flex;
  justify-content: space-between;
}
.plan-features {
  margin-top: 12px;
  min-height: 26px;
  flex: 1;
}
</style>
