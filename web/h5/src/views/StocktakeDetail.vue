<template>
  <div class="page-scroll" :class="{ 'has-bar': showSaveBar || showApproveBar }" :style="{ paddingBottom: showSaveBar || showApproveBar ? undefined : '28px' }">
    <div v-if="loading && !data" class="loading-block"><div class="spinner"></div><span>正在加载盘点单…</span></div>

    <template v-else-if="data">
      <div class="card">
        <div class="row-top">
          <div class="grow">
            <div style="font-size: 17px; font-weight: 700">{{ h.name }}</div>
            <div class="doc-no">{{ h.stocktakeNo }} · {{ h.storeName }} / {{ h.warehouseName }}</div>
          </div>
          <span class="tag" :class="tagClass(statusOf(STOCKTAKE_STATUS, h.status)[1])">{{ statusOf(STOCKTAKE_STATUS, h.status)[0] }}</span>
        </div>
        <div class="doc-meta" style="grid-template-columns: 1fr 1fr">
          <div><span class="k">商品项数</span>{{ items.length }} 项</div>
          <div><span class="k">已录入</span>{{ localCounted }} 项</div>
          <div><span class="k">差异金额</span><span class="mono" :class="Math.abs(localDiffAmount) > 0.001 ? 'orange bold' : ''">¥{{ money(localDiffAmount) }}</span></div>
          <div><span class="k">创建人</span>{{ h.createdByName || '-' }}</div>
          <div><span class="k">创建时间</span>{{ dt(h.createdAt) }}</div>
          <div v-if="h.remark"><span class="k">备注</span>{{ h.remark }}</div>
        </div>
        <div v-if="h.status === 'pending_review'" class="notice-box mt12">
          <span>⏳</span>
          <span>盘点数量已提交复核，等待有审批权限的同事处理；复核通过后将按实盘数量调整库存。</span>
        </div>
        <div v-else-if="h.status === 'approved'" class="notice-box success mt12">
          <span>✅</span>
          <span>盘点已通过，库存已按实盘数量完成调整（审批人：{{ h.reviewedByName || '-' }}，{{ dt(h.reviewedAt) }}）。</span>
        </div>
        <div v-else-if="h.status === 'rejected'" class="notice-box mt12">
          <span>⛔</span>
          <span>盘点被驳回（{{ h.reviewedByName || '-' }}，{{ dt(h.reviewedAt) }}）：{{ h.reviewRemark || '未填写原因' }}。本单不可重新提交，请新建盘点任务。</span>
        </div>
        <div v-else-if="h.status === 'cancelled'" class="notice-box mt12">
          <span>🚫</span>
          <span>盘点任务已取消，未调整任何库存。</span>
        </div>
      </div>

      <div class="section-title">
        <span>盘点明细</span>
        <button v-if="h.status === 'counting' && canManage" class="chip" style="min-height: 32px; padding: 0 12px" @click="pickerVisible = true">＋ 追加商品</button>
      </div>

      <div v-if="h.status === 'counting'">
        <div class="notice-box info" style="margin-bottom: 10px">
          <span>✍️</span>
          <span>{{ canManage ? '逐项录入实盘数量（支持小数，如称重商品），可随时保存进度；全部录完后提交复核。' : '当前账号无盘点录入权限，仅可查看。' }}</span>
        </div>
        <div v-for="(it, idx) in items" :key="it.id" class="card" style="padding: 12px 13px">
          <div class="row-top">
            <div class="grow">
              <div class="item-title">{{ it.skuName }}</div>
              <div class="item-sub mono">{{ idx + 1 }}. {{ it.skuCode }} · 系统库存 {{ qty(it.systemQty) }} {{ it.unit || '件' }}</div>
            </div>
            <span v-if="diffOf(it) !== null" class="tag" :class="diffTag(it)">
              {{ diffLabel(it) }}
            </span>
          </div>
          <div v-if="canManage" class="row-between" style="margin-top: 10px">
            <div class="stepper">
              <button aria-label="减少" @click="step(it, -1)">−</button>
              <input
                :value="actuals[it.id] ?? ''"
                inputmode="decimal"
                placeholder="实盘"
                @input="onActualInput(it, $event)"
                @focus="onFocus($event)"
              />
              <button aria-label="增加" @click="step(it, 1)">＋</button>
            </div>
            <div class="small muted">
              <template v-if="diffOf(it) !== null">
                差异：<b :class="Math.abs(diffOf(it)!) > 0 ? (diffOf(it)! > 0 ? 'green' : 'red') : ''">{{ signed(diffOf(it)!) }}</b> {{ it.unit || '件' }}
                <span v-if="Number(it.avgCost) > 0">（约 ¥{{ money((diffOf(it) || 0) * Number(it.avgCost)) }}）</span>
              </template>
              <template v-else>尚未录入实盘数量</template>
            </div>
          </div>
          <div v-else class="doc-meta" style="grid-template-columns: 1fr 1fr; margin-top: 10px">
            <div><span class="k">实盘数量</span>{{ it.actualQty !== null && it.actualQty !== undefined ? qty(it.actualQty) : '未录入' }}</div>
            <div><span class="k">差异</span>{{ it.actualQty !== null && it.actualQty !== undefined ? signed(Number(it.diffQty || 0)) : '-' }}</div>
          </div>
        </div>
      </div>

      <template v-else>
        <div v-for="(it, idx) in items" :key="it.id" class="card" style="padding: 12px 13px">
          <div class="row-top">
            <div class="grow">
              <div class="item-title">{{ it.skuName }}</div>
              <div class="item-sub mono">{{ idx + 1 }}. {{ it.skuCode }} · 系统 {{ qty(it.systemQty) }} / 实盘 {{ it.actualQty !== null && it.actualQty !== undefined ? qty(it.actualQty) : '未盘' }} {{ it.unit || '件' }}</div>
            </div>
            <span v-if="it.actualQty !== null && it.actualQty !== undefined" class="tag" :class="Number(it.diffQty) === 0 ? 'tag-green' : Number(it.diffQty) > 0 ? 'tag-indigo' : 'tag-red'">
              {{ Number(it.diffQty) === 0 ? '一致' : (Number(it.diffQty) > 0 ? '盘盈 +' : '盘亏 ') + qty(it.diffQty) }}
            </span>
            <span v-else class="tag tag-gray">未盘</span>
          </div>
          <div v-if="Number(it.diffQty) !== 0 && Number(it.avgCost) > 0" class="small muted" style="margin-top: 6px; text-align: right">
            差异金额约 ¥{{ money(it.diffAmount) }}（移动均价 ¥{{ money(it.avgCost) }}）
          </div>
        </div>
      </template>

      <div class="section-title"><span>操作记录</span></div>
      <div class="card">
        <div class="timeline">
          <div class="tl-item done">
            <span class="tl-dot"></span>
            <div class="bold">创建盘点任务</div>
            <div class="small muted">{{ h.createdByName || '-' }} · {{ dt(h.createdAt) }}</div>
          </div>
          <div class="tl-item" :class="{ done: h.status !== 'counting' && h.status !== 'cancelled' }">
            <span class="tl-dot"></span>
            <div class="bold">录入实盘并提交复核</div>
            <div class="small muted">
              {{ h.status === 'counting' ? '盘点中，尚未提交复核' : h.status === 'cancelled' ? '未提交复核' : '已提交复核（共 ' + localCounted + ' 项录入实盘）' }}
            </div>
          </div>
          <div v-if="h.status === 'approved'" class="tl-item done">
            <span class="tl-dot"></span>
            <div class="bold">复核通过</div>
            <div class="small muted">{{ h.reviewedByName || '-' }} · {{ dt(h.reviewedAt) }}{{ h.reviewRemark ? ' · ' + h.reviewRemark : '' }}</div>
          </div>
          <div v-else-if="h.status === 'rejected'" class="tl-item danger">
            <span class="tl-dot"></span>
            <div class="bold red">复核驳回</div>
            <div class="small muted">{{ h.reviewedByName || '-' }} · {{ dt(h.reviewedAt) }} · {{ h.reviewRemark || '未填写原因' }}</div>
          </div>
          <div v-else-if="h.status === 'pending_review'" class="tl-item">
            <span class="tl-dot"></span>
            <div class="bold">复核审批</div>
            <div class="small muted">等待有审批权限的同事处理</div>
          </div>
          <div v-else-if="h.status === 'cancelled'" class="tl-item danger">
            <span class="tl-dot"></span>
            <div class="bold red">任务已取消</div>
            <div class="small muted">未调整库存</div>
          </div>
        </div>
      </div>

      <div v-if="h.status === 'counting' && canManage" class="mt12">
        <button class="btn btn-block btn-danger" @click="cancelTask">取消盘点任务</button>
      </div>

      <div v-if="showSaveBar" class="action-bar">
        <button class="btn" :disabled="saving" @click="saveCounts(false)">{{ saving ? '保存中…' : '保存进度' }}</button>
        <button class="btn btn-primary" :disabled="saving || submitting" @click="submitReview">{{ submitting ? '提交中…' : '提交复核' }}</button>
      </div>
      <div v-else-if="showApproveBar" class="action-bar">
        <button class="btn btn-danger" @click="openReject">驳回</button>
        <button class="btn btn-success" :disabled="approving" @click="approve">{{ approving ? '处理中…' : '审批通过' }}</button>
      </div>
    </template>

    <div v-else class="empty">
      <div class="empty-icon">📋</div>
      <div class="empty-title">{{ error || '盘点单不存在' }}</div>
      <div class="empty-desc">{{ error ? '请检查网络后重试' : '可能已被删除或不在当前门店范围' }}</div>
      <button class="btn btn-primary" style="margin-top: 14px" @click="load">重新加载</button>
    </div>

    <SkuPicker v-model="pickerVisible" @picked="onPicked" />

    <Sheet v-model="rejectVisible" title="驳回盘点单">
      <div class="field">
        <label class="field-label">驳回原因 <span class="red">*</span></label>
        <textarea v-model="rejectReason" class="input" maxlength="200" placeholder="请说明驳回原因，便于盘点人修正后重新盘点"></textarea>
      </div>
      <div class="notice-box">
        <span>⚠️</span>
        <span>驳回后本盘点单状态变为「已驳回」且不可重新提交，库存不会调整；如需重新盘点请新建任务。</span>
      </div>
      <template #footer>
        <button class="btn" @click="rejectVisible = false">取消</button>
        <button class="btn btn-danger" :disabled="approving" @click="reject">{{ approving ? '处理中…' : '确认驳回' }}</button>
      </template>
    </Sheet>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import Sheet from '@/components/Sheet.vue'
