<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>消息中心</h2>
        <p>接收库存预警、审批待办与系统通知；未读消息会同步显示在顶栏铃铛徽标上</p>
      </div>
      <div class="actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button type="primary" :icon="Check" :disabled="!unreadCount" @click="readAll">全部标为已读</el-button>
      </div>
    </div>

    <div class="sp-card">
      <div class="toolbar">
        <el-radio-group v-model="query.unreadOnly" @change="search">
          <el-radio-button :value="false">全部消息</el-radio-button>
          <el-radio-button :value="true">仅未读</el-radio-button>
        </el-radio-group>
        <div class="right muted">未读 {{ unreadCount }} 条 / 共 {{ total }} 条</div>
      </div>

      <div v-loading="loading" class="msg-list">
        <div v-for="m in list" :key="m.id" class="msg-item" :class="{ unread: !m.isRead }">
          <div class="msg-icon" :class="m.isRead ? 'read' : ''">
            <el-icon><Bell /></el-icon>
          </div>
          <div class="grow" style="min-width: 0">
            <div class="flex" style="gap: 8px; flex-wrap: wrap">
              <b class="msg-title">{{ m.title }}</b>
              <el-tag size="small" effect="plain">{{ TYPE_LABEL[m.type] || m.type || '通知' }}</el-tag>
              <el-tag v-if="!m.isRead" size="small" type="danger" effect="light" round>未读</el-tag>
            </div>
            <div class="msg-content">{{ m.content }}</div>
            <div class="muted" style="font-size: 12px; margin-top: 6px">
              发送时间：{{ dt(m.createdAt) }}
              <span v-if="m.readAt"> · 已读于 {{ dt(m.readAt) }}</span>
            </div>
          </div>
          <div class="msg-actions">
            <el-button v-if="!m.isRead" link type="primary" size="small" @click="markRead(m)">标为已读</el-button>
          </div>
        </div>
        <el-empty v-if="!loading && !list.length" :description="query.unreadOnly ? '没有未读消息' : '暂无消息'" />
      </div>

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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Bell, Check, Refresh } from '@element-plus/icons-vue'
import { messageApi } from '@/api'
import { dt } from '@/utils/format'

const TYPE_LABEL: Record<string, string> = {
  stock_warning: '库存预警',
  forecast_done: '销量预测',
  approval_pending: '审批待办',
  approval_result: '审批结果',
  purchase: '采购审批',
  purchase_order: '采购审批',
  stocktake: '库存盘点',
  transfer: '门店调拨',
  adjustment: '报损报溢',
  approval: '审批待办',
  system: '系统通知',
  member: '会员通知',
  sale: '销售通知'
}

const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const unreadCount = ref(0)
const query = reactive<any>({ unreadOnly: false, page: 1, pageSize: 10 })

function notifyUnread() {
  window.dispatchEvent(new CustomEvent('sp:unread-changed'))
}
async function loadUnread() {
  try {
    const res: any = await messageApi.unreadCount()
    unreadCount.value = res?.count || 0
  } catch {
    unreadCount.value = 0
  }
}
async function load() {
  loading.value = true
  try {
    const res: any = await messageApi.list({ unreadOnly: query.unreadOnly || undefined, page: query.page, pageSize: query.pageSize })
    list.value = res?.items || []
    total.value = res?.total || 0
    loadUnread()
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
async function markRead(m: any) {
  await messageApi.read(m.id)
  ElMessage.success('已标为已读')
  if (query.unreadOnly) await load()
  else {
    m.isRead = true
    m.readAt = new Date().toISOString()
    loadUnread()
  }
  notifyUnread()
}
async function readAll() {
  try {
    await ElMessageBox.confirm('确定将全部未读消息标记为已读吗？', '全部标为已读', { type: 'info' })
  } catch {
    return
  }
  const n = await messageApi.readAll()
  ElMessage.success(`已标记 ${n ?? ''} 条消息为已读`)
  await load()
  notifyUnread()
}

onMounted(load)
</script>

<style scoped>
.msg-list {
  min-height: 160px;
}
.msg-item {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 14px 4px;
  border-bottom: 1px solid var(--sp-border);
}
.msg-item:last-child {
  border-bottom: none;
}
.msg-icon {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--sp-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  flex-shrink: 0;
}
.msg-icon.read {
  background: #cbd5e1;
}
.msg-item.unread .msg-title {
  color: var(--sp-primary);
}
.msg-content {
  margin-top: 6px;
  color: var(--sp-text-2);
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}
.msg-actions {
  flex-shrink: 0;
  padding-top: 2px;
}
</style>
