<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>AI 智能经营中心</h2>
        <p>所有分析均基于当前账号授权门店范围内的真实业务数据；AI 仅生成建议，采购下单必须由用户确认后才创建草稿</p>
      </div>
    </div>

    <div class="sp-card">
      <el-tabs v-model="tab" @tab-change="onTabChange">
        <!-- 智能补货 -->
        <el-tab-pane label="智能补货" name="replenish">
          <div class="toolbar">
            <el-select v-model="recoStoreId" placeholder="选择门店" style="width: 200px">
              <el-option v-for="s in auth.stores" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
            <el-button type="primary" :icon="MagicStick" :loading="generating" @click="generate">生成补货与滞销建议</el-button>
            <el-divider direction="vertical" />
            <el-select v-model="recoQuery.type" placeholder="全部类型" clearable style="width: 130px" @change="searchReco">
              <el-option label="补货建议" value="replenish" />
              <el-option label="滞销预警" value="slow_moving" />
            </el-select>
            <el-select v-model="recoQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="searchReco">
              <el-option label="待处理" value="pending" />
              <el-option label="已采纳" value="accepted" />
              <el-option label="已忽略" value="dismissed" />
              <el-option label="已失效" value="superseded" />
            </el-select>
            <el-input v-model="recoQuery.keyword" placeholder="商品名称 / 编码" clearable style="width: 190px" @keyup.enter="searchReco" @clear="searchReco" />
            <el-button :icon="Search" @click="searchReco">查询</el-button>
          </div>
          <div class="tip-box mb12">
            <b>补货模型：</b>建议量 = 日均销量 ×（采购提前期 + 检查周期 + 安全天数）× 季节系数 − 当前库存 + 最小陈列量，四舍五入到整数；<b>滞销判定：</b>近 30 天无销售，或按近 30 天日均销量计算的可售天数超过 90 天。重新生成后，旧的待处理建议会标记为「已失效」。
          </div>
          <el-table v-loading="recoLoading" :data="recos" empty-text="暂无 AI 建议，点击上方「生成补货与滞销建议」" style="width: 100%">
            <el-table-column type="expand">
              <template #default="{ row }">
                <div class="expand-box">
                  <div><b>判断依据：</b>{{ row.reason }}</div>
                  <div v-if="row.meta" class="mt8">
                    <b>模型参数：</b>
                    <el-tag v-for="(v, k) in flattenMeta(row.meta)" :key="k" size="small" effect="plain" style="margin: 3px 6px 0 0">{{ k }} = {{ v }}</el-tag>
                  </div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="86" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.type === 'replenish' ? 'primary' : 'danger'" effect="light">{{ row.type === 'replenish' ? '补货建议' : '滞销预警' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="商品" min-width="180">
              <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">{{ row.skuCode }} · {{ row.storeName }}</div></template>
            </el-table-column>
            <el-table-column label="建议采购量" width="100" align="right">
              <template #default="{ row }"><b v-if="row.type === 'replenish'">{{ qty(row.suggestQty) }}</b><span v-else class="muted">—</span></template>
            </el-table-column>
            <el-table-column label="当前库存" width="90" align="right"><template #default="{ row }">{{ qty(row.currentQty) }}</template></el-table-column>
            <el-table-column label="日均销量" width="90" align="right"><template #default="{ row }">{{ money(row.avgDailySales, 2) }}</template></el-table-column>
            <el-table-column label="可售天数" width="90" align="right"><template #default="{ row }">{{ row.daysOfSupply === null || row.daysOfSupply === undefined ? '—' : money(row.daysOfSupply, 1) }}</template></el-table-column>
            <el-table-column label="库存金额" width="100" align="right"><template #default="{ row }">¥{{ money(row.stockAmount) }}</template></el-table-column>
            <el-table-column label="置信度" width="86" align="center"><template #default="{ row }">{{ row.confidence === null ? '—' : Math.round(Number(row.confidence) * 100) + '%' }}</template></el-table-column>
            <el-table-column label="状态" width="92" align="center">
              <template #default="{ row }"><el-tag size="small" :type="statusOf(RECO_STATUS, row.status)[1]">{{ statusOf(RECO_STATUS, row.status)[0] }}</el-tag></template>
            </el-table-column>
            <el-table-column label="生成时间" width="135"><template #default="{ row }">{{ dt(row.createdAt) }}</template></el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <template v-if="row.status === 'pending'">
                  <el-button v-if="row.type === 'replenish'" link type="primary" size="small" @click="openAccept(row)">采纳下单</el-button>
                  <el-button link type="info" size="small" @click="dismiss(row)">忽略</el-button>
                </template>
                <span v-else class="muted" style="font-size: 12px">已处理</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <el-pagination v-model:current-page="recoQuery.page" v-model:page-size="recoQuery.pageSize" :total="recoTotal" :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next" background @size-change="loadRecos" @current-change="loadRecos" />
          </div>
        </el-tab-pane>

        <!-- 销量预测 -->
        <el-tab-pane label="销量预测" name="forecast">
          <div class="toolbar">
            <el-select v-model="fcForm.storeId" placeholder="门店" style="width: 190px">
              <el-option v-for="s in auth.stores" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
            <el-select v-model="fcForm.skuId" filterable placeholder="选择商品 SKU" style="width: 260px">
              <el-option v-for="s in skuOptions" :key="s.id" :label="`${s.name}（${s.skuCode}）`" :value="s.id" />
            </el-select>
            <el-select v-model="fcForm.horizonDays" style="width: 130px">
              <el-option :value="7" label="未来 7 天" />
              <el-option :value="14" label="未来 14 天" />
              <el-option :value="30" label="未来 30 天" />
            </el-select>
            <el-button type="primary" :icon="TrendCharts" :loading="creatingForecast" @click="createForecast">发起预测任务</el-button>
            <el-select v-model="fcStatus" placeholder="全部状态" clearable style="width: 130px; margin-left: auto" @change="loadTasks">
              <el-option v-for="(v, k) in FORECAST_STATUS" :key="k" :label="v[0]" :value="k" />
            </el-select>
          </div>
          <div class="tip-box mb12">
            <b>预测模型（seasonal_wma）：</b>以近 28 天线性加权移动平均作为基准，乘以由近 8 周同星期销量平滑得到的星期因子与季节系数得到每日预测；用最近 7 天做回测输出 MAE / MAPE，以回测残差标准差 × 1.645 构造 90% 预测区间；有效销售天数少于 7 天时返回「数据不足」。任务异步入队，失败自动重试最多 3 次，完成后站内通知。
          </div>
          <el-table v-loading="taskLoading" :data="tasks" empty-text="暂无预测任务" style="width: 100%">
            <el-table-column label="任务 / 商品" min-width="200">
              <template #default="{ row }"><b>{{ row.skuName }}</b><div class="muted mono">#{{ row.id }} · {{ row.skuCode }} · {{ row.storeName }}</div></template>
            </el-table-column>
            <el-table-column label="预测天数" width="84" align="center"><template #default="{ row }">{{ row.horizonDays }} 天</template></el-table-column>
            <el-table-column label="状态" width="96" align="center">
              <template #default="{ row }"><el-tag size="small" :type="statusOf(FORECAST_STATUS, row.status)[1]">{{ statusOf(FORECAST_STATUS, row.status)[0] }}</el-tag></template>
            </el-table-column>
            <el-table-column label="有效数据天数" width="100" align="center"><template #default="{ row }">{{ row.dataDays ?? 0 }}</template></el-table-column>
            <el-table-column label="MAE" width="84" align="right"><template #default="{ row }">{{ row.mae === null ? '—' : money(row.mae, 2) }}</template></el-table-column>
            <el-table-column label="MAPE" width="84" align="right"><template #default="{ row }">{{ row.mape === null ? '—' : money(row.mape, 1) + '%' }}</template></el-table-column>
            <el-table-column prop="algorithm" label="算法" width="120" />
            <el-table-column label="创建时间" width="140"><template #default="{ row }">{{ dt(row.createdAt) }}</template></el-table-column>
            <el-table-column label="操作" width="80" fixed="right">
              <template #default="{ row }"><el-button link type="primary" size="small" @click="openTask(row)">详情</el-button></template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <el-pagination v-model:current-page="taskPage.page" v-model:page-size="taskPage.pageSize" :total="taskTotal" layout="total, prev, pager, next" background @current-change="loadTasks" />
          </div>
        </el-tab-pane>

        <!-- 智能问数 -->
        <el-tab-pane label="智能问数" name="query">
          <div class="qa-layout">
            <div class="qa-main">
              <div class="qa-messages" ref="qaBoxRef">
                <div v-if="!messages.length" class="qa-welcome">
                  <div class="qa-welcome-icon"><el-icon><ChatDotRound /></el-icon></div>
                  <h3>你好，我是店航经营助手</h3>
                  <p>可以直接用自然语言询问销售、毛利、库存、会员与采购情况。我只会执行白名单内的受控指标查询，并继承你的门店权限，不会执行任意 SQL。</p>
                </div>
                <div v-for="(m, i) in messages" :key="i" class="qa-row" :class="m.role">
                  <div class="qa-avatar">{{ m.role === 'user' ? '我' : 'AI' }}</div>
                  <div class="qa-bubble">
                    <div class="qa-text">{{ m.text }}</div>
                    <template v-if="m.role === 'ai'">
                      <div v-if="m.data" class="qa-data">
                        <template v-if="Array.isArray(m.data)">
                          <el-table v-if="m.data.length" :data="m.data" size="small" border max-height="260">
                            <el-table-column v-for="k in arrayKeys(m.data)" :key="k" :label="labelOf(k)" :prop="k" min-width="100" show-overflow-tooltip>
                              <template #default="{ row }">{{ fmtVal(row[k], k) }}</template>
                            </el-table-column>
                          </el-table>
                        </template>
                        <div v-else class="qa-kv">
                          <div v-for="(v, k) in scalarEntries(m.data)" :key="k" class="qa-kv-item">
                            <span class="k">{{ labelOf(String(k)) }}</span><span class="v">{{ fmtVal(v, String(k)) }}</span>
                          </div>
                        </div>
                      </div>
                      <div class="qa-meta">
                        <el-tag size="small" effect="plain" :type="m.mode === 'ai' ? 'primary' : 'info'">{{ m.mode === 'ai' ? '大模型增强' : '规则分析' }}</el-tag>
                        <span>意图：{{ INTENT_LABEL[m.intent] || m.intent }}</span>
                        <span v-if="m.createdAt">{{ dt(m.createdAt) }}</span>
                        <span v-if="m.latencyMs !== undefined">{{ m.latencyMs }} ms</span>
                      </div>
                    </template>
                  </div>
                </div>
                <div v-if="querying" class="qa-row ai">
                  <div class="qa-avatar">AI</div>
                  <div class="qa-bubble"><span class="qa-thinking">正在分析经营数据…</span></div>
                </div>
              </div>
              <div class="qa-suggest">
                <span v-for="s in suggestions" :key="s.q" class="qa-chip" @click="ask(s.q)">{{ s.label || s.q }}</span>
              </div>
              <div class="qa-input">
                <el-input v-model="question" size="large" placeholder="例如：今天卖了多少钱？哪些商品需要补货？" maxlength="500" clearable @keyup.enter="ask()" />
                <el-button type="primary" size="large" :icon="Promotion" :loading="querying" :disabled="!question.trim()" @click="ask()">提问</el-button>
              </div>
            </div>
            <div class="qa-side">
              <div class="flex-between mb12">
                <b>我的提问记录</b>
                <el-button link type="primary" size="small" :icon="Refresh" @click="loadQueryLogs">刷新</el-button>
              </div>
              <div v-if="!queryLogs.length" class="empty-inline">暂无提问记录</div>
              <div v-for="l in queryLogs" :key="l.id" class="log-item" @click="ask(l.question)">
                <div class="ellipsis" style="font-size: 13px">{{ l.question }}</div>
                <div class="muted" style="font-size: 11.5px; margin-top: 2px">{{ dt(l.createdAt) }} · {{ INTENT_LABEL[l.intent] || l.intent }} · {{ l.latencyMs }} ms</div>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 采纳补货建议 -->
    <el-dialog v-model="acceptVisible" title="采纳补货建议并生成采购草稿" width="560px" :close-on-click-modal="false">
      <template v-if="acceptReco">
        <div class="accept-info">
          <div><b>{{ acceptReco.skuName }}</b>（{{ acceptReco.skuCode }}） · {{ acceptReco.storeName }}</div>
          <div class="muted mt8" style="font-size: 12.5px">AI 建议采购量 {{ qty(acceptReco.suggestQty) }}，当前库存 {{ qty(acceptReco.currentQty) }}，日均销量 {{ money(acceptReco.avgDailySales, 2) }}</div>
        </div>
        <el-form ref="acceptFormRef" :model="acceptForm" :rules="acceptRules" label-width="92px" class="mt12">
          <el-form-item label="供应商" prop="supplierId">
            <el-select v-model="acceptForm.supplierId" filterable placeholder="请选择供应商" style="width: 100%">
              <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="收货仓库" prop="warehouseId">
            <el-select v-model="acceptForm.warehouseId" placeholder="请选择收货仓库" style="width: 100%">
              <el-option v-for="w in acceptWarehouses" :key="w.id" :label="`${w.storeName} · ${w.name}`" :value="w.id" />
            </el-select>
          </el-form-item>
          <div class="grid grid-2">
            <el-form-item label="采购数量" prop="qty">
              <el-input-number v-model="acceptForm.qty" :min="0.001" :precision="3" :controls="false" style="width: 100%" />
            </el-form-item>
            <el-form-item label="采购单价" prop="unitCost">
              <el-input-number v-model="acceptForm.unitCost" :min="0" :precision="2" :controls="false" style="width: 100%" />
            </el-form-item>
          </div>
          <el-form-item label="备注">
            <el-input v-model="acceptForm.remark" maxlength="255" placeholder="可选" />
          </el-form-item>
          <div class="tip-box">确认后仅生成一张<b>草稿</b>状态的采购单（来源标记 AI 补货），仍需按采购流程提交审批、审批通过后才能收货入库，系统不会自动下单或自动入库。</div>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="acceptVisible = false">取消</el-button>
        <el-button type="primary" :loading="accepting" @click="submitAccept">确认生成采购草稿</el-button>
      </template>
    </el-dialog>

    <!-- 预测详情 -->
    <el-drawer v-model="taskVisible" :title="task ? `预测任务 #${task.id} · ${task.skuName}` : '预测详情'" size="760px">
      <el-skeleton v-if="taskLoadingDetail" :rows="8" animated />
      <template v-else-if="task">
        <div class="flex-between mb12">
          <el-tag :type="statusOf(FORECAST_STATUS, task.status)[1]">{{ statusOf(FORECAST_STATUS, task.status)[0] }}</el-tag>
          <span class="muted" style="font-size: 12px">任务创建于 {{ dt(task.createdAt) }}{{ task.finishedAt ? '，完成于 ' + dt(task.finishedAt) : '' }}</span>
        </div>
        <div class="desc-grid">
          <div class="desc-item"><div class="k">门店 / 商品</div><div class="v">{{ task.storeName }} · {{ task.skuName }}（{{ task.skuCode }}）</div></div>
          <div class="desc-item"><div class="k">预测天数 / 算法</div><div class="v">{{ task.horizonDays }} 天 · {{ task.algorithm || '—' }}</div></div>
          <div class="desc-item"><div class="k">有效历史销售天数</div><div class="v">{{ task.dataDays ?? 0 }} 天（最多回看 120 天）</div></div>
          <div class="desc-item"><div class="k">回测误差</div><div class="v">MAE {{ task.mae === null ? '—' : money(task.mae, 2) }} · MAPE {{ task.mape === null ? '—' : money(task.mape, 1) + '%' }}</div></div>
          <div class="desc-item"><div class="k">重试次数</div><div class="v">{{ task.retryCount ?? 0 }}</div></div>
          <div class="desc-item"><div class="k">发起人</div><div class="v">{{ task.createdByName || '—' }}</div></div>
        </div>
        <el-alert v-if="task.error" type="error" :title="task.error" :closable="false" show-icon class="mt12" />
        <el-alert v-if="task.result?.summary" type="info" :title="task.result.summary" :closable="false" show-icon class="mt12" />
        <template v-if="task.result?.points?.length">
          <div class="section-title">历史销量与预测曲线</div>
          <BaseChart :option="forecastOption" height="320px" />
          <div class="tip-box mb12">实线为历史每日销量，虚线为预测值，浅色区域为 90% 预测区间（回测残差标准差 × 1.645）。预测值仅作为补货参考，请结合促销与天气等因素判断。</div>
          <el-table :data="task.result.points" size="small" border max-height="260">
            <el-table-column prop="date" label="日期" width="110" />
            <el-table-column label="预测销量" align="right"><template #default="{ row }"><b>{{ money(row.forecast, 1) }}</b></template></el-table-column>
            <el-table-column label="预测下限" align="right"><template #default="{ row }">{{ money(row.lower, 1) }}</template></el-table-column>
            <el-table-column label="预测上限" align="right"><template #default="{ row }">{{ money(row.upper, 1) }}</template></el-table-column>
          </el-table>
          <div v-if="task.result.params" class="mt12">
            <span class="muted" style="font-size: 12px">模型参数：</span>
            <el-tag v-for="(v, k) in flattenMeta(task.result.params)" :key="k" size="small" effect="plain" style="margin: 3px 6px 0 0">{{ k }} = {{ v }}</el-tag>
          </div>
        </template>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MagicStick, Promotion, Refresh, Search, TrendCharts } from '@element-plus/icons-vue'
