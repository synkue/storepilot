<template>
  <Sheet :model-value="modelValue" title="选择商品" @update:model-value="(v) => emit('update:modelValue', v)">
    <div class="search-row" style="margin-bottom: 10px">
      <div class="input-wrap">
        <input v-model.trim="keyword" class="input" placeholder="商品名称 / 编码 / 条码" @keyup.enter="search" />
      </div>
      <button class="btn btn-soft btn-sm" style="min-height: 48px" @click="search">搜索</button>
    </div>
    <div v-if="loading" class="loading-block"><div class="spinner"></div><span>正在加载商品…</span></div>
    <template v-else>
      <div v-if="list.length" class="list-card" style="box-shadow: none; border: 1px solid var(--border)">
        <button v-for="s in list" :key="s.id" class="list-item" style="width: 100%; text-align: left" @click="pick(s)">
          <div class="avatar">{{ (s.spuName || s.name || '商').slice(0, 1) }}</div>
          <div class="grow">
            <div class="item-title ellipsis">{{ s.spuName && s.spuName !== s.name ? s.spuName + ' · ' + s.name : s.name }}</div>
            <div class="item-sub mono">{{ s.skuCode }}<span v-if="s.barcode"> · 条码 {{ s.barcode }}</span></div>
          </div>
          <div class="muted small" style="text-align: right; flex-shrink: 0">
            <div>¥{{ money(s.salePrice) }}</div>
            <div class="faint">{{ s.unit || '件' }}</div>
          </div>
        </button>
      </div>
      <div v-else class="empty">
        <div class="empty-icon">🔍</div>
        <div class="empty-title">未找到匹配商品</div>
        <div class="empty-desc">试试输入商品名称、SKU 编码或条码</div>
      </div>
    </template>
  </Sheet>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import Sheet from './Sheet.vue'
import { productApi } from '@/api'
import { money } from '@/utils/format'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{ (e: 'update:modelValue', v: boolean): void; (e: 'picked', sku: any): void }>()

const keyword = ref('')
const list = ref<any[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    list.value = (await productApi.skuOptions({ keyword: keyword.value || undefined, limit: 30 })) || []
  } catch {
    list.value = []
  } finally {
    loading.value = false
  }
}
function search() {
  load()
}
function pick(s: any) {
  emit('picked', s)
  emit('update:modelValue', false)
}

watch(
  () => props.modelValue,
  (v) => {
    if (v) {
      keyword.value = ''
      load()
    }
  }
)
</script>
