<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import LineChart from '@/components/ui/LineChart.vue'
import DonutChart from '@/components/ui/DonutChart.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { batches, inspections, plots, recalls, reloadData, supWarnings } from '@/api/store'
import { formatNumber, nowDateTime } from '@/utils/format'

type Tone = 'ok' | 'warn' | 'danger' | 'info' | 'brand' | 'mute'

const router = useRouter()
const toast = useToast()
const quickCode = ref('')

const pendingWarnings = computed(() => supWarnings.filter((item) => item.status !== '已办结').length)

/** 质量统计由检测报告本地聚合：合格率 = 合格数 / 抽检总数 */
const qualityStats = computed(() => {
  const total = inspections.length
  const qualified = inspections.filter((item) => item.result === '合格').length
  return {
    total,
    qualified,
    unqualified: total - qualified,
    passRate: total === 0 ? 0 : Math.round((qualified / total) * 1000) / 10,
  }
})

/** 按检测日期归月，取最近 6 个月计算合格率趋势 */
const monthBuckets = computed(() => {
  const map = new Map<string, { total: number; qualified: number }>()
  inspections.forEach((item) => {
    const month = item.testedAt.slice(0, 7)
    if (!month) return
    const current = map.get(month) ?? { total: 0, qualified: 0 }
    current.total += 1
    if (item.result === '合格') current.qualified += 1
    map.set(month, current)
  })
  return Array.from(map.entries())
    .sort((a, b) => a[0].localeCompare(b[0]))
    .slice(-6)
})


const monthLabels = computed(() => {
  const count = Math.max(monthBuckets.value.length, 1)
  return Array.from({ length: count }, (_, index) => {
    const [month] = monthBuckets.value[index] ?? ['2026-01']
    return `${Number(month.slice(5, 7))}月`
  })
})
const passSeries = computed(() => [
  {
    name: '抽检合格率',
    color: '#2f5fa8',
    data: monthBuckets.value.map(([, value]) =>
      value.total === 0 ? 0 : Math.round((value.qualified / value.total) * 1000) / 10,
    ),
  },
])

const categoryColors = ['#2f5fa8', '#4fae74', '#b8862f', '#7ba6d9', '#9aa9a0']
/** 品类质量分布：按作物聚合检测报告 */
const cropStats = computed(() => {
  const map = new Map<string, { total: number; qualified: number }>()
  inspections.forEach((item) => {
    const key = item.crop || '未分类'
    const current = map.get(key) ?? { total: 0, qualified: 0 }
    current.total += 1
    if (item.result === '合格') current.qualified += 1
    map.set(key, current)
  })
  return Array.from(map.entries()).map(([name, value]) => ({
    name,
    batches: value.total,
    passRate: value.total === 0 ? 0 : Math.round((value.qualified / value.total) * 1000) / 10,
  }))
})
const categorySegments = computed(() =>
  cropStats.value.map((item, index) => ({
    label: item.name,
    value: item.batches,
    color: categoryColors[index] ?? '#9aa9a0',
  })),
)

const latestWarnings = computed(() => supWarnings.slice(0, 5))

function batchNoOf(batchId: string | undefined): string {
  if (!batchId) return '—'
  return batches.find((item) => item.id === batchId)?.batchNo ?? `批次#${batchId}`
}

const weekActivities = computed(() => {
  const rows: Array<{ time: string; title: string; desc: string; state: 'done' | 'active' }> = []
  const warning = supWarnings[0]
  if (warning) {
    rows.push({
      time: warning.createdAt,
      title: `${warning.type}预警：${warning.title}`,
      desc: `${warning.entity} · 当前状态 ${warning.status}`,
      state: warning.status === '已办结' ? 'done' : 'active',
    })
  }
  const recall = recalls[0]
  if (recall) {
    rows.push({
      time: recall.createdAt,
      title: `批次 ${batchNoOf(recall.batchId)} 产品召回进行中`,
      desc: `${recall.reason}；已回收 ${recall.recovered} / ${recall.affected} 件`,
      state: 'active',
    })
  }
  const report = inspections[0]
  if (report) {
    rows.push({
      time: report.testedAt,
      title: `抽检报告 ${report.reportNo} 出具`,
      desc: `${report.crop} · ${report.agency} · 结论${report.result}`,
      state: 'done',
    })
  }
  return rows
})

const parkRows = computed(() =>
  plots.map((plot) => ({
    id: plot.id,
    name: plot.name,
    crop: `${plot.crop} · ${plot.variety}`,
    area: plot.area,
    manager: plot.manager,
    level: plot.status === '预警' ? 'B' : 'A',
    status: plot.status,
  })),
)

async function refresh() {
  await reloadData(['supWarnings', 'batches', 'plots', 'inspections', 'recalls'])
  toast.info(`已重新拉取辖区监管数据 · ${nowDateTime()}`)
}