import BaseChart from '@/components/BaseChart.vue'
import { aiApi, orgApi, productApi, supplierApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { FORECAST_STATUS, RECO_STATUS, dt, money, qty, statusOf } from '@/utils/format'

const INTENT_LABEL: Record<string, string> = {
  sales_summary: '销售汇总',
  top_products: '畅销商品',
  stock_alert: '库存预警',
  stock_query: '库存查询',
  slow_moving: '滞销商品',
  member_stats: '会员分析',
  gross_profit: '毛利分析',
  purchase_summary: '采购汇总',
  pending_approvals: '待审批单据',
  forecast_guide: '预测指引',
  unknown: '未识别'
}
const LABELS: Record<string, string> = {
  date: '日期', orderCount: '订单数', refundCount: '退款笔数', totalAmount: '商品原价', discountAmount: '优惠金额', couponAmount: '优惠券',
  payableAmount: '销售额（应收）', refundAmount: '退款金额', costAmount: '销售成本', grossProfit: '毛利', grossMargin: '毛利率(%)', avgOrderValue: '客单价',
  totalMembers: '会员总数', newMembers: '新增会员', memberOrderCount: '会员订单数', memberSales: '会员销售额', totalSales: '总销售额', memberShare: '会员销售占比(%)',
  pointsIssued: '积分发放', pointsRedeemed: '积分消耗', pointsBalance: '积分余额', totalBalance: '储值余额合计',
  orderCountPurchase: '采购单数', receivedAmount: '已入库金额', pendingCount: '待审批数', returnAmount: '采购退货金额',
  skuName: '商品', skuCode: 'SKU 编码', storeName: '门店', qty: '数量', amount: '金额', minQty: '预警下限', categoryName: '分类', stockQty: '库存数量',
  purchase: '待审批采购单', purchaseReturn: '待审批采购退货', stocktake: '待复核盘点单', transfer: '待审批调拨单', adjustment: '待审批报损报溢',
  salesAmount: '销售额', sales30: '近30天销量', salesAmount30: '近30天销售额', daysSinceLastSale: '未销天数', lastSaleDate: '最近销售日期', avgCost: '平均成本', slowMoving: '是否滞销',
  totalQty: '总数量', skuCount: 'SKU 数', slowMovingCount: '滞销商品数', slowMovingAmount: '滞销金额', totalAmountPurchase: '采购总额'
}
const MONEY_KEYS = new Set(['totalAmount', 'payableAmount', 'refundAmount', 'costAmount', 'grossProfit', 'avgOrderValue', 'discountAmount', 'couponAmount', 'amount', 'memberSales', 'totalSales', 'receivedAmount', 'returnAmount', 'totalBalance', 'pointsBalance', 'slowMovingAmount', 'salesAmount', 'salesAmount30', 'stockAmount', 'unitCost', 'avgCost'])

function labelOf(k: string) {
  return LABELS[k] || k
}
function fmtVal(v: any, key?: string) {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'boolean') return v ? '是' : '否'
  if (key && MONEY_KEYS.has(key)) return '¥' + money(v)
  if (key && /margin|mape|share/i.test(key)) return money(v, 2) + '%'
  return String(v)
}
function flattenMeta(meta: any): Record<string, any> {
  const out: Record<string, any> = {}
  if (meta && typeof meta === 'object') {
    Object.keys(meta).forEach((k) => {
      const v = meta[k]
      if (v !== null && typeof v !== 'object') out[k] = v
    })
  }
  return out
}

