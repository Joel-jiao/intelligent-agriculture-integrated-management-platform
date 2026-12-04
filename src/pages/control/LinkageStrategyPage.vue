<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { linkageLogs, linkageStrategies, plotName, plots, reloadData } from '@/api/store'
import {
  createLinkageLog,
  createLinkageStrategy,
  deleteLinkageStrategy,
  updateLinkageStrategy,
} from '@/api/endpoints'
import { today } from '@/utils/format'

const toast = useToast()

interface Strategy {
  id: string
  name: string
  plotId: string
  tempMin: number | null
  tempMax: number | null
  humidityMin: number | null
  humidityMax: number | null
  soilMin: number | null
  soilMax: number | null
  action: string
  window: string
  enabled: boolean
  lastTriggered: string | null
}

interface StrategyForm {
  name: string
  plotId: string
  tempMin: number
  tempMax: number
  humidityMin: number
  humidityMax: number
  soilMin: number
  soilMax: number
  action: string
  window: string
}

const actionOptions = [
  '开启风机',
  '关闭风机',
  '开启滴灌',
  '关闭滴灌',
  '展开卷帘',
  '关闭卷帘',
  '开启补光灯',
  '关闭补光灯',
]

/** 策略列表直接读 store，写操作后 reloadData 刷新，避免本地副本与库分叉 */
const strategies = computed(() => linkageStrategies as Strategy[])

function conditionText(strategy: Strategy): string {
  const parts: string[] = []
  if (strategy.tempMin !== null || strategy.tempMax !== null) {
    parts.push(`温度 ${strategy.tempMin ?? '-∞'} - ${strategy.tempMax ?? '+∞'}℃`)
  }
  if (strategy.humidityMin !== null || strategy.humidityMax !== null) {
    parts.push(`湿度 ${strategy.humidityMin ?? '-∞'} - ${strategy.humidityMax ?? '+∞'}%`)
  }
  if (strategy.soilMin !== null) parts.push(`土壤湿度 ≥ ${strategy.soilMin}%`)
  if (strategy.soilMax !== null) parts.push(`土壤湿度 ≤ ${strategy.soilMax}%`)
  return parts.length > 0 ? parts.join(' · ') : '未设置阈值'
}

interface ExecLogRow {
  id: string
  strategyId: string
  detail: string
  result: string
  time: string
}

const execLogs = computed(() =>
  (linkageLogs as ExecLogRow[])
    .slice()
    .sort((a, b) => String(b.time ?? '').localeCompare(String(a.time ?? ''))),
)

function strategyNameOf(strategyId: string): string {
  return strategies.value.find((item) => item.id === strategyId)?.name ?? `策略#${strategyId}`
}

/** 场景模板存的是地块业务编号（plots.code），展示与提交前都要解析成主键 */
function plotIdByCode(code: string): string {
  return plots.find((item) => item.code === code)?.id ?? ''
}

const enabledCount = computed(() => strategies.value.filter((item) => item.enabled).length)
const plotCoverage = computed(() => new Set(strategies.value.map((item) => item.plotId)).size)
const todayTriggerCount = computed(() => execLogs.value.filter((item) => item.time?.startsWith(today())).length)
const latestTriggered = computed(() => {
  const list = strategies.value
    .map((item) => item.lastTriggered)
    .filter((value): value is string => Boolean(value))
    .sort((a, b) => a.localeCompare(b))
  return list[list.length - 1] ?? '—'
})

/** 近 7 日执行成功率（由 linkageLogs 聚合，无数据返回 null） */
const recentLogs = computed(() => {
  const since = Date.now() - 7 * 24 * 60 * 60 * 1000
  return execLogs.value.filter((item) => {
    if (!item.time) return false
    const ts = new Date(item.time.replace(' ', 'T')).getTime()
    return Number.isFinite(ts) && ts >= since
  })
})
const successRate = computed(() => {
  if (recentLogs.value.length === 0) return null
  const ok = recentLogs.value.filter((item) => item.result === '成功').length
  return Math.round((ok / recentLogs.value.length) * 100)
})

