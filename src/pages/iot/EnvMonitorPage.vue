<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import LineChart from '@/components/ui/LineChart.vue'
import Pager from '@/components/ui/Pager.vue'
import { useToast } from '@/composables/useToast'
import { useEnvStream } from '@/composables/useEnvStream'
import { devices, envReadings, plotName, plots, reloadData } from '@/api/store'
import type { EnvReadingRow } from '@/data/types'
import { buildCsv, downloadText, formatNumber } from '@/utils/format'

const toast = useToast()

const rows = computed(() => envReadings as EnvReadingRow[])

/** 可选地块来自 plots，默认第一个；读数按地块 → 日期 → 设备过滤 */
const selectedPlot = ref(plots[0]?.id ?? '')
const selectedDeviceId = ref('')
const selectedDate = ref('')

const { envStream, latestOf } = useEnvStream()
const liveReading = computed(() => latestOf(selectedPlot.value))
const liveStatusText = computed(() => {
  if (envStream.status === 'connected') return '已连接'
  if (envStream.status === 'reconnecting') return '重连中'
  if (envStream.status === 'forbidden') return '无权限'
  return '连接中'
})

function datesOf(plotId: string): string[] {
  const dates = new Set<string>()
  rows.value.forEach((row) => {
    if (row.plotId === plotId && row.collectedAt) dates.add(row.collectedAt.slice(0, 10))
  })
  return Array.from(dates).sort((a, b) => b.localeCompare(a))
}

const plotRows = computed(() => rows.value.filter((row) => row.plotId === selectedPlot.value))

const deviceOptions = computed(() => {
  const map = new Map<string, string>()
  plotRows.value.forEach((row) => {
    if (!map.has(row.deviceId)) {
      map.set(row.deviceId, devices.find((item) => item.id === row.deviceId)?.name ?? `设备#${row.deviceId}`)
    }
  })
  return Array.from(map, ([id, name]) => ({ id, name }))
})

const filteredRows = computed(() =>
  plotRows.value
    .filter(
      (row) =>
        (selectedDeviceId.value === '' || row.deviceId === selectedDeviceId.value) &&
        (selectedDate.value === '' || row.collectedAt.startsWith(selectedDate.value)),
    )
    .sort((a, b) => a.collectedAt.localeCompare(b.collectedAt)),
)

const labels = computed(() => filteredRows.value.map((row) => row.collectedAt.slice(11, 16)))

function pickMetric(key: keyof EnvReadingRow): number[] {
  return filteredRows.value.map((row) => Number(row[key] ?? 0))
}

const liveSeries = computed(() => ({
  temperature: pickMetric('temperature'),
  humidity: pickMetric('humidity'),
  soilTemperature: pickMetric('soilTemperature'),
  soilMoisture: pickMetric('soilMoisture'),
  co2: pickMetric('co2'),
  light: pickMetric('light'),
  waterTemperature: pickMetric('waterTemperature'),
  ph: pickMetric('ph'),
}))

function resetSelection() {
  const dates = datesOf(selectedPlot.value)
  selectedDate.value = dates[0] ?? ''
  const first = plotRows.value.find((row) => row.collectedAt.startsWith(selectedDate.value))
  selectedDeviceId.value = first?.deviceId ?? ''
}

watch(selectedPlot, resetSelection, { immediate: true })

// plots / envReadings 在路由 afterEach 异步填充，首次进入时默认值要等数据到达后再设
watch(
  plots,
  (list) => {
    if (!selectedPlot.value && list.length > 0) selectedPlot.value = list[0]?.id ?? ''
  },
  { immediate: true },
)
watch(plotRows, () => {
  if (selectedPlot.value) resetSelection()
}, { immediate: true })

const metrics = [
  { key: 'temperature', label: '空气温湿度' },
  { key: 'soil', label: '土壤墒情' },
  { key: 'co2', label: 'CO₂ 与光照' },
  { key: 'water', label: '水体环境' },
] as const

type MetricKey = (typeof metrics)[number]['key']
const activeMetric = ref<MetricKey>('temperature')

function lastOf(list: number[], digits = 0): number {
  const value = list.length > 0 ? list[list.length - 1] ?? 0 : 0
  const base = 10 ** digits
  return Math.round(value * base) / base
}

interface CurrentStat {
  label: string
  value: number
  unit: string
  note: string
  accent?: boolean
}

