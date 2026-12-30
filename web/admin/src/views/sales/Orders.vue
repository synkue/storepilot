<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>销售订单</h2>
        <p>查看订单、商品明细、支付记录与退款记录；支持整单 / 部分退款并按原支付方式退回</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="订单号 / 会员姓名 / 手机号" clearable style="width: 230px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option v-for="(v, k) in ORDER_STATUS" :key="k" :label="v[0]" :value="k" />
        </el-select>
        <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 250px" @change="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无销售订单" style="width: 100%">
        <el-table-column label="订单号" width="180">
          <template #default="{ row }"><span class="mono">{{ row.orderNo }}</span></template>
        </el-table-column>
        <el-table-column prop="storeName" label="门店" min-width="150" show-overflow-tooltip />
        <el-table-column label="会员" min-width="120">
          <template #default="{ row }">
            <template v-if="row.memberId"><b>{{ row.memberName }}</b><div class="muted" style="font-size: 12px">{{ maskPhone(row.memberPhone) }}</div></template>
            <span v-else class="muted">散客</span>
          </template>
        </el-table-column>
        <el-table-column label="应收 / 优惠" width="130" align="right">
          <template #default="{ row }">
            <div class="money">¥{{ money(row.payableAmount) }}</div>
            <div class="muted" style="font-size: 12px">优惠 ¥{{ money(Number(row.discountAmount || 0) + Number(row.couponAmount || 0) + Number(row.pointsAmount || 0)) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusOf(ORDER_STATUS, row.status)[1]">{{ statusOf(ORDER_STATUS, row.status)[0] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="cashierName" label="收银员" width="92" />
        <el-table-column label="下单时间" width="140">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">详情</el-button>
            <el-button v-if="canRefund && ['paid', 'partially_refunded'].includes(row.status)" link type="danger" size="small" @click="openRefund(row.id)">退款</el-button>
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

    <!-- 订单详情 -->
    <el-drawer v-model="detailVisible" :title="order ? `订单 ${order.orderNo}` : '订单详情'" size="780px">
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <template v-else-if="order">
        <div class="flex-between mb12">
          <div class="flex">
            <el-tag :type="statusOf(ORDER_STATUS, order.status)[1]">{{ statusOf(ORDER_STATUS, order.status)[0] }}</el-tag>
            <el-tag v-if="order.memberId" type="primary" effect="plain">会员：{{ order.memberName }}</el-tag>
            <el-tag v-else type="info" effect="plain">散客</el-tag>
          </div>
          <el-button v-if="canRefund && ['paid', 'partially_refunded'].includes(order.status)" type="danger" plain size="small" :icon="RefreshLeft" @click="openRefund(order.id)">发起退款</el-button>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">门店</div><div class="v">{{ order.storeName }}</div></div>
          <div class="desc-item"><div class="k">收银员 / 班次</div><div class="v">{{ order.cashierName }} · {{ order.shiftNo || '—' }}</div></div>
          <div class="desc-item"><div class="k">下单时间</div><div class="v">{{ dt(order.createdAt) }}</div></div>
          <div class="desc-item"><div class="k">商品原价 / 数量</div><div class="v">¥{{ money(order.totalAmount) }} · {{ qty(order.totalQty) }} 件</div></div>
          <div class="desc-item"><div class="k">促销及等级优惠</div><div class="v red">-¥{{ money(order.discountAmount) }}</div></div>
          <div class="desc-item"><div class="k">优惠券 / 积分抵扣</div><div class="v red">-¥{{ money(order.couponAmount) }} / -¥{{ money(order.pointsAmount) }}</div></div>
          <div class="desc-item"><div class="k">应收金额 / 已退款</div><div class="v"><b class="money">¥{{ money(order.payableAmount) }}</b> <span class="red">/ ¥{{ money(order.refundedAmount) }}</span></div></div>
          <div class="desc-item"><div class="k">实收 / 找零</div><div class="v">¥{{ money(order.receivedAmount) }} / ¥{{ money(order.changeAmount) }}</div></div>
          <div class="desc-item"><div class="k">积分获得 / 使用</div><div class="v">+{{ order.pointsEarned || 0 }} / -{{ order.pointsUsed || 0 }}</div></div>
          <div class="desc-item"><div class="k">备注</div><div class="v">{{ order.remark || '—' }}</div></div>
        </div>

        <div class="section-title">商品明细</div>
        <el-table :data="order.items || []" size="small" border>
          <el-table-column label="商品" min-width="180">
            <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }}</div></template>
          </el-table-column>
          <el-table-column label="原价" width="80" align="right"><template #default="{ row }">¥{{ money(row.listPrice) }}</template></el-table-column>
          <el-table-column label="数量" width="70" align="right"><template #default="{ row }">{{ qty(row.qty) }}</template></el-table-column>
          <el-table-column label="优惠" width="80" align="right"><template #default="{ row }"><span class="red">-¥{{ money(Number(row.discountAmount || 0) + Number(row.couponAmount || 0)) }}</span></template></el-table-column>
          <el-table-column label="实付" width="86" align="right"><template #default="{ row }"><span class="money">¥{{ money(row.payableAmount) }}</span></template></el-table-column>
          <el-table-column label="已退" width="86" align="right">
            <template #default="{ row }"><span :class="Number(row.refundedQty) > 0 ? 'red' : 'muted'">{{ qty(row.refundedQty) }}</span></template>
          </el-table-column>
        </el-table>

        <div class="section-title">支付记录</div>
        <el-table :data="order.payments || []" size="small" border empty-text="无支付记录">
          <el-table-column label="支付方式" width="100"><template #default="{ row }">{{ row.methodName || methodLabel(row.method) }}</template></el-table-column>
          <el-table-column label="支付金额" width="96" align="right"><template #default="{ row }">¥{{ money(row.amount) }}</template></el-table-column>
          <el-table-column label="实收 / 找零" width="120" align="right"><template #default="{ row }">¥{{ money(row.tenderedAmount) }} / ¥{{ money(row.changeAmount) }}</template></el-table-column>
          <el-table-column label="已退金额" width="90" align="right"><template #default="{ row }"><span :class="Number(row.refundedAmount) > 0 ? 'red' : ''">¥{{ money(row.refundedAmount) }}</span></template></el-table-column>
          <el-table-column label="支付时间" min-width="130"><template #default="{ row }">{{ dt(row.paidAt || row.createdAt) }}</template></el-table-column>
        </el-table>

        <div class="section-title">退款记录（{{ refunds.length }}）</div>
        <el-table :data="refunds" size="small" border empty-text="暂无退款">
          <el-table-column label="退款单号" width="180"><template #default="{ row }"><span class="mono">{{ row.refundNo }}</span></template></el-table-column>
          <el-table-column label="类型" width="70"><template #default="{ row }">{{ row.type === 'full' ? '整单退' : row.type === 'partial' ? '部分退' : row.type }}</template></el-table-column>
          <el-table-column label="退款金额" width="96" align="right"><template #default="{ row }"><span class="money red">¥{{ money(row.amount) }}</span></template></el-table-column>
          <el-table-column label="退回方式" min-width="130">
            <template #default="{ row }"><span v-for="(p, i) in row.payments || []" :key="i">{{ p.methodName || methodLabel(p.method) }} ¥{{ money(p.amount) }}<template v-if="i < row.payments.length - 1">；</template></span></template>
          </el-table-column>
          <el-table-column label="操作人 / 时间" min-width="150"><template #default="{ row }">{{ row.operatorName }}<div class="muted" style="font-size: 12px">{{ dt(row.createdAt) }}</div></template></el-table-column>
        </el-table>
      </template>
    </el-drawer>

    <!-- 退款 -->
    <el-dialog v-model="refundVisible" title="订单退款" width="720px" :close-on-click-modal="false">
      <el-skeleton v-if="refundLoading" :rows="6" animated />
      <template v-else-if="refundOrder">
        <div class="tip-box mb12">
          请选择需要退货的商品与数量（可部分退货）。退款金额按商品实付金额比例计算，并按原支付方式原路退回；勾选“退回库存”后商品会重新入库。提交带幂等键，重复提交不会重复退款。
        </div>
        <div class="refund-order-info">
          <span>订单号 <b class="mono">{{ refundOrder.orderNo }}</b></span>
          <span>应收 <b class="money">¥{{ money(refundOrder.payableAmount) }}</b></span>
          <span>已退 <b class="money red">¥{{ money(refundOrder.refundedAmount) }}</b></span>
        </div>
        <el-table :data="refundRows" size="small" border>
          <el-table-column label="商品" min-width="190">
            <template #default="{ row }">
              <b>{{ row.skuName }}</b>
              <div class="muted" style="font-size: 12px">实付 ¥{{ money(row.payableAmount) }} / {{ qty(row.qty) }} 件 · 已退 {{ qty(row.refundedQty) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="可退数量" width="86" align="right">
            <template #default="{ row }">{{ qty(row.remaining) }}</template>
          </el-table-column>
          <el-table-column label="本次退货数量" width="150" align="center">
            <template #default="{ row }">
              <el-input-number v-model="row.refundQty" :min="0" :max="Number(row.remaining)" :precision="3" :controls="false" size="small" :disabled="Number(row.remaining) <= 0" style="width: 118px" />
            </template>
          </el-table-column>
          <el-table-column label="预计退款" width="100" align="right">
            <template #default="{ row }"><span class="money">¥{{ money(estimateRefund(row)) }}</span></template>
          </el-table-column>
        </el-table>
        <el-form label-width="86px" class="mt12">
          <el-form-item label="退回库存">
            <el-switch v-model="refundRestock" active-text="退货入库" inactive-text="不回库（如报损）" />
          </el-form-item>
          <el-form-item label="退款原因">
            <el-input v-model="refundReason" type="textarea" :rows="2" maxlength="255" placeholder="如 顾客退货 / 商品质量问题" />
          </el-form-item>
        </el-form>
        <div class="flex-between" style="padding: 0 0 0 86px">
          <span class="muted">预计退款合计（以服务端按比例分摊计算为准）</span>
          <b class="money red" style="font-size: 18px">¥{{ money(estimateTotal) }}</b>
        </div>
      </template>
      <template #footer>
        <el-button @click="refundVisible = false">取消</el-button>
        <el-button type="danger" :loading="refundSubmitting" :disabled="!refundItemsValid" @click="submitRefund">确认退款 ¥{{ money(estimateTotal) }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { salesApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { METHOD_LABEL, ORDER_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const auth = useAuthStore()
const route = useRoute()
const canRefund = computed(() => auth.hasPerm('sale:refund'))
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const dates = ref<[string, string] | null>(null)
const query = reactive<any>({ keyword: '', status: undefined, page: 1, pageSize: 10 })

function maskPhone(p?: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}
function methodLabel(m: string) {
  return METHOD_LABEL[m] || m
}

async function load() {
  loading.value = true
  try {
    const params: any = { page: query.page, pageSize: query.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (query.keyword) params.keyword = query.keyword
    if (query.status) params.status = query.status
    if (dates.value?.length === 2) {
      params.startDate = dates.value[0]
      params.endDate = dates.value[1]
    }
    const res: any = await salesApi.orders(params)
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
  dates.value = null
  load()
}

// ---------------- 详情 ----------------
const detailVisible = ref(false)
const detailLoading = ref(false)
const order = ref<any>(null)
const refunds = ref<any[]>([])

async function openDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  order.value = null
  refunds.value = []
  try {
    order.value = await salesApi.order(id)
    try {
      const r: any = await salesApi.refunds({ orderId: id, page: 1, pageSize: 50 })
      refunds.value = r.items || []
    } catch {
      refunds.value = []
    }
  } finally {
    detailLoading.value = false
  }
}

// ---------------- 退款 ----------------
const refundVisible = ref(false)
const refundLoading = ref(false)
const refundSubmitting = ref(false)
const refundOrder = ref<any>(null)
const refundRows = ref<any[]>([])
const refundRestock = ref(true)
const refundReason = ref('')
let refundIdemKey = ''

function newIdemKey() {
  try {
    return crypto.randomUUID()
  } catch {
    return 'refund-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10)
  }
}

async function openRefund(orderId: number) {
  refundVisible.value = true
  refundLoading.value = true
  refundIdemKey = newIdemKey()
  refundRestock.value = true
  refundReason.value = ''
  try {
    const o: any = await salesApi.order(orderId)
    refundOrder.value = o
    refundRows.value = (o.items || []).map((it: any) => {
      const remaining = Math.max(0, Math.round((Number(it.qty) - Number(it.refundedQty || 0)) * 1000) / 1000)
      return {
        orderItemId: it.id,
        skuName: it.skuName,
        qty: Number(it.qty),
        refundedQty: Number(it.refundedQty || 0),
        payableAmount: Number(it.payableAmount),
        remaining,
        refundQty: 0
      }
    })
  } finally {
    refundLoading.value = false
  }
}

function estimateRefund(row: any) {
  // 近似估算：按商品实付均价 × 本次退货数量展示，最终以服务端按比例分摊为准
  const q = Number(row.refundQty || 0)
  if (q <= 0 || row.remaining <= 0) return 0
  // 商品已退部分后剩余实付金额 = 实付 - 已退数量 × 均价；这里按 实付/数量 近似
  const unit = Number(row.payableAmount) / Number(row.qty || 1)
  return Math.round(Math.min(unit * q, Number(row.payableAmount)) * 100) / 100
}
const estimateTotal = computed(() => Math.round(refundRows.value.reduce((s: number, r: any) => s + estimateRefund(r), 0) * 100) / 100)
const refundItemsValid = computed(() => refundRows.value.some((r: any) => Number(r.refundQty) > 0))

async function submitRefund() {
  const items = refundRows.value.filter((r: any) => Number(r.refundQty) > 0).map((r: any) => ({ orderItemId: r.orderItemId, qty: Number(r.refundQty) }))
  if (!items.length || !refundOrder.value) return
  refundSubmitting.value = true
  try {
    const res: any = await salesApi.createRefund({ orderId: refundOrder.value.id, items, restock: refundRestock.value, reason: refundReason.value || undefined, clientRequestId: refundIdemKey })
    ElMessage.success(`退款成功：¥${money(res.amount)}，已按原支付方式退回`)
    refundVisible.value = false
    load()
    if (detailVisible.value && order.value?.id === refundOrder.value.id) openDetail(refundOrder.value.id)
  } catch {
    refundIdemKey = newIdemKey()
  } finally {
    refundSubmitting.value = false
  }
}

onMounted(() => {
  load()
  const id = route.query.id ? Number(route.query.id) : null
  if (id) openDetail(id)
})
watch(() => [auth.storeId, route.query._t], load)
</script>

<style scoped>
.refund-order-info {
  display: flex;
  gap: 22px;
  flex-wrap: wrap;
  background: #f8fafc;
  border-radius: 10px;
  padding: 10px 14px;
  margin-bottom: 12px;
  font-size: 13px;
  color: #475569;
}
</style>
