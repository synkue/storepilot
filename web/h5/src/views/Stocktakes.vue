<template>
  <div class="page-scroll with-tab">
    <div class="row-between" style="margin-bottom: 10px">
      <div class="chips grow">
        <button v-for="f in filters" :key="f.value" class="chip" :class="{ active: status === f.value }" @click="switchStatus(f.value)">
          {{ f.label }}
        </button>
      </div>
    </div>

    <button v-if="canManage" class="btn btn-primary btn-block btn-lg" style="margin-bottom: 12px" @click="openCreate">
      <span style="font-size: 20px; line-height: 1">＋</span> 新建盘点任务
    </button>

    <div v-if="loading && !list.length" class="loading-block"><div class="spinner"></div><span>正在加载盘点任务…</span></div>

    <template v-else>
      <div v-if="error" class="error-box">
        <span>⚠️</span>
        <span class="grow">{{ error }}</span>
        <button class="btn btn-sm btn-soft" @click="load">重试</button>
      </div>

      <div v-if="list.length">
        <div v-for="st in list" :key="st.id" class="doc-card" @click="router.push(`/stocktakes/${st.id}`)">
          <div class="doc-head">
            <div class="grow">
              <div class="item-title">{{ st.name }}</div>
              <div class="doc-no">{{ st.stocktakeNo }} · {{ st.warehouseName || st.storeName }}</div>
            </div>
            <span class="tag" :class="tagClass(statusOf(STOCKTAKE_STATUS, st.status)[1])">{{ statusOf(STOCKTAKE_STATUS, st.status)[0] }}</span>
          </div>
          <div class="doc-meta">
            <div><span class="k">盘点进度</span>{{ st.countedCount ?? 0 }} / {{ st.itemCount ?? 0 }} 项</div>
            <div><span class="k">差异金额</span><span class="mono" :class="Math.abs(Number(st.diffAmount || 0)) > 0.001 ? 'orange bold' : ''">¥{{ money(st.diffAmount) }}</span></div>
            <div><span class="k">创建人</span>{{ st.createdByName || '-' }}</div>
            <div><span class="k">创建时间</span>{{ dt(st.createdAt) }}</div>
          </div>
          <div class="row-between" style="margin-top: 10px">
            <span class="faint small">{{ st.status === 'counting' ? '点击进入录入实盘数量' : st.status === 'pending_review' ? '已提交复核，等待审批人处理' : '点击查看盘点明细与记录' }}</span>
            <span class="chevron">›</span>
          </div>
        </div>
      </div>
      <div v-else-if="!error" class="empty">
        <div class="empty-icon">📋</div>
        <div class="empty-title">{{ status ? '该状态下暂无盘点任务' : '暂无盘点任务' }}</div>
        <div class="empty-desc">{{ canManage ? '点击上方按钮创建盘任务，录入实盘数量后提交复核' : '请联系有盘点权限的同事创建盘点任务' }}</div>
      </div>

      <div v-if="list.length < total" style="margin-top: 12px">
        <button class="btn btn-block btn-soft" :disabled="loadingMore" @click="loadMore">{{ loadingMore ? '加载中…' : '加载更多' }}</button>
      </div>
    </template>

    <Sheet v-model="createVisible" title="新建盘点任务">
      <div v-if="!warehouses.length" class="notice-box">
        <span>⚠️</span>
        <span>当前门店暂无可用的启用仓库，请先在 PC 管理端维护仓库信息。</span>
      </div>
      <template v-else>
        <div class="field">
          <label class="field-label">盘点仓库 <span class="red">*</span></label>
          <select v-model="form.warehouseId" class="input">
            <option v-for="w in warehouses" :key="w.id" :value="w.id">{{ w.name }}（{{ w.type === 'central' ? '中心仓' : '门店仓' }}）</option>
          </select>
        </div>
        <div class="field">
          <label class="field-label">任务名称 <span class="red">*</span></label>
          <input v-model.trim="form.name" class="input" maxlength="100" placeholder="如 月末全盘" />
        </div>
        <div class="field">
          <label class="field-label">备注</label>
          <textarea v-model="form.remark" class="input" maxlength="200" placeholder="选填，如盘点原因、参与人员"></textarea>
        </div>
        <div class="notice-box info">
          <span>ℹ️</span>
          <span>默认纳入该仓库全部在售商品及有库存商品，创建后可在盘点详情中继续追加商品。</span>
        </div>
      </template>
      <template #footer>
        <button class="btn" @click="createVisible = false">取消</button>
        <button class="btn btn-primary" :disabled="creating || !warehouses.length" @click="create">{{ creating ? '创建中…' : '创建并开始盘点' }}</button>
      </template>
    </Sheet>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import Sheet from '@/components/Sheet.vue'
