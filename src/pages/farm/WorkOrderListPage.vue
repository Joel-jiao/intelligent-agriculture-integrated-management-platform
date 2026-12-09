<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import Pager from '@/components/ui/Pager.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import { callApi } from '@/api/client'
import { farmWorkOrdersUrgeAction } from '@/api/generated'
import { ENDPOINTS } from '@/api/endpoints'
import { findPlot, plots, workOrders as seedWorkOrders } from '@/api/store'
import type { WorkOrder } from '@/data/types'
import { buildCsv, dateTimeOffset, downloadText, nowDateTime } from '@/utils/format'

const toast = useToast()
const { createRow, patchRow } = useResourceWrite()

const plotsForForm = plots
/** 直接使用数据仓库里的集合：路由加载后就地填充，避免页面持有一份永远为空的快照 */
const orderList = seedWorkOrders

const keyword = ref('')
const statusFilter = ref('全部')
const priorityFilter = ref('全部')
const assigneeFilter = ref('全部')
const plotFilter = ref('全部')

const statusTabs = ['全部', '待接单', '进行中', '待验收', '已完成']

const page = ref(1)
const pageSize = 8

// 管理员无 users 模块权限（GET /system/users 会 403）：
// 负责人候选改为从现有工单里去重，标签用「用户#id」，电话取该工单上的 phone
const assigneeChoices = computed(() => {
  const seen = new Map<string, string>()
  for (const order of orderList) {
    if (order.assigneeId && !seen.has(order.assigneeId)) seen.set(order.assigneeId, order.phone)
  }
  return Array.from(seen, ([id, phone]) => ({ id, phone }))
})
function assigneeLabel(id: string): string {
  return id ? `用户#${id}` : '—'
}
function phoneOfAssignee(id: string): string {
  return assigneeChoices.value.find((item) => item.id === id)?.phone ?? ''
}

const orderTypes = ['采收作业', '植株管理', '设备巡检', '水肥管理', '植保作业', '设施维护']

const assigneeOptions = computed(() =>
  Array.from(new Set(orderList.map((item) => item.assigneeId).filter(Boolean))),
)
const plotOptions = computed(() =>
  Array.from(new Set(orderList.map((item) => item.plotId).filter(Boolean))),
)

watch([keyword, statusFilter, priorityFilter, assigneeFilter, plotFilter], () => {
  page.value = 1
})

const filteredOrders = computed(() =>
  orderList.filter((order) => {
    if (statusFilter.value !== '全部' && order.status !== statusFilter.value) return false
    if (priorityFilter.value !== '全部' && order.priority !== priorityFilter.value) return false
    if (assigneeFilter.value !== '全部' && order.assigneeId !== assigneeFilter.value) return false
    if (plotFilter.value !== '全部' && order.plotId !== plotFilter.value) return false
    if (!keyword.value.trim()) return true
    const key = keyword.value.trim()
    return (
      order.woNo.includes(key) ||
      order.title.includes(key) ||
      order.type.includes(key) ||
      assigneeLabel(order.assigneeId).includes(key)
    )
  }),
)

const pagedOrders = computed(() => {
  const start = (page.value - 1) * pageSize
  return filteredOrders.value.slice(start, start + pageSize)
})

const statusCounts = computed(() => ({
  total: orderList.length,
  pending: orderList.filter((item) => item.status === '待接单').length,
  doing: orderList.filter((item) => item.status === '进行中').length,
  reviewing: orderList.filter((item) => item.status === '待验收').length,
  done: orderList.filter((item) => item.status === '已完成').length,
}))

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

const modalOpen = ref(false)
const form = ref({
  title: '',
  plotId: plots[0]?.id ?? '',
  type: '植株管理',
  assigneeId: assigneeChoices.value[0]?.id ?? '',
  deadline: dateTimeOffset(1, '18:00'),
  priority: '中',
  requirement: '',
})

function openCreate() {
  form.value = {
    title: '',
    plotId: plots[0]?.id ?? '',
    type: '植株管理',
    assigneeId: assigneeChoices.value[0]?.id ?? '',
    deadline: dateTimeOffset(1, '18:00'),
    priority: '中',
    requirement: '',
  }
  modalOpen.value = true
}

