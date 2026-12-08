<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import { deleteWorkOrderPhoto, ENDPOINTS, workOrderPhotoBlob } from '@/api/endpoints'
import {
  findPlot,
  plotName,
  reloadData,
  workOrderExecutions,
  workOrderPhotos,
  workOrders as seedWorkOrders,
} from '@/api/store'
import type { WorkOrder, WorkOrderPhoto } from '@/data/types'

const toast = useToast()
const route = useRoute()
const { patchRow } = useResourceWrite()

/** 直接读数据仓库：路由加载后集合就地填充，避免快照为空 */
const orderList = seedWorkOrders
const routeId = computed(() => String(route.params.id ?? ''))
const order = computed<WorkOrder | undefined>(() => orderList.find((item) => item.id === routeId.value))

// 管理员无 users 模块权限：负责人按 ID 展示，电话直接取工单上的 phone
const assigneeName = computed(() => (order.value?.assigneeId ? `用户#${order.value.assigneeId}` : '—'))
const assigneePhone = computed(() => order.value?.phone || '—')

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

const doneCount = computed(() => {
  const status = order.value?.status
  if (status === '待接单') return 1
  if (status === '进行中') return 3
  if (status === '待验收') return 5
  if (status === '已完成') return 6
  return 0
})

const steps = [
  { title: '工单派发', desc: '管理员创建工单并指派负责人' },
  { title: '农户接单', desc: '负责人确认任务与作业要求' },
  { title: '现场打卡', desc: '到达地块后完成 GPS 定位打卡' },
  { title: '上传照片', desc: '上传作业过程与结果现场照片' },
  { title: '提交验收', desc: '上传现场照片后提交验收' },
  { title: '验收完成', desc: '管理员验收通过并归档' },
]

const timeline = computed(() =>
  steps.map((step, index) => ({
    ...step,
    state: index < doneCount.value ? 'done' : index === doneCount.value ? 'active' : '',
  })),
)

/** 记录时间：打卡时间优先，缺失回退填报时间 */
function timeKey(row: { checkinTime?: string; createdAt?: string }): string {
  return row.checkinTime ?? row.createdAt ?? ''
}

/** 本工单的打卡记录（库约束 type 只允许 打卡 / 用料）；后端列表无 ORDER BY，故前端按时间倒序 */
const checkins = computed(() =>
  workOrderExecutions
    .filter((item) => item.workOrderId === routeId.value && item.type === '打卡')
    .sort((a, b) => timeKey(b).localeCompare(timeKey(a))),
)

function gpsText(row: { lat?: number; lng?: number }): string {
  if (typeof row.lat === 'number' && typeof row.lng === 'number') {
    return `${row.lat.toFixed(5)}, ${row.lng.toFixed(5)}`
  }
  return '—'
}

/** 距离单位原样展示（演示数据为 m、农户端提交为「米」），缺失显示「—」 */
function distanceText(row: { distanceNum?: number; distanceUnit?: string }): string {
  if (typeof row.distanceNum !== 'number') return '—'
  return `距地块中心 ${row.distanceNum} ${row.distanceUnit ?? '—'}`
}

/** 本工单的工时与农资记录（库约束 type 只允许 打卡 / 用料，工时随「用料」记录提交） */
const usages = computed(() =>
  workOrderExecutions.filter(
    (item) => item.workOrderId === routeId.value && item.type === '用料',
  ),
)

const totalHours = computed(() =>
  usages.value.reduce((sum, row) => sum + (typeof row.hours === 'number' ? row.hours : 0), 0),
)

/** 农资按「名称 + 单位」分组合计，不同单位不相加 */
const materialSummary = computed(() => {
  const groups = new Map<string, { name: string; unit: string; amount: number }>()
  for (const row of usages.value) {
    if (typeof row.amount !== 'number') continue
    const name = row.materialName ?? '未命名农资'
    const unit = row.amountUnit ?? ''
    const key = `${name}__${unit}`
    const group = groups.get(key)
    if (group) {
      group.amount += row.amount
    } else {
      groups.set(key, { name, unit, amount: row.amount })
    }
  }
  return [...groups.values()]
})

/** 去掉 DECIMAL 尾随零（工时 2 位、用量 3 位） */
function formatDecimal(value: number, digits: number): string {
  return String(Number(value.toFixed(digits)))
}

function usageValue(row: { hours?: number; amount?: number; amountUnit?: string }): string {
  const parts: string[] = []
  if (typeof row.hours === 'number' && row.hours > 0) parts.push(`${formatDecimal(row.hours, 2)} 小时`)
  if (typeof row.amount === 'number') parts.push(`${formatDecimal(row.amount, 3)} ${row.amountUnit ?? ''}`)
  return parts.join(' · ') || '—'
}

