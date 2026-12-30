<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>{{ isEdit ? '编辑商品' : '新建商品' }}</h2>
        <p>维护商品基础信息、图片与 SKU 规格；条码需全局唯一（4-32 位字母、数字、下划线或短横线）</p>
      </div>
      <div class="actions">
        <el-button @click="$router.push('/products')">返回列表</el-button>
        <el-button type="primary" :loading="saving" :icon="Check" @click="submit">保存商品</el-button>
      </div>
    </div>

    <el-skeleton v-if="loading" :rows="10" animated />
    <el-form v-else ref="formRef" :model="form" :rules="rules" label-position="top">
      <div class="sp-card">
        <div class="card-title">基础信息</div>
        <div class="grid grid-3">
          <el-form-item label="商品编码" prop="code">
            <el-input v-model.trim="form.code" placeholder="如 SP033，租户内唯一" maxlength="60" />
          </el-form-item>
          <el-form-item label="商品名称" prop="name" class="span-2">
            <el-input v-model.trim="form.name" placeholder="如 农夫山泉饮用天然水" maxlength="120" show-word-limit />
          </el-form-item>
          <el-form-item label="商品分类" prop="categoryId">
            <el-select v-model="form.categoryId" placeholder="请选择分类" filterable style="width: 100%">
              <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="品牌">
            <el-select v-model="form.brandId" placeholder="可选" clearable filterable style="width: 100%">
              <el-option v-for="b in brands" :key="b.id" :label="b.name" :value="b.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="基本单位" prop="unit">
            <el-input v-model.trim="form.unit" placeholder="瓶 / 袋 / 盒 / 件" maxlength="20" />
          </el-form-item>
          <el-form-item label="辅助单位">
            <el-input v-model.trim="form.auxUnit" placeholder="可选，如 箱" maxlength="20" />
          </el-form-item>
          <el-form-item label="单位换算比例">
            <el-input-number v-model="form.unitRatio" :min="0" :precision="2" :controls="false" placeholder="如 1 箱 = 12 瓶填 12" style="width: 100%" />
          </el-form-item>
          <el-form-item label="税率（%）">
            <el-input-number v-model="form.taxRate" :min="0" :max="100" :precision="2" :controls="false" placeholder="可选" style="width: 100%" />
          </el-form-item>
          <el-form-item label="商品状态">
            <el-radio-group v-model="form.status">
              <el-radio value="active">在售</el-radio>
              <el-radio value="inactive">停售</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="称重商品">
            <el-switch v-model="form.isWeighed" active-text="是" inactive-text="否" />
          </el-form-item>
          <el-form-item label="商品标签" class="span-2">
            <el-select v-model="form.tags" multiple filterable allow-create default-first-option placeholder="输入后回车添加标签，如 新品 / 热销" style="width: 100%" />
          </el-form-item>
          <el-form-item label="商品描述" class="span-3">
            <el-input v-model="form.description" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="商品卖点、规格说明等" />
          </el-form-item>
          <el-form-item label="商品图片" class="span-3">
            <div class="img-list">
              <div v-for="(img, i) in form.images" :key="img" class="img-item">
                <el-image :src="img" fit="cover" style="width: 100%; height: 100%; border-radius: 9px" :preview-src-list="form.images" :initial-index="i" />
                <span class="img-del" @click="form.images.splice(i, 1)"><el-icon><Close /></el-icon></span>
              </div>
              <el-upload :show-file-list="false" accept="image/*" :http-request="uploadImage" :before-upload="beforeImage">
                <div class="img-add" :class="{ loading: uploading }">
                  <el-icon><Plus /></el-icon>
                  <span>{{ uploading ? '上传中' : '上传图片' }}</span>
                </div>
              </el-upload>
            </div>
            <div class="muted" style="font-size: 12px">支持 jpg / png / gif / webp / bmp，单张不超过 5MB</div>
          </el-form-item>
        </div>
      </div>

      <div class="sp-card mt12">
        <div class="card-title">
          销售规格（SKU）
          <el-button type="primary" plain size="small" :icon="Plus" @click="addSku">添加 SKU</el-button>
        </div>
        <el-empty v-if="!form.skus.length" description="至少添加一个 SKU" :image-size="70" />
        <div v-for="(sku, idx) in form.skus" :key="sku._key" class="sku-card">
          <div class="sku-head">
            <b>SKU {{ idx + 1 }}</b>
            <span v-if="sku.id" class="muted mono">ID {{ sku.id }}</span>
            <el-button v-if="form.skus.length > 1" link type="danger" size="small" :icon="Delete" @click="form.skus.splice(idx, 1)">移除</el-button>
          </div>
          <div class="grid grid-4">
            <el-form-item label="SKU 编码" required>
              <el-input v-model.trim="sku.code" placeholder="如 SP033-01" maxlength="60" />
            </el-form-item>
            <el-form-item label="SKU 名称" required class="span-2">
              <el-input v-model.trim="sku.name" placeholder="规格完整名称" maxlength="160" />
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="sku.status" style="width: 100%">
                <el-option label="在售" value="active" />
                <el-option label="停售" value="inactive" />
              </el-select>
            </el-form-item>
            <el-form-item label="规格名">
              <el-input v-model.trim="sku.specName" placeholder="规格" maxlength="30" />
            </el-form-item>
            <el-form-item label="规格值">
              <el-input v-model.trim="sku.specValue" placeholder="如 500ml / 12 瓶" maxlength="60" />
            </el-form-item>
            <el-form-item label="销售价（元）" required>
              <el-input-number v-model="sku.salePrice" :min="0" :precision="2" :step="0.5" controls-position="right" style="width: 100%" />
            </el-form-item>
            <el-form-item label="参考进价（元）" required>
              <el-input-number v-model="sku.purchasePrice" :min="0" :precision="2" :step="0.5" controls-position="right" style="width: 100%" />
            </el-form-item>
            <el-form-item label="会员价（元）">
              <el-input-number v-model="sku.memberPrice" :min="0" :precision="2" :step="0.5" :controls="false" placeholder="可选" style="width: 100%" />
            </el-form-item>
            <el-form-item label="单位">
              <el-input v-model.trim="sku.unit" :placeholder="form.unit || '默认同商品单位'" maxlength="20" />
            </el-form-item>
            <el-form-item label="默认供应商">
              <el-select v-model="sku.defaultSupplierId" placeholder="可选" clearable filterable style="width: 100%">
                <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="称重">
              <el-switch v-model="sku.isWeighed" />
            </el-form-item>
            <el-form-item label="主条码">
              <el-input v-model.trim="sku.primaryBarcode" placeholder="扫码枪录入或手工填写" maxlength="32" />
            </el-form-item>
            <el-form-item label="其他条码" class="span-2">
              <el-select v-model="sku.secondaryBarcodes" multiple filterable allow-create default-first-option placeholder="输入条码后回车添加，可多个" style="width: 100%" />
            </el-form-item>
          </div>
        </div>
      </div>

      <div class="sp-card mt12" style="position: sticky; bottom: 0; display: flex; justify-content: flex-end; gap: 10px">
        <el-button @click="$router.push('/products')">取消</el-button>
        <el-button type="primary" :loading="saving" :icon="Check" @click="submit">保存商品</el-button>
      </div>
    </el-form>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type UploadRawFile, type UploadRequestOptions } from 'element-plus'
