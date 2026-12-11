<script setup lang="ts">
/**
 * 公开溯源查询入口（消费者 H5，无需登录）。
 *
 * 两种输入：
 *  - 批次号（如 TB-01）→ 批次查询页 /trace/h5/batch/:batchNo；
 *  - 单品溯源码（如 TB-01-0001）→ 原扫码页 /trace/h5/:code。
 * 扫码支持摄像头实时识别，摄像头不可用时回退到相册/拍照选图。
 */
import { nextTick, onBeforeUnmount, ref } from 'vue'
import { useRouter } from 'vue-router'
import type { RouteLocationNamedRaw } from 'vue-router'
import jsQR from 'jsqr'
import { park } from '@/api/store'

const router = useRouter()

const keyword = ref('')
const errorText = ref('')
const scanning = ref(false)
const scanHint = ref('')

const videoEl = ref<HTMLVideoElement | null>(null)
const fileInputEl = ref<HTMLInputElement | null>(null)

let stream: MediaStream | null = null
let rafId: number | null = null
let lastScanAt = 0

/** 统一解析：完整 URL / 裸溯源码 / 裸批次号 → 目标路由 */
function resolveTarget(raw: string): RouteLocationNamedRaw | null {
  const value = raw.trim()
  if (!value) return null

  let path = value
  if (/^https?:\/\//i.test(value)) {
    try {
      path = decodeURIComponent(new URL(value).pathname)
    } catch {
      return null
    }
  }

  const segments = path.split('/').filter(Boolean)
  const last = segments[segments.length - 1] ?? ''
  if (!last) return null

  if (path.includes('/trace/h5/batch/')) {
    return { name: 'trace-batch-h5', params: { batchNo: last } }
  }
  if (path.includes('/trace/h5/')) {
    return { name: 'trace-h5', params: { code: last } }
  }
  // 溯源码 = 批次号 + 4 位流水；其余按批次号处理
  if (/-\d{4}$/.test(last)) {
    return { name: 'trace-h5', params: { code: last } }
  }
  return { name: 'trace-batch-h5', params: { batchNo: last } }
}

function goSearch() {
  errorText.value = ''
  const target = resolveTarget(keyword.value)
  if (!target) {
    errorText.value = '请输入批次号或溯源码'
    return
  }
  void router.push(target)
}

function goWithValue(raw: string) {
  const target = resolveTarget(raw)
  if (!target) {
    errorText.value = '未识别到有效的批次号或溯源码'
    return
  }
  void router.push(target)
}

function stopScan() {
  scanning.value = false
  scanHint.value = ''
  if (rafId !== null) {
    cancelAnimationFrame(rafId)
    rafId = null
  }
  if (stream) {
    stream.getTracks().forEach((track) => track.stop())
    stream = null
  }
  if (videoEl.value) {
    videoEl.value.srcObject = null
  }
}

function openPicker() {
  fileInputEl.value?.click()
}

function decodeFrame(context: CanvasRenderingContext2D, width: number, height: number): string | null {
  const image = context.getImageData(0, 0, width, height)
  return jsQR(image.data, width, height, { inversionAttempts: 'attemptBoth' })?.data ?? null
}

function scanFrame(timestamp: number) {
  if (!scanning.value) return
  const video = videoEl.value
  if (video && video.readyState >= 2 && timestamp - lastScanAt > 220) {
    lastScanAt = timestamp
    const width = video.videoWidth
    const height = video.videoHeight
    if (width > 0 && height > 0) {
      const canvas = document.createElement('canvas')
      canvas.width = width
      canvas.height = height
      const context = canvas.getContext('2d', { willReadFrequently: true })
      if (context) {
        context.drawImage(video, 0, 0, width, height)
        const decoded = decodeFrame(context, width, height)
        if (decoded) {
          stopScan()
          goWithValue(decoded)
          return
        }
      }
    }
  }
  rafId = requestAnimationFrame(scanFrame)
}

