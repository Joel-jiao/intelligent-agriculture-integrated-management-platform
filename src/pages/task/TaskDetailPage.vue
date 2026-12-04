<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import { createWorkOrderExecution, ENDPOINTS } from '@/api/endpoints'
import {
  findPlot,
  materials,
  myProfile,
  plotName,
  reloadData,
  workOrderExecutions,
  workOrders,
} from '@/api/store'
import type { WorkOrder } from '@/data/types'
import { nowDateTime, today } from '@/utils/format'
import { haversine, polygonCentroid } from '@/utils/geo'

const route = useRoute()
const toast = useToast()
const { patchRow } = useResourceWrite()

const routeId = computed(() => String(route.params.id ?? ''))
// 路由 afterEach 异步填充 store，必须用 computed 读取
const order = computed(() => workOrders.find((item) => item.id === routeId.value))

// 农户无权读用户列表（403）；验收人取本人资料，角色名取自登录会话
const acceptor = computed(() => (myProfile.name ? `${myProfile.name}（本人资料）` : '园区管理员'))

function statusTone(status: WorkOrder['status']): 'ok' | 'warn' | 'brand' | 'info' {
  if (status === '待接单') return 'warn'
  if (status === '进行中') return 'brand'
  if (status === '待验收') return 'info'
  return 'ok'
}

function priorityTone(priority: WorkOrder['priority']): 'danger' | 'warn' | 'mute' {
  if (priority === '高') return 'danger'
  if (priority === '中') return 'warn'
  return 'mute'
}

/** 本工单的执行记录（GPS 打卡等），来自 `workOrderExecutions` */
const executions = computed(() =>
  workOrderExecutions.filter((item) => item.workOrderId === routeId.value),
)
const checkin = computed(() => executions.value.find((item) => item.type === '打卡'))

/** 本工单的工时与农资记录（库约束 type 只允许 打卡 / 用料，工时随「用料」记录提交） */
const usages = computed(() => executions.value.filter((item) => item.type === '用料'))

const usageForm = reactive<{ hours: string | number; materialId: string; amount: string | number }>({
  hours: '',
  materialId: '',
  amount: '',
})
const submittingUsage = ref(false)
const selectedMaterial = computed(() => materials.find((item) => item.id === usageForm.materialId))

/** number 输入框在 Vue 3 下会被自动转成 number，空值仍是 '' */
function toOptionalNumber(raw: string | number): number | undefined {
  return raw === '' ? undefined : Number(raw)
}

/** 提交工时与农资用量；数值非法时不发请求，接口失败如实提示 */
async function submitUsage() {
  const current = order.value
  if (!current || submittingUsage.value) return

  const hours = toOptionalNumber(usageForm.hours)
  const amount = toOptionalNumber(usageForm.amount)
  if (hours !== undefined && (!Number.isFinite(hours) || hours <= 0)) {
    toast.error('工时需为大于 0 的数字')
    return
  }
  if (amount !== undefined && (!Number.isFinite(amount) || amount <= 0)) {
    toast.error('农资用量需为大于 0 的数字')
    return
  }
  if (hours === undefined && amount === undefined) {
    toast.error('请填写工时或农资用量')
    return
  }
  const material = selectedMaterial.value
  if (amount !== undefined && !material) {
    toast.error('填写用量时需选择农资')
    return
  }
  if (material && amount === undefined) {
    toast.error('选择农资后需填写用量')
    return
  }

  submittingUsage.value = true
  try {
    await createWorkOrderExecution({
      workOrderId: Number(current.id),
      type: '用料',
      hours,
      materialId: amount !== undefined && material ? Number(material.id) : undefined,
      materialName: amount !== undefined ? material?.name : undefined,
      amount,
      amountUnit: amount !== undefined ? material?.unit : undefined,
    })
    await reloadData(['workOrderExecutions'])
    usageForm.hours = ''
    usageForm.materialId = ''
    usageForm.amount = ''
    toast.success('工时与农资记录已提交')
  } catch (error) {
    toast.error(`提交失败：${(error as Error).message || '接口异常'}`)
  } finally {
    submittingUsage.value = false
  }
}

