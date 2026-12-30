<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>分类与品牌</h2>
        <p>商品分类支持树形层级；品牌用于商品档案归类与筛选</p>
      </div>
    </div>

    <div class="grid" style="grid-template-columns: 1fr 1.4fr">
      <div class="sp-card">
        <div class="card-title">
          商品分类
          <el-button v-if="canManage" type="primary" size="small" :icon="Plus" @click="openCat(null)">新增一级分类</el-button>
        </div>
        <el-tree
          v-loading="catLoading"
          :data="categories"
          node-key="id"
          default-expand-all
          :expand-on-click-node="false"
          :props="{ label: 'name', children: 'children' }"
          empty-text="暂无分类"
        >
          <template #default="{ data }">
            <div class="tree-node">
              <span class="grow">
                {{ data.name }}
                <el-tag v-if="data.status === 'inactive'" size="small" type="info" style="margin-left: 4px">停用</el-tag>
                <span class="muted" style="font-size: 12px; margin-left: 6px">{{ data.productCount || 0 }} 个商品</span>
              </span>
              <span v-if="canManage" class="tree-ops">
                <el-button link type="primary" size="small" @click.stop="openCat(data)">新增子类</el-button>
                <el-button link type="primary" size="small" @click.stop="editCat(data)">编辑</el-button>
                <el-button link type="danger" size="small" @click.stop="removeCat(data)">删除</el-button>
              </span>
            </div>
          </template>
        </el-tree>
      </div>

      <div class="sp-card">
        <div class="card-title">
          品牌管理
          <el-button v-if="canManage" type="primary" size="small" :icon="Plus" @click="openBrand()">新增品牌</el-button>
        </div>
        <el-table v-loading="brandLoading" :data="brands" empty-text="暂无品牌">
          <el-table-column prop="name" label="品牌名称" min-width="140" />
          <el-table-column label="商品数" width="90" align="center">
            <template #default="{ row }">{{ row.productCount }}</template>
          </el-table-column>
          <el-table-column label="状态" width="86" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
          <el-table-column v-if="canManage" label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="editBrand(row)">编辑</el-button>
              <el-button link type="danger" size="small" @click="removeBrand(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <el-dialog v-model="catVisible" :title="catForm.id ? '编辑分类' : '新增分类'" width="480px" :close-on-click-modal="false">
      <el-form ref="catFormRef" :model="catForm" :rules="catRules" label-width="86px">
        <el-form-item label="上级分类">
          <el-select v-model="catForm.parentId" placeholder="不选则为一级分类" clearable style="width: 100%">
            <el-option v-for="c in catOptions" :key="c.id" :label="c.label" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="分类名称" prop="name">
          <el-input v-model.trim="catForm.name" maxlength="60" show-word-limit />
        </el-form-item>
        <el-form-item label="分类编码">
          <el-input v-model.trim="catForm.code" placeholder="可选，如 DRINK" maxlength="30" />
        </el-form-item>
        <div class="grid grid-2">
          <el-form-item label="排序">
            <el-input-number v-model="catForm.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="catForm.status">
              <el-radio value="active">启用</el-radio>
              <el-radio value="inactive">停用</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="catVisible = false">取消</el-button>
        <el-button type="primary" :loading="catSaving" @click="saveCat">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="brandVisible" :title="brandForm.id ? '编辑品牌' : '新增品牌'" width="480px" :close-on-click-modal="false">
      <el-form ref="brandFormRef" :model="brandForm" :rules="brandRules" label-width="86px">
        <el-form-item label="品牌名称" prop="name">
          <el-input v-model.trim="brandForm.name" maxlength="60" show-word-limit />
        </el-form-item>
        <el-form-item label="Logo 地址">
          <el-input v-model.trim="brandForm.logoUrl" placeholder="可选，图片 URL" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="brandForm.status">
            <el-radio value="active">启用</el-radio>
            <el-radio value="inactive">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="brandForm.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="brandVisible = false">取消</el-button>
        <el-button type="primary" :loading="brandSaving" @click="saveBrand">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { productApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('product:manage'))