async function startScan() {
  errorText.value = ''
  if (!navigator.mediaDevices?.getUserMedia) {
    openPicker()
    return
  }
  scanning.value = true
  scanHint.value = '正在启动摄像头…'
  await nextTick()
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: 'environment' },
      audio: false,
    })
    const video = videoEl.value
    if (!video) {
      stopScan()
      return
    }
    video.srcObject = stream
    await video.play()
    scanHint.value = '将二维码放入取景框内'
    lastScanAt = 0
    rafId = requestAnimationFrame(scanFrame)
  } catch {
    stopScan()
    errorText.value = '无法调用摄像头，请改用相册/拍照识别或手动输入'
    openPicker()
  }
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  errorText.value = ''
  try {
    const bitmap = await createImageBitmap(file)
    const canvas = document.createElement('canvas')
    canvas.width = bitmap.width
    canvas.height = bitmap.height
    const context = canvas.getContext('2d', { willReadFrequently: true })
    if (!context) {
      errorText.value = '图片解析失败，请更换图片或手动输入'
      return
    }
    context.drawImage(bitmap, 0, 0)
    bitmap.close()
    const decoded = decodeFrame(context, canvas.width, canvas.height)
    if (!decoded) {
      errorText.value = '未识别到有效二维码，请更换图片或手动输入'
      return
    }
    goWithValue(decoded)
  } catch {
    errorText.value = '图片解析失败，请更换图片或手动输入'
  }
}

onBeforeUnmount(stopScan)
</script>

<template>
  <div class="h5-page">
    <div class="h5-shell">
      <div class="h5-hero">
        <span class="h5-hero__badge">农产品溯源 · 一物一码</span>
        <h1>溯源查询</h1>
        <p>{{ park.name }} · 输入批次号或扫码查看溯源档案</p>
      </div>

      <div class="h5-body">
        <section class="h5-card">
          <h2>批次号 / 溯源码</h2>
          <label class="query-field">
            <span>请输入批次号或溯源码</span>
            <input
              v-model="keyword"
              class="query-input"
              placeholder="如 TB-01 或 TB-01-0001"
              @keyup.enter="goSearch"
            />
          </label>
          <p v-if="errorText" class="query-error">{{ errorText }}</p>
          <div class="query-actions">
            <button class="query-btn query-btn--primary" type="button" @click="goSearch">查询</button>
            <button class="query-btn query-btn--ghost" type="button" @click="startScan">扫码查询</button>
          </div>
          <p class="query-note">也可直接用手机相机扫描产品包装上的二维码。</p>
          <input
            ref="fileInputEl"
            class="query-file"
            type="file"
            accept="image/*"
            capture="environment"
            @change="onFileChange"
          />
        </section>

        <section v-if="scanning" class="h5-card scan-card">
          <h2>扫码识别</h2>
          <div class="scan-stage">
            <video ref="videoEl" class="scan-video" muted playsinline />
            <div class="scan-frame" />
          </div>
          <p class="scan-hint">{{ scanHint }}</p>
          <button class="query-btn query-btn--ghost" type="button" @click="stopScan">取消扫码</button>
        </section>

        <div class="h5-footer">
          数据由{{ park.name }}提供 · 本页面无需登录
          <div style="margin-top: 6px">
            <RouterLink class="h5-footer__link" to="/portals">返回平台总览</RouterLink>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.query-field {
  display: block;
}

.query-field span {
  display: block;
  margin-bottom: 7px;
  font-size: 11.5px;
  color: var(--muted);
}

.query-input {
  width: 100%;
  height: 42px;
  padding: 0 12px;
  border: 1px solid var(--line-strong);
  border-radius: 10px;
  background: var(--bg-card-solid);
  font-size: 13px;
  color: var(--ink);
}

.query-input:focus {
  outline: none;
  border-color: var(--brand);
}

.query-error {
  margin-top: 8px;
  font-size: 11.5px;
  color: #c0392b;
}

.query-actions {
  display: flex;
  gap: 10px;
  margin-top: 14px;
}

.query-btn {
  flex: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 42px;
  border-radius: 10px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.query-btn--primary {
  border: 0;
  background: var(--brand);
  color: #fff;
}

.query-btn--ghost {
  border: 1px solid var(--line-strong);
  background: var(--bg-card-solid);
  color: var(--ink);
}

.query-note {
  margin-top: 10px;
  font-size: 11px;
  line-height: 1.7;
  color: var(--faint);
}

.query-file {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.scan-stage {
  position: relative;
  overflow: hidden;
  border-radius: 12px;
  background: #000;
  aspect-ratio: 4 / 3;
}

.scan-video {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.scan-frame {
  position: absolute;
  inset: 18%;
  border: 2px solid rgba(255, 255, 255, 0.85);
  border-radius: 12px;
}

.scan-hint {
  margin: 10px 0 12px;
  font-size: 11.5px;
  color: var(--muted);
  text-align: center;
}

.h5-footer__link {
  color: var(--brand);
  border-bottom: 1px dashed var(--line-strong);
}
</style>