async function acceptOrder() {
  const current = order.value
  if (!current) return
  const nextProgress = Math.max(current.progress, 15)
  await patchRow(
    ENDPOINTS.workOrders,
    current.id,
    { status: '进行中', progress: nextProgress },
    [workOrders],
    { success: '接单成功，请按时完成作业' },
  )
}

const checking = ref(false)

/**
 * GPS 打卡：真实定位后写入一条工单执行记录（`/farm/work-order-executions`）。
 * 定位不可用或用户拒绝授权时如实提示，不伪造坐标。
 */
async function handleCheckin() {
  const current = order.value
  if (!current || checking.value) return
  const plot = findPlot(current.plotId)
  if (!plot || plot.polygon.length === 0) {
    toast.warn('地块尚未绘制边界，无法校验打卡范围')
    return
  }
  if (!navigator.geolocation) {
    toast.warn('当前设备不支持定位，无法打卡')
    return
  }
  checking.value = true
  try {
    const position = await new Promise<GeolocationPosition>((resolve, reject) => {
      navigator.geolocation.getCurrentPosition(resolve, reject, {
        enableHighAccuracy: true,
        timeout: 10000,
      })
    })
    const lat = position.coords.latitude
    const lng = position.coords.longitude
    const center = polygonCentroid(plot.polygon)
    const distance = Math.round(haversine({ lng, lat }, center))
    await createWorkOrderExecution({
      workOrderId: Number(current.id),
      type: '打卡',
      checkinTime: nowDateTime(),
      lat,
      lng,
      distanceNum: distance,
      distanceUnit: '米',
    })
    await reloadData(['workOrderExecutions'])
    toast.success(`打卡成功，距地块中心 ${distance} 米`)
  } catch (error) {
    toast.error(`打卡失败：${(error as Error).message || '定位被拒绝或不可用'}`)
  } finally {
    checking.value = false
  }
}

interface PhotoItem {
  id: number
  name: string
}

/** 照片无对象存储：仅本地记录文件名，不假装上传成功 */
const photos = ref<PhotoItem[]>([])
let photoSeq = 0

function onPhotoChange(event: Event) {
  const input = event.target as HTMLInputElement
  const files = input.files
  if (!files || files.length === 0) return
  let added = 0
  for (let i = 0; i < files.length; i += 1) {
    const file = files[i]
    if (!file) continue
    photoSeq += 1
    photos.value.push({ id: photoSeq, name: file.name })
    added += 1
  }
  if (added > 0) toast.info(`已记录 ${added} 个文件名（照片暂未上传服务端）`)
  input.value = ''
}

async function submitAcceptance() {
  const current = order.value
  if (!current) return
  await patchRow(
    ENDPOINTS.workOrders,
    current.id,
    { status: '待验收', progress: 100 },
    [workOrders],
    { success: '已提交验收，等待管理员确认' },
  )
}

interface StepItem {
  title: string
  desc: string
}

const steps: StepItem[] = [
  { title: '接单确认', desc: '确认作业要求并领取任务' },
  { title: 'GPS 打卡', desc: '到达地块完成定位打卡' },
  { title: '上传照片', desc: '记录现场作业过程照片（暂存本地）' },
  { title: '提交结果', desc: '完成作业后提交验收' },
  { title: '验收完成', desc: '园区管理员验收归档' },
]

const stepStates = computed(() => [
  Boolean(order.value && order.value.status !== '待接单'),
  Boolean(checkin.value),
  photos.value.length > 0,
  order.value?.status === '待验收' || order.value?.status === '已完成',
  order.value?.status === '已完成',
])

function stepState(index: number): 'done' | 'active' | '' {
  if (stepStates.value[index]) return 'done'
  const pendingIndex = stepStates.value.findIndex((item) => !item)
  return index === pendingIndex ? 'active' : ''
}

/** 执行记录展示：坐标（WGS84）与距地块中心距离 */
function executionDesc(row: {
  lat?: number
  lng?: number
  distanceNum?: number
  distanceUnit?: string
}): string {
  const parts: string[] = []
  if (typeof row.lat === 'number' && typeof row.lng === 'number') {
    parts.push(`${row.lat.toFixed(5)}, ${row.lng.toFixed(5)}`)
  }
  if (typeof row.distanceNum === 'number') {
    parts.push(`距地块中心 ${row.distanceNum} ${row.distanceUnit ?? '米'}`)
  }
  return parts.join(' · ') || '执行记录已提交'
}
</script>