/** 本工单的现场照片（服务端数据，二进制落 files 表） */
const orderPhotos = computed(() =>
  workOrderPhotos.filter((item) => item.workOrderId === routeId.value),
)

const deletingPhotoId = ref('')

/** 缩略图 Blob URL 缓存（按照片 id）；照片移出列表 / 卸载时 revoke */
const photoUrls = reactive<Record<string, string>>({})
const failedPhotos = reactive<Record<string, boolean>>({})

async function ensurePhotoUrl(photo: WorkOrderPhoto) {
  if (photoUrls[photo.id] || failedPhotos[photo.id]) return
  try {
    const blob = await workOrderPhotoBlob(photo.id)
    photoUrls[photo.id] = URL.createObjectURL(blob)
  } catch {
    failedPhotos[photo.id] = true
  }
}

watch(
  () => orderPhotos.value.map((item) => item.id).join(','),
  () => {
    const ids = new Set(orderPhotos.value.map((item) => item.id))
    for (const [key, url] of Object.entries(photoUrls)) {
      if (!ids.has(key)) {
        URL.revokeObjectURL(url)
        delete photoUrls[key]
        delete failedPhotos[key]
      }
    }
    for (const photo of orderPhotos.value) void ensurePhotoUrl(photo)
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  for (const url of Object.values(photoUrls)) URL.revokeObjectURL(url)
})

/** 删除照片：照片行 + files 行 + 磁盘文件同时移除（仅 FARM 权限） */
async function removePhoto(photo: WorkOrderPhoto) {
  if (deletingPhotoId.value) return
  deletingPhotoId.value = photo.id
  try {
    await deleteWorkOrderPhoto(photo.id)
    await reloadData(['workOrderPhotos'])
    toast.success('现场照片已删除')
  } catch (error) {
    toast.error(`删除失败：${(error as Error).message || '接口异常'}`)
  } finally {
    deletingPhotoId.value = ''
  }
}

async function acceptOrder() {
  const target = order.value
  if (!target) return
  await patchRow(
    ENDPOINTS.workOrders,
    target.id,
    { status: '进行中', progress: Math.max(target.progress, 15) },
    [orderList, seedWorkOrders],
    { success: `已接单，请在 ${target.deadline} 前完成作业` },
  )
}

async function startWork() {
  const target = order.value
  if (!target) return
  await patchRow(
    ENDPOINTS.workOrders,
    target.id,
    { progress: Math.max(target.progress, 35) },
    [orderList, seedWorkOrders],
    { success: '已开始作业，系统记录了作业开始时间' },
  )
}

async function submitAcceptance() {
  const target = order.value
  if (!target) return
  await patchRow(
    ENDPOINTS.workOrders,
    target.id,
    { status: '待验收', progress: 100 },
    [orderList, seedWorkOrders],
    { success: '已提交验收，等待管理员确认' },
  )
}