/** 0 视为「未设置」，提交时转 null，避免给可选阈值写死 0 */
function numOrNull(value: number): number | null {
  return Number.isFinite(value) && value !== 0 ? value : null
}

async function addLog(strategyId: string, detail: string, result: '成功' | '失败' = '成功') {
  if (!strategyId) return
  try {
    await createLinkageLog({ strategyId: Number(strategyId), detail, result })
    await reloadData(['linkageLogs'])
  } catch (error) {
    toast.error(`执行日志写入失败：${(error as Error).message}`)
  }
}

async function toggleStrategy(strategy: Strategy) {
  const next = !strategy.enabled
  try {
    await updateLinkageStrategy(strategy.id, { enabled: next })
    await reloadData(['linkageStrategies'])
  } catch (error) {
    toast.error(`策略状态保存失败：${(error as Error).message}`)
    return
  }
  if (next) {
    toast.success(`「${strategy.name}」已启用，网关下发待接入`)
    void addLog(strategy.id, '策略启用')
  } else {
    toast.warn(`「${strategy.name}」已停用，不再触发自动控制`)
    void addLog(strategy.id, '策略停用')
  }
}

function defaultForm(): StrategyForm {
  return {
    name: '',
    plotId: plots[0]?.id ?? '',
    tempMin: 18,
    tempMax: 30,
    humidityMin: 55,
    humidityMax: 85,
    soilMin: 45,
    soilMax: 0,
    action: '开启风机',
    window: '08:00-18:00',
  }
}

const form = reactive<StrategyForm>(defaultForm())
const formOpen = ref(false)
const editingId = ref<string | null>(null)

const actionChoices = computed(() =>
  actionOptions.includes(form.action) ? actionOptions : [form.action, ...actionOptions],
)

function openCreate() {
  Object.assign(form, defaultForm())
  editingId.value = null
  formOpen.value = true
}

function openEdit(strategy: Strategy) {
  Object.assign(form, {
    name: strategy.name,
    plotId: strategy.plotId,
    tempMin: strategy.tempMin ?? 0,
    tempMax: strategy.tempMax ?? 0,
    humidityMin: strategy.humidityMin ?? 0,
    humidityMax: strategy.humidityMax ?? 0,
    soilMin: strategy.soilMin ?? 0,
    soilMax: strategy.soilMax ?? 0,
    action: strategy.action,
    window: strategy.window,
  })
  editingId.value = strategy.id
  formOpen.value = true
}

async function saveStrategy() {
  if (form.name.trim() === '') {
    toast.error('请填写策略名称')
    return
  }
  if (form.tempMax !== 0 && form.tempMin !== 0 && form.tempMax <= form.tempMin) {
    toast.error('温度上限必须大于温度下限')
    return
  }
  if (form.humidityMax !== 0 && form.humidityMin !== 0 && form.humidityMax <= form.humidityMin) {
    toast.error('湿度上限必须大于湿度下限')
    return
  }
  if (form.plotId === '') {
    toast.error('请选择适用地块')
    return
  }

  const payload = {
    name: form.name.trim(),
    plotId: Number(form.plotId),
    tempMin: numOrNull(form.tempMin),
    tempMax: numOrNull(form.tempMax),
    humidityMin: numOrNull(form.humidityMin),
    humidityMax: numOrNull(form.humidityMax),
    soilMin: numOrNull(form.soilMin),
    soilMax: numOrNull(form.soilMax),
    action: form.action,
    window: form.window,
    enabled: true,
  }

  if (editingId.value) {
    const id = editingId.value
    try {
      await updateLinkageStrategy(id, payload)
      await reloadData(['linkageStrategies'])
    } catch (error) {
      toast.error(`策略保存失败：${(error as Error).message}`)
      return
    }
    toast.success('联动策略已保存到平台，网关下发待接入')
    void addLog(id, '编辑策略阈值与执行动作')
  } else {
    let created: Record<string, unknown>
    try {
      created = await createLinkageStrategy(payload)
      await reloadData(['linkageStrategies'])
    } catch (error) {
      toast.error(`策略创建失败：${(error as Error).message}`)
      return
    }
    toast.success('新联动策略已创建并启用')
    void addLog(String(created.id ?? ''), '新建策略并启用')
  }

  formOpen.value = false
  editingId.value = null
}

