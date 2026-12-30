<template>
  <div class="pos">
    <!-- 顶部信息栏 -->
    <div class="pos-top">
      <div class="flex">
        <div class="pos-logo">POS</div>
        <div>
          <div class="pos-store">{{ currentStore?.name || '未选择门店' }}</div>
          <div class="pos-sub">
            <template v-if="shift">
              <el-tag size="small" type="success" effect="dark" round>{{ shift.live ? '当班中' : '班次进行中' }}</el-tag>
              <span class="mono">{{ shift.shiftNo }}</span> · {{ shift.cashierName }}
            </template>
            <template v-else>
              <el-tag size="small" type="warning" effect="plain" round>未开班</el-tag>
              <span>收银结算时将自动建班，也可手动开班管理备用金</span>
            </template>
          </div>
        </div>
      </div>
      <div class="flex wrap right-actions">
        <el-button :icon="List" @click="openHolds">挂单 / 取单</el-button>
        <el-button v-if="shift" :icon="Clock" @click="openCloseShift">交班</el-button>
        <el-button v-else :icon="Clock" @click="openShiftDialog">开班</el-button>
        <el-button :icon="Refresh" circle @click="reloadProducts" />
      </div>
    </div>

    <div class="pos-body">
      <!-- 商品区 -->
      <div class="pos-products">
        <div class="pos-search">
          <el-input
            ref="scanInputRef"
            v-model="keyword"
            size="large"
            placeholder="扫码枪扫描条码 / 输入商品名称、编码、条码后回车"
            clearable
            :prefix-icon="Search"
            @keyup.enter="onSearchEnter"
            @input="onKeywordInput"
          />
        </div>
        <div class="cat-chips">
          <span class="chip" :class="{ active: categoryId === undefined }" @click="pickCategory(undefined)">全部</span>
          <span v-for="c in categories" :key="c.id" class="chip" :class="{ active: categoryId === c.id }" @click="pickCategory(c.id)">{{ c.name }}</span>
        </div>
        <div v-loading="productLoading" class="product-grid">
          <div v-for="p in products" :key="p.id" class="product-card" @click="addToCart(p)">
            <div class="p-name">{{ p.name }}</div>
            <div class="p-meta">
              <span class="mono">{{ p.specText || p.skuCode }}</span>
              <span class="p-unit">{{ p.unit }}</span>
            </div>
            <div class="p-bottom">
              <span class="p-price">¥{{ money(p.salePrice) }}</span>
              <span v-if="p.memberPrice && Number(p.memberPrice) < Number(p.salePrice)" class="p-member">会员 ¥{{ money(p.memberPrice) }}</span>
              <span class="p-add"><el-icon><Plus /></el-icon></span>
            </div>
          </div>
          <el-empty v-if="!productLoading && !products.length" description="未找到商品，请更换关键字或分类" :image-size="80" style="grid-column: 1 / -1" />
        </div>
      </div>

      <!-- 购物车区 -->
      <div class="pos-cart">
        <!-- 会员 -->
        <div class="cart-member">
          <template v-if="member">
            <div class="m-avatar">{{ (member.name || '会').slice(0, 1) }}</div>
            <div class="grow">
              <div class="flex" style="gap: 6px">
                <b>{{ member.name }}</b>
                <el-tag size="small" effect="plain" round>{{ member.levelName }} · {{ Number(member.levelDiscount || 1) < 1 ? (Number(member.levelDiscount) * 10).toFixed(1) + ' 折' : '无折扣' }}</el-tag>
              </div>
              <div class="muted" style="font-size: 12px">积分 {{ member.points }} · 余额 ¥{{ money(member.balance) }} · 手机 {{ maskPhone(member.phone) }}</div>
            </div>
            <el-button link type="primary" @click="clearMember">更换</el-button>
          </template>
          <template v-else>
            <div class="m-avatar ghost"><el-icon><User /></el-icon></div>
            <div class="grow">
              <div class="muted" style="font-size: 12.5px">散客结算（未选择会员）</div>
              <div style="font-size: 13px">选择会员可享受等级折扣、积分抵扣与优惠券</div>
            </div>
            <el-button type="primary" plain size="small" @click="openMemberDialog">选择会员</el-button>
          </template>
        </div>

        <!-- 明细 -->
        <div class="cart-lines">
          <div v-if="!cart.length" class="cart-empty">
            <el-icon :size="34"><ShoppingCart /></el-icon>
            <div>购物车为空</div>
            <span>点击左侧商品或扫码添加</span>
          </div>
          <div v-for="(it, idx) in cart" :key="it.skuId" class="cart-line">
            <div class="grow">
              <div class="cl-name">{{ it.name }}</div>
              <div class="cl-meta">
                <span>¥{{ money(it.salePrice) }} × {{ qty(it.qty) }}{{ it.unit }}</span>
                <el-tag v-if="lineOf(it.skuId)?.appliedPromotions?.length" size="small" type="danger" effect="light" style="margin-left: 4px">{{ lineOf(it.skuId).appliedPromotions[0] }}</el-tag>
              </div>
            </div>
            <div class="stepper">
              <button @click="changeQty(idx, -1)">−</button>
              <input :value="it.qty" inputmode="decimal" @change="onQtyInput(idx, ($event.target as HTMLInputElement).value)" />
              <button @click="changeQty(idx, 1)">+</button>
            </div>
            <div class="cl-amount">
              <div class="money">¥{{ money(linePayable(it)) }}</div>
              <div v-if="lineDiscount(it) > 0" class="cl-disc">-¥{{ money(lineDiscount(it)) }}</div>
            </div>
            <button class="cl-del" title="移除" @click="cart.splice(idx, 1)"><el-icon><Close /></el-icon></button>
          </div>
        </div>

        <!-- 优惠设置 -->
        <div class="cart-opts">
          <div class="opt-row">
            <span class="opt-label">优惠券</span>
            <el-select
              v-model="couponCode"
              :disabled="!member"
              :placeholder="member ? '选择可用优惠券' : '选择会员后可用'"
              clearable
              size="small"
              style="flex: 1"
            >
              <el-option v-for="g in memberCoupons" :key="g.id" :label="`${g.couponName}（${g.couponType === 'cash' ? '满' + money(g.couponMinAmount) + '减' + money(g.couponFaceValue) : (Number(g.couponFaceValue) * 10).toFixed(1) + '折'}）`" :value="g.code" />
            </el-select>
          </div>
          <div class="opt-row">
            <span class="opt-label">积分抵扣</span>
            <el-input-number v-model="pointsToUse" :min="0" :max="member ? Number(member.points) : 0" :step="100" :precision="0" :disabled="!member || !Number(member.points)" size="small" controls-position="right" style="width: 130px" />
            <span class="muted" style="font-size: 12px">共 {{ member?.points || 0 }} 分{{ preview ? `，${preview.pointsRate || 100} 分抵 1 元` : '' }}</span>
          </div>
          <div class="opt-row">
            <span class="opt-label">整单优惠</span>
            <el-input-number v-model="manualDiscount" :min="0" :max="maxManualDiscount" :precision="2" :step="1" size="small" controls-position="right" style="width: 130px" />
            <span class="muted" style="font-size: 12px">店长手工抹零 / 让利，将记录到订单与审计</span>
          </div>
        </div>

        <!-- 合计 -->
        <div class="cart-summary">
          <div class="sum-row"><span>商品原价（{{ totalQtyText }}）</span><span>¥{{ money(summary.totalAmount) }}</span></div>
          <div v-if="summary.promotionAmount > 0" class="sum-row"><span>商品促销优惠</span><span class="red">-¥{{ money(summary.promotionAmount) }}</span></div>
          <div v-if="summary.memberDiscountAmount > 0" class="sum-row"><span>会员等级折扣</span><span class="red">-¥{{ money(summary.memberDiscountAmount) }}</span></div>
          <div v-if="summary.orderPromotionAmount > 0" class="sum-row"><span>整单促销优惠</span><span class="red">-¥{{ money(summary.orderPromotionAmount) }}</span></div>
          <div v-if="summary.manualDiscountAmount > 0" class="sum-row"><span>整单手工优惠</span><span class="red">-¥{{ money(summary.manualDiscountAmount) }}</span></div>
          <div v-if="summary.couponAmount > 0" class="sum-row"><span>优惠券抵扣 <em v-if="summary.couponName">「{{ summary.couponName }}」</em></span><span class="red">-¥{{ money(summary.couponAmount) }}</span></div>
          <div v-if="summary.pointsAmount > 0" class="sum-row"><span>积分抵扣（{{ summary.pointsUsed }} 分）</span><span class="red">-¥{{ money(summary.pointsAmount) }}</span></div>
          <div class="sum-total">
            <span>应付金额</span>
            <b>¥{{ money(payable) }}</b>
          </div>
          <div v-if="previewError" class="preview-err"><el-icon><WarningFilled /></el-icon> {{ previewError }}</div>
        </div>

        <!-- 操作 -->
        <div class="cart-actions">
          <el-button size="large" :icon="Delete" :disabled="!cart.length" @click="clearCart">清空</el-button>
          <el-button size="large" :icon="Clock" :disabled="!cart.length" @click="holdCart">挂单</el-button>
          <el-button type="primary" size="large" class="pay-btn" :loading="previewing" :disabled="!cart.length || !!previewError || !currentStore" @click="openPay">
            结算 ¥{{ money(payable) }}
          </el-button>
        </div>
      </div>
    </div>

    <!-- 会员选择 -->
    <el-dialog v-model="memberVisible" title="选择会员" width="620px" append-to-body>
      <div class="toolbar">
        <el-input v-model="memberKeyword" placeholder="输入手机号 / 姓名 / 会员号搜索，回车查询" clearable style="width: 320px" @keyup.enter="searchMembers" @clear="searchMembers" />
        <el-button type="primary" :icon="Search" @click="searchMembers">搜索</el-button>
      </div>
      <el-table v-loading="memberLoading" :data="memberOptions" size="small" max-height="320" empty-text="未找到匹配的会员，请确认手机号或在会员管理中新建">
        <el-table-column label="会员" min-width="150">
          <template #default="{ row }"><b>{{ row.name }}</b><div class="muted" style="font-size: 12px">{{ maskPhone(row.phone) }} · {{ row.memberNo }}</div></template>
        </el-table-column>
        <el-table-column prop="levelName" label="等级" width="90" />
        <el-table-column prop="points" label="积分" width="72" align="right" />
        <el-table-column label="余额" width="86" align="right"><template #default="{ row }">¥{{ money(row.balance) }}</template></el-table-column>
        <el-table-column label="操作" width="76" align="center">
          <template #default="{ row }"><el-button link type="primary" size="small" @click="pickMember(row)">选择</el-button></template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 收款 -->
    <el-dialog v-model="payVisible" title="收款结算" width="560px" :close-on-click-modal="false" @closed="onPayClosed">
      <div class="pay-head">
        <div>
          <div class="muted">应付金额</div>
          <div class="pay-amount">¥{{ money(payable) }}</div>
        </div>
        <div class="pay-remain">
          <div class="muted">已收 ¥{{ money(paidSum) }}</div>
          <div :class="remain === 0 ? 'green' : remain > 0 ? 'orange' : 'red'" style="font-weight: 700">
            {{ remain === 0 ? '金额已收齐' : remain > 0 ? '还差 ¥' + money(remain) : '超出应收 ¥' + money(-remain) }}
          </div>
        </div>
      </div>
      <div class="pay-quick">
        <button v-for="m in quickMethods" :key="m.value" class="pay-method" :disabled="m.value === 'balance' && (!member || Number(member.balance) < remain)" @click="appendPayment(m.value)">
          <el-icon><component :is="m.icon" /></el-icon>{{ m.label }}
        </button>
      </div>
      <div class="pay-lines">
        <div v-for="(p, idx) in payments" :key="idx" class="pay-line">
          <el-select v-model="p.method" size="small" style="width: 120px">
            <el-option v-for="m in quickMethods" :key="m.value" :label="m.label" :value="m.value" />
          </el-select>
          <el-input-number v-model="p.amount" :min="0" :precision="2" size="small" :controls="false" style="width: 110px" placeholder="收款金额" />
          <template v-if="p.method === 'cash'">
            <span class="muted" style="font-size: 12px">实收现金</span>
            <el-input-number v-model="p.tenderedAmount" :min="0" :precision="2" size="small" :controls="false" style="width: 110px" />
          </template>
          <span v-else class="muted" style="font-size: 12px; flex: 1"></span>
          <el-button link type="danger" :icon="Delete" @click="payments.splice(idx, 1)" />
        </div>
        <el-button plain size="small" :icon="Plus" @click="appendPayment('cash')">添加支付方式</el-button>
      </div>
      <div v-if="cashChange > 0" class="cash-change">现金找零：<b>¥{{ money(cashChange) }}</b></div>
      <el-alert v-if="member && payments.some((p) => p.method === 'balance') && Number(member.balance) < paidSum" type="warning" :closable="false" show-icon class="mt8" title="会员储值余额不足，请调整支付金额或支付方式" />
      <el-form label-width="64px" class="mt12">
        <el-form-item label="备注">
          <el-input v-model="remark" placeholder="可选，如 团购 / 特殊折扣原因" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="payVisible = false">取消</el-button>
        <el-button type="primary" size="large" :loading="submitting" :disabled="!canSubmitPay" @click="submitCheckout">确认收款 ¥{{ money(payable) }}</el-button>
      </template>
    </el-dialog>

    <!-- 挂单列表 -->
    <el-drawer v-model="holdsVisible" title="挂单 / 取单" size="520px">
      <div class="flex-between mb12">
        <span class="muted">挂单保留购物车商品与会员信息，取单后自动恢复</span>
        <el-button :icon="Refresh" size="small" @click="loadHolds">刷新</el-button>
      </div>
      <el-empty v-if="!holds.length" description="当前门店暂无挂单" :image-size="80" />
      <div v-for="h in holds" :key="h.id" class="hold-card">
        <div class="flex-between">
          <b class="mono">{{ h.holdNo }}</b>
          <span class="muted" style="font-size: 12px">{{ dt(h.createdAt) }}</span>
        </div>
        <div class="mt8" style="font-size: 13px">
          <span v-for="(it, i) in h.items" :key="i">{{ it.skuName }} × {{ qty(it.qty) }}<template v-if="i < h.items.length - 1">、</template></span>
        </div>
        <div class="muted mt8" style="font-size: 12px">
          会员：{{ h.memberName || '散客' }} · 收银员：{{ h.cashierName }} · 共 {{ h.items.length }} 种商品
          <template v-if="h.remark"> · 备注：{{ h.remark }}</template>
        </div>
        <div class="mt8" style="text-align: right">
          <el-button size="small" type="danger" plain :disabled="h.status !== 'held'" @click="cancelHold(h)">取消挂单</el-button>
          <el-button size="small" type="primary" :disabled="h.status !== 'held'" @click="resumeHold(h)">取单结算</el-button>
        </div>
      </div>
    </el-drawer>

    <!-- 开班 -->
    <el-dialog v-model="shiftDialogVisible" title="开班" width="420px" :close-on-click-modal="false">
      <div class="tip-box mb12">开班后您在本班的收银与退款将归集到该班次，交班时按现金收款统计应有现金并登记现金差异。</div>
      <el-form label-width="86px">
        <el-form-item label="当前门店">
          <span>{{ currentStore?.name }}</span>
        </el-form-item>
        <el-form-item label="备用金（元）">
          <el-input-number v-model="openingCash" :min="0" :precision="2" :controls="false" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shiftDialogVisible = false">稍后开班</el-button>
        <el-button type="primary" :loading="shiftSaving" @click="openShift">确认开班</el-button>
      </template>
    </el-dialog>

    <!-- 交班 -->
    <el-dialog v-model="closeVisible" title="交班结算" width="560px" :close-on-click-modal="false">
      <template v-if="shift">
        <div class="desc-grid">
          <div class="desc-item"><div class="k">班次号</div><div class="v mono">{{ shift.shiftNo }}</div></div>
          <div class="desc-item"><div class="k">收银员</div><div class="v">{{ shift.cashierName }}</div></div>
          <div class="desc-item"><div class="k">开始时间</div><div class="v">{{ dt(shift.startedAt) }}</div></div>
          <div class="desc-item"><div class="k">订单数 / 销售额</div><div class="v">{{ shift.orderCount }} 单 / ¥{{ money(shift.salesAmount) }}</div></div>
          <div class="desc-item"><div class="k">退款笔数 / 金额</div><div class="v">{{ shift.refundCount }} 笔 / ¥{{ money(shift.refundAmount) }}</div></div>
          <div class="desc-item"><div class="k">备用金</div><div class="v">¥{{ money(shift.openingCash) }}</div></div>
          <div class="desc-item"><div class="k">现金收款 / 现金退款</div><div class="v">¥{{ money(shift.cashSales) }} / ¥{{ money(shift.cashRefund) }}</div></div>
          <div class="desc-item"><div class="k">应有现金（备用金 + 现金收款 − 现金退款）</div><div class="v money">¥{{ money(shift.expectedCash) }}</div></div>
        </div>
        <el-form label-width="110px" class="mt12">
          <el-form-item label="实盘现金（元）">
            <el-input-number v-model="actualCash" :min="0" :precision="2" :controls="false" style="width: 100%" />
          </el-form-item>
          <div class="flex-between mb12" style="padding-left: 110px">
            <span class="muted">现金差异（实盘 − 应有）</span>
            <b :class="cashDiff === 0 ? 'green' : cashDiff > 0 ? 'orange' : 'red'">¥{{ money(cashDiff) }}</b>
          </div>
          <el-form-item label="交班备注">
            <el-input v-model="closeRemark" type="textarea" :rows="2" maxlength="255" placeholder="如有现金差异请说明原因" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="closeVisible = false">取消</el-button>
        <el-button type="primary" :loading="shiftSaving" @click="submitCloseShift">确认交班</el-button>
      </template>
    </el-dialog>

    <!-- 收款成功 -->
    <el-dialog v-model="successVisible" width="440px" :show-close="false" :close-on-click-modal="false" align-center>
      <div class="success-box">
        <div class="success-icon"><el-icon><Select /></el-icon></div>
        <h2>收款成功</h2>
        <div class="success-amount">¥{{ money(lastOrder?.payableAmount) }}</div>
        <div class="desc-grid" style="text-align: left; margin-top: 14px">
          <div class="desc-item"><div class="k">订单号</div><div class="v mono">{{ lastOrder?.orderNo }}</div></div>
          <div class="desc-item"><div class="k">商品数量</div><div class="v">{{ qty(lastOrder?.totalQty) }}</div></div>
          <div class="desc-item"><div class="k">实收</div><div class="v">¥{{ money(lastOrder?.receivedAmount) }}</div></div>
          <div class="desc-item"><div class="k">找零</div><div class="v">¥{{ money(lastOrder?.changeAmount) }}</div></div>
          <div class="desc-item"><div class="k">优惠合计</div><div class="v red">-¥{{ money(Number(lastOrder?.discountAmount || 0) + Number(lastOrder?.couponAmount || 0) + Number(lastOrder?.pointsAmount || 0)) }}</div></div>
          <div class="desc-item"><div class="k">会员积分</div><div class="v">{{ lastOrder?.memberId ? `本次获得 ${lastOrder?.pointsEarned || 0} 分，使用 ${lastOrder?.pointsUsed || 0} 分` : '散客未积分' }}</div></div>
        </div>
        <div class="mt16" style="display: flex; gap: 10px; justify-content: center">
          <el-button @click="viewLastOrder">查看订单</el-button>
          <el-button type="primary" @click="successVisible = false">继续收银</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Clock, Delete, List, Plus, Refresh, Search, ShoppingCart, User, WarningFilled } from '@element-plus/icons-vue'