const auth = useAuthStore()
const tab = ref('replenish')
const skuOptions = ref<any[]>([])
const suppliers = ref<any[]>([])
const warehouses = ref<any[]>([])
let pollTimer: number | undefined

async function loadOptions() {
  try {
    skuOptions.value = (await productApi.skuOptions({ limit: 100 })) || []
  } catch {
    skuOptions.value = []
  }
  try {
    suppliers.value = (await supplierApi.options()) || []
  } catch {
    suppliers.value = []
  }
  try {
    warehouses.value = (await orgApi.warehouseOptions()) || []
  } catch {
    warehouses.value = []
  }
}

// ================= 智能补货 =================
const recoStoreId = ref<number | null>(auth.storeId || auth.stores[0]?.id || null)
const generating = ref(false)
const recoLoading = ref(false)
const recos = ref<any[]>([])
const recoTotal = ref(0)
const recoQuery = reactive<any>({ type: undefined, status: undefined, keyword: '', page: 1, pageSize: 10 })

async function loadRecos() {
  recoLoading.value = true
  try {
    const params: any = { page: recoQuery.page, pageSize: recoQuery.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (recoQuery.type) params.type = recoQuery.type
    if (recoQuery.status) params.status = recoQuery.status
    if (recoQuery.keyword) params.keyword = recoQuery.keyword
    const res: any = await aiApi.replenish(params)
    recos.value = res.items || []
    recoTotal.value = res.total || 0
  } finally {
    recoLoading.value = false
  }
}
function searchReco() {
  recoQuery.page = 1
  loadRecos()
}
async function generate() {
  if (!recoStoreId.value) {
    ElMessage.warning('请先选择门店')
    return
  }
  generating.value = true
  try {
    const res: any = await aiApi.generate(recoStoreId.value)
    ElMessage.success(`分析完成：生成补货建议 ${res.replenishCount} 条、滞销预警 ${res.slowMovingCount} 条（旧建议已标记为失效）`)
    recoQuery.status = 'pending'
    recoQuery.page = 1
    loadRecos()
  } finally {
    generating.value = false
  }
}
async function dismiss(row: any) {
  let reason = ''
  try {
    const r: any = await ElMessageBox.prompt('可选：填写忽略原因', '忽略建议', { inputPlaceholder: '如 已联系供应商 / 季节性备货', confirmButtonText: '确认忽略' })
    reason = r.value || ''
  } catch {
    return
  }
  await aiApi.dismiss(row.id, reason)
  ElMessage.success('已忽略该建议')
  loadRecos()
}

const acceptVisible = ref(false)
const accepting = ref(false)
const acceptReco = ref<any>(null)
const acceptFormRef = ref()
const acceptForm = reactive<any>({ supplierId: null, warehouseId: null, qty: 0, unitCost: 0, remark: '' })
const acceptRules = {
  supplierId: [{ required: true, message: '请选择供应商', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择收货仓库', trigger: 'change' }],
  qty: [{ required: true, message: '请输入采购数量', trigger: 'blur' }],
  unitCost: [{ required: true, message: '请输入采购单价', trigger: 'blur' }]
}
const acceptWarehouses = computed(() => warehouses.value.filter((w) => w.storeId === acceptReco.value?.storeId))

function openAccept(row: any) {
  acceptReco.value = row
  const sku = skuOptions.value.find((s) => s.id === row.skuId)
  Object.assign(acceptForm, {
    supplierId: sku?.defaultSupplierId || suppliers.value[0]?.id || null,
    warehouseId: warehouses.value.find((w) => w.storeId === row.storeId)?.id || null,
    qty: Number(row.suggestQty) || 1,
    unitCost: Number(sku?.purchasePrice ?? 0),
    remark: `依据 AI 补货建议 #${row.id}`
  })
  acceptVisible.value = true
}

async function submitAccept() {
  await acceptFormRef.value.validate()
  accepting.value = true
  try {
    const res: any = await aiApi.accept({
      recoId: acceptReco.value.id,
      supplierId: acceptForm.supplierId,
      warehouseId: acceptForm.warehouseId,
      qty: Number(acceptForm.qty),
      unitCost: Number(acceptForm.unitCost),
      remark: acceptForm.remark || undefined
    })
    acceptVisible.value = false
    ElMessage.success(`已生成采购草稿 ${res.orderNo}，请前往采购订单提交审批`)
    loadRecos()
  } finally {
    accepting.value = false
  }
}

// ================= 销量预测 =================
const fcForm = reactive<any>({ storeId: auth.storeId || auth.stores[0]?.id || null, skuId: null, horizonDays: 14 })
const creatingForecast = ref(false)
const fcStatus = ref<string | undefined>(undefined)
const taskLoading = ref(false)
const tasks = ref<any[]>([])
const taskTotal = ref(0)
const taskPage = reactive({ page: 1, pageSize: 10 })

async function loadTasks() {
  taskLoading.value = true
  try {
    const params: any = { page: taskPage.page, pageSize: taskPage.pageSize }
    if (auth.storeId) params.storeId = auth.storeId
    if (fcStatus.value) params.status = fcStatus.value
    const res: any = await aiApi.tasks(params)
    tasks.value = res.items || []
    taskTotal.value = res.total || 0
  } finally {
    taskLoading.value = false
    schedulePoll()
  }
}
function schedulePoll() {
  if (pollTimer) window.clearTimeout(pollTimer)
  const active = tasks.value.some((t) => ['pending', 'running'].includes(t.status))
  if (active) {
    pollTimer = window.setTimeout(async () => {
      if (tab.value !== 'forecast') return
      try {
        const params: any = { page: taskPage.page, pageSize: taskPage.pageSize }
        if (auth.storeId) params.storeId = auth.storeId
        if (fcStatus.value) params.status = fcStatus.value
        const res: any = await aiApi.tasks(params)
        tasks.value = res.items || []
        taskTotal.value = res.total || 0
      } finally {
        schedulePoll()
      }
    }, 2500)
  }
}
async function createForecast() {
  if (!fcForm.storeId || !fcForm.skuId) {
    ElMessage.warning('请选择门店与商品 SKU')
    return
  }
  creatingForecast.value = true
  try {
    await aiApi.forecast({ storeId: fcForm.storeId, skuId: fcForm.skuId, horizonDays: fcForm.horizonDays })
    ElMessage.success('预测任务已提交，正在后台计算，完成后会站内通知')
    taskPage.page = 1
    await loadTasks()
  } finally {
    creatingForecast.value = false
  }
}

const taskVisible = ref(false)
const taskLoadingDetail = ref(false)
const task = ref<any>(null)
async function openTask(row: any) {
  taskVisible.value = true
  taskLoadingDetail.value = true
  try {
    task.value = await aiApi.task(row.id)
  } finally {
    taskLoadingDetail.value = false
  }
}

const forecastOption = computed(() => {
  const r = task.value?.result
  if (!r) return {}
  const history: any[] = r.history || []
  const points: any[] = r.points || []
  const dates = [...history.map((h) => h.date), ...points.map((p) => p.date)]
  const histData: any[] = [...history.map((h) => Number(h.qty)), ...points.map(() => null)]
  const startFc = Math.max(0, history.length - 1)
  const pad = new Array(startFc).fill(null)
  if (history.length) pad[startFc] = Number(history[history.length - 1]?.qty ?? 0)
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
    grid: { left: 12, right: 14, top: 36, bottom: 6, containLabel: true },
    xAxis: { type: 'category', data: dates, axisLabel: { color: '#64748b', fontSize: 11, formatter: (v: string) => String(v).slice(5) } },
    yAxis: { type: 'value', name: '销量', splitLine: { lineStyle: { color: '#eef2f7' } }, axisLabel: { color: '#64748b', fontSize: 11 } },
    series: [
      { name: '历史销量', type: 'line', smooth: true, symbol: 'none', data: histData, itemStyle: { color: '#64748b' }, lineStyle: { width: 2 }, areaStyle: { color: 'rgba(100,116,139,0.08)' } },
      { name: '预测上限', type: 'line', smooth: true, symbol: 'none', data: [...pad, ...points.map((p) => Number(p.upper))], lineStyle: { width: 1, type: 'dotted', color: '#c4b5fd' }, itemStyle: { color: '#c4b5fd' } },
      { name: '预测下限', type: 'line', smooth: true, symbol: 'none', data: [...pad, ...points.map((p) => Number(p.lower))], lineStyle: { width: 1, type: 'dotted', color: '#c4b5fd' }, itemStyle: { color: '#c4b5fd' }, areaStyle: { color: 'rgba(139,92,246,0.14)' } },
      { name: '预测销量', type: 'line', smooth: true, symbolSize: 5, data: [...pad, ...points.map((p) => Number(p.forecast))], itemStyle: { color: '#4f46e5' }, lineStyle: { width: 2.5, type: 'dashed' } }
    ]
  }
})

// ================= 智能问数 =================
const question = ref('')
const querying = ref(false)
const messages = ref<any[]>([])
const suggestions = ref<any[]>([])
const queryLogs = ref<any[]>([])
const qaBoxRef = ref<HTMLElement>()

function arrayKeys(arr: any[]) {
  if (!arr.length) return []
  return Object.keys(arr[0]).filter((k) => {
    const v = arr[0][k]
    return v === null || typeof v !== 'object'
  })
}
function scalarEntries(obj: any) {
  if (!obj || typeof obj !== 'object') return {}
  const out: Record<string, any> = {}
  Object.keys(obj).forEach((k) => {
    const v = obj[k]
    if (v === null || typeof v !== 'object') out[k] = v
  })
  return out
}

async function scrollBottom() {
  await nextTick()
  if (qaBoxRef.value) qaBoxRef.value.scrollTop = qaBoxRef.value.scrollHeight
}

async function ask(text?: string) {
  const q = (text ?? question.value).trim()
  if (!q || querying.value) return
  messages.value.push({ role: 'user', text: q })
  question.value = ''
  querying.value = true
  scrollBottom()
  try {
    const res: any = await aiApi.query({ question: q, storeId: auth.storeId || undefined })
    messages.value.push({ role: 'ai', text: res.answer, data: res.data, intent: res.intent, mode: res.mode, latencyMs: res.latencyMs, createdAt: res.createdAt })
    loadQueryLogs()
  } catch (e: any) {
    messages.value.push({ role: 'ai', text: '抱歉，本次查询失败：' + (e?.message || '请稍后重试'), intent: 'unknown', mode: 'rule' })
  } finally {
    querying.value = false
    scrollBottom()
  }
}
async function loadSuggestions() {
  try {
    suggestions.value = (await aiApi.suggestions()) || []
  } catch {
    suggestions.value = []
  }
}
async function loadQueryLogs() {
  try {
    const res: any = await aiApi.queryLogs({ page: 1, pageSize: 20 })
    queryLogs.value = res.items || []
  } catch {
    queryLogs.value = []
  }
}

function onTabChange() {
  if (tab.value === 'replenish') loadRecos()
  if (tab.value === 'forecast') loadTasks()
  if (tab.value === 'query') {
    loadQueryLogs()
    if (!messages.value.length) loadSuggestions()
  }
}

onMounted(async () => {
  loadOptions()
  await Promise.all([loadRecos(), loadSuggestions(), loadQueryLogs()])
})
onBeforeUnmount(() => {
  if (pollTimer) window.clearTimeout(pollTimer)
})
watch(() => auth.storeId, () => {
  loadRecos()
  if (tab.value === 'forecast') loadTasks()
})
</script>

<style scoped>
.expand-box {
  background: #f8fafc;
  border-radius: 8px;
  padding: 10px 14px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #334155;
}
.accept-info {
  background: #f8fafc;
  border-radius: 10px;
  padding: 10px 14px;
}
.qa-layout {
  display: flex;
  gap: 16px;
  min-height: 540px;
}
.qa-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e8ecf5;
  border-radius: 12px;
  overflow: hidden;
  background: #fbfcff;
}
.qa-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  max-height: 520px;
  min-height: 400px;
}
.qa-welcome {
  text-align: center;
  padding: 48px 20px 20px;
}
.qa-welcome-icon {
  width: 58px;
  height: 58px;
  border-radius: 16px;
  background: linear-gradient(135deg, #6366f1, #22d3ee);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
  margin: 0 auto 12px;
}
.qa-welcome h3 {
  margin: 0 0 8px;
  font-size: 17px;
}
.qa-welcome p {
  color: #64748b;
  font-size: 13px;
  line-height: 1.8;
  max-width: 460px;
  margin: 0 auto;
}
.qa-row {
  display: flex;
  gap: 10px;
  margin-bottom: 14px;
  align-items: flex-start;
}
.qa-row.user {
  flex-direction: row-reverse;
}
.qa-avatar {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: linear-gradient(135deg, #6366f1, #38bdf8);
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.qa-row.user .qa-avatar {
  background: #e2e8f0;
  color: #475569;
}
.qa-bubble {
  max-width: 86%;
  background: #fff;
  border: 1px solid #e8ecf5;
  border-radius: 12px;
  padding: 10px 14px;
  font-size: 13.5px;
  line-height: 1.75;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.03);
}
.qa-row.user .qa-bubble {
  background: #4f46e5;
  color: #fff;
  border-color: #4f46e5;
}
.qa-data {
  margin-top: 10px;
}
.qa-kv {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}
.qa-kv-item {
  background: #f8fafc;
  border-radius: 8px;
  padding: 6px 10px;
}
.qa-kv-item .k {
  display: block;
  font-size: 11.5px;
  color: #94a3b8;
}
.qa-kv-item .v {
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.qa-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  margin-top: 8px;
  font-size: 11.5px;
  color: #94a3b8;
}
.qa-thinking {
  color: #6366f1;
}
.qa-suggest {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 14px 0;
  border-top: 1px solid #eef1f7;
  background: #fff;
}
.qa-chip {
  font-size: 12.5px;
  padding: 4px 12px;
  border-radius: 16px;
  background: #eef2ff;
  color: #4338ca;
  cursor: pointer;
  transition: all 0.15s;
}
.qa-chip:hover {
  background: #4f46e5;
  color: #fff;
}
.qa-input {
  display: flex;
  gap: 8px;
  padding: 12px 14px;
  background: #fff;
}
.qa-side {
  width: 250px;
  flex-shrink: 0;
  border-left: 1px solid #eef1f7;
  padding-left: 16px;
}
.log-item {
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  border: 1px solid transparent;
}
.log-item:hover {
  background: #f8fafc;
  border-color: #e8ecf5;
}
@media (max-width: 1100px) {
  .qa-side {
    display: none;
  }
}
</style>