const deleteOpen = ref(false)
const deleteTarget = ref<Strategy | null>(null)

function askDelete(strategy: Strategy) {
  deleteTarget.value = strategy
  deleteOpen.value = true
}

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target) return
  try {
    await deleteLinkageStrategy(target.id)
    await reloadData(['linkageStrategies', 'linkageLogs'])
  } catch (error) {
    toast.error(`策略删除失败：${(error as Error).message}`)
    return
  }
  deleteOpen.value = false
  deleteTarget.value = null
  toast.success(`策略「${target.name}」已删除`)
}

interface SceneTemplate {
  key: string
  name: string
  /** 地块业务编号（plots.code），应用时解析成 BIGINT 主键 */
  plotCode: string
  tempMin: number
  tempMax: number
  humidityMin: number
  humidityMax: number
  soilMin: number
  action: string
  window: string
  desc: string
}

const sceneTemplates: SceneTemplate[] = [
  {
    key: 'seedling',
    name: '育苗期恒温补光',
    plotCode: 'P-06',
    tempMin: 22,
    tempMax: 28,
    humidityMin: 65,
    humidityMax: 85,
    soilMin: 55,
    action: '开启补光灯',
    window: '06:00-22:00',
    desc: '苗期保持温暖湿润，弱光时段自动补光，促进幼苗整齐生长。',
  },
  {
    key: 'flower',
    name: '开花期控湿通风',
    plotCode: 'P-02',
    tempMin: 18,
    tempMax: 26,
    humidityMin: 55,
    humidityMax: 75,
    soilMin: 50,
    action: '开启风机',
    window: '08:00-18:00',
    desc: '开花期控制棚内湿度，降低病害风险，保持授粉环境稳定。',
  },
  {
    key: 'winter',
    name: '越冬期夜间保温',
    plotCode: 'P-01',
    tempMin: 14,
    tempMax: 24,
    humidityMin: 50,
    humidityMax: 80,
    soilMin: 45,
    action: '关闭卷帘',
    window: '18:00-08:00',
    desc: '夜间低温时段关闭卷帘并减少通风，防止冻害发生。',
  },
]

/**
 * 应用场景模板 = 真的新增一条策略。
 *
 * 模板里的地块是业务编号（P-01…），必须先解析成 plots.id，否则外键校验必然失败。
 */
async function applyTemplate(template: SceneTemplate) {
  const plotId = plotIdByCode(template.plotCode)
  if (!plotId) {
    toast.error(`模板地块 ${template.plotCode} 不存在，请先维护地块档案`)
    return
  }

  let created: Record<string, unknown>
  try {
    created = await createLinkageStrategy({
      name: template.name,
      plotId: Number(plotId),
      tempMin: template.tempMin,
      tempMax: template.tempMax,
      humidityMin: template.humidityMin,
      humidityMax: template.humidityMax,
      soilMin: template.soilMin,
      soilMax: null,
      action: template.action,
      window: template.window,
      enabled: true,
    })
    await reloadData(['linkageStrategies'])
  } catch (error) {
    toast.error(`应用模板失败：${(error as Error).message}`)
    return
  }
  toast.success(`已应用「${template.name}」场景模板，新增策略 1 条`)
  void addLog(String(created.id ?? ''), '应用场景模板并启用')
}

