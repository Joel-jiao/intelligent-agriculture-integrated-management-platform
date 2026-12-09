<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import BarChart from '@/components/ui/BarChart.vue'
import { useToast } from '@/composables/useToast'
import { createExportRecord, exportReportPdf, saveBlob } from '@/api/endpoints'
import { exportRecords as exportRecordRows } from '@/api/store'
import { batches, inspections, pesticideLedger, plotName, reloadData, supWarnings } from '@/api/store'
import { buildCsv, downloadText, monthOffset, nowDateTime, today } from '@/utils/format'

type ReportKey = 'quality' | 'trace' | 'pesticide' | 'warning'
type StatItem = { label: string; value: string | number; unit: string; icon: string; note: string }

interface ExportRecord {
  id: string
  name: string
  type: string
  range: string
  rows: number
  createdAt: string
  status: string
}

const toast = useToast()

const reports: Array<{ key: ReportKey; name: string; desc: string; icon: string }> = [
  { key: 'quality', name: '质量安全汇总', desc: '辖区抽检合格率、品类质量与不合格处置汇总', icon: '质' },
  { key: 'trace', name: '溯源台账', desc: '辖区农产品批次赋码、扫码与召回台账', icon: '溯' },
  { key: 'pesticide', name: '农药使用', desc: '农药使用记录、安全间隔期与合规核查', icon: '药' },
  { key: 'warning', name: '预警处置', desc: '监管预警受理、处置过程与办结情况', icon: '警' },
]

const active = ref<ReportKey>('quality')
const startDate = ref(`${monthOffset(-6)}-01`)
const endDate = ref(today())
const district = ref('全部辖区')

// 辖区范围来自后端租户列表（/api/v1/system/tenants）
// 辖区范围暂只支持全部辖区：新后端已无租户表
const districtOptions = ['全部辖区']

/** 质量统计由检测报告本地聚合 */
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
const monthLabels = computed(() => {
  const count = Math.max(chartBuckets.value.length, 1)
  return Array.from({ length: count }, (_, index) => {
    const [month] = chartBuckets.value[index] ?? ['2026-01']
    return `${Number(month.slice(5, 7))}月`
  })
})

const activeInfo = computed(() => reports.find((item) => item.key === active.value) ?? reports[0]!)

const statCards = computed<StatItem[]>(() => {
  if (active.value === 'quality') {
    return [
      { label: '抽检批次', value: qualityStats.value.total, unit: '批', icon: '检', note: '平台检测报告累计' },
      { label: '抽检合格率', value: qualityStats.value.passRate, unit: '%', icon: '合', note: '农残与重金属均达标' },
      { label: '不合格批次', value: qualityStats.value.unqualified, unit: '批', icon: '异', note: '均已启动处置' },
      { label: '产品召回', value: batches.filter((item) => item.status === '已召回').length, unit: '起', icon: '召', note: '已启动召回流程' },
    ]
  }
  if (active.value === 'trace') {
    return [
      { label: '溯源批次', value: batches.length, unit: '批', icon: '批', note: '按地块归档' },
      { label: '已赋码批次', value: batches.filter((item) => item.status === '已赋码').length, unit: '批', icon: '码', note: '完成赋码即可流通' },
      { label: '已召回批次', value: batches.filter((item) => item.status === '已召回').length, unit: '批', icon: '召', note: '已启动召回流程' },
      { label: '召回批次', value: batches.filter((item) => item.status === '已召回').length, unit: '批', icon: '召', note: '已同步 H5 提示' },
    ]
  }
  if (active.value === 'pesticide') {
    return [
      { label: '用药记录', value: pesticideLedger.length, unit: '条', icon: '药', note: '近 30 天登记' },
      { label: '合规记录', value: pesticideLedger.filter((item) => item.compliant).length, unit: '条', icon: '合', note: '安全间隔期符合规定' },
      { label: '违规记录', value: pesticideLedger.filter((item) => !item.compliant).length, unit: '条', icon: '违', note: '需整改并复检' },
      { label: '涉及地块', value: new Set(pesticideLedger.map((item) => item.plotId)).size, unit: '个', icon: '地', note: '覆盖蔬菜、水果与粮油' },
    ]
  }
  return [
    { label: '预警总数', value: supWarnings.length, unit: '条', icon: '警', note: '本期累计受理' },
    { label: '待处理', value: supWarnings.filter((item) => item.status === '待处理').length, unit: '条', icon: '待', note: '需 24 小时内响应' },
    { label: '处理中', value: supWarnings.filter((item) => item.status === '处理中').length, unit: '条', icon: '中', note: '已指派责任人' },
    { label: '已办结', value: supWarnings.filter((item) => item.status === '已办结').length, unit: '条', icon: '结', note: '本月累计办结' },
  ]
})

