<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>发券记录</h2>
        <p>记录每一张已发放优惠券的券码、归属会员、有效期与核销状态；未使用的券可撤销作废</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="auth.hasPerm('marketing:view')" type="primary" plain :icon="Ticket" @click="$router.push('/marketing/coupons')">返回优惠券</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="券码 / 会员姓名 / 手机号 / 券名称" clearable style="width: 250px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option v-for="(v, k) in COUPON_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-tag v-if="query.couponId" closable type="primary" effect="plain" @close="clearCouponFilter">仅看优惠券 #{{ query.couponId }}</el-tag>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无发券记录" style="width: 100%">
        <el-table-column label="券码" width="170">
          <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
        </el-table-column>
        <el-table-column label="优惠券" min-width="170">
          <template #default="{ row }">
            <b>{{ row.couponName }}</b>
            <div class="muted" style="font-size: 12px">
              {{ row.couponType === 'cash' ? '满' + money(row.couponMinAmount) + '减' + money(row.couponFaceValue) : '折扣 ' + (Number(row.couponFaceValue) * 10).toFixed(1) + ' 折' }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="会员" min-width="140">
          <template #default="{ row }"><b>{{ row.memberName }}</b><div class="muted" style="font-size: 12px">{{ maskPhone(row.memberPhone) }}</div></template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }"><el-tag size="small" :type="statusOf(COUPON_STATUS, row.status)[1]">{{ statusOf(COUPON_STATUS, row.status)[0] }}</el-tag></template>
        </el-table-column>
        <el-table-column label="发放时间" width="140"><template #default="{ row }">{{ dt(row.receivedAt) }}</template></el-table-column>
        <el-table-column label="有效期至" width="140"><template #default="{ row }">{{ dt(row.expireAt) }}</template></el-table-column>
        <el-table-column label="核销时间 / 订单" min-width="180">
          <template #default="{ row }">
            <template v-if="row.usedAt">{{ dt(row.usedAt) }}<div class="muted mono" style="font-size: 12px">订单 #{{ row.orderId }}</div></template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canManage && row.status === 'unused'" link type="danger" size="small" @click="revoke(row)">撤销</el-button>
            <span v-else class="muted">—</span>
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
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, RefreshLeft, Search, Ticket } from '@element-plus/icons-vue'
import { marketingApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { COUPON_STATUS, dt, money, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const canManage = computed(() => auth.hasPerm('marketing:manage'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive<any>({ keyword: '', status: undefined, couponId: undefined, page: 1, pageSize: 10 })

function maskPhone(p?: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.status) params.status = query.status
    if (query.couponId) params.couponId = query.couponId
    const res: any = await marketingApi.grants(params)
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
  Object.assign(query, { keyword: '', status: undefined, couponId: undefined, page: 1 })
  if (route.query.couponId) router.replace({ path: '/marketing/grants' })
  load()
}
function clearCouponFilter() {
  query.couponId = undefined
  router.replace({ path: '/marketing/grants' })
  search()
}

async function revoke(row: any) {
  try {
    await ElMessageBox.confirm(`确定撤销券码 ${row.code} 吗？撤销后该券不可再使用，且不返还已发放数量。`, '撤销优惠券', { type: 'warning' })
  } catch {
    return
  }
  await marketingApi.revoke(row.id)
  ElMessage.success('优惠券已撤销')
  load()
}

onMounted(() => {
  if (route.query.couponId) query.couponId = Number(route.query.couponId)
  load()
})
watch(
  () => route.query.couponId,
  (v) => {
    query.couponId = v ? Number(v) : undefined
    query.page = 1
    load()
  }
)
</script>
