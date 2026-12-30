<template>
  <div class="page">
    <header class="topbar">
      <div class="topbar-row">
        <button v-if="backPath" class="topbar-action" style="margin-left: 0" aria-label="返回" @click="goBack">
          <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6" /></svg>
        </button>
        <div class="grow">
          <div class="topbar-title">{{ pageTitle }}</div>
          <div class="topbar-sub">{{ subtitle }}</div>
        </div>
        <button class="topbar-action" aria-label="刷新" @click="refreshPage">
          <svg viewBox="0 0 24 24" width="19" height="19" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.64-6.36" /><path d="M21 3v6h-6" /></svg>
        </button>
      </div>
      <button v-if="!backPath" class="store-chip" @click="storeSheet = true">
        <svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 6-9 12-9 12S3 16 3 10a9 9 0 0 1 18 0Z" /><circle cx="12" cy="10" r="3" /></svg>
        <span class="ellipsis">{{ auth.currentStore?.name || '未选择门店' }}</span>
        <span class="arrow">▼</span>
      </button>
    </header>

    <div class="layout-content">
      <router-view :key="viewKey" />
    </div>

    <nav class="tabbar">
      <button v-for="t in tabs" :key="t.key" class="tab-item" :class="{ active: route.meta.tab === t.key }" @click="router.push(t.path)">
        <svg v-if="t.key === 'dashboard'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="9" rx="2" /><rect x="14" y="3" width="7" height="5" rx="2" /><rect x="14" y="12" width="7" height="9" rx="2" /><rect x="3" y="16" width="7" height="5" rx="2" /></svg>
        <svg v-else-if="t.key === 'inventory'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M21 8V6a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v2" /><path d="M3 8v9a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8" /><path d="M3 10h18" /><path d="M10 14h4" /></svg>
        <svg v-else-if="t.key === 'stocktakes'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="4" width="14" height="17" rx="2" /><path d="M9 4V3h6v1" /><path d="M9 10h6" /><path d="M9 14h6" /><path d="M9 18h3" /></svg>
        <svg v-else-if="t.key === 'approvals'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M9 11l3 3 8-8" /><path d="M20 12v6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h9" /></svg>
        <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="4" /><path d="M4 21c0-4 3.6-7 8-7s8 3 8 7" /></svg>
        <span>{{ t.label }}</span>
      </button>
    </nav>

    <Sheet v-model="storeSheet" title="切换门店">
      <div class="notice-box info" style="margin-bottom: 12px">切换门店后，看板、库存、盘点与审批数据将按新门店范围重新加载。</div>
      <div class="list-card" style="box-shadow: none; border: 1px solid var(--border)">
        <button v-for="s in auth.stores" :key="s.id" class="list-item" style="width: 100%; text-align: left" @click="chooseStore(s)">
          <div class="avatar">{{ (s.name || '店').slice(0, 1) }}</div>
          <div class="grow">
            <div class="item-title">{{ s.name }}</div>
            <div class="item-sub">{{ s.code }}<span v-if="s.address"> · {{ s.address }}</span></div>
          </div>
          <span v-if="s.id === auth.storeId" class="tag tag-indigo">当前</span>
        </button>
      </div>
      <div v-if="!auth.stores.length" class="empty">
        <div class="empty-title">没有可访问的门店</div>
        <div class="empty-desc">请联系租户管理员为您的账号授权门店</div>
      </div>
    </Sheet>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Sheet from '@/components/Sheet.vue'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/utils/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const storeSheet = ref(false)
const refreshTick = ref(0)

const tabs = [
  { key: 'dashboard', label: '看板', path: '/dashboard' },
  { key: 'inventory', label: '库存', path: '/inventory' },
  { key: 'stocktakes', label: '盘点', path: '/stocktakes' },
  { key: 'approvals', label: '审批', path: '/approvals' },
  { key: 'me', label: '我的', path: '/me' }
]

const pageTitle = computed(() => (route.meta.title as string) || 'StorePilot')
const backPath = computed(() => (route.meta.back as string) || '')
const subtitle = computed(() => {
  const u = auth.user
  if (!u) return ''
  return u.roleNames ? `${u.name || u.username} · ${u.roleNames}` : u.name || u.username || ''
})
const viewKey = computed(() => `${route.fullPath}#${refreshTick.value}`)

function goBack() {
  if (backPath.value) router.push(backPath.value)
  else router.back()
}
function refreshPage() {
  refreshTick.value++
}
function chooseStore(s: any) {
  if (s.id !== auth.storeId) {
    auth.setStore(s.id)
    toast(`已切换至 ${s.name}`, 'success')
  }
  storeSheet.value = false
}
</script>

<style scoped>
.layout-content {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  position: relative;
}
</style>