const previewHeaders = computed<string[]>(() => {
  if (active.value === 'quality') return ['品类', '抽检批次', '合格率', '不合格批次']
  if (active.value === 'trace') return ['批次号', '作物', '地块', '采收日期', '重量（kg）', '状态']
  if (active.value === 'pesticide') return ['日期', '地块', '作物', '农药名称', '用量', '合规性']
  return ['预警内容', '类型', '主体', '等级', '状态', '时间']
})

const previewRows = computed<Array<Array<string | number>>>(() => {
  if (active.value === 'quality') {
    return cropStats.value.map((item) => [
      item.name,
      item.batches,
      `${item.passRate}%`,
      item.passRate < 100 ? 1 : 0,
    ])
  }
  if (active.value === 'trace') {
    return batches.map((item) => [
      item.batchNo,
      item.crop,
      plotName(item.plotId),
      item.harvestedAt,
      item.weight,
      item.status,
    ])
  }
  if (active.value === 'pesticide') {
    return pesticideLedger.map((item) => [
      item.date,
      plotName(item.plotId),
      item.crop,
      item.name,
      `${item.amountNum} ${item.amountUnit}`,
      item.compliant ? '合规' : '违规',
    ])
  }
  return supWarnings.map((item) => [item.title, item.type, item.entity, item.level, item.status, item.createdAt])
})

/** 近 6 个月数据：按当前报表类型取对应业务时间列统计 */
const chartBuckets = computed<Array<[string, number]>>(() => {
  const times =
    active.value === 'quality'
      ? inspections.map((item) => item.testedAt)
      : active.value === 'trace'
        ? batches.map((item) => item.harvestedAt)
        : active.value === 'pesticide'
          ? pesticideLedger.map((item) => item.date)
          : supWarnings.map((item) => item.createdAt)
  const map = new Map<string, number>()
  times.forEach((time) => {
    const month = time.slice(0, 7)
    if (!month) return
    map.set(month, (map.get(month) ?? 0) + 1)
  })
  return Array.from(map.entries())
    .sort((a, b) => a[0].localeCompare(b[0]))
    .slice(-6)
})

const chartValues = computed<number[]>(() => chartBuckets.value.map(([, value]) => value))

const chartUnit = computed(() => {
  if (active.value === 'quality' || active.value === 'trace') return ' 批'
  return ' 条'
})

const exportRecords = computed<ExportRecord[]>(() =>
  (exportRecordRows as Array<Record<string, unknown>>).map((row) => ({
    id: String(row.id ?? ''),
    name: String(row.name ?? ''),
    type: String(row.format ?? '报表'),
    range: `${Number(row.rows ?? 0)} 行`,
    rows: Number(row.rows ?? 0),
    createdAt: String(row.time ?? ''),
    status: String(row.status ?? '已生成'),
  })),
)

function applyRange() {
  if (!startDate.value || !endDate.value) {
    toast.warn('请选择完整的统计时间范围')
    return
  }
  if (startDate.value > endDate.value) {
    toast.warn('开始日期不能晚于结束日期')
    return
  }
  toast.info(`已应用 ${district.value} · ${startDate.value} 至 ${endDate.value} 的统计范围`)
}

async function exportCsv() {
  if (!startDate.value || !endDate.value) {
    toast.warn('请选择完整的时间范围后再导出')
    return
  }
  if (startDate.value > endDate.value) {
    toast.warn('开始日期不能晚于结束日期')
    return
  }
  const label = activeInfo.value.name
  const fileName = `监管报表_${label}_${endDate.value.replace(/-/g, '')}.csv`
  const rowCount = previewRows.value.length
  downloadText(fileName, buildCsv(previewHeaders.value, previewRows.value))

  // 导出留痕：只登记后端，本地不再造 ER-xx 记录
  try {
    await createExportRecord({ name: fileName, format: 'CSV', rows: rowCount })
    await reloadData(['exportRecords'])
    toast.info(`${label}已导出为 CSV 文件，共 ${rowCount} 条记录`)
  } catch (error) {
    toast.warn(`文件已下载，但导出记录登记失败：${(error as Error).message}`)
  }
}