async function submitOrder() {
  if (!form.value.title.trim()) {
    toast.warn('请填写工单任务标题')
    return
  }
  if (!form.value.plotId) {
    toast.warn('请选择作业地块')
    return
  }
  if (!form.value.assigneeId) {
    toast.warn('请选择负责人')
    return
  }
  if (!form.value.deadline.trim()) {
    toast.warn('请填写截止时间')
    return
  }
  const plot = findPlot(form.value.plotId)
  const phone = phoneOfAssignee(form.value.assigneeId)
  const requirement =
    form.value.requirement.trim() || '按现场实际情况执行，作业完成后上传照片并提交验收。'
  // 主键与工单号由服务端发号，前端只提交业务字段
  const payload = {
    title: form.value.title.trim(),
    plotId: form.value.plotId,
    crop: plot?.crop ?? '未指定',
    type: form.value.type,
    assigneeId: form.value.assigneeId,
    phone,
    deadline: form.value.deadline.trim(),
    priority: form.value.priority,
    requirement,
    progress: 0,
  }
  const created: WorkOrder = {
    id: '',
    woNo: '',
    title: payload.title,
    plotId: payload.plotId,
    crop: payload.crop,
    type: payload.type,
    assigneeId: payload.assigneeId,
    phone: payload.phone,
    createdAt: nowDateTime(),
    deadline: payload.deadline,
    status: '待接单',
    priority: form.value.priority as WorkOrder['priority'],
    progress: 0,
    requirement,
    plot: payload.plotId,
    assignee: assigneeLabel(payload.assigneeId),
  }
  const saved = await createRow(ENDPOINTS.workOrders, payload, [orderList, seedWorkOrders], {
    success: (row) => `工单 ${row.woNo || row.id} 已创建并派发给 ${assigneeLabel(payload.assigneeId)}`,
    local: created,
    position: 'prepend',
  })
  if (!saved) return
  page.value = 1
  modalOpen.value = false
}

async function acceptOrder(order: WorkOrder) {
  await patchRow(
    ENDPOINTS.workOrders,
    order.id,
    { status: '进行中', progress: Math.max(order.progress, 10) },
    [orderList, seedWorkOrders],
    { success: `工单 ${order.woNo} 已接单，请按作业要求执行` },
  )
}

const urgingId = ref('')

/** 催办：后端向执行人写一条定向站内消息，前端只读返回结果 */
async function urgeOrder(order: WorkOrder) {
  if (urgingId.value) return
  urgingId.value = order.id
  try {
    const message = await callApi<{ toAccount?: string }>(
      farmWorkOrdersUrgeAction({ path: { id: Number(order.id) } }),
      `${ENDPOINTS.workOrders}/${order.id}/urge`,
    )
    toast.success(
      `已向 ${assigneeLabel(order.assigneeId)} 发送催办消息${message?.toAccount ? `（账号 ${message.toAccount}）` : ''}`,
    )
  } catch (error) {
    toast.error(error instanceof Error ? error.message : '催办失败，请稍后重试')
  } finally {
    urgingId.value = ''
  }
}

async function submitOrderForReview(order: WorkOrder) {
  await patchRow(
    ENDPOINTS.workOrders,
    order.id,
    { status: '待验收', progress: 100 },
    [orderList, seedWorkOrders],
    { success: `工单 ${order.woNo} 已提交验收，等待管理员确认` },
  )
}

async function approveOrder(order: WorkOrder) {
  await patchRow(
    ENDPOINTS.workOrders,
    order.id,
    { status: '已完成', progress: 100 },
    [orderList, seedWorkOrders],
    { success: `工单 ${order.woNo} 验收通过，已归档` },
  )
}

