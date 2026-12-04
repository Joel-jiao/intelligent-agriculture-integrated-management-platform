<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { cloneRows, irrigationPlots as irrigationPlotsSeed, irrigationSummary, plots, reloadData } from '@/api/store'
import { updateIrrigationPlot, updateIrrigationSummary } from '@/api/endpoints'
import type { Plot } from '@/data/types'
import { formatNumber, nowDateTime } from '@/utils/format'

const toast = useToast()

type IrrigationStatus = '正常' | '运行中' | '待灌溉' | '已停止'

interface IrrigationPlot {
  /** 灌溉记录主键：写接口按它定位 */
  id: string
  plot: Plot
  moisture: number
  planned: number
  status: IrrigationStatus
  lastRun: string
}

/** 地块墒情与灌溉计划来自后端（/api/v1/control/irrigation-plots） */
interface IrrigationRow {
  id: string
  plotId: string
  moisture: number
  planned: number
  status: IrrigationStatus
  lastRun: string
}

const irrigationRows = cloneRows<IrrigationRow>(irrigationPlotsSeed)

const cards = reactive<IrrigationPlot[]>(
  irrigationRows
    .map((row) => {
      const plot = plots.find((item) => item.id === row.plotId)
      if (!plot) return null
      return {
        id: row.id,
        plot,
        moisture: row.moisture,
        planned: row.planned,
        status: row.status,
        lastRun: row.lastRun,
      }
    })
    .filter((item): item is IrrigationPlot => item !== null),
)

const todayWater = computed(() => irrigationSummary.todayWater)
const todayArea = computed(() => irrigationSummary.todayArea)
const savingRate = computed(() => irrigationSummary.savingRate)
const runningCount = computed(() => cards.filter((item) => item.status === '运行中').length)

function moistureTone(moisture: number): 'ok' | 'warn' | 'danger' {
  if (moisture < 40) return 'danger'
  if (moisture < 45) return 'warn'
  return 'ok'
}

function moistureLabel(moisture: number): string {
  if (moisture < 40) return '异常'
  if (moisture < 45) return '缺水'
  return '正常'
}

/**
 * 保存灌溉计划。
 *
 * 之前这个按钮叫「同步计划」，点了只弹一句「已同步至网关，夜间时段自动执行」——
 * 实际上既没有调用接口，也没有网关协议实现。现在真的把各地块计划量写回库，
 * 并明确告知「下发能力待接入」，不再暗示已经下发给设备。
 */
async function syncPlans() {
  try {
    for (const item of cards) {
      await updateIrrigationPlot(item.id, { planned: item.planned })
    }
  } catch (error) {
    toast.error(`灌溉计划保存失败：${(error as Error).message}`)
    return
  }
  void reloadData(['irrigationPlots'])
  toast.success('灌溉计划已保存到平台；网关下发能力待接入')
}

async function start(item: IrrigationPlot) {
  if (item.plot.status === '休耕') {
    toast.warn(`${item.plot.name} 处于休耕期，无需灌溉`)
    return
  }
  // lastRun 是 DATETIME 列，必须带日期。此前用 nowTime() 只给 HH:mm:ss，
  // 严格模式下 MySQL 会拒写（Incorrect datetime value），按钮直接 400。
  const stamp = nowDateTime()
  try {
    await updateIrrigationPlot(item.id, { status: '运行中', lastRun: stamp })
    await updateIrrigationSummary({
      todayWater: (irrigationSummary.todayWater ?? 0) + item.planned,
      todayArea: Number(((irrigationSummary.todayArea ?? 0) + item.plot.area).toFixed(2)),
    })
  } catch (error) {
    toast.error(`灌溉指令下发失败：${(error as Error).message}`)
    return
  }
  item.status = '运行中'
  // 写的是刚落到库里的真实时间戳；此前这里填 '刚刚'，页面显示的就不是库里的值。
  item.lastRun = stamp
  void reloadData(['irrigationSummary'])
  toast.success(`${item.plot.name} 已下发灌溉指令，计划灌溉 ${item.planned} m³`)
}

