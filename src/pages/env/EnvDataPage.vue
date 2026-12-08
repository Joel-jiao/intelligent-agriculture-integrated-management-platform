<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import LineChart from '@/components/ui/LineChart.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useEnvStream } from '@/composables/useEnvStream'
import { devices, envReadings, plots, reloadData } from '@/api/store'
import type { EnvReadingRow } from '@/data/types'

type MetricKey = 'temperature' | 'humidity'

const toast = useToast()

const selectedPlotId = ref(plots[0]?.id ?? '')

// 路由数据异步填充：地块到达后再补默认值，避免首屏为空
watch(
  plots,
  (list) => {
    if (!selectedPlotId.value && list.length > 0) selectedPlotId.value = list[0]?.id ?? ''
  },
  { immediate: true },
)
const selectedPlot = computed(() => plots.find((item) => item.id === selectedPlotId.value))
const plotDevices = computed(() => devices.filter((item) => item.plotId === selectedPlotId.value))
const onlineCount = computed(() => plotDevices.value.filter((item) => item.status === '在线').length)

const { envStream, latestOf } = useEnvStream()
const liveReading = computed(() => latestOf(selectedPlotId.value))
const liveStatusText = computed(() => {
  if (envStream.status === 'connected') return '已连接'
  if (envStream.status === 'reconnecting') return '重连中'
  if (envStream.status === 'forbidden') return '无权限'
  return '连接中'
})

const activeMetric = ref<MetricKey>('temperature')

/** 后端时序明细：取所选地块最新采集日的数据 */
const rows = computed(() => envReadings as EnvReadingRow[])
const plotRows = computed(() => rows.value.filter((row) => row.plotId === selectedPlotId.value))
const latestDate = computed(() => {
  const dates = plotRows.value.map((row) => row.collectedAt.slice(0, 10)).filter(Boolean)
  return dates.sort((a, b) => b.localeCompare(a))[0] ?? ''
})
const latestRows = computed(() =>
  plotRows.value
    .filter((row) => row.collectedAt.startsWith(latestDate.value))
    .sort((a, b) => a.collectedAt.localeCompare(b.collectedAt)),
)

const labels = computed(() => latestRows.value.map((row) => row.collectedAt.slice(11, 16)))
const updatedAt = computed(() => latestRows.value[latestRows.value.length - 1]?.collectedAt ?? '—')

function pickMetric(key: keyof EnvReadingRow): number[] {
  return latestRows.value.map((row) => Number(row[key] ?? 0))
}

const live = computed(() => ({
  temperature: pickMetric('temperature'),
  humidity: pickMetric('humidity'),
  soilTemperature: pickMetric('soilTemperature'),
  soilMoisture: pickMetric('soilMoisture'),
  co2: pickMetric('co2'),
  light: pickMetric('light'),
  ph: pickMetric('ph'),
}))

function lastValue(list: number[], digits = 0): string {
  const value = list[list.length - 1]
  if (value === undefined) return '—'
  return digits > 0 ? value.toFixed(digits) : String(Math.round(value))
}

const gauges = computed(() => [
  {
    label: '空气温度',
    value: lastValue(live.value.temperature, 1),
    unit: '℃',
    note: '适宜范围 18-30℃',
  },
  {
    label: '空气湿度',
    value: lastValue(live.value.humidity),
    unit: '%',
    note: '适宜范围 55-85%',
  },
  {
    label: '土壤湿度',
    value: lastValue(live.value.soilMoisture),
    unit: '%',
    note: '适宜范围 45-65%',
  },
])

const chartSeries = computed(() =>
  activeMetric.value === 'temperature'
    ? [
        { name: '空气温度', color: '#2f8f5b', data: live.value.temperature },
        { name: '土壤温度', color: '#b8862f', data: live.value.soilTemperature },
      ]
    : [
        { name: '空气湿度', color: '#2f6fae', data: live.value.humidity },
        { name: '土壤湿度', color: '#4fae74', data: live.value.soilMoisture },
      ],
)

const chartUnit = computed(() => (activeMetric.value === 'temperature' ? ' ℃' : ' %'))

const indicators = computed(() => [
  { label: 'CO₂ 浓度', value: lastValue(live.value.co2), unit: 'ppm', note: '适宜 450-600 ppm' },
  { label: '光照强度', value: lastValue(live.value.light), unit: 'lux', note: '适宜 3000-12000 lux' },
  {
    label: '土壤温度',
    value: lastValue(live.value.soilTemperature, 1),
    unit: '℃',
    note: '根区适宜 20-28℃',
  },
  { label: '土壤 pH', value: lastValue(live.value.ph, 1), unit: 'pH', note: '适宜 6.0-7.0' },
])

async function refresh() {
  await reloadData(['envReadings', 'devices'])
  toast.info('已重新拉取后端监测数据')
}
</script>