import { Check, Delete, Plus } from '@element-plus/icons-vue'
import { productApi, supplierApi } from '@/api'
import { uploadFile } from '@/api/http'

const route = useRoute()
const router = useRouter()
const isEdit = computed(() => !!route.params.id)
const loading = ref(false)
const saving = ref(false)
const uploading = ref(false)
const formRef = ref()
const categories = ref<any[]>([])
const brands = ref<any[]>([])
const suppliers = ref<any[]>([])
let keySeed = 1

function newSku(unit = '') {
  return {
    _key: keySeed++,
    id: null as number | null,
    code: '',
    name: '',
    specName: '规格',
    specValue: '',
    primaryBarcode: '',
    secondaryBarcodes: [] as string[],
    salePrice: 0 as number | null,
    purchasePrice: 0 as number | null,
    memberPrice: null as number | null,
    unit,
    isWeighed: false,
    defaultSupplierId: null as number | null,
    status: 'active'
  }
}

const form = reactive<any>({
  code: '',
  name: '',
  categoryId: null,
  brandId: null,
  unit: '件',
  auxUnit: '',
  unitRatio: null,
  description: '',
  images: [] as string[],
  taxRate: null,
  isWeighed: false,
  tags: [] as string[],
  status: 'active',
  skus: [newSku()]
})