const categories = ref<any[]>([])
const brands = ref<any[]>([])
const catLoading = ref(false)
const brandLoading = ref(false)

const catVisible = ref(false)
const catSaving = ref(false)
const catFormRef = ref()
const catForm = reactive<any>({ id: null, name: '', parentId: null, code: '', sort: 0, status: 'active' })
const catRules = { name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }] }

const catOptions = computed(() => {
  const out: any[] = []
  const walk = (nodes: any[], depth: number) => {
    nodes.forEach((n) => {
      if (n.id !== catForm.id) out.push({ id: n.id, label: `${'— '.repeat(depth)}${n.name}` })
      if (n.children?.length) walk(n.children, depth + 1)
    })
  }
  walk(categories.value, 0)
  return out
})

async function loadCats() {
  catLoading.value = true
  try {
    categories.value = (await productApi.categories()) || []
  } finally {
    catLoading.value = false
  }
}
async function loadBrands() {
  brandLoading.value = true
  try {
    brands.value = (await productApi.brands()) || []
  } finally {
    brandLoading.value = false
  }
}

function openCat(parent: any) {
  Object.assign(catForm, { id: null, name: '', parentId: parent ? parent.id : null, code: '', sort: 0, status: 'active' })
  catVisible.value = true
}
function editCat(row: any) {
  Object.assign(catForm, { id: row.id, name: row.name, parentId: row.parentId ?? null, code: row.code || '', sort: row.sort ?? 0, status: row.status || 'active' })
  catVisible.value = true
}
async function saveCat() {
  await catFormRef.value.validate()
  catSaving.value = true
  try {
    const payload: any = { name: catForm.name, parentId: catForm.parentId || null, code: catForm.code || null, sort: catForm.sort, status: catForm.status }
    if (catForm.id) await productApi.updateCategory(catForm.id, payload)
    else await productApi.createCategory(payload)
    ElMessage.success('分类已保存')
    catVisible.value = false
    loadCats()
  } finally {
    catSaving.value = false
  }
}
async function removeCat(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除分类「${row.name}」吗？存在子分类或关联商品时无法删除。`, '删除分类', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await productApi.deleteCategory(row.id)
  ElMessage.success('分类已删除')
  loadCats()
}

const brandVisible = ref(false)
const brandSaving = ref(false)
const brandFormRef = ref()
const brandForm = reactive<any>({ id: null, name: '', logoUrl: '', status: 'active', remark: '' })
const brandRules = { name: [{ required: true, message: '请输入品牌名称', trigger: 'blur' }] }
function openBrand() {
  Object.assign(brandForm, { id: null, name: '', logoUrl: '', status: 'active', remark: '' })
  brandVisible.value = true
}
function editBrand(row: any) {
  Object.assign(brandForm, { id: row.id, name: row.name, logoUrl: row.logoUrl || '', status: row.status || 'active', remark: row.remark || '' })
  brandVisible.value = true
}
async function saveBrand() {
  await brandFormRef.value.validate()
  brandSaving.value = true
  try {
    const payload = { name: brandForm.name, logoUrl: brandForm.logoUrl || null, status: brandForm.status, remark: brandForm.remark || null }
    if (brandForm.id) await productApi.updateBrand(brandForm.id, payload)
    else await productApi.createBrand(payload)
    ElMessage.success('品牌已保存')
    brandVisible.value = false
    loadBrands()
  } finally {
    brandSaving.value = false
  }
}
async function removeBrand(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除品牌「${row.name}」吗？有关联商品时无法删除。`, '删除品牌', { type: 'warning', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await productApi.deleteBrand(row.id)
  ElMessage.success('品牌已删除')
  loadBrands()
}

onMounted(() => {
  loadCats()
  loadBrands()
})
</script>

<style scoped>
.tree-node {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 6px;
  padding-right: 4px;
  min-width: 0;
}
.tree-ops {
  opacity: 0.9;
  white-space: nowrap;
}
:deep(.el-tree-node__content) {
  height: 38px;
  border-radius: 8px;
}
</style>