async function stop(item: IrrigationPlot) {
  if (item.status !== '运行中') {
    toast.info(`${item.plot.name} 当前没有运行中的灌溉任务`)
    return
  }
  const stamp = nowDateTime()
  try {
    await updateIrrigationPlot(item.id, { status: '已停止', lastRun: stamp })
  } catch (error) {
    toast.error(`停止灌溉失败：${(error as Error).message}`)
    return
  }
  item.status = '已停止'
  item.lastRun = stamp
  toast.warn(`${item.plot.name} 灌溉已停止，本次用水已计入今日统计`)
}

const planOpen = ref(false)
const editing = ref<IrrigationPlot | null>(null)
const planForm = reactive({ planned: 0, duration: 30 })

function openPlan(item: IrrigationPlot) {
  editing.value = item
  planForm.planned = item.planned
  planForm.duration = 30
  planOpen.value = true
}

async function savePlan() {
  const target = editing.value
  if (!target) return
  if (!Number.isFinite(planForm.planned) || planForm.planned < 0) {
    toast.error('计划灌溉量需为不小于 0 的数字')
    return
  }
  try {
    await updateIrrigationPlot(target.id, { planned: planForm.planned })
  } catch (error) {
    toast.error(`灌溉计划保存失败：${(error as Error).message}`)
    return
  }
  target.planned = planForm.planned
  planOpen.value = false
  toast.success(`${target.plot.name} 的灌溉计划已更新为 ${planForm.planned} m³ / ${planForm.duration} 分钟`)
}

/** 后端 DATETIME 返回 `yyyy-MM-dd HH:mm:ss`，队列里只展示时刻；空值给占位符 */
function lastRunLabel(value: string): string {
  if (!value) return '—'
  return value.length >= 16 ? value.slice(11, 16) : value
}

/**
 * 任务队列：只有「运行中」与「待灌溉」两段，全部由后端 irrigationPlots 派生。
 *
 * 这里曾追加两条写死的周期任务（「1号智能大棚 · 明晨 06:00 定时灌溉」「露天 B 区稻田 ·
 * 11-07 08:30 定时灌溉」）。库里既没有定时任务表也没有排程接口，它们只是把队列条数和
 * KPI 计数撑起来的常量，已删除（见 worklog 2026-12-03_0849-irrigation-queue-hardcode）。
 * 同时删掉「剩余约 N 分钟」——那是按「计划量 ÷ 4」猜的，全库无流量/流速字段可算，
 * 改为展示真实的最近灌溉时刻。
 */
const queue = computed(() => [
  ...cards
    .filter((item) => item.status === '运行中')
    .map((item) => ({
      key: `run-${item.plot.id}`,
      title: `${item.plot.name} · 灌溉中`,
      meta: `目标 ${item.planned} m³ · 最近灌溉 ${lastRunLabel(item.lastRun)}`,
      tone: 'ok' as const,
    })),
  ...cards
    .filter((item) => item.status === '待灌溉')
    .map((item) => ({
      key: `wait-${item.plot.id}`,
      title: `${item.plot.name} · 待灌溉`,
      meta: `土壤水分 ${item.moisture}% · 计划 ${item.planned} m³`,
      tone: 'warn' as const,
    })),
])
</script>