async function approve() {
  const target = order.value
  if (!target) return
  await patchRow(
    ENDPOINTS.workOrders,
    target.id,
    { status: '已完成', progress: 100 },
    [orderList, seedWorkOrders],
    { success: '验收通过，工单已归档' },
  )
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="WORK ORDER DETAIL"
      :title="order?.title ?? '工单详情'"
      :description="order ? `${order.woNo} · ${plotName(order.plotId)} · 截止 ${order.deadline}` : '未找到匹配的工单记录'"
    >
      <template #actions>
        <RouterLink class="btn" to="/farm/work-orders">返回列表</RouterLink>
        <StatusTag v-if="order" :text="order.status" :tone="statusTone(order.status)" dot />
      </template>
    </PageHeader>

    <template v-if="order">
      <div class="grid grid--main">
        <div class="stack">
          <section class="card">
            <div class="card__head">
              <div class="card__title">工单基本信息</div>
              <StatusTag :text="`优先级 ${order.priority}`" :tone="priorityTone(order.priority)" />
            </div>
            <div class="card__body">
              <div class="progress-row" style="margin-bottom: 16px">
                <span style="color: var(--muted)">作业进度</span>
                <div class="progress">
                  <div class="progress__bar" :class="{ 'progress__bar--warn': order.progress < 40 }" :style="{ width: `${order.progress}%` }" />
                </div>
                <b>{{ order.progress }}%</b>
              </div>
              <div class="kv kv--3">
                <div class="kv__item"><span>工单编号</span><b>{{ order.woNo }}</b></div>
                <div class="kv__item"><span>作业类型</span><b>{{ order.type }}</b></div>
                <div class="kv__item"><span>工单状态</span><b>{{ order.status }}</b></div>
                <div class="kv__item"><span>作业地块</span><b>{{ findPlot(order.plotId)?.name ?? '—' }}（{{ order.plotId }}）</b></div>
                <div class="kv__item"><span>种植作物</span><b>{{ order.crop }}</b></div>
                <div class="kv__item"><span>负责人</span><b>{{ assigneeName }}</b></div>
                <div class="kv__item"><span>联系电话</span><b>{{ assigneePhone }}</b></div>
                <div class="kv__item"><span>创建时间</span><b>{{ order.createdAt }}</b></div>
                <div class="kv__item"><span>截止时间</span><b>{{ order.deadline }}</b></div>
              </div>
            </div>
          </section>

          <section class="card">
            <div class="card__head">
              <div class="card__title">作业要求</div>
              <StatusTag text="验收依据" tone="brand" />
            </div>
            <div class="card__body">
              <div class="notice notice--brand">{{ order.requirement }}</div>
              <div class="notice notice--warn" style="margin-top: 10px">
                作业完成后需上传现场照片方可提交验收。
              </div>
            </div>
          </section>

          <section class="card">
            <div class="card__head">
              <div class="card__title">执行流程 <span class="card__sub">按当前状态高亮</span></div>
              <span class="tag tag--outline">{{ doneCount }}/{{ steps.length }} 已完成</span>
            </div>
            <div class="card__body">
              <div class="timeline">
                <div
                  v-for="(step, index) in timeline"
                  :key="step.title"
                  class="timeline__item"
                  :class="{ 'timeline__item--done': step.state === 'done', 'timeline__item--active': step.state === 'active' }"
                >
                  <div class="timeline__title">
                    {{ step.title }}
                    <StatusTag v-if="step.state === 'active'" text="进行中" tone="warn" />
                    <StatusTag v-else-if="step.state === 'done'" text="完成" tone="ok" />
                    <span v-else class="tag">待执行</span>
                  </div>
                  <div class="timeline__desc">{{ index + 1 }}. {{ step.desc }}</div>
                </div>
              </div>
            </div>
          </section>

          <section class="card">
            <div class="card__head">
              <div class="card__title">工时与农资用量</div>
              <span class="tag tag--outline">{{ usages.length }} 条</span>
            </div>
            <div class="card__body">
              <div v-if="usages.length === 0" class="empty" style="padding: 20px">暂无工时与农资记录</div>
              <template v-else>
                <div class="usage-summary">
                  <div class="usage-summary__item">
                    <span>工时合计</span>
                    <b>{{ formatDecimal(totalHours, 2) }} 小时</b>
                  </div>
                  <div
                    v-for="group in materialSummary"
                    :key="`${group.name}-${group.unit}`"
                    class="usage-summary__item"
                  >
                    <span>{{ group.name }}</span>
                    <b>{{ formatDecimal(group.amount, 3) }} {{ group.unit }}</b>
                  </div>
                </div>
                <div class="usage-list">
                  <div v-for="row in usages" :key="row.id" class="usage-row">
                    <div>
                      <div class="usage-material">{{ row.materialName ?? '仅工时' }}</div>
                      <div class="usage-time">{{ row.createdAt ?? row.checkinTime ?? '—' }}</div>
                    </div>
                    <span class="usage-value">{{ usageValue(row) }}</span>
                  </div>
                </div>
              </template>
            </div>
          </section>
        </div>

        <div class="stack">
          <section class="card card--tint">
            <div class="card__head">
              <div class="card__title">负责人信息</div>
              <span class="tag tag--brand">执行人</span>
            </div>
            <div class="card__body">
              <div class="row" style="margin-bottom: 14px">
                <span class="avatar avatar--lg">{{ assigneeName.slice(0, 1) }}</span>
                <div>
                  <div style="font-size: 16px; font-weight: 650">{{ assigneeName }}</div>
                  <div style="font-size: 11.5px; color: var(--muted)">农户 · 负责 {{ plotName(order.plotId) }}</div>
                  <div style="font-size: 11.5px; color: var(--faint)">{{ assigneePhone }}</div>
                </div>
              </div>
              <div class="kv">
                <div class="kv__item"><span>责任地块</span><b>{{ plotName(order.plotId) }}</b></div>
                <div class="kv__item"><span>作物品种</span><b>{{ findPlot(order.plotId)?.variety ?? '—' }}</b></div>
              </div>

              <div class="order-actions">
                <button v-if="order.status === '待接单'" class="btn btn--primary btn--full" type="button" @click="acceptOrder">接单</button>
                <button v-if="order.status === '进行中'" class="btn btn--full" type="button" @click="startWork">开始作业</button>
                <button v-if="order.status === '进行中'" class="btn btn--primary btn--full" type="button" @click="submitAcceptance">提交验收</button>
                <button v-if="order.status === '待验收'" class="btn btn--primary btn--full" type="button" @click="approve">验收通过</button>
                <div v-if="order.status === '已完成'" class="notice notice--brand">该工单已验收归档，流程已全部完成。</div>
              </div>
            </div>
          </section>

          <section class="card">
            <div class="card__head">
              <div class="card__title">现场打卡记录</div>
              <span class="tag tag--outline">{{ checkins.length }} 条</span>
            </div>
            <div class="card__body">
              <div v-if="checkins.length === 0" class="empty" style="padding: 20px">暂无打卡记录</div>
              <div v-else class="checkin-list">
                <div v-for="item in checkins" :key="item.id" class="checkin-item">
                  <span class="checkin-item__dot" />
                  <div style="flex: 1; min-width: 0">
                    <div class="checkin-item__time">{{ timeKey(item) || '—' }}</div>
                    <div class="checkin-item__gps">GPS {{ gpsText(item) }} · {{ distanceText(item) }}</div>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <section class="card">
            <div class="card__head">
              <div class="card__title">现场照片 <span class="card__sub">{{ orderPhotos.length }} 张</span></div>
            </div>
            <div class="card__body">
              <div v-if="orderPhotos.length === 0" class="empty" style="padding: 24px">
                <span class="empty__mark">图</span>
                尚未上传现场照片（由执行农户上传）
              </div>
              <div v-else class="photo-grid">
                <div v-for="(photo, index) in orderPhotos" :key="photo.id" class="photo-thumb">
                  <img
                    v-if="photoUrls[photo.id]"
                    :src="photoUrls[photo.id]"
                    alt="现场照片"
                    class="photo-thumb__img"
                  />
                  <span v-else class="photo-thumb__mark">IMG</span>
                  <span class="photo-thumb__name">照片 {{ index + 1 }} · {{ photo.uploader }}</span>
                  <button
                    class="photo-thumb__del"
                    type="button"
                    :disabled="deletingPhotoId === photo.id"
                    @click="removePhoto(photo)"
                  >
                    ×
                  </button>
                </div>
              </div>
              <div class="notice" style="margin-top: 10px">
                照片由执行农户上传至服务端；提交验收需至少 1 张，删除会同时移除文件记录。
              </div>
            </div>
          </section>
        </div>
      </div>
    </template>

    <section v-else class="card">
      <div class="card__body">
        <div class="empty">
          <span class="empty__mark">空</span>
          未找到该工单，请返回列表重新选择
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.photo-thumb__img {
  width: 100%;
  height: 74px;
  object-fit: cover;
  border-radius: 6px;
}

.usage-summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 10px;
  margin-bottom: 12px;
}

