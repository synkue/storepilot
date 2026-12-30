<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>商品管理</h2>
        <p>维护商品 SPU / SKU、条码、价格与上下架状态，支持 CSV 批量导入导出</p>
      </div>
      <div class="actions">
        <el-button :icon="Download" @click="downloadTpl">下载模板</el-button>
        <el-button :icon="Upload" @click="importVisible = true">批量导入</el-button>
        <el-button :icon="Document" :loading="exporting" @click="exportCsv">导出 CSV</el-button>
        <el-button v-if="auth.hasPerm('product:manage')" type="primary" :icon="Plus" @click="$router.push('/products/new')">新建商品</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="商品名称 / 编码 / 条码" clearable style="width: 240px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.categoryId" placeholder="全部分类" clearable filterable style="width: 160px" @change="search">
          <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-select v-model="query.brandId" placeholder="全部品牌" clearable filterable style="width: 140px" @change="search">
          <el-option v-for="b in brands" :key="b.id" :label="b.name" :value="b.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
          <el-option label="在售" value="active" />
          <el-option label="停售" value="inactive" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无商品，点击右上角新建商品" style="width: 100%">
        <el-table-column label="商品" min-width="250">
          <template #default="{ row }">
            <div class="flex">
              <el-image v-if="row.images?.length" :src="row.images[0]" fit="cover" class="thumb" />
              <div v-else class="thumb thumb-ph"><el-icon><Picture /></el-icon></div>
              <div class="grow">
                <div class="flex" style="gap: 6px">
                  <b class="ellipsis" style="cursor: pointer" @click="openDetail(row.id)">{{ row.name }}</b>
                  <el-tag v-if="row.isWeighed" size="small" type="warning" effect="plain">称重</el-tag>
                </div>
                <div class="muted mono">{{ row.code }} · {{ row.unit }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="categoryName" label="分类" width="120" show-overflow-tooltip />
        <el-table-column prop="brandName" label="品牌" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.brandName || '-' }}</template>
        </el-table-column>
        <el-table-column label="SKU" width="72" align="center">
          <template #default="{ row }"><el-tag size="small" effect="plain" round>{{ row.skuCount }}</el-tag></template>
        </el-table-column>
        <el-table-column label="售价区间" width="140" align="right">
          <template #default="{ row }">
            <span class="money" v-if="row.minPrice === row.maxPrice">¥{{ money(row.minPrice) }}</span>
            <span class="money" v-else>¥{{ money(row.minPrice) }} ~ {{ money(row.maxPrice) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="86" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '在售' : '停售' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="145">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">查看</el-button>
            <template v-if="auth.hasPerm('product:manage')">
              <el-button link type="primary" size="small" @click="$router.push(`/products/${row.id}/edit`)">编辑</el-button>
              <el-button link :type="row.status === 'active' ? 'warning' : 'success'" size="small" @click="toggleStatus(row)">
                {{ row.status === 'active' ? '停售' : '上架' }}
              </el-button>
              <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
            </template>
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

    <!-- 商品详情 -->
    <el-drawer v-model="detailVisible" title="商品详情" size="640px">
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <template v-else-if="detail">
        <div class="flex" style="align-items: flex-start; gap: 14px">
          <el-image v-if="detail.images?.length" :src="detail.images[0]" fit="cover" style="width: 96px; height: 96px; border-radius: 10px" :preview-src-list="detail.images" />
          <div class="grow">
            <div style="font-size: 17px; font-weight: 700">{{ detail.name }}</div>
            <div class="muted mono mt8">{{ detail.code }} · {{ detail.categoryName }} · {{ detail.brandName || '无品牌' }}</div>
            <div class="flex wrap mt8">
              <el-tag size="small" :type="detail.status === 'active' ? 'success' : 'info'">{{ detail.status === 'active' ? '在售' : '停售' }}</el-tag>
              <el-tag size="small" type="info" effect="plain">单位：{{ detail.unit }}<template v-if="detail.auxUnit">（辅助单位 {{ detail.auxUnit }} × {{ detail.unitRatio }}）</template></el-tag>
              <el-tag v-if="detail.isWeighed" size="small" type="warning" effect="plain">称重商品</el-tag>
              <el-tag v-for="t in detail.tags || []" :key="t" size="small" effect="plain">{{ t }}</el-tag>
            </div>
          </div>
        </div>
        <div class="section-title">商品描述</div>
        <div class="text-2" style="line-height: 1.7">{{ detail.description || '暂无描述' }}</div>
        <div class="section-title">SKU 与条码（{{ detail.skus?.length || 0 }}）</div>
        <el-table :data="detail.skus || []" size="small" border>
          <el-table-column label="SKU" min-width="170">
            <template #default="{ row }">
              <b>{{ row.name }}</b>
              <div class="muted mono">{{ row.code }}</div>
              <div v-if="row.specs?.length" class="muted" style="font-size: 12px">
                <span v-for="(s, i) in row.specs" :key="i">{{ s.name }}：{{ s.value }} </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="售价 / 会员价 / 参考进价" width="150" align="right">
            <template #default="{ row }">
              <div class="money">¥{{ money(row.salePrice) }}</div>
              <div class="muted">会员 ¥{{ money(row.memberPrice) }}</div>
              <div class="muted">进价 ¥{{ money(row.purchasePrice) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="条码" min-width="150">
            <template #default="{ row }">
              <div v-for="b in row.barcodes || []" :key="b.id" class="mono">
                {{ b.barcode }}
                <el-tag v-if="b.isPrimary" size="small" effect="plain" style="margin-left: 2px">主</el-tag>
              </div>
              <span v-if="!row.barcodes?.length" class="muted">-</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="66" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status === 'active' ? '在售' : '停售' }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
        <div class="mt16" style="text-align: right">
          <el-button v-if="auth.hasPerm('product:manage')" type="primary" :icon="Edit" @click="detailVisible = false; $router.push(`/products/${detail.id}/edit`)">编辑商品</el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="批量导入商品（CSV）" width="600px" @closed="importResult = null">
      <div class="tip-box mb12">
        请先下载导入模板并按列填写。系统会逐行校验编码、条码、价格与分类，校验失败的行会在下方列出原因且不会入库；重复编码和重复条码会被拒绝。
      </div>
      <el-upload
        drag
        :action="'/api/v1/products/import'"
        :headers="uploadHeaders"
        name="file"
        accept=".csv"
        :show-file-list="false"
        :before-upload="beforeImport"
        :on-success="onImportSuccess"
        :on-error="onImportError"
      >
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">将 CSV 文件拖到此处，或 <em>点击上传</em></div>
        <template #tip><div class="el-upload__tip">仅支持 .csv 文件，编码 UTF-8</div></template>
      </el-upload>
      <template v-if="importResult">
        <el-alert
          class="mt12"
          :type="importResult.failedCount ? 'warning' : 'success'"
          :title="`导入完成：成功 ${importResult.successCount} 行，失败 ${importResult.failedCount} 行`"
          :closable="false"
          show-icon
        />
        <el-table v-if="importResult.errors?.length" :data="importResult.errors" size="small" class="mt12" max-height="220">
          <el-table-column prop="row" label="行号" width="70" />
          <el-table-column prop="message" label="失败原因" />
        </el-table>
      </template>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" plain @click="downloadTpl">下载模板</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { RefreshLeft, Search, Plus, Download, Upload, Document, Edit } from '@element-plus/icons-vue'
import { productApi } from '@/api'
import { download } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { dt, money } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const categories = ref<any[]>([])
const brands = ref<any[]>([])
const query = reactive<any>({ keyword: '', categoryId: undefined, brandId: undefined, status: undefined, page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const res: any = await productApi.spus(clean(query))
    list.value = res.items || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}
function clean(o: any) {
  const r: any = {}
  Object.keys(o).forEach((k) => {
    if (o[k] !== '' && o[k] !== null && o[k] !== undefined) r[k] = o[k]
  })
  return r
}
function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', categoryId: undefined, brandId: undefined, status: undefined, page: 1 })
  load()
}

async function loadOptions() {
  try {
    const [c, b] = await Promise.all([productApi.categoriesFlat(), productApi.brands()])
    categories.value = c || []
    brands.value = b || []
  } catch {
    /* 选项加载失败已由拦截器提示 */
  }
}

async function toggleStatus(row: any) {
  const next = row.status === 'active' ? 'inactive' : 'active'
  try {
    await ElMessageBox.confirm(`确定将「${row.name}」${next === 'active' ? '上架' : '停售'}吗？`, '状态变更', { type: 'warning' })
  } catch {
    return
  }
  await productApi.changeSpuStatus(row.id, next)
  ElMessage.success('状态已更新')
  load()
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`删除商品「${row.name}」后将不可恢复；存在历史采购、销售或库存记录的商品不允许删除。确定继续吗？`, '删除商品', {
      type: 'warning',
      confirmButtonText: '确认删除',
      confirmButtonClass: 'el-button--danger'
    })
  } catch {
    return
  }
  await productApi.deleteSpu(row.id)
  ElMessage.success('商品已删除')
  load()
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await productApi.spu(id)
  } finally {
    detailLoading.value = false
  }
}