const currentStats = computed<CurrentStat[]>(() => [
  { label: '空气温度', value: lastOf(liveSeries.value.temperature, 1), unit: '℃', note: '适宜 18 - 30℃' },
  { label: '空气湿度', value: lastOf(liveSeries.value.humidity), unit: '%', note: '适宜 55% - 85%' },
  { label: '土壤温度', value: lastOf(liveSeries.value.soilTemperature, 1), unit: '℃', note: '适宜 20 - 28℃' },
  { label: '土壤湿度', value: lastOf(liveSeries.value.soilMoisture), unit: '%', note: '下限 40%' },
  { label: 'CO₂ 浓度', value: lastOf(liveSeries.value.co2), unit: 'ppm', note: '适宜 450 - 600 ppm' },
  { label: '光照强度', value: lastOf(liveSeries.value.light), unit: 'lux', note: '峰值 6080 lux' },
  { label: '水体 pH', value: lastOf(liveSeries.value.ph, 1), unit: 'pH', note: '适宜 6.0 - 7.0' },
  { label: '水温', value: lastOf(liveSeries.value.waterTemperature, 1), unit: '℃', note: '适宜 18 - 24℃', accent: true },
])

const chartSeries = computed(() => {
  if (activeMetric.value === 'temperature') {
    return [
      { name: '空气温度', color: '#2f8f5b', data: liveSeries.value.temperature },
      { name: '空气湿度', color: '#7ba6d9', data: liveSeries.value.humidity },
    ]
  }
  if (activeMetric.value === 'soil') {
    return [
      { name: '土壤温度', color: '#b8862f', data: liveSeries.value.soilTemperature },
      { name: '土壤湿度', color: '#4fae74', data: liveSeries.value.soilMoisture },
    ]
  }
  if (activeMetric.value === 'co2') {
    return [
      { name: 'CO₂ 浓度', color: '#2f6fae', data: liveSeries.value.co2 },
      { name: '光照强度', color: '#c9973f', data: liveSeries.value.light },
    ]
  }
  return [
    { name: '水温', color: '#2f6fae', data: liveSeries.value.waterTemperature },
    { name: 'pH 值', color: '#7a5cae', data: liveSeries.value.ph },
  ]
})

const chartUnit = computed(() => {
  if (activeMetric.value === 'temperature') return ' ℃ / %'
  if (activeMetric.value === 'soil') return ' ℃ / %'
  if (activeMetric.value === 'co2') return ' ppm / lux'
  return ' ℃ / pH'
})

const tableRows = computed(() =>
  filteredRows.value.map((row) => ({
    id: row.id,
    label: row.collectedAt.slice(11, 16),
    temperature: Number(row.temperature ?? 0),
    humidity: Number(row.humidity ?? 0),
    soilTemperature: Number(row.soilTemperature ?? 0),
    soilMoisture: Number(row.soilMoisture ?? 0),
    co2: Number(row.co2 ?? 0),
    light: Number(row.light ?? 0),
  })),
)

const pageSize = 8
const page = ref(1)
const pagedRows = computed(() => {
  const start = (page.value - 1) * pageSize
  return tableRows.value.slice(start, start + pageSize)
})

async function refreshData() {
  await reloadData(['envReadings', 'devices'])
  resetSelection()
  page.value = 1
  toast.info('已重新拉取后端监测数据')
}

function exportCsv() {
  const rowsToExport = tableRows.value.map((row) => [
    row.label,
    row.temperature,
    row.humidity,
    row.soilTemperature,
    row.soilMoisture,
    row.co2,
    row.light,
  ])
  downloadText(
    `环境监测数据_${selectedDate.value}.csv`,
    buildCsv(['时间', '温度(℃)', '湿度(%)', '土壤温度(℃)', '土壤湿度(%)', 'CO₂(ppm)', '光照(lux)'], rowsToExport),
  )
  toast.success('环境监测数据已导出为 CSV 文件')
}