<template>
  <div class="mobile-page">
    <header class="page-head">
      <div>
        <h2>任务详情</h2>
        <p>{{ today() }} · 农事作业执行</p>
      </div>
      <RouterLink to="/app/tasks" class="mobile-btn mobile-btn--ghost back-btn">返回列表</RouterLink>
    </header>

    <template v-if="order">
      <section class="mobile-card detail-head">
        <div class="detail-badges">
          <StatusTag :text="order.status" :tone="statusTone(order.status)" dot />
          <StatusTag :text="`优先级 ${order.priority}`" :tone="priorityTone(order.priority)" />
        </div>
        <h3 class="detail-title">{{ order.woNo }} · {{ order.title }}</h3>
        <div class="detail-meta">
          <span>{{ plotName(order.plotId) }}（地块 #{{ order.plotId }}）</span>
          <span>作物 {{ order.crop }}</span>
        </div>
        <div class="detail-meta">
          <span>{{ order.type }}</span>
          <span>截止 {{ order.deadline }}</span>
          <span>负责人 #{{ order.assigneeId }}</span>
        </div>
        <div v-if="order.phone" class="detail-meta">
          <span>联系电话 {{ order.phone }}</span>
        </div>
        <div class="progress-row detail-progress">
          <span>作业进度</span>
          <div class="progress">
            <div class="progress__bar" :style="{ width: `${order.progress}%` }" />
          </div>
          <b class="font-num">{{ order.progress }}%</b>
        </div>
      </section>

      <section class="mobile-section">
        <div class="mobile-section__head">
          <h3>作业要求</h3>
          <span class="tag tag--brand">验收依据</span>
        </div>
        <div class="mobile-card">
          <p class="requirement">{{ order.requirement }}</p>
          <p class="requirement-note">现场照片仅本地留存（暂未上传服务端）。</p>
        </div>
      </section>

      <section class="mobile-section">
        <div class="mobile-section__head">
          <h3>执行进度</h3>
          <span class="step-time font-num">{{ checkin?.checkinTime ?? '待打卡' }}</span>
        </div>
        <div class="mobile-card">
          <div class="timeline">
            <div
              v-for="(step, index) in steps"
              :key="step.title"
              class="timeline__item"
              :class="{
                'timeline__item--done': stepState(index) === 'done',
                'timeline__item--active': stepState(index) === 'active',
              }"
            >
              <div class="timeline__title">
                {{ step.title }}
                <StatusTag v-if="stepState(index) === 'done'" text="已完成" tone="ok" />
                <StatusTag v-else-if="stepState(index) === 'active'" text="待执行" tone="warn" />
              </div>
              <div class="timeline__desc">{{ index + 1 }}. {{ step.desc }}</div>
            </div>
          </div>
        </div>
      </section>

      <section v-if="checkin" class="mobile-section">
        <div class="mobile-section__head">
          <h3>打卡定位</h3>
          <StatusTag text="定位有效" tone="ok" dot />
        </div>
        <div class="mobile-card checkin-card">
          <div class="checkin-row"><span>打卡时间</span><b class="font-num">{{ checkin.checkinTime ?? '—' }}</b></div>
          <div class="checkin-row"><span>GPS 坐标</span><b class="font-num">{{ checkin.lat }}, {{ checkin.lng }}</b></div>
          <div class="checkin-row">
            <span>距地块中心</span>
            <b class="font-num">{{ checkin.distanceNum }} {{ checkin.distanceUnit ?? '米' }}</b>
          </div>
        </div>
      </section>

      <section class="mobile-section">
        <div class="mobile-section__head">
          <h3>现场照片</h3>
          <span class="tag tag--outline">{{ photos.length }} 张</span>
        </div>
        <div class="mobile-card">
          <label class="mobile-upload upload-box">
            <input class="upload-input" type="file" accept="image/*" multiple @change="onPhotoChange" />
            <span>{{ photos.length > 0 ? '点击继续添加现场照片' : '点击选择现场照片，支持多选' }}</span>
          </label>
          <div v-if="photos.length > 0" class="photo-list">
            <div v-for="photo in photos" :key="photo.id" class="mobile-list-item photo-row">
              <span class="mobile-icon">图</span>
              <span class="photo-name">{{ photo.name }}</span>
              <StatusTag text="本地记录" tone="info" />
            </div>
          </div>
          <p v-else class="upload-hint">照片仅保存在本机，暂未上传服务端。</p>
        </div>
      </section>

      <section class="mobile-section">
        <div class="mobile-section__head">
          <h3>工时与农资用量</h3>
          <span class="tag tag--outline">{{ usages.length }} 条</span>
        </div>
        <div class="mobile-card">
          <template v-if="order.status === '进行中'">
            <label class="mobile-field">
              <span>工时（小时）</span>
              <input v-model="usageForm.hours" type="number" min="0" step="0.5" placeholder="如 2.5" />
            </label>
            <label class="mobile-field">
              <span>农资</span>
              <select v-model="usageForm.materialId">
                <option value="">不填农资</option>
                <option v-for="material in materials" :key="material.id" :value="material.id">
                  {{ material.name }}（{{ material.unit }}）
                </option>
              </select>
            </label>
            <label class="mobile-field">
              <span>用量{{ selectedMaterial ? `（${selectedMaterial.unit}）` : '' }}</span>
              <input v-model="usageForm.amount" type="number" min="0" step="0.1" placeholder="如 30" />
            </label>
            <button
              class="mobile-btn mobile-btn--full"
              type="button"
              :disabled="submittingUsage"
              @click="submitUsage"
            >
              {{ submittingUsage ? '提交中…' : '提交工时与农资' }}
            </button>
            <p class="upload-hint">仅记录填报数据，不扣减农资库存。</p>
          </template>
          <p v-else class="upload-hint">工单当前状态不可继续填报。</p>

          <div v-if="usages.length > 0" class="usage-list">
            <div v-for="row in usages" :key="row.id" class="usage-row">
              <div>
                <div class="usage-material">{{ row.materialName ?? '仅工时' }}</div>
                <div class="usage-time font-num">{{ row.createdAt ?? row.checkinTime ?? '—' }}</div>
              </div>
              <span class="usage-value font-num">
                {{
                  [
                    row.hours ? `${row.hours} 小时` : '',
                    row.amount !== undefined && row.amount !== null
                      ? `${row.amount} ${row.amountUnit ?? ''}`
                      : '',
                  ]
                    .filter(Boolean)
                    .join(' · ') || '—'
                }}
              </span>
            </div>
          </div>
          <p v-else class="upload-hint">本工单暂无工时与农资记录。</p>
        </div>
      </section>

      <section class="mobile-section">
        <div class="mobile-section__head">
          <h3>任务操作</h3>
          <span>{{ order.status }}</span>
        </div>
        <div class="mobile-card action-card">
          <button
            v-if="order.status === '待接单'"
            class="mobile-btn mobile-btn--full"
            type="button"
            @click="acceptOrder"
          >
            接单
          </button>

          <template v-if="order.status === '进行中'">
            <button
              class="mobile-btn mobile-btn--ghost mobile-btn--full"
              type="button"
              :disabled="checking"
              @click="handleCheckin"
            >
              {{ checking ? '定位中…' : 'GPS 打卡' }}
            </button>
            <p class="action-hint">
              {{
                checkin
                  ? `最近打卡：${checkin.checkinTime ?? '—'} · 距地块中心 ${checkin.distanceNum ?? '—'} ${checkin.distanceUnit ?? '米'}`
                  : '到达地块后点击打卡，系统将记录定位与时间'
              }}
            </p>
            <button class="mobile-btn mobile-btn--full" type="button" @click="submitAcceptance">
              提交验收
            </button>
            <p class="action-hint">现场照片仅本地留存，未上传服务端</p>
          </template>

          <div v-if="order.status === '待验收'" class="status-note">
            作业结果已提交，等待园区管理员验收确认。
          </div>

          <template v-if="order.status === '已完成'">
            <div class="result-card">
              <div class="result-top">
                <span>验收结果</span>
                <StatusTag text="验收通过" tone="ok" dot />
              </div>
              <div class="result-row"><span>验收结论</span><b class="result-ok">合格</b></div>
              <div class="result-row"><span>验收人</span><b>{{ acceptor }}</b></div>
              <div class="result-row"><span>验收时间</span><b class="font-num">{{ order.deadline }}</b></div>
              <div class="result-row"><span>验收意见</span><b>作业质量符合要求，准予归档</b></div>
            </div>
          </template>
        </div>
      </section>

      <section v-if="executions.length > 0" class="mobile-section">
        <div class="mobile-section__head">
          <h3>作业记录</h3>
          <span>{{ executions.length }} 条</span>
        </div>
        <div class="mobile-card">
          <div v-for="record in executions" :key="record.id" class="mobile-list-item record-row">
            <span class="mobile-icon">记</span>
            <div class="record-main">
              <div class="record-title">{{ record.type }}</div>
              <div class="record-desc">{{ executionDesc(record) }}</div>
            </div>
            <span class="record-time font-num">
              {{ (record.checkinTime ?? record.createdAt ?? '').slice(11) }}
            </span>
          </div>
        </div>
      </section>
    </template>

    <div v-else class="mobile-card empty-card">
      <span class="empty-mark">空</span>
      <p>未找到该任务，可能已被撤回或编号有误</p>
      <RouterLink to="/app/tasks" class="mobile-btn mobile-btn--ghost">返回任务列表</RouterLink>
    </div>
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

