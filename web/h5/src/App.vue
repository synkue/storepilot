<template>
  <div class="app-frame">
    <router-view />
    <transition name="toast-fade">
      <div v-if="ui.toast.show" class="toast" :class="ui.toast.type">{{ ui.toast.msg }}</div>
    </transition>
    <div v-if="ui.confirm.show" class="confirm-mask" @click.self="answerConfirm(false)">
      <div class="confirm-box">
        <div class="confirm-title">{{ ui.confirm.title }}</div>
        <div v-if="ui.confirm.message" class="confirm-msg">{{ ui.confirm.message }}</div>
        <div class="confirm-actions">
          <button class="btn" @click="answerConfirm(false)">{{ ui.confirm.cancelText }}</button>
          <button class="btn" :class="ui.confirm.danger ? 'btn-confirm-danger' : 'btn-primary'" @click="answerConfirm(true)">
            {{ ui.confirm.confirmText }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ui, answerConfirm } from '@/utils/ui'
</script>

<style scoped>
.btn-confirm-danger {
  background: var(--danger);
  color: #fff;
  box-shadow: 0 6px 14px rgba(220, 38, 38, 0.25);
}
.toast-fade-enter-active,
.toast-fade-leave-active {
  transition: opacity 0.2s, transform 0.2s;
}
.toast-fade-enter-from,
.toast-fade-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}
</style>