const currentPlot = computed(() => plots.find((item) => item.id === selectedPlot.value))
const currentDevice = computed(() => devices.find((item) => item.id === selectedDeviceId.value))
const humidityMean = computed(() => {
  const list = liveSeries.value.humidity
  if (!list.length) return '—'
  return `${Math.round(list.reduce((sum, value) => sum + value, 0) / list.length)}`
})
const pageDescription = computed(
  () =>
    `${plotName(selectedPlot.value)} · 采集间隔 1 小时 · 数据更新于 ${currentDevice.value?.lastSeen ?? '—'}`,
)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="IOT · ENVIRONMENT"
      title="环境数据监测"
      :description="pageDescription"
    >
      <template #actions>
        <button class="btn" type="button" @click="refreshData">刷新数据</button>
        <button class="btn btn--primary" type="button" @click="exportCsv">导出 CSV</button>
      </template>
    </PageHeader>

    <div class="toolbar">
      <div class="field">
        <span class="field__label">监测地块</span>
        <select v-model="selectedPlot" class="select" style="width: 160px">
          <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}</option>
        </select>
      </div>
      <div class="field">
        <span class="field__label">采集设备</span>
        <select v-model="selectedDeviceId" class="select" style="width: 180px">
          <option value="">全部设备</option>
          <option v-for="device in deviceOptions" :key="device.id" :value="device.id">{{ device.name }}</option>
        </select>
      </div>
      <div class="field">
        <span class="field__label">监测日期</span>
        <input v-model="selectedDate" class="input" type="date" style="width: 160px" />
      </div>
      <div class="toolbar__spacer" />
    </div>

    <div class="live-strip">
      <span class="live-dot" :class="`live-dot--${envStream.status}`" />
      <span class="live-text">实时：{{ liveStatusText }}</span>
      <span v-if="liveReading" class="live-text">最新 {{ liveReading.collectedAt }}</span>
      <span v-if="liveReading" class="live-text">
        温度 {{ liveReading.temperature ?? '—' }}℃ · 湿度 {{ liveReading.humidity ?? '—' }}%
      </span>
    </div>

    <div class="stat-grid">
      <StatCard
        v-for="item in currentStats"
        :key="item.label"
        :label="item.label"
        :value="item.value"
        :unit="item.unit"
        :note="item.note"
        :accent="item.accent"
      />
    </div>

    <div class="grid grid--main">
      <section class="card">
        <div class="card__head">
          <div class="card__title">
            24 小时环境趋势
            <span class="card__sub">{{ currentPlot?.name ?? '—' }} · {{ selectedDate }}</span>
          </div>
          <div class="tabs">
            <button
              v-for="item in metrics"
              :key="item.key"
              class="tab"
              :class="{ 'tab--active': activeMetric === item.key }"
              type="button"
              @click="activeMetric = item.key"
            >
              {{ item.label }}
            </button>
          </div>
        </div>
        <div class="card__body">
          <LineChart :labels="labels" :series="chartSeries" :unit="chartUnit" :height="250" />
        </div>
      </section>
    </div>

    <section class="card" style="margin-top: 16px">
      <div class="card__head">
        <div class="card__title">
          24 小时明细数据
          <span class="card__sub">{{ currentPlot?.name ?? '—' }} · {{ selectedDate }}</span>
        </div>
        <div class="row">
          <button class="link-action" type="button" @click="refreshData">刷新</button>
          <button class="link-action" type="button" @click="exportCsv">导出</button>
        </div>
      </div>
      <div class="table-wrap" style="border: 0; border-radius: 0">
        <table class="data-table">
          <thead>
            <tr>
              <th>时间</th>
              <th>温度 (℃)</th>
              <th>湿度 (%)</th>
              <th>土壤温度 (℃)</th>
              <th>土壤湿度 (%)</th>
              <th>CO₂ (ppm)</th>
              <th>光照 (lux)</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in pagedRows" :key="row.label">
              <td class="num cell-strong">{{ row.label }}</td>
              <td class="num">{{ row.temperature }}</td>
              <td class="num">{{ row.humidity }}</td>
              <td class="num">{{ row.soilTemperature }}</td>
              <td class="num">{{ row.soilMoisture }}</td>
              <td class="num">{{ formatNumber(row.co2) }}</td>
              <td class="num">{{ formatNumber(row.light) }}</td>
            </tr>
            <tr v-if="pagedRows.length === 0">
              <td colspan="7">
                <div class="empty">当前筛选条件下暂无环境数据</div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pager :total="tableRows.length" :page="page" :page-size="pageSize" @update:page="page = $event" />
    </section>
  </div>
</template>

<style scoped>
.kv + .kv {
  margin-top: 12px;
}

.live-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  padding: 8px 14px;
  margin-bottom: 12px;
  font-size: 12.5px;
  color: var(--text-secondary);
  background: var(--bg-card);
  border: 1px solid var(--border-card);
  border-radius: 10px;
}

.live-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--muted);
}

.live-dot--connected {
  background: #22c55e;
}

.live-dot--connecting,
.live-dot--reconnecting {
  background: #eab308;
}

.live-dot--forbidden {
  background: #ef4444;
}
</style>
