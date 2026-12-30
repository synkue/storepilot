<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>会员等级</h2>
        <p>等级按累计消费自动升级；等级折扣在收银计价时由服务端应用，积分倍率决定消费获得积分的倍数</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openForm()">新增等级</el-button>
      </div>
    </div>

    <div class="grid grid-3">
      <div v-for="l in list" :key="l.id" class="sp-card level-card">
        <div class="flex-between">
          <div class="flex">
            <div class="lv-badge" :class="{ def: l.isDefault }"><el-icon><Medal /></el-icon></div>
            <div>
              <b style="font-size: 16px">{{ l.name }}</b>
              <div class="muted" style="font-size: 12px">{{ l.isDefault ? '默认等级（新会员自动归入）' : '升级门槛：累计消费 ≥ ' + l.minPoints + ' 元' }}</div>
            </div>
          </div>
          <el-tag v-if="l.isDefault" size="small" type="primary" effect="light" round>默认</el-tag>
        </div>
        <div class="lv-stats">
          <div><span class="muted">等级折扣</span><b>{{ Number(l.discount) < 1 ? (Number(l.discount) * 10).toFixed(1) + ' 折' : '无折扣' }}</b></div>
          <div><span class="muted">积分倍率</span><b>{{ Number(l.pointsRate) }} 倍</b></div>
          <div><span class="muted">会员数</span><b>{{ l.memberCount }} 人</b></div>
          <div><span class="muted">排序</span><b>{{ l.sort ?? 0 }}</b></div>
        </div>
        <div v-if="canManage" class="flex" style="justify-content: flex-end; margin-top: 10px">
          <el-button size="small" plain :icon="Edit" @click="openForm(l)">编辑</el-button>
          <el-button size="small" type="danger" plain :icon="Delete" @click="remove(l)">删除</el-button>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="尚未配置会员等级" />

    <el-dialog v-model="formVisible" :title="form.id ? '编辑会员等级' : '新增会员等级'" width="480px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="108px">
        <el-form-item label="等级名称" prop="name">
          <el-input v-model.trim="form.name" maxlength="40" placeholder="如 银卡会员" />
        </el-form-item>
        <el-form-item label="升级积分门槛" prop="minPoints">
          <el-input-number v-model="form.minPoints" :min="0" :step="500" controls-position="right" style="width: 100%" />
          <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px">按会员累计消费金额（元）计算，达到门槛后收银时自动升级为更高等级</div>
        </el-form-item>
        <el-form-item label="等级折扣" prop="discount">
          <el-input-number v-model="form.discount" :min="0.1" :max="1" :step="0.05" :precision="2" controls-position="right" style="width: 100%" />
          <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px">0.90 表示 9 折，1.00 表示无折扣；折扣作用于商品促销后金额（不含优惠券与积分）</div>
        </el-form-item>
        <el-form-item label="积分倍率" prop="pointsRate">
          <el-input-number v-model="form.pointsRate" :min="0" :max="100" :step="0.5" :precision="2" controls-position="right" style="width: 100%" />
          <div class="muted" style="font-size: 12px; line-height: 1.5; margin-top: 4px">每消费 1 元获得 1 × 倍率 积分（向下取整）</div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="999" controls-position="right" style="width: 100%" />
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
import { Delete, Edit, Plus, Refresh } from '@element-plus/icons-vue'
import { memberApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('member:manage'))
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const formVisible = ref(false)
const formRef = ref()
const form = reactive<any>({ id: null, name: '', minPoints: 0, discount: 1, pointsRate: 1, sort: 0 })
const rules = {
  name: [{ required: true, message: '请输入等级名称', trigger: 'blur' }],
  minPoints: [{ required: true, message: '请输入升级积分门槛', trigger: 'blur' }],
  discount: [{ required: true, message: '请输入折扣', trigger: 'blur' }],
  pointsRate: [{ required: true, message: '请输入积分倍率', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    list.value = (await memberApi.levels()) || []
  } finally {
    loading.value = false
  }
}
function openForm(row?: any) {
  if (row) Object.assign(form, { id: row.id, name: row.name, minPoints: row.minPoints, discount: Number(row.discount), pointsRate: Number(row.pointsRate), sort: row.sort ?? 0 })
  else Object.assign(form, { id: null, name: '', minPoints: 0, discount: 0.95, pointsRate: 1, sort: list.value.length })
  formVisible.value = true
}
async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = { name: form.name, minPoints: Math.round(form.minPoints), discount: form.discount, pointsRate: form.pointsRate, sort: form.sort }
    if (form.id) await memberApi.updateLevel(form.id, payload)
    else await memberApi.createLevel(payload)
    ElMessage.success('会员等级已保存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}
async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除等级「${row.name}」吗？仍有关联会员或为默认等级时不可删除。`, '删除等级', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await memberApi.deleteLevel(row.id)
  ElMessage.success('等级已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.level-card {
  transition: box-shadow 0.15s;
}
.level-card:hover {
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.08);
}
.lv-badge {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: linear-gradient(135deg, #f59e0b, #f97316);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex-shrink: 0;
}
.lv-badge.def {
  background: linear-gradient(135deg, #6366f1, #38bdf8);
}
.lv-stats {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px;
  margin-top: 14px;
  background: #f8fafc;
  border-radius: 10px;
  padding: 10px 12px;
}
.lv-stats div {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
}
</style>