const rules = {
  code: [{ required: true, message: '请输入商品编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入商品名称', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择商品分类', trigger: 'change' }],
  unit: [{ required: true, message: '请输入基本单位', trigger: 'blur' }]
}

function addSku() {
  const sku = newSku(form.unit)
  // 自动生成 SKU 编码建议
  if (form.code) sku.code = `${form.code}-${String(form.skus.length + 1).padStart(2, '0')}`
  form.skus.push(sku)
}

async function load() {
  loading.value = true
  try {
    const [cats, brs] = await Promise.all([productApi.categoriesFlat(), productApi.brands()])
    categories.value = cats || []
    brands.value = brs || []
    try {
      suppliers.value = (await supplierApi.options()) || []
    } catch {
      suppliers.value = []
    }
    if (isEdit.value) {
      const d: any = await productApi.spu(Number(route.params.id))
      Object.assign(form, {
        code: d.code,
        name: d.name,
        categoryId: d.categoryId,
        brandId: d.brandId ?? null,
        unit: d.unit,
        auxUnit: d.auxUnit || '',
        unitRatio: d.unitRatio ?? null,
        description: d.description || '',
        images: d.images || [],
        taxRate: d.taxRate ?? null,
        isWeighed: !!d.isWeighed,
        tags: d.tags || [],
        status: d.status || 'active',
        skus: (d.skus || []).map((s: any) => {
          const specs: any[] = Array.isArray(s.specs) ? s.specs : []
          const first = specs[0] || {}
          const rest = specs.slice(1).map((x: any) => x.value).filter(Boolean)
          return {
            _key: keySeed++,
            id: s.id,
            code: s.code,
            name: s.name,
            specName: first.name || '规格',
            specValue: [first.value, ...rest].filter(Boolean).join(' / '),
            primaryBarcode: s.primaryBarcode || '',
            secondaryBarcodes: (s.barcodes || []).filter((b: any) => !b.isPrimary).map((b: any) => b.barcode),
            salePrice: Number(s.salePrice),
            purchasePrice: Number(s.purchasePrice),
            memberPrice: s.memberPrice === null || s.memberPrice === undefined ? null : Number(s.memberPrice),
            unit: s.unit || d.unit,
            isWeighed: !!s.isWeighed,
            defaultSupplierId: s.defaultSupplierId ?? null,
            status: s.status || 'active'
          }
        })
      })
      if (!form.skus.length) form.skus = [newSku(form.unit)]
    }
  } finally {
    loading.value = false
  }
}

function beforeImage(file: UploadRawFile) {
  if (!file.type.startsWith('image/')) {
    ElMessage.error('只能上传图片文件')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('图片大小不能超过 5MB')
    return false
  }
  return true
}
async function uploadImage(opts: UploadRequestOptions) {
  uploading.value = true
  try {
    const res = await uploadFile(opts.file as File)
    form.images.push(res.url)
    ElMessage.success('图片已上传')
  } finally {
    uploading.value = false
  }
}

function validateSkus(): string | null {
  if (!form.skus.length) return '至少需要一个 SKU'
  const codes = new Set<string>()
  const barcodes = new Set<string>()
  for (let i = 0; i < form.skus.length; i++) {
    const s = form.skus[i]
    const label = `SKU ${i + 1}`
    if (!s.code) return `${label} 缺少 SKU 编码`
    if (codes.has(s.code.toLowerCase())) return `${label} 的 SKU 编码「${s.code}」重复`
    codes.add(s.code.toLowerCase())
    if (!s.name) return `${label} 缺少 SKU 名称`
    if (s.salePrice === null || s.salePrice === undefined || s.salePrice < 0) return `${label} 的销售价不合法`
    if (s.purchasePrice === null || s.purchasePrice === undefined || s.purchasePrice < 0) return `${label} 的参考进价不合法`
    const all: string[] = []
    if (s.primaryBarcode) all.push(s.primaryBarcode)
    ;(s.secondaryBarcodes || []).forEach((b: string) => b && all.push(b))
    for (const b of all) {
      if (!/^[A-Za-z0-9_-]{4,32}$/.test(b)) return `${label} 的条码「${b}」格式不正确`
      if (barcodes.has(b)) return `${label} 的条码「${b}」与其他 SKU 重复`
      barcodes.add(b)
    }
  }
  return null
}

async function submit() {
  if (saving.value) return
  try {
    await formRef.value.validate()
  } catch {
    ElMessage.warning('请完善必填项')
    return
  }
  const skuErr = validateSkus()
  if (skuErr) {
    ElMessage.warning(skuErr)
    return
  }
  const payload: any = {
    code: form.code,
    name: form.name,
    categoryId: form.categoryId,
    brandId: form.brandId || null,
    unit: form.unit,
    auxUnit: form.auxUnit || null,
    unitRatio: form.unitRatio ?? null,
    description: form.description || null,
    images: form.images,
    taxRate: form.taxRate ?? null,
    isWeighed: form.isWeighed,
    tags: form.tags,
    status: form.status,
    skus: form.skus.map((s: any) => ({
      id: s.id || undefined,
      code: s.code,
      name: s.name,
      specs: s.specValue ? [{ name: s.specName || '规格', value: s.specValue }] : [],
      primaryBarcode: s.primaryBarcode || null,
      secondaryBarcodes: s.secondaryBarcodes || [],
      salePrice: s.salePrice,
      purchasePrice: s.purchasePrice,
      memberPrice: s.memberPrice ?? null,
      unit: s.unit || form.unit,
      isWeighed: s.isWeighed,
      defaultSupplierId: s.defaultSupplierId || null,
      status: s.status
    }))
  }
  saving.value = true
  try {
    if (isEdit.value) {
      await productApi.updateSpu(Number(route.params.id), payload)
      ElMessage.success('商品已更新')
    } else {
      await productApi.createSpu(payload)
      ElMessage.success('商品已创建')
    }
    router.push('/products')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.span-2 {
  grid-column: span 2;
}
.span-3 {
  grid-column: span 3;
}
.img-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}
.img-item {
  width: 88px;
  height: 88px;
  position: relative;
  border-radius: 9px;
}
.img-del {
  position: absolute;
  top: -7px;
  right: -7px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #ef4444;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 12px;
  border: 2px solid #fff;
}
.img-add {
  width: 88px;
  height: 88px;
  border: 1px dashed #cbd5e1;
  border-radius: 9px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
}
.img-add:hover {
  border-color: var(--sp-primary);
  color: var(--sp-primary);
}
.sku-card {
  border: 1px solid #e8ecf5;
  background: #fbfcff;
  border-radius: 11px;
  padding: 12px 14px 2px;
  margin-bottom: 12px;
}
.sku-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
  font-size: 13px;
}
.sku-head .el-button {
  margin-left: auto;
}
.sku-card :deep(.el-form-item) {
  margin-bottom: 12px;
}
@media (max-width: 1100px) {
  .grid-4 {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .span-3 {
    grid-column: span 2;
  }
}
</style>