import { inventoryApi, orgApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { STOCKTAKE_STATUS, dt, money, statusOf, tagClass } from '@/utils/format'
import { errMsg, toast } from '@/utils/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('inventory:manage'))

const filters = [
  { label: '全部', value: '' },
  { label: '盘点中', value: 'counting' },
  { label: '待复核', value: 'pending_review' },
  { label: '已通过', value: 'approved' },
  { label: '已驳回', value: 'rejected' }
]
const status = ref<string>(typeof route.query.status === 'string' ? route.query.status : '')
const loading = ref(false)
const loadingMore = ref(false)
const error = ref('')
const list = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10

const createVisible = ref(false)
const creating = ref(false)
const warehouses = ref<any[]>([])
const form = reactive<any>({ warehouseId: null, name: '', remark: '' })

async function load() {
  loading.value = true
  error.value = ''
  page.value = 1
  try {
    const res: any = await inventoryApi.stocktakes({ storeId: auth.storeId, status: status.value || undefined, page: 1, pageSize })
    list.value = res?.items || []
    total.value = res?.total || 0
  } catch (e: any) {
    error.value = errMsg(e, '盘点任务加载失败')
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadMore() {
  if (loadingMore.value) return
  loadingMore.value = true
  try {
    const next = page.value + 1
    const res: any = await inventoryApi.stocktakes({ storeId: auth.storeId, status: status.value || undefined, page: next, pageSize })
    list.value = [...list.value, ...(res?.items || [])]
    total.value = res?.total || total.value
    page.value = next
  } catch (e: any) {
    toast(errMsg(e, '加载更多失败'))
  } finally {
    loadingMore.value = false
  }
}

function switchStatus(v: string) {
  if (status.value === v) return
  status.value = v
  load()
}

async function openCreate() {
  if (!canManage.value) {
    toast('当前角色没有盘点管理权限')
    return
  }
  form.name = `${dayjs().format('YYYY-MM-DD')} 库存盘点`
  form.remark = ''
  form.warehouseId = null
  createVisible.value = true
  try {
    const ws: any[] = (await orgApi.warehouseOptions(auth.storeId)) || []
    warehouses.value = ws.filter((w) => w.status !== 'disabled' || ws.every((x) => x.status === 'disabled'))
    if (warehouses.value.length) form.warehouseId = warehouses.value[0].id
  } catch (e: any) {
    warehouses.value = []
    toast(errMsg(e, '仓库加载失败'))
  }
}

async function create() {
  if (!form.warehouseId) {
    toast('请选择盘点仓库')
    return
  }
  if (!form.name) {
    toast('请输入盘点任务名称')
    return
  }
  if (creating.value) return
  creating.value = true
  try {
    const res: any = await inventoryApi.createStocktake({
      warehouseId: form.warehouseId,
      name: form.name,
      remark: form.remark || null
    })
    createVisible.value = false
    toast('盘点任务已创建', 'success')
    if (res?.header?.id) router.push(`/stocktakes/${res.header.id}`)
    else load()
  } finally {
    creating.value = false
  }
}

watch(
  () => auth.storeId,
  () => load()
)

onMounted(async () => {
  await load()
  if (route.query.create === '1') {
    router.replace({ path: '/stocktakes', query: route.query.status ? { status: route.query.status } : {} })
    openCreate()
  }
})
</script>
