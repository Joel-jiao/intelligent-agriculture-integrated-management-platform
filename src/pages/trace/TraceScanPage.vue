<script setup lang="ts">
import { ref } from 'vue'
import QrCode from '@/components/ui/QrCode.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { submitTraceScan } from '@/api/endpoints'
import { findPlot, plots, reloadData } from '@/api/store'
import { nowDateTime, today } from '@/utils/format'

type Grade = '特级' | '一级' | '二级'
type Result = '合格' | '不合格'

const toast = useToast()

const scannedCode = ref('')
const submitting = ref(false)

const form = ref({
  plotId: plots[0]?.id ?? '',
  crop: plots[0]?.crop ?? '',
  weight: '',
  grade: '一级' as Grade,
  result: '合格' as Result,
  remark: '',
})

function onPlotChange() {
  const plot = findPlot(form.value.plotId)
  form.value.crop = plot?.crop ?? ''
}

const photoName = ref('')

function onPhotoChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  photoName.value = file.name
  toast.success('现场照片已添加')
  input.value = ''
}

interface TraceRecord {
  id: number
  code: string
  plot: string
  crop: string
  weight: string
  grade: Grade
  result: Result
  time: string
}

const records = ref<TraceRecord[]>([])
let recordSeq = 0

/**
 * 提交录入：采收记录 + 溯源批次由后端在同一事务内写入。
 *
 * 此前是两次独立 POST，中间失败会留下「有采收、没批次」的孤儿数据，
 * 而溯源页按批次查，等于这条采收永远追溯不到。
 * 批次状态与赋码数也不再由前端声明（否则可以伪造「已赋码」）。
 */
async function submitRecord() {
  if (submitting.value) return
  const raw = form.value.weight.trim()
  const weight = Number(raw)
  if (raw === '' || !Number.isFinite(weight) || weight <= 0) {
    toast.warn('请填写有效的采收重量')
    return
  }
  const plot = findPlot(form.value.plotId)
  if (!plot) {
    toast.warn('请选择有效的地块')
    return
  }
  const crop = form.value.crop || plot.crop
  submitting.value = true
  let batchNo = scannedCode.value.trim()
  try {
    const result = await submitTraceScan({
      plotId: plot.id,
      crop,
      variety: plot.variety,
      weight: Math.round(weight),
      grade: form.value.grade,
      batchNo,
    })
    // 服务端可能在撞号时换号，提示与记录都以真实批次号为准
    batchNo = result.batch?.batchNo ?? batchNo
    await reloadData(['batches', 'harvests'])
  } catch (error) {
    toast.error(`录入失败：${(error as Error).message}`)
    submitting.value = false
    return
  }
  submitting.value = false
  recordSeq += 1
  records.value.unshift({
    id: recordSeq,
    code: batchNo,
    plot: plot.name,
    crop,
    weight: `${weight} kg`,
    grade: form.value.grade,
    result: form.value.result,
    time: nowDateTime(),
  })
  scannedCode.value = batchNo
  toast.success(`录入成功，批次 ${batchNo} 已进入待赋码队列`)
  form.value.weight = ''
  form.value.remark = ''
  photoName.value = ''
}
</script>