import SkuPicker from '@/components/SkuPicker.vue'
import { inventoryApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { STOCKTAKE_STATUS, dt, money, qty, statusOf, tagClass } from '@/utils/format'
import { confirmAction, errMsg, toast } from '@/utils/ui'

const route = useRoute()
const auth = useAuthStore()
const canManage = computed(() => auth.hasPerm('inventory:manage'))
const canApprove = computed(() => auth.hasPerm('inventory:approve'))

const id = computed(() => Number(route.params.id))
const loading = ref(false)
const error = ref('')
const data = ref<any>(null)
const actuals = reactive<Record<string, string>>({})

const saving = ref(false)
const submitting = ref(false)
const approving = ref(false)
const pickerVisible = ref(false)
const rejectVisible = ref(false)
const rejectReason = ref('')

const h = computed(() => data.value?.header || {})
const items = computed<any[]>(() => data.value?.items || [])
const showSaveBar = computed(() => h.value.status === 'counting' && canManage.value)
const showApproveBar = computed(() => h.value.status === 'pending_review' && canApprove.value)

function parseActual(it: any): number | null {
  const raw = actuals[it.id]
  if (raw === undefined || raw === null || raw === '') return null
  const n = Number(raw)
  return isFinite(n) && n >= 0 ? n : null
}
const localCounted = computed(() => items.value.filter((it) => (h.value.status === 'counting' ? parseActual(it) !== null : it.actualQty !== null && it.actualQty !== undefined)).length)
const localDiffAmount = computed(() => {
  if (h.value.status !== 'counting') return Number(h.value.diffAmount || 0)
  let sum = 0
  for (const it of items.value) {
    const a = parseActual(it)
    if (a === null) continue
    sum += (a - Number(it.systemQty || 0)) * Number(it.avgCost || 0)
  }
  return sum
})

function initActuals() {
  for (const k of Object.keys(actuals)) delete actuals[k]
  for (const it of items.value) {
    actuals[it.id] = it.actualQty !== null && it.actualQty !== undefined ? String(Number(it.actualQty)) : ''
  }
}
function applyDetail(d: any) {
  data.value = d
  initActuals()
}
async function load() {
  loading.value = true
  error.value = ''
  try {
    const d = await inventoryApi.stocktake(id.value)
    applyDetail(d)
  } catch (e: any) {
    error.value = errMsg(e, '盘点单加载失败')
    data.value = null
  } finally {
    loading.value = false
  }
}

function sanitize(raw: string): string {
  let v = String(raw || '').replace(/[^\d.]/g, '')
  const i = v.indexOf('.')
  if (i >= 0) v = v.slice(0, i + 1) + v.slice(i + 1).replace(/\./g, '').slice(0, 3)
  if (v.startsWith('.')) v = '0' + v
  return v
}
function onActualInput(it: any, e: Event) {
  const el = e.target as HTMLInputElement
  const clean = sanitize(el.value)
  if (clean !== el.value) el.value = clean
  actuals[it.id] = clean
}
function onFocus(e: Event) {
  const el = e.target as HTMLInputElement
  window.setTimeout(() => el.select(), 30)
}
function step(it: any, delta: number) {
  const cur = parseActual(it) ?? 0
  const next = Math.max(0, Math.round((cur + delta) * 1000) / 1000)
  actuals[it.id] = String(next)
}
function diffOf(it: any): number | null {
  const a = parseActual(it)
  if (a === null) return null
  return Math.round((a - Number(it.systemQty || 0)) * 1000) / 1000
}
function diffLabel(it: any): string {
  const d = diffOf(it)
  if (d === null) return ''
  if (d === 0) return '账实一致'
  return (d > 0 ? '盘盈 +' : '盘亏 ') + qty(d)
}
function diffTag(it: any): string {
  const d = diffOf(it)
  if (d === null || d === 0) return 'tag-green'
  return d > 0 ? 'tag-indigo' : 'tag-red'
}
function signed(n: number): string {
  return (n > 0 ? '+' : '') + qty(n)
}

function buildPayload() {
  return items.value
    .filter((it) => parseActual(it) !== null)
    .map((it) => ({ itemId: it.id, actualQty: parseActual(it) }))
}

async function saveCounts(silent: boolean): Promise<boolean> {
  const payload = buildPayload()
  if (!payload.length) {
    toast('请至少录入一个商品的实盘数量')
    return false
  }
  if (saving.value) return false
  saving.value = true
  try {
    const d = await inventoryApi.countStocktake(id.value, { items: payload })
    applyDetail(d)
    if (!silent) toast('盘点数量已保存', 'success')
    return true
  } catch (e: any) {
    if (!silent) toast(errMsg(e, '保存失败，请重试'))
    return false
  } finally {
    saving.value = false
  }
}

async function submitReview() {
  if (submitting.value) return
  if (!buildPayload().length) {
    toast('请至少录入一个商品的实盘数量后再提交')
    return
  }
  const ok = await confirmAction({
    title: '提交复核',
    message: '提交后盘点数量将锁定并进入「待复核」状态，等待审批人通过或驳回。',
    confirmText: '提交复核'
  })
  if (!ok) return
  submitting.value = true
  try {
    const saved = await saveCounts(true)
    if (!saved) return
    const d = await inventoryApi.submitStocktake(id.value)
    applyDetail(d)
    toast('已提交复核，等待审批人处理', 'success')
  } catch (e: any) {
    toast(errMsg(e, '提交失败，请重试'))
  } finally {
    submitting.value = false
  }
}

async function approve() {
  if (approving.value) return
  const ok = await confirmAction({
    title: '审批通过盘点单',
    message: '通过后将立即按实盘数量调整库存（盘盈入库 / 盘亏出库），操作不可撤销。',
    confirmText: '确认通过'
  })
  if (!ok) return
  approving.value = true
  try {
    const d = await inventoryApi.approveStocktake(id.value, '')
    applyDetail(d)
    toast('盘点已通过，库存已调整', 'success')
  } catch (e: any) {
    toast(errMsg(e, '审批失败，请重试'))
  } finally {
    approving.value = false
  }
}

function openReject() {
  rejectReason.value = ''
  rejectVisible.value = true
}
async function reject() {
  const reason = rejectReason.value.trim()
  if (!reason) {
    toast('请填写驳回原因')
    return
  }
  if (approving.value) return
  approving.value = true
  try {
    const d = await inventoryApi.rejectStocktake(id.value, reason)
    applyDetail(d)
    rejectVisible.value = false
    toast('盘点单已驳回')
  } catch (e: any) {
    toast(errMsg(e, '驳回失败，请重试'))
  } finally {
    approving.value = false
  }
}

async function cancelTask() {
  const ok = await confirmAction({
    title: '取消盘点任务',
    message: '取消后本盘点单不可恢复，已录入的实盘数量不会调整库存。确定取消吗？',
    confirmText: '取消任务',
    cancelText: '再想想',
    danger: true
  })
  if (!ok) return
  try {
    await inventoryApi.cancelStocktake(id.value)
    toast('盘点任务已取消')
    await load()
  } catch (e: any) {
    toast(errMsg(e, '取消失败，请重试'))
  }
}

async function onPicked(sku: any) {
  if (h.value.status !== 'counting') return
  if (items.value.some((it) => it.skuId === sku.id)) {
    toast('该商品已在盘点明细中')
    return
  }
  try {
    const item: any = await inventoryApi.addStocktakeItem(id.value, sku.id)
    data.value.items = [...items.value, item]
    actuals[item.id] = ''
    data.value.header.itemCount = items.value.length
    toast('商品已追加到盘点明细', 'success')
  } catch (e: any) {
    toast(errMsg(e, '追加商品失败'))
  }
}

onMounted(load)
</script>

<style scoped>
.page-scroll.has-bar {
  padding-bottom: calc(var(--tabbar-h) + 92px + var(--safe-bottom)) !important;
}
.action-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: calc(var(--tabbar-h) + var(--safe-bottom));
  z-index: 15;
  display: flex;
  gap: 10px;
  width: 100%;
  max-width: 520px;
  margin: 0 auto;
  padding: 11px 14px 12px;
  background: rgba(255, 255, 255, 0.97);
  backdrop-filter: blur(10px);
  border-top: 1px solid var(--border);
  box-shadow: 0 -6px 18px rgba(15, 23, 42, 0.08);
}
.action-bar .btn {
  flex: 1;
}
@media (min-width: 560px) {
  .action-bar {
    bottom: calc(var(--tabbar-h) + var(--safe-bottom) + 16px);
  }
}
</style>