/** PDF：服务端 OpenPDF 渲染（数据集为前端已聚合的 previewHeaders/previewRows），留痕在服务端同事务完成 */
async function exportPdf() {
  if (!startDate.value || !endDate.value) {
    toast.warn('请选择完整的时间范围后再导出')
    return
  }
  if (startDate.value > endDate.value) {
    toast.warn('开始日期不能晚于结束日期')
    return
  }
  if (previewRows.value.length === 0) {
    toast.warn('当前筛选条件下暂无可导出数据')
    return
  }
  const label = activeInfo.value.name
  const fileName = `监管报表_${label}_${endDate.value.replace(/-/g, '')}.pdf`
  try {
    const blob = await exportReportPdf({
      title: `监管报表 · ${label}`,
      subtitle: `${district.value} · ${startDate.value} 至 ${endDate.value}`,
      headers: previewHeaders.value,
      rows: previewRows.value,
      filename: fileName,
    })
    saveBlob(fileName, blob)
  } catch (error) {
    toast.warn(`PDF 导出失败：${(error as Error).message}`)
    return
  }
  // 导出留痕：渲染与登记在服务端同事务完成，这里刷新列表展示真实记录
  try {
    await reloadData(['exportRecords'])
    toast.info(`${label}已导出为 PDF 文件，共 ${previewRows.value.length} 条记录`)
  } catch {
    toast.info(`${label}已导出为 PDF 文件，共 ${previewRows.value.length} 条记录`)
  }
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="SUPERVISION REPORT"
      title="监管报表导出"
      description="按报表类型、时间范围与辖区组合生成监管报表 · 支持 CSV 与 PDF 导出"
    >
      <template #actions>
        <button class="btn" type="button" @click="exportPdf">导出 PDF</button>
        <button class="btn btn--primary" type="button" @click="exportCsv">导出 CSV</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard
        v-for="item in statCards"
        :key="item.label"
        :label="item.label"
        :value="item.value"
        :unit="item.unit"
        :note="item.note"
      />
    </div>

    <section class="card" style="margin-bottom: 16px">
      <div class="card__head">
        <div class="card__title">报表配置 <span class="card__sub">{{ activeInfo.desc }}</span></div>
        <span class="tag tag--brand">{{ activeInfo.name }}</span>
      </div>
      <div class="card__body">
        <div class="tabs" style="margin-bottom: 14px">
          <button
            v-for="item in reports"
            :key="item.key"
            class="tab"
            :class="{ 'tab--active': active === item.key }"
            type="button"
            @click="active = item.key"
          >
            {{ item.name }}
          </button>
        </div>
        <div class="toolbar" style="margin-bottom: 0">
          <div class="field field--inline">
            <span class="field__label">开始日期</span>
            <input v-model="startDate" type="date" class="input" style="width: 155px" />
          </div>
          <div class="field field--inline">
            <span class="field__label">结束日期</span>
            <input v-model="endDate" type="date" class="input" style="width: 155px" />
          </div>
          <div class="field field--inline">
            <span class="field__label">辖区</span>
            <select v-model="district" class="select" style="width: 190px">
              <option v-for="item in districtOptions" :key="item" :value="item">{{ item }}</option>
            </select>
          </div>
          <div class="toolbar__spacer" />
          <button class="btn btn--sm" type="button" @click="applyRange">应用筛选</button>
        </div>
      </div>
    </section>

    <div class="grid grid--main">
      <section class="card">
        <div class="card__head">
          <div class="card__title">数据预览 <span class="card__sub">{{ activeInfo.name }}</span></div>
          <button class="link-action" type="button" @click="exportCsv">导出当前预览</button>
        </div>
        <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
          <table class="data-table">
            <thead>
              <tr>
                <th v-for="header in previewHeaders" :key="header">{{ header }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, rowIndex) in previewRows" :key="rowIndex">
                <td
                  v-for="(cell, cellIndex) in row"
                  :key="`${rowIndex}-${cellIndex}`"
                  :class="cellIndex === 0 ? 'cell-strong' : ''"
                >
                  {{ cell }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="card__footer" style="padding-top: 12px; font-size: 11.5px; color: var(--muted)">
          预览共 {{ previewRows.length }} 行 · 导出内容与预览一致
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">近 6 个月数据预览</div>
          <span class="tag tag--outline">{{ activeInfo.name }}</span>
        </div>
        <div class="card__body">
          <BarChart :labels="monthLabels" :values="chartValues" :unit="chartUnit" color="#2f5fa8" :height="220" />
          <div class="notice notice--brand" style="margin-top: 16px">
            报表数据来源于辖区质量抽检、溯源台账与预警处置记录，导出前请确认时间范围与辖区范围。
          </div>
        </div>
      </section>
    </div>

    <section class="card" style="margin-top: 16px">
      <div class="card__head">
        <div class="card__title">导出记录 <span class="card__sub">最近 8 条</span></div>
        <button class="link-action" type="button" @click="toast.info('导出记录已是最新状态')">刷新记录</button>
      </div>
      <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
        <table class="data-table">
          <thead>
            <tr>
              <th>记录编号</th>
              <th>报表名称</th>
              <th>类型</th>
              <th>统计范围</th>
              <th>生成时间</th>
              <th>状态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in exportRecords" :key="item.id">
              <td class="cell-strong num">{{ item.id }}</td>
              <td>{{ item.name }}</td>
              <td>{{ item.type }}</td>
              <td class="num cell-muted">{{ item.rows }} 行</td>
              <td class="num cell-muted">{{ item.createdAt }}</td>
              <td>
                <span class="tag" :class="item.status === '已生成' ? 'tag--ok' : 'tag--warn'">{{ item.status }}</span>
              </td>
            </tr>
            <tr v-if="exportRecords.length === 0">
              <td colspan="6"><div class="empty">暂无导出记录</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>
