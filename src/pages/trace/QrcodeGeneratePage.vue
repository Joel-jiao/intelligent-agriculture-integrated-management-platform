<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import QrCode from '@/components/ui/QrCode.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { generateTraceCodes } from '@/api/endpoints'
import { batches } from '@/api/store'
import type { TraceBatch } from '@/data/types'
import { buildCsv, downloadText, formatNumber, today } from '@/utils/format'

const toast = useToast()
const route = useRoute()

interface GeneratedCode {
  seq: number
  code: string
  batchNo: string
  status: '待打印'
}

const pendingBatches = computed(() => batches.filter((item) => item.status === '待赋码'))
const codedBatches = computed(() => batches.filter((item) => item.status === '已赋码'))

const initialBatchNo = typeof route.query.batch === 'string' ? route.query.batch : ''
const requestedBatch = pendingBatches.value.find((item) => item.batchNo === initialBatchNo)
const selectedNo = ref(requestedBatch?.batchNo ?? (pendingBatches.value[0]?.batchNo ?? ''))
const selectedBatch = computed(() => pendingBatches.value.find((item) => item.batchNo === selectedNo.value))

/**
 * 当前展示的批次。
 *
 * 生成成功后后端会把批次状态改成「已赋码」，它随即从 pendingBatches 里消失，
 * 如果直接绑 selectedBatch，刚生成完的结果区就会整块变空。这里保留一份快照兜底。
 */
const snapshot = ref<TraceBatch | null>(null)
const currentBatch = computed(() => selectedBatch.value ?? snapshot.value)

const quantity = ref(12)
const remark = ref('')
const generating = ref(false)
const progress = ref(0)
const results = ref<GeneratedCode[]>([])

const maxQuantity = computed(() => {
  const batch = currentBatch.value
  if (!batch) return 0
  return Math.max(0, Math.min(50, batch.weight - batch.qrCount))
})

const previewCode = computed(() => results.value[0]?.code ?? '')

let timer: ReturnType<typeof window.setInterval> | null = null

function stopTimer() {
  if (timer !== null) {
    window.clearInterval(timer)
    timer = null
  }
}

onBeforeUnmount(stopTimer)

watch(selectedNo, () => {
  stopTimer()
  generating.value = false
  progress.value = 0
  results.value = []
  if (quantity.value > maxQuantity.value) quantity.value = Math.max(1, maxQuantity.value)
})

watch(maxQuantity, (value) => {
  if (quantity.value > value) quantity.value = Math.max(1, value)
})

/**
 * 赋码改为真实落库：POST /trace/batches/{batchNo}/codes。
 *
 * 之前是前端拼 `${batchNo}-0001` 再走一个假进度条——码只存在于这一页，
 * 刷新即丢、批次 qrCount 不动、扫任意码都查不到东西。
 * 现在服务端按批次内最大 seq 继续发号（保证唯一），并同步累加 qrCount。
 */
async function generate() {
  const batch = currentBatch.value
  if (!batch) {
    toast.error('请选择可赋码批次')
    return
  }
  const total = Number(quantity.value)
  if (!Number.isFinite(total) || total <= 0) {
    toast.error('生成数量需大于 0')
    return
  }
  if (total > maxQuantity.value) {
    toast.error(`单次最多生成 ${maxQuantity.value} 枚溯源码`)
    return
  }
  stopTimer()
  generating.value = true
  progress.value = 10
  results.value = []
  try {
    const created = await generateTraceCodes(batch.batchNo, total)
    progress.value = 100
    results.value = created.map((item) => ({
      seq: item.seq,
      code: item.code,
      batchNo: item.batchNo,
      status: '待打印' as const,
    }))
    // 批次统计与本地集合同步，避免"码生成了、批次还是待赋码"
    batch.qrCount = batch.qrCount + total
    batch.status = '已赋码'
    snapshot.value = { ...batch }
    toast.success(`批次 ${batch.batchNo} 已生成 ${total} 枚溯源码并入库`)
  } catch (error) {
    progress.value = 0
    toast.error(`赋码失败：${(error as Error).message}`)
  } finally {
    generating.value = false
  }
}

function downloadAll() {
  if (results.value.length === 0) {
    toast.warn('请先生成溯源码后再下载')
    return
  }
  const batchNo = currentBatch.value?.batchNo ?? 'unknown'
  const data = results.value.map((item) => [item.seq, item.code, item.batchNo, item.status])
  downloadText(
    `溯源码_${batchNo}_${today()}.csv`,
    buildCsv(['序号', '溯源码', '批次号', '状态'], data),
  )
  toast.success(`已导出 ${data.length} 枚溯源码清单`)
}

async function downloadQr() {
  const code = previewCode.value
  if (!code) {
    toast.warn('请先生成溯源码')
    return
  }
  try {
    const QRCode = (await import('qrcode')).default
    const url = await QRCode.toDataURL(code, { width: 480, margin: 2 })
    const link = document.createElement('a')
    link.href = url
    link.download = `${code}.png`
    link.click()
    toast.success(`二维码 ${code}.png 已下载`)
  } catch (error) {
    toast.error(`二维码生成失败：${(error as Error).message}`)
  }
}

