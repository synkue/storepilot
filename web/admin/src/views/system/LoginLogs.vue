<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>登录日志</h2>
        <p>记录本租户账号的登录成功与失败明细，用于安全审计与异常排查</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-input v-model="query.username" placeholder="用户名" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div class="right muted">共 {{ total }} 条</div>
      </div>

      <el-table v-loading="loading" :data="list" empty-text="暂无登录日志" style="width: 100%">
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ dt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="username" label="用户名" min-width="140">
          <template #default="{ row }"><span class="mono">{{ row.username || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.success ? 'success' : 'danger'" effect="light">{{ row.success ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="message" label="说明" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.message || '-' }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP 地址" width="150">
          <template #default="{ row }"><span class="mono">{{ row.ip || '-' }}</span></template>
        </el-table-column>
        <el-table-column prop="userAgent" label="客户端" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ row.userAgent || '-' }}</template>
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
import { staffApi } from '@/api'
import { dt } from '@/utils/format'

const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive<any>({ username: '', page: 1, pageSize: 20 })

async function load() {
  loading.value = true
  try {
    const res: any = await staffApi.loginLogs({ username: query.username || undefined, page: query.page, pageSize: query.pageSize })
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
  query.username = ''
  query.page = 1
  load()
}

onMounted(load)
</script>