function quickQuery() {
  const code = quickCode.value.trim()
  if (!code) {
    toast.warn('请输入溯源码或批次号后再查询')
    return
  }
  const hit = batches.find((item) => item.batchNo === code || `TRACE-${item.batchNo}` === code)
  if (hit) {
    toast.info(`已匹配批次 ${hit.batchNo}，正在跳转溯源查询`)
  } else {
    toast.warn(`未直接匹配到 ${code}，已跳转溯源查询页继续检索`)
  }
  router.push('/sup/trace')
}

function levelTone(level: string): Tone {
  if (level === '高') return 'danger'
  if (level === '中') return 'warn'
  return 'info'
}

function statusTone(status: string): Tone {
  if (status === '待处理') return 'warn'
  if (status === '处理中') return 'brand'
  return 'ok'
}

function plotTone(status: string): Tone {
  if (status === '预警') return 'warn'
  if (status === '休耕') return 'info'
  return 'ok'
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="SUPERVISION OVERVIEW"
      title="辖区监管总览"
      :description="`辖区 12 个农业园区的质量安全、溯源台账与预警处置态势汇总 · 数据更新于 ${nowDateTime()}`"
    >
      <template #actions>
        <button class="btn" type="button" @click="refresh">刷新数据</button>
        <RouterLink class="btn btn--primary" to="/sup/reports">生成监管报表</RouterLink>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="抽检合格率" :value="qualityStats.passRate" unit="%" />
      <StatCard label="待处理预警" :value="pendingWarnings" unit="条" accent />
    </div>

    <div class="grid grid--main">
      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">
              质量合格率趋势
              <span class="card__sub">近 6 个月抽检合格率</span>
            </div>
            <RouterLink class="link-action" to="/sup/quality">质量安全总览</RouterLink>
          </div>
          <div class="card__body">
            <LineChart :labels="monthLabels" :series="passSeries" :height="220" unit="%" />
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">异常预警 <span class="card__sub">按创建时间排序</span></div>
            <RouterLink class="link-action" to="/sup/warnings">全部预警</RouterLink>
          </div>
          <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
            <table class="data-table">
              <thead>
                <tr>
                  <th>预警内容</th>
                  <th>类型</th>
                  <th>等级</th>
                  <th>状态</th>
                  <th>时间</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in latestWarnings" :key="item.id">
                  <td>{{ item.title }}</td>
                  <td class="cell-muted">{{ item.type }}</td>
                  <td><StatusTag :text="item.level" :tone="levelTone(item.level)" dot /></td>
                  <td><StatusTag :text="item.status" :tone="statusTone(item.status)" /></td>
                  <td class="num cell-muted">{{ item.createdAt }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </div>

      <div class="stack">
        <section class="card card--tint">
          <div class="card__head">
            <div class="card__title">溯源批次快速查询</div>
            <span class="tag tag--brand">一物一码</span>
          </div>
          <div class="card__body">
            <div class="row" style="gap: 8px">
              <input
                v-model="quickCode"
                class="input"
                style="flex: 1"
                placeholder="输入批次号或溯源码"
                @keyup.enter="quickQuery"
              />
              <button class="btn btn--primary" type="button" @click="quickQuery">查询</button>
            </div>
            <div class="quick-hint">示例：B20261105-03 / TRACE-B20261105-03</div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">品类质量分布</div>
            <span class="tag tag--outline">抽检批次数</span>
          </div>
          <div class="card__body">
            <DonutChart
              :segments="categorySegments"
              :size="142"
              :center-value="`${qualityStats.total}`"
              center-label="抽检批次"
            />
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">近期监管动态</div>
            <span class="tag tag--outline">本周</span>
          </div>
          <div class="card__body">
            <div class="timeline">
              <div
                v-for="(item, index) in weekActivities"
                :key="`${item.time}-${index}`"
                class="timeline__item"
                :class="item.state === 'active' ? 'timeline__item--active' : 'timeline__item--done'"
              >
                <div class="timeline__title">{{ item.title }}</div>
                <div class="timeline__desc">{{ item.desc }}</div>
                <div class="timeline__desc num">{{ item.time }}</div>
              </div>
            </div>
          </div>
        </section>
      </div>
    </div>

    <section class="card" style="margin-top: 16px">
      <div class="card__head">
        <div class="card__title">辖区园区列表 <span class="card__sub">按辖区备案顺序</span></div>
        <RouterLink class="link-action" to="/sup/quality">查看质量档案</RouterLink>
      </div>
      <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
        <table class="data-table">
          <thead>
            <tr>
              <th>园区/基地</th>
              <th>种植作物</th>
              <th>面积（亩）</th>
              <th>负责人</th>
              <th>质量评级</th>
              <th>运行状态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in parkRows" :key="item.id">
              <td class="cell-strong">{{ item.name }}</td>
              <td>{{ item.crop }}</td>
              <td class="num">{{ item.area }}</td>
              <td>{{ item.manager }}</td>
              <td><span class="tag" :class="item.level === 'A' ? 'tag--ok' : 'tag--warn'">{{ item.level }} 级</span></td>
              <td><StatusTag :text="item.status" :tone="plotTone(item.status)" dot /></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>

<style scoped>
.quick-hint {
  margin-top: 8px;
  font-size: 11px;
  color: var(--faint);
}
</style>
