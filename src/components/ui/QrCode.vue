<script setup lang="ts">
/**
 * 真·二维码。
 *
 * 旧实现用 LCG 伪随机拼点阵 + 三个定位角，看起来像二维码，但**没有任何编码逻辑**，
 * 手机扫不出来——整个溯源链路因此是断的（见 2026-12-01 审计 §2.1）。
 * 现在改为调用 `qrcode` 做真正的 QR 编码（含 Reed-Solomon 纠错），输出 SVG 字符串，
 * 矢量渲染、可打印、可被任何扫码器识别。
 */
import { ref, watch } from 'vue'
import QRCode from 'qrcode'

const props = withDefaults(
  defineProps<{
    text: string
    size?: number
    dark?: string
  }>(),
  { size: 170, dark: '#173024' },
)

const svg = ref('')
const error = ref('')

async function render() {
  const value = (props.text ?? '').trim()
  if (!value) {
    svg.value = ''
    error.value = ''
    return
  }
  try {
    svg.value = await QRCode.toString(value, {
      type: 'svg',
      margin: 1,
      width: props.size,
      errorCorrectionLevel: 'M',
      color: { dark: props.dark, light: '#ffffff' },
    })
    error.value = ''
  } catch {
    svg.value = ''
    error.value = '二维码生成失败'
  }
}

watch(() => [props.text, props.size, props.dark], render, { immediate: true })
</script>

<template>
  <div class="qr-code" :style="{ width: `${size}px`, height: `${size}px` }">
    <!-- eslint-disable-next-line vue/no-v-html -- 内容来自 qrcode 库生成的 SVG，不含用户输入 -->
    <div v-if="svg" class="qr-code__svg" v-html="svg" />
    <div v-else class="qr-code__empty">{{ error || '生成中…' }}</div>
  </div>
</template>

<style scoped>
.qr-code {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 6px;
  border-radius: 10px;
  background: #fff;
  border: 1px solid var(--line);
}

.qr-code__svg {
  width: 100%;
  height: 100%;
}

.qr-code__svg :deep(svg) {
  display: block;
  width: 100%;
  height: 100%;
}

.qr-code__empty {
  font-size: 12px;
  color: var(--muted);
}
</style>