function exportOrders() {
  const rows = filteredOrders.value.map((order) => [
    order.woNo,
    order.title,
    findPlot(order.plotId)?.name ?? '—',
    order.crop,
    order.type,
    assigneeLabel(order.assigneeId),
    order.deadline,
    order.priority,
    order.status,
    `${order.progress}%`,
  ])
  downloadText(
    '农事工单_20261106.csv',
    buildCsv(['工单编号', '任务', '地块', '作物', '类型', '负责人', '截止时间', '优先级', '状态', '进度'], rows),
  )
  toast.success(`已导出 ${rows.length} 条工单记录`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="FARM WORK ORDER" title="农事工单" description="工单派发、执行跟踪与验收闭环管理 · 今日新增 4 单">
      <template #actions>
        <button class="btn" type="button" @click="exportOrders">导出工单</button>
        <button class="btn btn--primary" type="button" @click="openCreate">新建工单</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="工单总数" :value="statusCounts.total" unit="单" />
      <StatCard label="待接单" :value="statusCounts.pending" unit="单" note="超时未接单将自动提醒" accent />
      <StatCard label="进行中" :value="statusCounts.doing" unit="单" note="田间作业执行中" />
      <StatCard label="待验收" :value="statusCounts.reviewing" unit="单" note="等待管理员确认" />
      <StatCard label="已完成" :value="statusCounts.done" unit="单" :note="`完成率 ${statusCounts.total ? Math.round((statusCounts.done / statusCounts.total) * 100) : 0}%`" />
    </div>

    <section class="card">
      <div class="card__head">
        <div class="card__title">工单列表 <span class="card__sub">共 {{ filteredOrders.length }} 条符合条件的记录</span></div>
        <div class="tabs">
          <button
            v-for="item in statusTabs"
            :key="item"
            class="tab"
            :class="{ 'tab--active': statusFilter === item }"
            type="button"
            @click="statusFilter = item"
          >
            {{ item }}
          </button>
        </div>
      </div>
      <div class="card__body">
        <div class="toolbar">
          <label class="field" style="flex: 1; min-width: 190px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" type="text" placeholder="工单编号 / 任务 / 负责人" />
          </label>
          <label class="field" style="width: 120px">
            <span class="field__label">优先级</span>
            <select v-model="priorityFilter" class="select">
              <option value="全部">全部</option>
              <option value="高">高</option>
              <option value="中">中</option>
              <option value="低">低</option>
            </select>
          </label>
          <label class="field" style="width: 140px">
            <span class="field__label">负责人</span>
            <select v-model="assigneeFilter" class="select">
              <option value="全部">全部负责人</option>
              <option v-for="id in assigneeOptions" :key="id" :value="id">{{ assigneeLabel(id) }}</option>
            </select>
          </label>
          <label class="field" style="width: 150px">
            <span class="field__label">地块</span>
            <select v-model="plotFilter" class="select">
              <option value="全部">全部地块</option>
              <option v-for="id in plotOptions" :key="id" :value="id">{{ findPlot(id)?.name ?? '—' }}</option>
            </select>
          </label>
          <div class="toolbar__spacer" />
          <span class="tag tag--outline">已筛选 {{ filteredOrders.length }} 单</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>工单编号</th>
                <th>任务</th>
                <th>地块</th>
                <th>负责人</th>
                <th>截止时间</th>
                <th>优先级</th>
                <th>状态</th>
                <th>进度</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="pagedOrders.length === 0">
                <td colspan="9">
                  <div class="empty">
                    <span class="empty__mark">空</span>
                    当前筛选条件下没有工单
                  </div>
                </td>
              </tr>
              <tr v-for="order in pagedOrders" :key="order.id">
                <td><RouterLink class="cell-strong" :to="`/farm/work-orders/${order.id}`">{{ order.woNo }}</RouterLink></td>
                <td>
                  <div class="cell-strong">{{ order.title }}</div>
                  <div class="cell-sub">{{ order.type }} · {{ order.crop }}</div>
                </td>
                <td>{{ findPlot(order.plotId)?.name ?? '—' }}</td>
                <td>{{ assigneeLabel(order.assigneeId) }}</td>
                <td class="num">{{ order.deadline }}</td>
                <td><StatusTag :text="order.priority" :tone="priorityTone(order.priority)" /></td>
                <td><StatusTag :text="order.status" :tone="statusTone(order.status)" dot /></td>
                <td>
                  <div class="row" style="gap: 7px">
                    <div class="progress" style="width: 74px">
                      <div class="progress__bar" :class="{ 'progress__bar--warn': order.progress < 40 }" :style="{ width: `${order.progress}%` }" />
                    </div>
                    <span class="num">{{ order.progress }}%</span>
                  </div>
                </td>
                <td>
                  <div class="table-actions">
                    <RouterLink class="btn btn--sm" :to="`/farm/work-orders/${order.id}`">详情</RouterLink>
                    <button v-if="order.status === '待接单'" class="btn btn--sm btn--primary" type="button" @click="acceptOrder(order)">接单</button>
                    <template v-if="order.status === '进行中'">
                      <button
                        class="btn btn--sm"
                        type="button"
                        :disabled="urgingId === order.id"
                        @click="urgeOrder(order)"
                      >
                        {{ urgingId === order.id ? '发送中…' : '催办' }}
                      </button>
                      <button class="btn btn--sm btn--primary" type="button" @click="submitOrderForReview(order)">提交验收</button>
                    </template>
                    <button v-if="order.status === '待验收'" class="btn btn--sm btn--primary" type="button" @click="approveOrder(order)">验收通过</button>
                    <span v-if="order.status === '已完成'" class="tag tag--ok">已归档</span>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <Pager :total="filteredOrders.length" :page="page" :page-size="pageSize" @update:page="page = $event" />
      </div>
    </section>

    <AppModal v-model="modalOpen" title="新建农事工单" size="lg">
      <div class="form-grid">
        <label class="field span-2">
          <span class="field__label">任务标题</span>
          <input v-model="form.title" class="input" type="text" placeholder="如：4号棚番茄整枝打杈" />
        </label>
        <label class="field">
          <span class="field__label">作业地块</span>
          <select v-model="form.plotId" class="select">
            <option v-for="item in plotsForForm" :key="item.id" :value="item.id">{{ item.name }}（{{ item.crop }}）</option>
          </select>
        </label>
        <label class="field">
          <span class="field__label">作业类型</span>
          <select v-model="form.type" class="select">
            <option v-for="type in orderTypes" :key="type" :value="type">{{ type }}</option>
          </select>
        </label>
        <label class="field">
          <span class="field__label">负责人（用户 ID）</span>
          <input v-model="form.assigneeId" class="input" list="work-order-assignee-options" placeholder="选择或手工输入用户 ID" />
          <datalist id="work-order-assignee-options">
            <option v-for="item in assigneeChoices" :key="item.id" :value="item.id">
              {{ item.phone ? assigneeLabel(item.id) + ' · ' + item.phone : assigneeLabel(item.id) }}
            </option>
          </datalist>
        </label>
        <label class="field">
          <span class="field__label">截止时间</span>
          <input v-model="form.deadline" class="input" type="text" :placeholder="dateTimeOffset(1, '18:00')" />
        </label>
        <label class="field">
          <span class="field__label">优先级</span>
          <select v-model="form.priority" class="select">
            <option value="高">高</option>
            <option value="中">中</option>
            <option value="低">低</option>
          </select>
        </label>
        <label class="field">
          <span class="field__label">作物</span>
          <input class="input" type="text" :value="findPlot(form.plotId)?.crop ?? '未指定'" disabled />
        </label>
        <label class="field span-2">
          <span class="field__label">作业要求</span>
          <textarea v-model="form.requirement" class="textarea" placeholder="填写作业标准、验收依据与注意事项"></textarea>
        </label>
      </div>
      <div class="notice" style="margin-top: 14px">工单创建后将立即派发给负责人，可在移动端接单并打卡上报。</div>
      <template #footer>
        <button class="btn" type="button" @click="modalOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="submitOrder">创建并派发</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.stat-grid {
  grid-template-columns: repeat(5, minmax(0, 1fr));
}

.cell-sub {
  margin-top: 1px;
  font-size: 10.5px;
  color: var(--faint);
}

@media (max-width: 1280px) {
  .stat-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .stat-grid {
    grid-template-columns: 1fr;
  }
}
</style>