.usage-summary__item {
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
}

.usage-summary__item span {
  display: block;
  font-size: 11px;
  color: var(--muted);
}

.usage-summary__item b {
  font-size: 13px;
  color: var(--ink-2);
  font-family: var(--font-num), monospace;
}

.usage-list {
  display: grid;
}

.usage-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 0;
  border-top: 1px dashed var(--line);
}

.usage-material {
  font-size: 12px;
  color: var(--ink-2);
}

.usage-time {
  margin-top: 1px;
  font-size: 10.5px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

.usage-value {
  font-size: 12px;
  color: var(--brand-dark);
  font-family: var(--font-num), monospace;
}

.usage-form {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr)) auto;
  gap: 10px;
  align-items: end;
}

.order-actions {
  display: grid;
  gap: 8px;
  margin-top: 16px;
}

.checkin-list {
  display: grid;
  gap: 9px;
}

.checkin-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
}

.checkin-item__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--brand);
  box-shadow: 0 0 0 3px var(--brand-soft);
}

.checkin-item__time {
  font-size: 12px;
  color: var(--ink-2);
  font-family: var(--font-num), monospace;
}

.checkin-item__gps {
  margin-top: 1px;
  font-size: 10.5px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

.photo-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 9px;
}

.photo-thumb {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
}

.photo-thumb__mark {
  display: grid;
  place-items: center;
  height: 42px;
  border-radius: 6px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 1px;
}

.photo-thumb__name {
  overflow: hidden;
  font-size: 10.5px;
  color: var(--muted);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.photo-thumb__del {
  position: absolute;
  top: 3px;
  right: 3px;
  width: 18px;
  height: 18px;
  border: 0;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.9);
  color: var(--danger);
  font-size: 11px;
  line-height: 1;
}

@media (max-width: 720px) {
  .usage-form {
    grid-template-columns: 1fr;
  }
}
</style>