function exportCodes() {
  downloadAll()
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="QR GENERATION"
      title="溯源码生成"
      description="为待赋码批次批量生成一物一码，支持二维码预览与清单导出"
    >
      <template #actions>
        <button class="btn" type="button" @click="downloadQr">下载二维码</button>
        <button class="btn btn--primary" type="button" @click="exportCodes">下载全部</button>
      </template>
    </PageHeader>

    <div class="notice" style="margin-bottom: 16px">
      当前有 {{ pendingBatches.length }} 个待赋码批次，已完成赋码的 {{ codedBatches.length }} 个批次不可重复生成新码。
    </div>

    <div class="grid grid--main">
      <section class="card">
        <div class="card__head">
          <div class="card__title">赋码参数 <span class="card__sub">单次最多 50 枚，用于现场打印</span></div>
        </div>
        <div class="card__body">
          <div class="form-grid">
            <label class="field span-2">
              <span class="field__label">选择批次（仅显示待赋码批次）</span>
              <select v-model="selectedNo" class="select" :disabled="pendingBatches.length === 0 || generating">
                <option v-if="pendingBatches.length === 0" value="">暂无待赋码批次</option>
                <option v-for="batch in pendingBatches" :key="batch.id" :value="batch.batchNo">
                  {{ batch.batchNo }} · {{ batch.crop }} {{ batch.variety }} · {{ formatNumber(batch.weight) }} kg
                </option>
              </select>
            </label>

            <div v-if="currentBatch" class="span-2">
              <div class="kv kv--3">
                <div class="kv__item"><span>批次号</span><b>{{ currentBatch.batchNo }}</b></div>
                <div class="kv__item"><span>作物 / 品种</span><b>{{ currentBatch.crop }} / {{ currentBatch.variety }}</b></div>
                <div class="kv__item"><span>采收重量</span><b>{{ formatNumber(currentBatch.weight) }} kg</b></div>
                <div class="kv__item"><span>已赋码</span><b>{{ formatNumber(currentBatch.qrCount) }} 枚</b></div>
                <div class="kv__item"><span>剩余可赋码</span><b>{{ formatNumber(maxQuantity) }} 枚</b></div>
                <div class="kv__item"><span>当前状态</span><b>{{ currentBatch.status }}</b></div>
              </div>
            </div>

            <label class="field">
              <span class="field__label">生成数量</span>
              <input
                v-model.number="quantity"
                class="input"
                type="number"
                min="1"
                :max="maxQuantity"
                :disabled="!currentBatch || generating"
              />
            </label>
            <div class="field">
              <span class="field__label">赋码说明</span>
              <div class="notice notice--brand" style="height: 36px; align-items: center">
                编号规则：批次号 + 4 位流水号
              </div>
            </div>
            <label class="field span-2">
              <span class="field__label">备注</span>
              <textarea v-model="remark" class="textarea" placeholder="记录本次赋码用途、打印批次或操作人备注" :disabled="generating" />
            </label>
          </div>

          <div v-if="generating || progress > 0" class="progress-wrap">
            <div class="row row--between">
              <span class="field__label">{{ generating ? '正在生成溯源码…' : '生成完成' }}</span>
              <b class="num">{{ progress }}%</b>
            </div>
            <div class="progress">
              <div class="progress__bar" :style="{ width: `${progress}%` }" />
            </div>
          </div>

          <div class="form-foot">
            <button class="btn" type="button" :disabled="generating" @click="downloadAll">下载全部</button>
            <button class="btn btn--primary" type="button" :disabled="!currentBatch || generating" @click="generate">
              {{ generating ? '生成中…' : '生成溯源码' }}
            </button>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">溯源码预览 <span class="card__sub">首枚</span></div>
          <span class="tag tag--brand">{{ results.length ? '已生成' : '待生成' }}</span>
        </div>
        <div class="card__body preview">
          <QrCode v-if="previewCode" :text="previewCode" :size="210" />
          <div v-if="previewCode" class="preview__code">{{ previewCode }}</div>
          <div v-else class="empty">
            <div class="empty__mark">码</div>
            <span>请选择待赋码批次</span>
          </div>
          <div class="legend" style="justify-content: center; margin-top: 10px">
            <span>批次 {{ currentBatch?.batchNo ?? '—' }}</span>
            <span>作物 {{ currentBatch?.crop ?? '—' }}</span>
          </div>
          <div class="preview__hint">消费者扫码进入 H5 溯源页，查看产地、检测与农事记录</div>
        </div>
      </section>
    </div>

    <section class="card" style="margin-top: 16px">
      <div class="card__head">
        <div class="card__title">
          生成结果 <span class="card__sub">{{ results.length }} 枚</span>
        </div>
        <div class="row" style="gap: 8px">
          <button class="btn btn--sm" type="button" @click="downloadQr">下载二维码</button>
          <button class="btn btn--sm btn--primary" type="button" @click="downloadAll">下载全部</button>
        </div>
      </div>
      <div class="card__body">
        <div v-if="results.length > 0" class="qr-grid">
          <div v-for="item in results" :key="item.code" class="qr-item">
            <QrCode :text="item.code" :size="58" />
            <div class="qr-item__info">
              <b class="num">{{ item.code }}</b>
              <span>{{ item.batchNo }}</span>
              <div class="row" style="gap: 6px">
                <span class="tag">#{{ item.seq }}</span>
                <StatusTag text="待打印" tone="info" />
              </div>
            </div>
          </div>
        </div>
        <div v-else class="empty">
          <div class="empty__mark">码</div>
          <span>尚未生成溯源码，请先选择批次并设置生成数量</span>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.preview {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: 22px;
}

.preview__code {
  margin-top: 12px;
  font-family: var(--font-num), monospace;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}

.preview__hint {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
  text-align: center;
}

.progress-wrap {
  margin-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.qr-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(215px, 1fr));
  gap: 12px;
}

.qr-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.qr-item__info {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.qr-item__info b {
  font-size: 12px;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.qr-item__info span {
  font-size: 10.5px;
  color: var(--muted);
}
</style>