async function refreshStatus() {
  try {
    await reloadData(['linkageStrategies', 'linkageLogs'])
  } catch (error) {
    toast.error(`刷新失败：${(error as Error).message}`)
    return
  }
  toast.success('联动策略与执行日志已从服务端重新加载')
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="CONTROL · LINKAGE"
      title="自动联动策略"
      description="基于环境阈值的设备自动联动规则 · 策略保存在平台，网关下发能力待接入"
    >
      <template #actions>
        <button class="btn" type="button" @click="refreshStatus">刷新状态</button>
        <button class="btn btn--primary" type="button" @click="openCreate">新建策略</button>
      </template>
    </PageHeader>

    <div class="notice notice--brand" style="margin-bottom: 16px">
      联动策略按「触发条件 + 生效时段」判断，条件持续满足 5 分钟后下发执行动作；同一设备 10 分钟内仅执行一次，避免频繁启停。
    </div>

    <div class="stat-grid">
      <div class="stat">
        <div class="stat__top">
          <span class="stat__label">策略总数</span>
        </div>
        <div class="stat__value">{{ strategies.length }}<small>条</small></div>
        <div class="stat__foot"><span>覆盖 {{ plotCoverage }} 个地块</span></div>
      </div>
      <div class="stat">
        <div class="stat__top">
          <span class="stat__label">启用中</span>
        </div>
        <div class="stat__value">{{ enabledCount }}<small>条</small></div>
        <div class="stat__foot"><span class="stat__trend stat__trend--up">调度引擎运行正常</span></div>
      </div>
      <div class="stat">
        <div class="stat__top">
          <span class="stat__label">今日触发</span>
        </div>
        <div class="stat__value">{{ todayTriggerCount }}<small>次</small></div>
        <div class="stat__foot"><span>最近触发 {{ latestTriggered }}</span></div>
      </div>
      <div class="stat stat--accent">
        <div class="stat__top">
          <span class="stat__label">执行成功率</span>
        </div>
        <div class="stat__value">{{ successRate === null ? '—' : successRate }}<small>%</small></div>
        <div class="stat__foot"><span>近 7 日共执行 {{ recentLogs.length }} 次</span></div>
      </div>
    </div>

    <section class="card">
      <div class="card__head">
        <div class="card__title">
          策略列表
          <span class="card__sub">阈值条件满足后自动执行</span>
        </div>
        <span class="tag tag--brand">{{ enabledCount }} / {{ strategies.length }} 启用</span>
      </div>
      <div class="table-wrap" style="border: 0; border-radius: 0">
        <table class="data-table">
          <thead>
            <tr>
              <th>策略名称</th>
              <th>地块</th>
              <th>触发条件</th>
              <th>执行动作</th>
              <th>生效时段</th>
              <th>启用</th>
              <th>最近触发</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="strategy in strategies" :key="strategy.id">
              <td>
                <div class="cell-strong">{{ strategy.name }}</div>
                <div class="cell-muted" style="font-size: 10.5px">{{ strategy.id }}</div>
              </td>
              <td>{{ plotName(strategy.plotId) }}</td>
              <td class="cell-muted">{{ conditionText(strategy) }}</td>
              <td>{{ strategy.action }}</td>
              <td class="num">{{ strategy.window }}</td>
              <td>
                <label class="switch">
                  <input type="checkbox" :checked="strategy.enabled" @change="toggleStrategy(strategy)" />
                  <span class="switch__track" />
                  <span style="font-size: 11px">{{ strategy.enabled ? '启用' : '停用' }}</span>
                </label>
              </td>
              <td class="num cell-muted">{{ strategy.lastTriggered ?? '—' }}</td>
              <td>
                <div class="table-actions">
                  <button class="btn btn--sm" type="button" @click="openEdit(strategy)">编辑</button>
                  <button class="btn btn--sm btn--danger" type="button" @click="askDelete(strategy)">删除</button>
                </div>
              </td>
            </tr>
            <tr v-if="strategies.length === 0">
              <td colspan="8"><div class="empty">暂无联动策略，可新建策略或应用场景模板</div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <div class="grid grid--main" style="margin-top: 16px">
      <section class="card">
        <div class="card__head">
          <div class="card__title">场景模板</div>
        </div>
        <div class="card__body template-grid">
          <div v-for="template in sceneTemplates" :key="template.key" class="template-card">
            <div class="row row--between">
              <b>{{ template.name }}</b>
              <span class="tag tag--brand">{{ plotName(plotIdByCode(template.plotCode)) }}</span>
            </div>
            <div class="template-card__desc">{{ template.desc }}</div>
            <div class="template-card__meta">
              {{ template.tempMin }} - {{ template.tempMax }}℃ · 湿度 {{ template.humidityMin }} - {{ template.humidityMax }}%
            </div>
            <button class="btn btn--sm btn--full" type="button" @click="applyTemplate(template)">应用模板</button>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">执行日志</div>
          <span class="tag tag--info">{{ execLogs.length }} 条</span>
        </div>
        <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
          <table class="data-table">
            <thead>
              <tr>
                <th>时间</th>
                <th>策略</th>
                <th>执行说明</th>
                <th>结果</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="log in execLogs.slice(0, 6)" :key="log.id">
                <td class="num cell-strong">{{ log.time }}</td>
                <td>{{ strategyNameOf(log.strategyId) }}</td>
                <td class="cell-muted">{{ log.detail }}</td>
                <td><StatusTag :text="log.result" :tone="log.result === '成功' ? 'ok' : 'danger'" dot /></td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>

    <AppModal v-model="formOpen" :title="editingId ? '编辑联动策略' : '新建联动策略'" size="lg">
      <div class="form-grid">
        <div class="field span-2">
          <span class="field__label">策略名称</span>
          <input v-model="form.name" class="input" placeholder="例如：高温自动通风" />
        </div>
        <div class="field">
          <span class="field__label">适用地块</span>
          <select v-model="form.plotId" class="select">
            <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}</option>
          </select>
        </div>
        <div class="field">
          <span class="field__label">执行设备动作</span>
          <select v-model="form.action" class="select">
            <option v-for="action in actionChoices" :key="action" :value="action">{{ action }}</option>
          </select>
        </div>
        <div class="field">
          <span class="field__label">温度下限（℃）</span>
          <input v-model.number="form.tempMin" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">温度上限（℃）</span>
          <input v-model.number="form.tempMax" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">湿度下限（%）</span>
          <input v-model.number="form.humidityMin" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">湿度上限（%）</span>
          <input v-model.number="form.humidityMax" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">土壤湿度下限（%）</span>
          <input v-model.number="form.soilMin" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">土壤湿度上限（%）</span>
          <input v-model.number="form.soilMax" class="input" type="number" />
        </div>
        <div class="field">
          <span class="field__label">生效时段</span>
          <input v-model="form.window" class="input" placeholder="例如 08:00-18:00" />
        </div>
      </div>
      <div class="notice" style="margin-top: 14px">
        阈值填 0 表示不限制该项；生效时段为空时表示全天生效。
      </div>
      <template #footer>
        <button class="btn" type="button" @click="formOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="saveStrategy">
          {{ editingId ? '保存修改' : '创建策略' }}
        </button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除联动策略">
      <div class="notice notice--danger">
        删除后该策略将立即从调度引擎移除，正在执行的动作不会被中断。
      </div>
      <div v-if="deleteTarget" class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>策略名称</span><b>{{ deleteTarget.name }}</b></div>
        <div class="kv__item"><span>适用地块</span><b>{{ plotName(deleteTarget.plotId) }}</b></div>
        <div class="kv__item"><span>执行动作</span><b>{{ deleteTarget.action }}</b></div>
        <div class="kv__item"><span>生效时段</span><b>{{ deleteTarget.window }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteOpen = false">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.template-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.template-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.template-card b {
  font-size: 12.5px;
  color: var(--ink);
}

.template-card__desc {
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
}

.template-card__meta {
  font-size: 10.5px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

@media (max-width: 1024px) {
  .template-grid {
    grid-template-columns: 1fr;
  }
}
</style>
