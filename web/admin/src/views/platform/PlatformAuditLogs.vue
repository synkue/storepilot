<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>平台审计</h2>
        <p>汇总平台级与各租户的关键操作记录；平台管理员访问租户相关数据的行为同样会留痕</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="摘要关键词" clearable style="width: 240px" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 160px" @change="search">
          <el-option v-for="m in MODULES" :key="m.value" :label="m.label" :value="m.value" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div class="right muted">共 {{ total }} 条</div>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无平台审计日志" style="width: 100%">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="audit-detail">
              <div class="desc-grid">
                <div class="desc-item"><div class="k">请求方法</div><div class="v mono">{{ row.method || '-' }}</div></div>
                <div class="desc-item"><div class="k">请求路径</div><div class="v mono">{{ row.path || '-' }}</div></div>
                <div class="desc-item"><div class="k">目标对象</div><div class="v">{{ row.targetType || '-' }} {{ row.targetId || '' }}</div></div>
                <div class="desc-item"><div class="k">租户 ID</div><div class="v">{{ row.tenantId ?? '-' }}</div></div>
                <div class="desc-item"><div class="k">操作人 ID</div><div class="v">{{ row.userId ?? '-' }}</div></div>
                <div class="desc-item"><div class="k">IP 地址</div><div class="v mono">{{ row.ip || '-' }}</div></div>
              </div>
              <div class="section-title" style="margin-top: 10px">变更详情</div>
              <pre class="detail-pre">{{ prettyDetail(row) }}</pre>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="租户" min-width="140">
          <template #default="{ row }">
            <span>{{ row.tenantName || (row.tenantId ? '租户 #' + row.tenantId : '平台级') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="120">
          <template #default="{ row }"><span class="mono">{{ row.username || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="模块" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" type="info">{{ moduleLabel(row.module) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="操作" width="140" show-overflow-tooltip />
        <el-table-column prop="summary" label="摘要" min-width="240" show-overflow-tooltip>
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
import { platformApi } from '@/api'
import { dt } from '@/utils/format'

const MODULES = [
  { label: '平台', value: 'platform' },
  { label: '租户', value: 'tenant' },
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
  { label: '门店', value: 'store' }
]

const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive<any>({ keyword: '', module: '', page: 1, pageSize: 20 })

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
    const res: any = await platformApi.auditLogs({ keyword: query.keyword || undefined, module: query.module || undefined, page: query.page, pageSize: query.pageSize })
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
  Object.assign(query, { keyword: '', module: '', page: 1 })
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
