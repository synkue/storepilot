<template>
  <Teleport to="body">
    <div v-if="modelValue" class="sheet-mask" @click.self="close">
      <div class="sheet-panel">
        <div class="sheet-head">
          <div class="sheet-title">{{ title }}</div>
          <button class="sheet-close" aria-label="关闭" @click="close">✕</button>
        </div>
        <div class="sheet-body">
          <slot />
        </div>
        <div v-if="$slots.footer" class="sheet-footer">
          <slot name="footer" />
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
defineProps<{ modelValue: boolean; title?: string }>()
const emit = defineEmits<{ (e: 'update:modelValue', v: boolean): void }>()
function close() {
  emit('update:modelValue', false)
}
</script>