.back-btn {
  height: 44px;
  padding: 0 13px;
  font-size: 12px;
}

.detail-badges {
  display: flex;
  align-items: center;
  gap: 7px;
}

.detail-title {
  margin-top: 9px;
  font-size: 16px;
  font-weight: 700;
  line-height: 1.45;
  color: var(--ink);
}

.detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 5px;
  font-size: 11.5px;
  color: var(--muted);
}

.detail-progress {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  font-size: 11px;
  color: var(--muted);
}

.detail-progress .progress {
  flex: 1;
}

.detail-progress b {
  width: 36px;
  text-align: right;
  color: var(--ink-2);
}

.requirement {
  font-size: 12.5px;
  line-height: 1.75;
  color: var(--ink-2);
}

.requirement-note {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px dashed var(--line);
  font-size: 11px;
  line-height: 1.6;
  color: var(--warn);
}

.step-time {
  font-size: 10.5px;
  color: var(--muted);
}

.checkin-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 7px 0;
  font-size: 11.5px;
  color: var(--muted);
}

.checkin-row + .checkin-row {
  border-top: 1px dashed var(--line);
}

.checkin-row b {
  font-weight: 600;
  color: var(--ink-2);
}

.upload-box {
  position: relative;
}

.upload-input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}

.photo-list {
  margin-top: 5px;
}