const exporting = ref(false)
async function exportCsv() {
  exporting.value = true
  try {
    await download('/products/export', clean({ keyword: query.keyword, categoryId: query.categoryId, status: query.status }), '商品列表.csv')
  } finally {
    exporting.value = false
  }
}
function downloadTpl() {
  download('/products/import-template', undefined, '商品导入模板.csv')
}

const importVisible = ref(false)
const importResult = ref<any>(null)
const uploadHeaders = { Authorization: 'Bearer ' + auth.token }
function beforeImport(file: any) {
  if (!file.name.toLowerCase().endsWith('.csv')) {
    ElMessage.error('仅支持 .csv 文件')
    return false
  }
  importResult.value = null
  return true
}
function onImportSuccess(res: any) {
  if (res && res.code === 0) {
    importResult.value = res.data
    if (res.data.failedCount === 0) ElMessage.success('商品导入成功')
    loadOptions()
    load()
  } else {
    ElMessage.error(res?.message || '导入失败')
  }
}
function onImportError(err: any) {
  let msg = '导入失败，请检查文件格式'
  try {
    msg = JSON.parse(err.message).message || msg
  } catch {
    /* ignore */
  }
  ElMessage.error(msg)
}

onMounted(() => {
  loadOptions()
  load()
})
watch(() => route.query._t, load)
</script>

<style scoped>
.thumb {
  width: 42px;
  height: 42px;
  border-radius: 9px;
  flex-shrink: 0;
  background: #f8fafc;
}
.thumb-ph {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #cbd5e1;
  font-size: 18px;
  border: 1px dashed #e2e8f0;
}
</style>