<template>
  <div class="mobile-page">
    <header class="page-head">
      <div>
        <h2>环境数据</h2>
        <p>{{ selectedPlot?.name ?? '园区地块' }} · 更新于 {{ updatedAt }}</p>
      </div>
      <button class="mobile-btn mobile-btn--ghost refresh-btn" type="button" @click="refresh">刷新</button>
    </header>

    <label class="mobile-field plot-field">
      <span>选择地块</span>
      <select v-model="selectedPlotId">
        <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}（{{ plot.crop }}）</option>
      </select>
    </label>

    <div class="live-strip">
      <span class="live-dot" :class="`live-dot--${envStream.status}`" />
      <span>实时：{{ liveStatusText }}</span>
      <span v-if="liveReading">最新 {{ liveReading.collectedAt }}</span>
      <span v-if="liveReading">
        温 {{ liveReading.temperature ?? '—' }}℃ · 湿 {{ liveReading.humidity ?? '—' }}%
      </span>
    </div>

    <div class="gauge-grid">
      <div v-for="item in gauges" :key="item.label" class="mobile-gauge">
        <b class="font-num">{{ item.value }}<small>{{ item.unit }}</small></b>
        <span>{{ item.label }}</span>
        <em class="gauge-note">{{ item.note }}</em>
      </div>
    </div>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>24 小时趋势</h3>
        <div class="mini-tabs">
          <button
            class="mini-tab"
            :class="{ 'is-active': activeMetric === 'temperature' }"
            type="button"
            @click="activeMetric = 'temperature'"
          >
            温度
          </button>
          <button
            class="mini-tab"
            :class="{ 'is-active': activeMetric === 'humidity' }"
            type="button"
            @click="activeMetric = 'humidity'"
          >
            湿度
          </button>
        </div>
      </div>
      <div class="mobile-card">
        <LineChart :labels="labels" :series="chartSeries" :unit="chartUnit" :height="200" />
      </div>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>环境指标</h3>
        <span>每小时采集</span>
      </div>
      <div class="mobile-card indicator-card">
        <div v-for="item in indicators" :key="item.label" class="mobile-list-item">
          <span class="mobile-icon">测</span>
          <div class="indicator-main">
            <div class="indicator-label">{{ item.label }}</div>
            <div class="indicator-note">{{ item.note }}</div>
          </div>
          <div class="indicator-value font-num">{{ item.value }}<small>{{ item.unit }}</small></div>
        </div>
      </div>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>设备在线状态</h3>
        <span class="online-text font-num">{{ onlineCount }}/{{ plotDevices.length }} 在线</span>
      </div>
      <div class="mobile-card">
        <div v-if="plotDevices.length > 0">
          <div v-for="device in plotDevices" :key="device.id" class="mobile-list-item">
            <span class="mobile-icon">设</span>
            <div class="device-main">
              <div class="device-name">{{ device.name }}</div>
              <div class="device-meta">{{ device.type }} · {{ device.protocol }}</div>
            </div>
            <StatusTag
              :text="device.status"
              :tone="device.status === '在线' ? 'ok' : device.status === '故障' ? 'danger' : 'warn'"
              dot
            />
          </div>
        </div>
        <p v-else class="empty-text">该地块暂无接入设备</p>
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
  margin: 6px 0 12px;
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

.refresh-btn {
  height: 44px;
  padding: 0 14px;
  font-size: 12.5px;
}

.plot-field {
  margin-bottom: 12px;
}

.gauge-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.mobile-gauge {
  padding: 16px 6px;
}

.gauge-note {
  margin-top: 5px;
  font-size: 9px;
  font-style: normal;
  color: var(--faint);
  text-align: center;
}

.mini-tabs {
  display: flex;
  gap: 5px;
}

.mini-tab {
  height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 22px;
  background: var(--bg-card-solid);
  font-size: 11.5px;
  color: var(--muted);
}

.mini-tab.is-active {
  border-color: var(--brand);
  background: var(--brand);
  color: #fff;
}

.indicator-main {
  flex: 1;
  min-width: 0;
}

.indicator-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-2);
}

.indicator-note {
  margin-top: 1px;
  font-size: 10px;
  color: var(--faint);
}

.indicator-value {
  flex: 0 0 auto;
  font-size: 15px;
  color: var(--brand-dark);
}

.indicator-value small {
  margin-left: 2px;
  font-size: 10px;
  color: var(--muted);
}

.online-text {
  font-size: 10.5px;
  color: var(--brand);
}

.device-main {
  flex: 1;
  min-width: 0;
}

.device-name {
  font-size: 12px;
  color: var(--ink-2);
}

.device-meta {
  margin-top: 1px;
  font-size: 10px;
  color: var(--faint);
}

.empty-text {
  padding: 14px 0;
  font-size: 11.5px;
  color: var(--muted);
  text-align: center;
}

.page-spacer {
  height: 24px;
}

.live-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  margin: 10px 0;
  font-size: 11.5px;
  color: var(--ink-2);
  background: var(--bg-card);
  border: 1px solid var(--border-card);
  border-radius: 10px;
}

.live-dot {
  width: 7px;
  height: 7px;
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
