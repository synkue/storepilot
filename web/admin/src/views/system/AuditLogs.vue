<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>审计日志</h2>
        <p>记录本租户关键业务操作（新建、修改、审批、删除等）及请求上下文，便于追溯责任与排查问题</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="操作 / 摘要 / 操作人" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 150px" @change="search">
          <el-option v-for="m in MODULES" :key="m.value" :label="m.label" :value="m.value" />
        </el-select>
        <el-select v-model="query.success" placeholder="全部结果" clearable style="width: 120px" @change="search">
          <el-option label="成功" :value="true" />
          <el-option label="失败" :value="false" />
        </el-select>
        <el-date-picker
          v-model="dateRangeValue"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 240px"
          @change="search"
        />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无审计日志" style="width: 100%">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="audit-detail">
              <div class="desc-grid">
                <div class="desc-item"><div class="k">请求方法</div><div class="v mono">{{ row.method || '-' }}</div></div>
                <div class="desc-item"><div class="k">请求路径</div><div class="v mono">{{ row.path || '-' }}</div></div>
                <div class="desc-item"><div class="k">目标对象</div><div class="v">{{ row.targetType || '-' }} {{ row.targetId || '' }}</div></div>
                <div class="desc-item"><div class="k">IP 地址</div><div class="v mono">{{ row.ip || '-' }}</div></div>
                <div class="desc-item"><div class="k">门店 ID</div><div class="v">{{ row.storeId || '-' }}</div></div>
                <div class="desc-item"><div class="k">用户 ID</div><div class="v">{{ row.userId || '-' }}</div></div>
              </div>
              <div class="section-title" style="margin-top: 10px">请求摘要 / 变更详情</div>
              <pre class="detail-pre">{{ prettyDetail(row) }}</pre>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="130">
          <template #default="{ row }"><span class="mono">{{ row.username || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="模块" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" type="info">{{ moduleLabel(row.module) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="操作" width="140" show-overflow-tooltip />
        <el-table-column prop="summary" label="摘要" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">{{ row.summary || '-' }}</template>
        </el-table-column>
        <el-table-column label="结果" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.success ? 'success' : 'danger'" effect="light">{{ row.success ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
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
import { onMounted, reactive, ref } from 'vue'
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { auditApi } from '@/api'
import { dt } from '@/utils/format'

const MODULES = [
  { label: '认证', value: 'auth' },
  { label: '商品', value: 'product' },
  { label: '采购', value: 'purchase' },
  { label: '库存', value: 'inventory' },
  { label: '销售/收银', value: 'sale' },
  { label: '会员', value: 'member' },
  { label: '营销', value: 'marketing' },
  { label: '报表', value: 'report' },
  { label: 'AI', value: 'ai' },
  { label: '员工', value: 'staff' },
  { label: '门店', value: 'store' },
  { label: '租户', value: 'tenant' },
  { label: '平台', value: 'platform' }
]

const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const dateRangeValue = ref<[string, string] | null>(null)
const query = reactive<any>({ keyword: '', module: '', success: null as boolean | null, page: 1, pageSize: 20 })

function moduleLabel(m?: string) {
  return MODULES.find((x) => x.value === m)?.label || m || '-'
}
function prettyDetail(row: any) {
  const raw = row.detail
  if (!raw) return '（无详情）'
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return String(raw)
  }
}

async function load() {
  loading.value = true
  try {
    const res: any = await auditApi.logs({
      keyword: query.keyword || undefined,
      module: query.module || undefined,
      success: query.success === null || query.success === undefined || (query.success as any) === '' ? undefined : query.success,
      startDate: dateRangeValue.value?.[0] || undefined,
      endDate: dateRangeValue.value?.[1] || undefined,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = res?.items || []
    total.value = res?.total || 0
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  Object.assign(query, { keyword: '', module: '', success: null, page: 1 })
  dateRangeValue.value = null
  load()
}

onMounted(load)
</script>

<style scoped>
.audit-detail {
  padding: 8px 14px 12px 48px;
}
.detail-pre {
  margin: 8px 0 0;
  padding: 10px 12px;
  background: #f8fafc;
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.6;
  max-height: 240px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
