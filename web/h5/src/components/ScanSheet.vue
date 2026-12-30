<template>
  <Teleport to="body">
    <div v-if="modelValue" class="scan-overlay">
      <div class="scan-top">
        <button class="scan-close" aria-label="关闭扫码" @click="close">✕</button>
        <div class="title">扫码识别条码</div>
        <div style="width: 38px"></div>
      </div>
      <div class="scan-view">
        <video v-show="cameraState === 'running' || cameraState === 'starting'" ref="videoRef" playsinline muted autoplay></video>
        <template v-if="cameraState === 'running'">
          <div class="scan-frame"></div>
          <div class="scan-hint">将商品条码放入取景框内，识别后自动填入</div>
        </template>
        <div v-else-if="cameraState === 'starting'" class="loading-block" style="color: #cbd5e1">
          <div class="spinner"></div>
          <span>正在启动摄像头…</span>
        </div>
        <div v-else-if="cameraState === 'unsupported'" class="empty" style="color: #94a3b8; padding: 24px">
          <div class="empty-title" style="color: #e2e8f0">无法使用摄像头扫码</div>
          <div class="empty-desc">{{ errText }}</div>
        </div>
        <div v-else-if="cameraState === 'idle'" class="loading-block" style="color: #cbd5e1">
          <div class="spinner"></div>
          <span>准备中…</span>
        </div>
      </div>
      <div class="scan-manual">
        <div v-if="errText && cameraState !== 'unsupported'" class="scan-error">{{ errText }}</div>
        <div v-if="cameraState === 'error' || cameraState === 'denied'" style="margin-bottom: 10px">
          <button class="btn btn-sm" style="background: rgba(255, 255, 255, 0.14); color: #fff" @click="startCamera">重新尝试摄像头</button>
        </div>
        <div class="row" style="gap: 8px">
          <input
            v-model.trim="manual"
            class="input"
            inputmode="numeric"
            enterkeyhint="search"
            placeholder="或手动输入 / 扫码枪输入条码"
            @keyup.enter="submitManual"
          />
          <button class="btn btn-primary" style="min-height: 48px; padding: 0 18px" @click="submitManual">确定</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { toast } from '@/utils/ui'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{ (e: 'update:modelValue', v: boolean): void; (e: 'scanned', code: string): void }>()

const videoRef = ref<HTMLVideoElement>()
const manual = ref('')
const errText = ref('')
const cameraState = ref<'idle' | 'starting' | 'running' | 'unsupported' | 'denied' | 'error'>('idle')

let stream: MediaStream | null = null
let timer: number | undefined
let detector: any = null

function stopCamera() {
  if (timer) {
    window.clearInterval(timer)
    timer = undefined
  }
  if (stream) {
    stream.getTracks().forEach((t) => t.stop())
    stream = null
  }
  if (videoRef.value) videoRef.value.srcObject = null
}

async function startCamera() {
  stopCamera()
  errText.value = ''
  if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== 'function') {
    cameraState.value = 'unsupported'
    errText.value = '当前浏览器或访问环境不支持摄像头调用（需 HTTPS 或 localhost），请手动输入条码。'
    return
  }
  const BD = (window as any).BarcodeDetector
  if (typeof BD !== 'function') {
    cameraState.value = 'unsupported'
    errText.value = '当前浏览器不支持自动识别条码，请手动输入条码或使用扫码枪。'
    return
  }
  cameraState.value = 'starting'
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false
    })
    await nextTick()
    if (videoRef.value) {
      videoRef.value.srcObject = stream
      try {
        await videoRef.value.play()
      } catch {
        /* 某些浏览器自动播放策略下忽略 */
      }
    }
    try {
      detector = new BD({ formats: ['ean_13', 'ean_8', 'code_128', 'code_39', 'code_93', 'upc_a', 'upc_e', 'qr_code', 'itf'] })
    } catch {
      detector = new BD()
    }
    cameraState.value = 'running'
    timer = window.setInterval(detectLoop, 280)
  } catch (e: any) {
    stopCamera()
    const name = String(e?.name || '')
    if (name === 'NotAllowedError' || name === 'PermissionDeniedError' || name === 'SecurityError') {
      cameraState.value = 'denied'
      errText.value = '摄像头权限被拒绝。请在浏览器设置中允许访问摄像头后点击重试，或直接手动输入条码。'
    } else if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
      cameraState.value = 'error'
      errText.value = '未检测到可用的摄像头，请手动输入条码。'
    } else if (name === 'NotReadableError' || name === 'TrackStartError') {
      cameraState.value = 'error'
      errText.value = '摄像头被其他应用占用或无法启动，请关闭占用后重试，或手动输入条码。'
    } else if (name === 'OverconstrainedError') {
      cameraState.value = 'error'
      errText.value = '摄像头不支持当前参数，请重试或手动输入条码。'
    } else {
      cameraState.value = 'error'
      errText.value = `无法启动摄像头${name ? '（' + name + '）' : ''}，请手动输入条码。`
    }
  }
}

async function detectLoop() {
  if (cameraState.value !== 'running' || !detector || !videoRef.value) return
  const v = videoRef.value
  if (v.readyState < 2 || !v.videoWidth) return
  try {
    const codes = await detector.detect(v)
    if (codes && codes.length && codes[0].rawValue) {
      const val = String(codes[0].rawValue).trim()
      if (val) finish(val)
    }
  } catch {
    /* 单帧识别失败忽略，继续下一帧 */
  }
}

function finish(code: string) {
  stopCamera()
  try {
    navigator.vibrate?.(60)
  } catch {
    /* ignore */
  }
  emit('scanned', code)
  emit('update:modelValue', false)
}

function submitManual() {
  const code = manual.value.trim()
  if (!code) {
    toast('请输入或扫描条码')
    return
  }
  finish(code)
}

function close() {
  stopCamera()
  emit('update:modelValue', false)
}

watch(
  () => props.modelValue,
  (v) => {
    if (v) {
      manual.value = ''
      errText.value = ''
      cameraState.value = 'idle'
      nextTick(() => startCamera())
    } else {
      stopCamera()
    }
  }
)

onBeforeUnmount(stopCamera)
</script>