<template>
  <div class="mobile-page">
    <header class="page-head">
      <div>
        <h2>扫码溯源录入</h2>
        <p>{{ today() }} · 采收与检测信息登记</p>
      </div>
      <span class="tag tag--brand">移动录入</span>
    </header>

    <section class="mobile-card scan-card">
      <div class="scan-head">
        <span class="mobile-icon">码</span>
        <div>
          <div class="scan-title">扫描 / 输入批次码</div>
          <div class="scan-desc">扫描包装条码或手动输入批次号，提交后由后端写入批次并关联地块档案</div>
        </div>
      </div>
      <label class="mobile-field scan-field">
        <span>批次号</span>
        <input v-model="scannedCode" type="text" placeholder="可扫码枪输入，留空则由后端生成" />
      </label>
      <div v-if="scannedCode" class="code-box">
        <span>本次批次号</span>
        <b class="font-num">{{ scannedCode }}</b>
        <small>已关联 {{ form.crop || '当前地块作物' }} · {{ findPlot(form.plotId)?.name ?? '园区地块' }}</small>
      </div>
    </section>

    <section v-if="scannedCode" class="mobile-section">
      <div class="mobile-section__head">
        <h3>溯源二维码预览</h3>
        <span>扫码查看全流程</span>
      </div>
      <div class="mobile-card qr-card">
        <QrCode :text="scannedCode" :size="152" />
        <b class="qr-code-text font-num">{{ scannedCode }}</b>
        <p>消费者扫码可查看种植、检测、采收与赋码信息</p>
      </div>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>录入信息</h3>
        <span class="tag tag--outline">必填项</span>
      </div>
      <div class="mobile-card">
        <label class="mobile-field">
          <span>地块</span>
          <select v-model="form.plotId" @change="onPlotChange">
            <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}（{{ plot.crop }}）</option>
          </select>
        </label>
        <label class="mobile-field">
          <span>作物</span>
          <input v-model="form.crop" type="text" placeholder="如 番茄" />
        </label>
        <label class="mobile-field">
          <span>采收重量（kg）</span>
          <input v-model="form.weight" type="number" min="0" step="0.1" placeholder="请输入本次采收重量" />
        </label>
        <label class="mobile-field">
          <span>等级</span>
          <select v-model="form.grade">
            <option value="特级">特级</option>
            <option value="一级">一级</option>
            <option value="二级">二级</option>
          </select>
        </label>
        <label class="mobile-field">
          <span>检测结论</span>
          <select v-model="form.result">
            <option value="合格">合格</option>
            <option value="不合格">不合格</option>
          </select>
        </label>
        <label class="mobile-field">
          <span>备注</span>
          <textarea v-model="form.remark" placeholder="可填写采收批次、检测机构等补充信息" />
        </label>

        <label class="mobile-upload upload-box">
          <input class="upload-input" type="file" accept="image/*" @change="onPhotoChange" />
          <span>{{ photoName ? `已选择：${photoName}` : '拍照上传现场照片' }}</span>
        </label>
        <p class="upload-note">仅记录文件名，二进制未上传</p>

        <p class="sync-note">录入后自动同步溯源档案，并生成对应批次的扫码查询记录。</p>

        <button class="mobile-btn mobile-btn--full submit-btn" type="button" @click="submitRecord">
          提交溯源录入
        </button>
      </div>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>今日录入记录</h3>
        <span>{{ records.length }} 条</span>
      </div>
      <div v-if="records.length > 0" class="record-list">
        <div v-for="record in records" :key="record.id" class="mobile-card record-card">
          <div class="record-top">
            <b class="font-num">{{ record.code }}</b>
            <StatusTag :text="record.result" :tone="record.result === '合格' ? 'ok' : 'danger'" dot />
          </div>
          <div class="record-meta">{{ record.plot }} · {{ record.crop }} · {{ record.weight }} · {{ record.grade }}</div>
          <div class="record-time font-num">{{ record.time }}</div>
        </div>
      </div>
      <div v-else class="mobile-card empty-card">
        <span class="empty-mark">空</span>
        <p>今日尚未录入溯源信息</p>
      </div>
    </section>

    <div class="page-spacer" />
  </div>
</template>

<style scoped>
.font-num {
  font-family: var(--font-num), monospace;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin: 6px 0 14px;
  padding: 0 2px;
}

.page-head h2 {
  font-size: 20px;
  font-weight: 700;
  color: var(--ink);
}

.page-head p {
  margin-top: 3px;
  font-size: 11.5px;
  color: var(--muted);
}

.scan-card {
  background: linear-gradient(160deg, var(--brand-softer), #fff 65%);
}

.scan-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.scan-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--ink);
}

.scan-desc {
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--muted);
}

.scan-field {
  margin-top: 13px;
}

.code-box {
  margin-top: 11px;
  padding: 11px 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 10px;
  background: var(--bg-card-solid);
}

.code-box span {
  display: block;
  font-size: 10.5px;
  color: var(--muted);
}

.code-box b {
  display: block;
  margin-top: 2px;
  font-size: 17px;
  letter-spacing: 0.5px;
  color: var(--brand-dark);
}

.code-box small {
  display: block;
  margin-top: 3px;
  font-size: 10px;
  color: var(--faint);
}

.scan-hint {
  margin-top: 9px;
  font-size: 10.5px;
  color: var(--faint);
}

.upload-note {
  margin-top: 4px;
  font-size: 10px;
  color: var(--faint);
}

.qr-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  text-align: center;
}

.qr-code-text {
  font-size: 14px;
  letter-spacing: 0.5px;
  color: var(--ink);
}

.qr-card p {
  font-size: 10.5px;
  line-height: 1.6;
  color: var(--muted);
}

.upload-box {
  position: relative;
  margin-top: 2px;
}

.upload-input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}

.sync-note {
  margin-top: 10px;
  padding: 9px 10px;
  border-radius: 9px;
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: 10.5px;
  line-height: 1.6;
}

.submit-btn {
  margin-top: 12px;
}

.record-list {
  display: block;
}

.record-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.record-top b {
  font-size: 13px;
  color: var(--ink);
}

.record-meta {
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted);
}

.record-time {
  margin-top: 3px;
  font-size: 10px;
  color: var(--faint);
}

.empty-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  padding: 26px 16px;
}

.empty-card p {
  font-size: 11.5px;
  color: var(--muted);
}

.empty-mark {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  border-radius: 50%;
  background: var(--surface-2);
  color: var(--faint);
  font-size: 14px;
}

.page-spacer {
  height: 24px;
}
</style>