import { marketingApi, memberApi, productApi, salesApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { dt, money, qty } from '@/utils/format'

const auth = useAuthStore()
const router = useRouter()
const currentStore = computed(() => auth.stores.find((s) => s.id === (auth.storeId || auth.stores[0]?.id)) || null)
const storeId = computed<number | null>(() => currentStore.value?.id ?? null)

// ---------------- 商品 ----------------
const keyword = ref('')
const categoryId = ref<number | undefined>(undefined)
const categories = ref<any[]>([])
const products = ref<any[]>([])
const productLoading = ref(false)
const scanInputRef = ref()
let kwTimer: number | undefined

function specText(p: any) {
  const specs: any[] = Array.isArray(p.specs) ? p.specs : []
  return specs.map((s) => s.value).filter(Boolean).join(' / ')
}

async function loadProducts() {
  productLoading.value = true
  try {
    const params: any = { limit: 60 }
    if (keyword.value.trim()) params.keyword = keyword.value.trim()
    if (categoryId.value) params.categoryId = categoryId.value
    const res: any = await productApi.skuOptions(params)
    products.value = (res || []).filter((p: any) => p.status !== 'inactive')
  } catch {
    products.value = []
  } finally {
    productLoading.value = false
  }
}
function reloadProducts() {
  loadProducts()
}
function onKeywordInput() {
  if (kwTimer) window.clearTimeout(kwTimer)
  kwTimer = window.setTimeout(loadProducts, 280)
}
async function onSearchEnter() {
  const kw = keyword.value.trim()
  if (!kw) {
    loadProducts()
    return
  }
  if (kwTimer) window.clearTimeout(kwTimer)
  await loadProducts()
  // 精确条码或唯一匹配 → 直接加入购物车
  let match = products.value.find((p) => p.barcode && p.barcode === kw)
  if (!match) {
    try {
      const more: any = await productApi.skuOptions({ keyword: kw, limit: 20 })
      products.value = (more || []).filter((p: any) => p.status !== 'inactive')
      match = products.value.find((p) => p.barcode === kw) || (products.value.length === 1 ? products.value[0] : null)
    } catch {
      /* ignore */
    }
  }
  if (match) {
    addToCart(match)
    keyword.value = ''
    loadProducts()
  }
}
function pickCategory(id: number | undefined) {
  categoryId.value = id
  loadProducts()
}

// ---------------- 购物车 ----------------
interface CartItem {
  skuId: number
  name: string
  skuCode: string
  barcode: string
  unit: string
  salePrice: number
  qty: number
  isWeighed?: boolean
}
const cart = ref<CartItem[]>([])

function addToCart(p: any) {
  const exist = cart.value.find((c) => c.skuId === p.id)
  if (exist) {
    exist.qty = round3(exist.qty + 1)
  } else {
    cart.value.push({ skuId: p.id, name: p.name, skuCode: p.skuCode, barcode: p.barcode || '', unit: p.unit || '', salePrice: Number(p.salePrice || 0), qty: 1, isWeighed: p.isWeighed })
  }
}
function round3(n: number) {
  return Math.round(n * 1000) / 1000
}
function changeQty(idx: number, delta: number) {
  const it = cart.value[idx]
  const next = round3(it.qty + delta)
  if (next <= 0) cart.value.splice(idx, 1)
  else it.qty = next
}
function onQtyInput(idx: number, v: string) {
  const n = Number(v)
  if (!isFinite(n) || n <= 0) {
    cart.value.splice(idx, 1)
  } else {
    cart.value[idx].qty = round3(n)
  }
}

// ---------------- 会员 / 优惠 ----------------
const member = ref<any>(null)
const memberVisible = ref(false)
const memberKeyword = ref('')
const memberOptions = ref<any[]>([])
const memberLoading = ref(false)
const memberCoupons = ref<any[]>([])
const couponCode = ref<string | undefined>(undefined)
const pointsToUse = ref(0)
const manualDiscount = ref(0)

function maskPhone(p: string) {
  if (!p || p.length < 7) return p || ''
  return p.slice(0, 3) + '****' + p.slice(-4)
}

async function openMemberDialog() {
  memberVisible.value = true
  memberKeyword.value = ''
  await searchMembers()
}
async function searchMembers() {
  memberLoading.value = true
  try {
    memberOptions.value = (await memberApi.lookup(memberKeyword.value.trim())) || []
  } catch {
    memberOptions.value = []
  } finally {
    memberLoading.value = false
  }
}
async function pickMember(row: any) {
  member.value = row
  memberVisible.value = false
  couponCode.value = undefined
  pointsToUse.value = 0
  await loadMemberCoupons()
  ElMessage.success(`已选择会员：${row.name}`)
}
function clearMember() {
  member.value = null
  memberCoupons.value = []
  couponCode.value = undefined
  pointsToUse.value = 0
}
async function loadMemberCoupons() {
  if (!member.value) return
  try {
    const list: any = await marketingApi.memberCoupons(member.value.id)
    memberCoupons.value = (list || []).filter((g: any) => g.status === 'unused')
  } catch {
    memberCoupons.value = []
  }
}

// ---------------- 试算 ----------------
const preview = ref<any>(null)
const previewError = ref('')
const previewing = ref(false)
let previewTimer: number | undefined
let previewSeq = 0

const payable = computed(() => {
  if (preview.value) return Number(preview.value.payableAmount || 0)
  return Math.max(0, Number(localTotal.value.toFixed(2)))
})
const localTotal = computed(() => cart.value.reduce((s, it) => s + it.salePrice * it.qty, 0))
const summary = computed(() => {
  if (preview.value) {
    return {
      totalAmount: Number(preview.value.totalAmount || 0),
      promotionAmount: Number(preview.value.promotionAmount || 0),
      memberDiscountAmount: Number(preview.value.memberDiscountAmount || 0),
      orderPromotionAmount: Number(preview.value.orderPromotionAmount || 0),
      manualDiscountAmount: Number(preview.value.manualDiscountAmount || 0),
      couponAmount: Number(preview.value.couponAmount || 0),
      pointsAmount: Number(preview.value.pointsAmount || 0),
      pointsUsed: Number(preview.value.pointsUsed || 0),
      couponName: preview.value.couponName
    }
  }
  return { totalAmount: Number(localTotal.value.toFixed(2)), promotionAmount: 0, memberDiscountAmount: 0, orderPromotionAmount: 0, manualDiscountAmount: Math.min(manualDiscount.value || 0, localTotal.value), couponAmount: 0, pointsAmount: 0, pointsUsed: 0, couponName: '' }
})
const totalQtyText = computed(() => `${qty(cart.value.reduce((s, it) => s + it.qty, 0))} 件`)
const maxManualDiscount = computed(() => Math.max(0, Number(summary.value.totalAmount - summary.value.promotionAmount - summary.value.memberDiscountAmount - summary.value.orderPromotionAmount - summary.value.couponAmount - summary.value.pointsAmount)))
const previewLines = computed<any[]>(() => preview.value?.lines || [])
function lineOf(skuId: number) {
  return previewLines.value.find((l) => l.skuId === skuId)
}
function linePayable(it: CartItem) {
  const l = lineOf(it.skuId)
  return l ? Number(l.payableAmount) : it.salePrice * it.qty
}
function lineDiscount(it: CartItem) {
  const l = lineOf(it.skuId)
  if (!l) return 0
  return Math.max(0, Number(l.discountAmount || 0) + Number(l.couponAmount || 0))
}

function buildPreviewPayload() {
  const p: any = { storeId: storeId.value, items: cart.value.map((c) => ({ skuId: c.skuId, qty: c.qty })) }
  if (member.value) p.memberId = member.value.id
  if (couponCode.value) p.couponCode = couponCode.value
  if (pointsToUse.value > 0) p.pointsToUse = pointsToUse.value
  if (manualDiscount.value > 0) p.manualDiscount = manualDiscount.value
  return p
}

async function runPreview() {
  previewSeq++
  const seq = previewSeq
  if (!cart.value.length || !storeId.value) {
    preview.value = null
    previewError.value = ''
    previewing.value = false
    return
  }
  previewing.value = true
  try {
    const res: any = await salesApi.pricePreview(buildPreviewPayload())
    if (seq !== previewSeq) return
    preview.value = res
    previewError.value = ''
    if (res.pointsUsed !== undefined && res.pointsUsed !== pointsToUse.value && pointsToUse.value > 0) {
      // 后端会按最大可用/规则修正积分使用数
      pointsToUse.value = Number(res.pointsUsed || 0)
    }
  } catch (e: any) {
    if (seq !== previewSeq) return
    preview.value = null
    previewError.value = e?.message || '计价失败，请检查优惠设置'
  } finally {
    if (seq === previewSeq) previewing.value = false
  }
}

function schedulePreview(delay = 220) {
  if (previewTimer) window.clearTimeout(previewTimer)
  previewTimer = window.setTimeout(runPreview, delay)
}

watch(
  () => [cart.value.map((c) => `${c.skuId}:${c.qty}`).join(','), member.value?.id, couponCode.value, pointsToUse.value, manualDiscount.value],
  () => {
    if (previewTimer) window.clearTimeout(previewTimer)
    previewTimer = window.setTimeout(runPreview, 220)
  }
)

function clearCart() {
  if (!cart.value.length) return
  cart.value = []
  preview.value = null
  previewError.value = ''
  pointsToUse.value = 0
  manualDiscount.value = 0
  couponCode.value = undefined
}

// ---------------- 收款 ----------------
const payVisible = ref(false)
const payments = ref<Array<{ method: string; amount: number; tenderedAmount?: number }>>([])
const remark = ref('')
const submitting = ref(false)
const successVisible = ref(false)
const lastOrder = ref<any>(null)
let clientRequestId = ''

const quickMethods = [
  { value: 'cash', label: '现金', icon: 'Money' },
  { value: 'wechat', label: '微信支付', icon: 'ChatDotRound' },
  { value: 'alipay', label: '支付宝', icon: 'Wallet' },
  { value: 'bank_card', label: '银行卡', icon: 'CreditCard' },
  { value: 'balance', label: '储值余额', icon: 'Coin' }
]

function uuid() {
  try {
    return crypto.randomUUID()
  } catch {
    return 'pos-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10)
  }
}

function newPayLine(method: string, amount: number) {
  return { method, amount: Number(amount.toFixed(2)), tenderedAmount: method === 'cash' ? Number(amount.toFixed(2)) : undefined }
}

const paidSum = computed(() => Number(payments.value.reduce((s, p) => s + Number(p.amount || 0), 0).toFixed(2)))
const remain = computed(() => Number((payable.value - paidSum.value).toFixed(2)))
const cashChange = computed(() => {
  let c = 0
  payments.value.forEach((p) => {
    if (p.method === 'cash') c += Math.max(0, Number(p.tenderedAmount || 0) - Number(p.amount || 0))
  })
  return Number(c.toFixed(2))
})
const canSubmitPay = computed(() => {
  if (Math.abs(remain.value) > 0.005) return false
  if (!payments.value.length) return false
  if (payments.value.some((p) => Number(p.amount) < 0)) return false
  if (member.value && payments.value.some((p) => p.method === 'balance') && Number(member.value.balance) < paidSum.value) return false
  return true
})

async function openPay() {
  if (previewError.value) return
  if (preview.value) {
    // 等待试算最新结果
    await runPreview()
    if (previewError.value) return
  }
  clientRequestId = uuid()
  // 默认现金整单收款
  payments.value = [newPayLine('cash', payable.value)]
  remark.value = ''
  payVisible.value = true
}
function onPayClosed() {
  payments.value = []
}
function appendPayment(method: string) {
  const remainNow = Math.max(0, remain.value)
  if (remainNow > 0) {
    payments.value.push(newPayLine(method, remainNow))
  } else {
    payments.value.push(newPayLine(method, 0))
  }
}

async function submitCheckout() {
  if (submitting.value || !canSubmitPay.value || !storeId.value) return
  const payload: any = {
    storeId: storeId.value,
    items: cart.value.map((c) => ({ skuId: c.skuId, qty: c.qty })),
    payments: payments.value.map((p) => ({ method: p.method, amount: Number(p.amount), tenderedAmount: p.method === 'cash' ? Number(p.tenderedAmount ?? p.amount) : undefined })),
    remark: remark.value || undefined,
    clientRequestId
  }
  if (member.value) payload.memberId = member.value.id
  if (couponCode.value) payload.couponCode = couponCode.value
  if (pointsToUse.value > 0) payload.pointsToUse = pointsToUse.value
  if (manualDiscount.value > 0) payload.manualDiscount = manualDiscount.value
  submitting.value = true
  try {
    const order: any = await salesApi.checkout(payload)
    lastOrder.value = order
    payVisible.value = false
    successVisible.value = true
    // 重置购物车与会员
    cart.value = []
    preview.value = null
    previewError.value = ''
    couponCode.value = undefined
    pointsToUse.value = 0
    manualDiscount.value = 0
    if (member.value) {
      try {
        member.value = await memberApi.get(member.value.id)
        await loadMemberCoupons()
      } catch {
        clearMember()
      }
    }
    loadShift()
    loadHolds()
  } catch (e: any) {
    // 失败时允许重试：若为幂等冲突/参数问题，刷新试算并换新幂等键
    clientRequestId = uuid()
    runPreview()
  } finally {
    submitting.value = false
  }
}
function viewLastOrder() {
  successVisible.value = false
  if (lastOrder.value?.id) router.push({ path: '/sales/orders', query: { id: lastOrder.value.id } })
}

// ---------------- 挂单 ----------------
const holds = ref<any[]>([])
const holdsVisible = ref(false)
async function loadHolds() {
  if (!storeId.value) return
  try {
    const res: any = await salesApi.holds({ storeId: storeId.value, status: 'held', page: 1, pageSize: 50 })
    holds.value = res.items || []
  } catch {
    holds.value = []
  }
}
async function openHolds() {
  holdsVisible.value = true
  await loadHolds()
}
async function holdCart() {
  if (!cart.value.length) return
  let remarkText = ''
  try {
    const r: any = await ElMessageBox.prompt('可选：填写挂单备注（如 顾客取货中）', '挂单', { inputPlaceholder: '备注', confirmButtonText: '确认挂单' })
    remarkText = r.value || ''
  } catch {
    return
  }
  try {
    await salesApi.createHold({
      storeId: storeId.value,
      memberId: member.value?.id || undefined,
      items: cart.value.map((c) => ({ skuId: c.skuId, qty: c.qty })),
      remark: remarkText || undefined
    })
    ElMessage.success('挂单成功')
    clearCart()
    if (member.value) clearMember()
    loadHolds()
  } catch {
    /* ignore */
  }
}
async function resumeHold(h: any) {
  try {
    const res: any = await salesApi.resumeHold(h.id)
    cart.value = (res.items || []).map((it: any) => ({ skuId: it.skuId, name: it.skuName, skuCode: it.skuCode, barcode: it.barcode, unit: it.unit, salePrice: Number(it.listPrice || 0), qty: Number(it.qty) }))
    if (res.memberId) {
      try {
        member.value = await memberApi.get(res.memberId)
        couponCode.value = undefined
        pointsToUse.value = 0
        await loadMemberCoupons()
      } catch {
        clearMember()
      }
    } else {
      clearMember()
    }
    holdsVisible.value = false
    ElMessage.success('已取回挂单，购物车已恢复')
  } catch {
    /* ignore */
  }
}
async function cancelHold(h: any) {
  try {
    await ElMessageBox.confirm(`确定取消挂单 ${h.holdNo} 吗？`, '取消挂单', { type: 'warning' })
  } catch {
    return
  }
  try {
    await salesApi.cancelHold(h.id)
    ElMessage.success('挂单已取消')
    loadHolds()
  } catch {
    /* ignore */
  }
}

// ---------------- 班次 ----------------
const shift = ref<any>(null)
const shiftDialogVisible = ref(false)
const openingCash = ref(0)
const closeVisible = ref(false)
const actualCash = ref(0)
const closeRemark = ref('')
const shiftSaving = ref(false)
const cashDiff = computed(() => Number((Number(actualCash.value || 0) - Number(shift.value?.expectedCash || 0)).toFixed(2)))

async function loadShift() {
  if (!storeId.value) return
  try {
    const res: any = await salesApi.currentShift(storeId.value)
    shift.value = res || null
  } catch {
    shift.value = null
  }
}
function openShiftDialog() {
  openingCash.value = 0
  shiftDialogVisible.value = true
}
async function openShift() {
  shiftSaving.value = true
  try {
    shift.value = await salesApi.openShift({ storeId: storeId.value, openingCash: Number(openingCash.value || 0) })
    shiftDialogVisible.value = false
    ElMessage.success('开班成功')
  } finally {
    shiftSaving.value = false
  }
}
function openCloseShift() {
  actualCash.value = Number(shift.value?.expectedCash || 0)
  closeRemark.value = ''
  closeVisible.value = true
}
async function submitCloseShift() {
  if (!shift.value) return
  shiftSaving.value = true
  try {
    const res: any = await salesApi.closeShift(shift.value.id, { actualCash: Number(actualCash.value || 0), remark: closeRemark.value || undefined })
    ElMessage.success(`交班成功，现金差异 ¥${money(res.cashDiff)}`)
    closeVisible.value = false
    shift.value = null
  } finally {
    shiftSaving.value = false
  }
}

onMounted(async () => {
  if (!storeId.value) {
    ElMessage.warning('当前账号未授权任何门店，无法使用收银台')
    return
  }
  try {
    categories.value = (await productApi.categoriesFlat()) || []
  } catch {
    categories.value = []
  }
  loadProducts()
  loadShift()
  loadHolds()
  await nextTick()
  scanInputRef.value?.focus?.()
})
onBeforeUnmount(() => {
  if (kwTimer) window.clearTimeout(kwTimer)
  if (previewTimer) window.clearTimeout(previewTimer)
})
watch(storeId, () => {
  clearCart()
  clearMember()
  shift.value = null
  loadProducts()
  loadShift()
  loadHolds()
})
</script>

<style scoped>
.pos {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #f1f4fa;
  overflow: hidden;
}
.pos-top {
  height: 64px;
  flex-shrink: 0;
  background: #fff;
  border-bottom: 1px solid #e8ecf5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 18px;
  gap: 12px;
}
.pos-logo {
  width: 40px;
  height: 40px;
  border-radius: 11px;
  background: linear-gradient(135deg, #4f46e5, #22d3ee);
  color: #fff;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  letter-spacing: 0.5px;
}
.pos-store {
  font-size: 15px;
  font-weight: 700;
  line-height: 1.3;
}
.pos-sub {
  font-size: 12px;
  color: #64748b;
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}
.pos-body {
  flex: 1;
  display: flex;
  gap: 14px;
  padding: 14px;
  min-height: 0;
}
.pos-products {
  flex: 1.35;
  min-width: 0;
  background: #fff;
  border-radius: 14px;
  border: 1px solid #e8ecf5;
  display: flex;
  flex-direction: column;
  padding: 14px;
  overflow: hidden;
}
.pos-search {
  flex-shrink: 0;
}
.cat-chips {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  padding: 12px 0;
  flex-shrink: 0;
}
.chip {
  padding: 5px 14px;
  border-radius: 20px;
  background: #f1f5f9;
  color: #475569;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
  user-select: none;
}
.chip:hover {
  background: #e0e7ff;
  color: #4338ca;
}
.chip.active {
  background: #4f46e5;
  color: #fff;
  font-weight: 600;
  box-shadow: 0 4px 10px rgba(79, 70, 229, 0.3);
}
.product-grid {
  flex: 1;
  overflow-y: auto;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(178px, 1fr));
  gap: 10px;
  align-content: start;
  padding-right: 2px;
  min-height: 0;
}
.product-card {
  border: 1px solid #e8ecf5;
  border-radius: 12px;
  padding: 12px;
  cursor: pointer;
  transition: all 0.14s;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-height: 112px;
}
.product-card:hover {
  border-color: #a5b4fc;
  box-shadow: 0 8px 20px rgba(79, 70, 229, 0.12);
  transform: translateY(-1px);
}
.product-card:active {
  transform: scale(0.98);
}
.p-name {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 38px;
}
.p-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11.5px;
  color: #94a3b8;
}
.p-bottom {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.p-price {
  color: #e11d48;
  font-weight: 700;
  font-size: 15px;
}
.p-member {
  font-size: 11px;
  color: #d97706;
  background: #fef3c7;
  border-radius: 4px;
  padding: 1px 4px;
}
.p-add {
  margin-left: auto;
  width: 22px;
  height: 22px;
  border-radius: 7px;
  background: #eef2ff;
  color: #4f46e5;
  display: flex;
  align-items: center;
  justify-content: center;
}

.pos-cart {
  flex: 0.95;
  min-width: 390px;
  max-width: 480px;
  background: #fff;
  border-radius: 14px;
  border: 1px solid #e8ecf5;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.cart-member {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-bottom: 1px solid #eef1f7;
  background: #fafbff;
  flex-shrink: 0;
}
.m-avatar {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: linear-gradient(135deg, #6366f1, #38bdf8);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  flex-shrink: 0;
}
.m-avatar.ghost {
  background: #eef2ff;
  color: #6366f1;
  font-size: 18px;
}
.cart-lines {
  flex: 1;
  overflow-y: auto;
  min-height: 100px;
  padding: 4px 6px;
}
.cart-empty {
  height: 100%;
  min-height: 180px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  gap: 6px;
  font-size: 14px;
}
.cart-empty span {
  font-size: 12px;
}
.cart-line {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 8px;
  border-bottom: 1px dashed #eef1f7;
}
.cl-name {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.35;
}
.cl-meta {
  font-size: 12px;
  color: #94a3b8;
  margin-top: 2px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.stepper {
  display: flex;
  align-items: center;
  border: 1px solid #dbe2ee;
  border-radius: 8px;
  overflow: hidden;
  flex-shrink: 0;
}
.stepper button {
  width: 26px;
  height: 28px;
  border: none;
  background: #f8fafc;
  color: #475569;
  cursor: pointer;
  font-size: 15px;
  line-height: 1;
}
.stepper button:hover {
  background: #eef2ff;
  color: #4f46e5;
}
.stepper input {
  width: 40px;
  height: 28px;
  border: none;
  border-left: 1px solid #e5e9f2;
  border-right: 1px solid #e5e9f2;
  text-align: center;
  font-size: 13px;
  font-weight: 600;
  outline: none;
  color: #0f172a;
}
.cl-amount {
  text-align: right;
  min-width: 68px;
  flex-shrink: 0;
}
.cl-disc {
  font-size: 11px;
  color: #e11d48;
}
.cl-del {
  border: none;
  background: transparent;
  color: #cbd5e1;
  cursor: pointer;
  padding: 4px;
  display: flex;
  border-radius: 6px;
}
.cl-del:hover {
  color: #ef4444;
  background: #fef2f2;
}
.cart-opts {
  flex-shrink: 0;
  border-top: 1px solid #eef1f7;
  padding: 10px 14px 4px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #fcfdff;
}
.opt-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.opt-label {
  width: 56px;
  font-size: 12.5px;
  color: #64748b;
  flex-shrink: 0;
}
.cart-summary {
  flex-shrink: 0;
  padding: 10px 14px 8px;
  border-top: 1px solid #eef1f7;
  font-size: 13px;
}
.sum-row {
  display: flex;
  justify-content: space-between;
  padding: 2px 0;
  color: #475569;
}
.sum-row em {
  font-style: normal;
  color: #4f46e5;
}
.sum-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 6px;
  padding-top: 8px;
  border-top: 1px dashed #dbe2ee;
}
.sum-total b {
  font-size: 26px;
  color: #e11d48;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}
.preview-err {
  margin-top: 6px;
  color: #dc2626;
  font-size: 12px;
  display: flex;
  gap: 4px;
  align-items: center;
}
.cart-actions {
  flex-shrink: 0;
  display: flex;
  gap: 8px;
  padding: 10px 14px 14px;
}
.cart-actions .el-button + .el-button {
  margin-left: 0;
}
.pay-btn {
  flex: 1;
  font-weight: 700;
  font-size: 16px;
}
.hold-card {
  border: 1px solid #e8ecf5;
  border-radius: 12px;
  padding: 12px 14px;
  margin-bottom: 10px;
  background: #fbfcff;
}
.pay-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: #f8fafc;
  border-radius: 12px;
  padding: 12px 16px;
  margin-bottom: 12px;
}
.pay-amount {
  font-size: 30px;
  font-weight: 800;
  color: #e11d48;
  line-height: 1.2;
}
.pay-remain {
  text-align: right;
  font-size: 13px;
}
.pay-quick {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 8px;
  margin-bottom: 12px;
}
.pay-method {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  padding: 10px 4px;
  border-radius: 10px;
  border: 1px solid #e2e8f0;
  background: #fff;
  cursor: pointer;
  font-size: 12.5px;
  color: #334155;
  transition: all 0.15s;
}
.pay-method .el-icon {
  font-size: 19px;
  color: #4f46e5;
}
.pay-method:hover:not(:disabled) {
  border-color: #818cf8;
  background: #eef2ff;
}
.pay-method:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.pay-lines {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}
.pay-line {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.cash-change {
  margin-top: 10px;
  background: #ecfdf5;
  color: #047857;
  border-radius: 8px;
  padding: 8px 12px;
  font-size: 13px;
}
.success-box {
  text-align: center;
  padding: 6px 4px 2px;
}
.success-icon {
  width: 62px;
  height: 62px;
  border-radius: 50%;
  background: #dcfce7;
  color: #16a34a;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32px;
  margin: 0 auto 10px;
}
.success-box h2 {
  margin: 0;
  font-size: 19px;
}
.success-amount {
  font-size: 34px;
  font-weight: 800;
  color: #0f172a;
  margin-top: 6px;
  font-variant-numeric: tabular-nums;
}
@media (max-width: 1180px) {
  .pos-cart {
    min-width: 340px;
  }
  .pay-quick {
    grid-template-columns: repeat(3, 1fr);
  }
}
</style>