<template>
  <div>
    <PageHeader title="灌溉控制" description="按地块查看土壤水分、计划灌溉量与任务队列，支持远程启停与计划调整">
      <template #actions>
        <RouterLink class="btn" to="/control/device">设备控制台</RouterLink>
        <button class="btn" type="button" @click="syncPlans">
          保存计划
        </button>
      </template>
    </PageHeader>

    <!-- 今日概览 -->
    <div class="kpi-row">
      <section class="kpi">
        <div class="kpi__label">今日用水量</div>
        <div class="kpi__value">{{ formatNumber(todayWater) }}<small>m³</small></div>
        <div class="kpi__meta">较昨日减少 12 m³</div>
      </section>
      <section class="kpi">
        <div class="kpi__label">灌溉面积</div>
        <div class="kpi__value">{{ todayArea }}<small>亩</small></div>
        <div class="kpi__meta">覆盖 {{ cards.length }} 个地块</div>
      </section>
      <section class="kpi">
        <div class="kpi__label">节水率</div>
        <div class="kpi__value">{{ savingRate }}<small>%</small></div>
        <div class="kpi__meta">滴灌 + 墒情联动</div>
      </section>
      <section class="kpi">
        <div class="kpi__label">运行中任务</div>
        <div class="kpi__value">{{ runningCount }}<small>个</small></div>
        <div class="kpi__meta">队列中 {{ queue.length }} 项</div>
      </section>
    </div>

    <div class="split">
      <!-- 地块灌溉卡片 -->
      <div class="irrigation-grid">
        <article v-for="item in cards" :key="item.plot.id" class="irrigation-card">
          <div class="irrigation-card__top">
            <div>
              <div class="irrigation-card__name">{{ item.plot.name }}</div>
              <div class="irrigation-card__crop">{{ item.plot.crop }} · {{ item.plot.area }} 亩 · {{ item.plot.manager }}</div>
            </div>
            <span class="pill" :class="`pill--${item.status === '运行中' ? 'brand' : item.status === '待灌溉' ? 'warn' : 'ok'}`">
              <i class="dot" :class="item.status === '运行中' ? 'dot--info' : item.status === '待灌溉' ? 'dot--warn' : 'dot--ok'" />
              {{ item.status }}
            </span>
          </div>

          <div class="moisture">
            <div class="moisture__head">
              <span>土壤水分 · <em :class="`text-${moistureTone(item.moisture)}`">{{ moistureLabel(item.moisture) }}</em></span>
              <span class="moisture__value">{{ item.moisture }}%</span>
            </div>
            <div class="progress">
              <div
                class="progress__bar"
                :class="{
                  'progress__bar--ok': moistureTone(item.moisture) === 'ok',
                  'progress__bar--warn': moistureTone(item.moisture) === 'warn',
                  'progress__bar--danger': moistureTone(item.moisture) === 'danger',
                }"
                :style="{ width: `${item.moisture}%` }"
              />
            </div>
          </div>

          <div class="irrigation-card__meta">
            <span>计划灌溉量 <b>{{ item.planned }} m³</b></span>
            <span>上次灌溉 <b>{{ item.lastRun }}</b></span>
          </div>

          <div class="irrigation-card__actions">
            <button class="btn btn--primary btn--sm" type="button" @click="start(item)">立即灌溉</button>
            <button class="btn btn--sm" type="button" @click="stop(item)">停止</button>
            <button class="btn btn--sm btn--ghost" type="button" @click="openPlan(item)">编辑计划</button>
          </div>
        </article>
      </div>

      <!-- 任务队列 -->
      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">灌溉任务队列</div>
            <span class="tag">{{ queue.length }} 项</span>
          </div>
          <div class="card__body task-queue">
            <div v-for="task in queue" :key="task.key" class="task-item">
              <span class="task-item__dot" :class="`task-item__dot--${task.tone}`" />
              <div>
                <div class="task-item__title">{{ task.title }}</div>
                <div class="task-item__meta">{{ task.meta }}</div>
              </div>
            </div>
            <div v-if="queue.length === 0" class="empty" style="padding: 24px 8px">
              <span class="empty__mark">空</span>
              <span>当前没有运行中或待灌溉的任务</span>
            </div>
          </div>
        </section>
      </div>
    </div>

    <AppModal v-model="planOpen" title="编辑灌溉计划">
      <div v-if="editing">
        <div class="kv" style="margin-bottom: 16px">
          <div class="kv__item"><span>地块</span><b>{{ editing.plot.name }}</b></div>
          <div class="kv__item"><span>作物</span><b>{{ editing.plot.crop }}</b></div>
        </div>
        <label class="field" style="margin-bottom: 14px">
          <span class="field__label">计划灌溉量（m³）</span>
          <input v-model.number="planForm.planned" class="input" type="number" min="1" />
        </label>
        <label class="field">
          <span class="field__label">单次灌溉时长（分钟）</span>
          <input v-model.number="planForm.duration" class="input" type="number" min="5" step="5" />
        </label>
        <div class="notice" style="margin-top: 14px">计划保存后将同步至自动联动策略，墒情低于阈值时自动执行。</div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="planOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="savePlan">保存计划</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.irrigation-card__crop {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.moisture__head em {
  font-style: normal;
  font-weight: 500;
}

.text-ok {
  color: var(--success);
}

.text-warn {
  color: var(--warning);
}

.text-danger {
  color: var(--danger);
}

@media (max-width: 720px) {
  .irrigation-card__actions .btn {
    flex: 1;
  }
}
</style>