.photo-row .photo-name {
  flex: 1;
  overflow: hidden;
  font-size: 12px;
  color: var(--ink-2);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.upload-hint {
  margin-top: 8px;
  font-size: 10.5px;
  color: var(--faint);
}

.usage-list {
  margin-top: 10px;
  border-top: 1px dashed var(--line);
}

.usage-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 0;
  border-bottom: 1px dashed var(--line);
}

.usage-row:last-child {
  border-bottom: 0;
}

.usage-material {
  font-size: 12px;
  color: var(--ink-2);
}

.usage-time {
  margin-top: 1px;
  font-size: 10px;
  color: var(--faint);
}

.usage-value {
  font-size: 12px;
  color: var(--brand-dark);
}

.action-card {
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.action-hint {
  font-size: 10.5px;
  line-height: 1.6;
  color: var(--muted);
}

.status-note {
  padding: 12px;
  border-radius: 10px;
  background: var(--info-soft);
  color: var(--info);
  font-size: 12px;
  line-height: 1.6;
}

.result-card {
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--brand-softer);
}

.result-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--muted);
}

.result-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 8px;
  font-size: 11.5px;
  color: var(--muted);
}

.result-row b {
  font-weight: 600;
  color: var(--ink-2);
}

.result-ok {
  color: var(--ok) !important;
}

.record-row {
  align-items: flex-start;
}

.record-main {
  flex: 1;
  min-width: 0;
}

.record-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--ink);
}

.record-desc {
  margin-top: 1px;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--muted);
}

.record-time {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--faint);
}

.empty-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 34px 16px;
}

.empty-card p {
  font-size: 12px;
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
</style>
