<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import DonutChart from '@/components/ui/DonutChart.vue'
import LineChart from '@/components/ui/LineChart.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import AppModal from '@/components/ui/AppModal.vue'
import { ENDPOINTS, createDeviceCommand } from '@/api/endpoints'
import { devices, plotName, plots, reloadData } from '@/api/store'
import type { Device } from '@/data/types'
import type { DeviceCommand } from '@/api/generated'
import { buildCsv, downloadText } from '@/utils/format'

const toast = useToast()
const router = useRouter()

/** 直接引用 store，路由 afterEach 异步填充后页面自动刷新（不要做快照拷贝） */
const deviceList = computed<Device[]>(() => devices)
const typeFilter = ref('全部')
const statusFilter = ref('全部')
const plotFilter = ref('全部')
const keyword = ref('')
const selectedId = ref('')

watch(
  deviceList,
  (list) => {
    if (list.length === 0) return
    if (!list.some((item) => item.id === selectedId.value)) {
      selectedId.value = list[0]?.id ?? ''
    }
  },
  { immediate: true },
)

/** 后端 devices.type 的 CHECK 取值 */
const deviceTypes = ['传感器', '摄像头', '灌溉', '控制器', '气象站']
const statusOptions: Array<Device['status']> = ['在线', '离线', '故障']

function statusTone(status: Device['status']): 'ok' | 'mute' | 'danger' {
  if (status === '在线') return 'ok'
  if (status === '故障') return 'danger'
  return 'mute'
}

const filteredDevices = computed(() =>
  deviceList.value.filter((item) => {
    if (typeFilter.value !== '全部' && item.type !== typeFilter.value) return false
    if (statusFilter.value !== '全部' && item.status !== statusFilter.value) return false
    if (plotFilter.value !== '全部' && item.plotId !== plotFilter.value) return false
    if (keyword.value.trim() !== '') {
      const text = keyword.value.trim().toLowerCase()
      const no = (item.no ?? item.id).toLowerCase()
      if (!no.includes(text) && !item.name.toLowerCase().includes(text)) return false
    }
    return true
  }),
)

const groups = computed(() => {
  const map = new Map<string, Device[]>()
  filteredDevices.value.forEach((item) => {
    const list = map.get(item.plotId) ?? []
    list.push(item)
    map.set(item.plotId, list)
  })
  return Array.from(map.entries()).map(([plotId, list]) => ({
    plotId,
    plotName: plotName(plotId),
    devices: list,
  }))
})

const total = computed(() => deviceList.value.length)
const onlineCount = computed(() => deviceList.value.filter((item) => item.status === '在线').length)
const offlineCount = computed(() => deviceList.value.filter((item) => item.status === '离线').length)
const faultCount = computed(() => deviceList.value.filter((item) => item.status === '故障').length)
const onlineRate = computed(() => (total.value === 0 ? 0 : Math.round((onlineCount.value / total.value) * 100)))

const statusSegments = computed(() => [
  { label: '在线', value: onlineCount.value, color: '#34c759' },
  { label: '离线', value: offlineCount.value, color: '#c7c7cc' },
  { label: '故障', value: faultCount.value, color: '#ff3b30' },
])

const faultDevices = computed(() => deviceList.value.filter((item) => item.status === '故障'))

const selectedDevice = computed(() => deviceList.value.find((item) => item.id === selectedId.value) ?? null)
const selectedDevicePlot = computed(() => (selectedDevice.value ? plotName(selectedDevice.value.plotId) : ''))

const runtimeLabels = computed(() => Array.from({ length: 12 }, (_, index) => `${String(index * 2).padStart(2, '0')}:00`))
const runtimeSeries = computed(() => {
  const device = selectedDevice.value
  if (!device) return []
  const seed = Number(device.id.replace(/\D/g, '')) || 1
  const base = device.power * 0.72
  const data = Array.from({ length: 12 }, (_, index) => {
    const wave = Math.sin((index + seed) / 2.1) * 0.16 + Math.cos((index + seed) / 3.4) * 0.08
    return Math.round(base * (1 + wave) * 100) / 100
  })
  return [{ name: '实时功率', color: '#007aff', data }]
})

function openDetail(device: Device) {
  selectedId.value = device.id
}

async function refreshStatuses() {
  await reloadData(['devices'])
  toast.info(`已重新拉取后端设备数据，共 ${deviceList.value.length} 台`)
}

const { removeRow } = useResourceWrite()

/** 本次会话各设备的最近一条命令（状态以服务端返回为准） */
const lastCommands = ref<Record<string, DeviceCommand>>({})
const selectedCommand = computed(() =>
  selectedDevice.value ? lastCommands.value[selectedDevice.value.id] : undefined,
)

/**
 * 下发启停指令：创建 deviceCommands 并尝试 MQTT 下发。
 *
 * 请求成功不代表设备已执行：status=失败时要把 resultMessage 如实提示，
 * 控制日志只在回执/超时后的终态写入。
 */
async function sendControl(device: Device, action: '启动' | '停止') {
  if (device.status !== '在线') {
    toast.error(`${device.name} 当前${device.status}，指令无法下发`)
    return
  }
  try {
    const command = await createDeviceCommand({ deviceId: Number(device.id), action })
    lastCommands.value = { ...lastCommands.value, [device.id]: command }
    if (command.status === '失败') {
      toast.error(`${device.name} 的「${action}」未下发：${command.resultMessage ?? '设备或网关未响应'}`)
      return
    }
    void reloadData(['controlLogs'])
    toast.success(`${device.name} 的「${action}」指令${command.status ?? '已下发'}，等待设备回执`)
  } catch (error) {
    toast.error(`指令下发失败：${(error as Error).message}`)
  }
}

function exportCsv() {
  const rows = filteredDevices.value.map((item) => [
    item.no ?? item.id,
    item.name,
    item.type,
    plotName(item.plotId),
    item.status,
    `${item.collectInterval ?? 60}s`,
    item.protocol,
    item.lastSeen,
    item.power,
  ])
  downloadText(
    '设备状态监控_20261106.csv',
    buildCsv(['设备编号', '设备名称', '类型', '所属地块', '状态', '采集周期', '通信协议', '最后在线', '功率(kW)'], rows),
  )
  toast.success(`已导出 ${rows.length} 条设备记录`)
}

function control(device: Device) {
  toast.info(`正在跳转至「${device.name}」远程控制`)
  router.push('/control/device')
}

// 删除是破坏性操作，先确认再落库
const deleteTarget = ref<Device | null>(null)
const deleteOpen = computed({
  get: () => deleteTarget.value !== null,
  set: (value: boolean) => {
    if (!value) deleteTarget.value = null
  },
})

function removeDevice(device: Device) {
  deleteTarget.value = device
}

async function confirmRemove() {
  const device = deleteTarget.value
  if (!device) return
  const ok = await removeRow(ENDPOINTS.devices, device.id, [devices], {
    success: `设备「${device.name}」已删除`,
  })
  if (!ok) return
  if (selectedId.value === device.id) {
    selectedId.value = deviceList.value[0]?.id ?? ''
  }
  deleteTarget.value = null
}

function batteryText(device: Device): string {
  return device.battery === undefined ? '市电供电' : `电量 ${device.battery}%`
}
</script>

<template>
  <div>
    <PageHeader
      title="设备管理"
      :description="`接入设备状态、运行工况与远程控制 · 平台纳管设备 ${total} 台`"
    >
      <template #actions>
        <button class="btn" type="button" @click="refreshStatuses">刷新状态</button>
        <button class="btn btn--primary" type="button" @click="exportCsv">导出设备清单</button>
      </template>
    </PageHeader>

    <!-- 筛选 -->
    <div class="filter-bar">
      <select v-model="typeFilter" class="select" aria-label="设备类型">
        <option value="全部">全部类型</option>
        <option v-for="type in deviceTypes" :key="type" :value="type">{{ type }}</option>
      </select>
      <select v-model="statusFilter" class="select" aria-label="运行状态">
        <option value="全部">全部状态</option>
        <option v-for="status in statusOptions" :key="status" :value="status">{{ status }}</option>
      </select>
      <select v-model="plotFilter" class="select" aria-label="所属地块">
        <option value="全部">全部地块</option>
        <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}</option>
      </select>
      <input v-model="keyword" class="input input--search" placeholder="搜索设备名称或编号" />
      <span class="filter-bar__count">共 {{ filteredDevices.length }} 台</span>
    </div>

    <div class="split">
      <!-- 分组设备表格 -->
      <div>
        <section v-for="group in groups" :key="group.plotId" class="card device-group">
          <div class="device-group__head">
            <div class="device-group__title">
              {{ group.plotName }}
              <span>{{ group.devices.length }} 台</span>
            </div>
            <span class="tag tag--outline">{{ group.plotId }}</span>
          </div>
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>设备 / 位置</th>
                  <th>编号</th>
                  <th>状态</th>
                  <th>电量 / 采集周期</th>
                  <th>最后上报</th>
                  <th class="cell-actions">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="device in group.devices"
                  :key="device.id"
                  class="device-row"
                  :class="{ 'is-active': device.id === selectedId }"
                  @click="openDetail(device)"
                >
                  <td>
                    <div class="cell-strong">{{ device.name }}</div>
                    <div class="cell-sub">{{ plotName(device.plotId) }}</div>
                  </td>
                  <td class="num cell-muted">{{ device.no ?? device.id }}</td>
                  <td>
                    <span class="pill" :class="`pill--${statusTone(device.status)}`">
                      <i class="dot" :class="`dot--${statusTone(device.status) === 'mute' ? 'mute' : statusTone(device.status)}`" />
                      {{ device.status === '故障' ? '告警' : device.status }}
                    </span>
                  </td>
                  <td>
                    <div class="meter-cell">
                      <span>{{ batteryText(device) }}</span>
                      <span class="meter-cell__state">采集 {{ device.collectInterval ?? 60 }}s</span>
                    </div>
                  </td>
                  <td class="num cell-muted">{{ device.lastSeen }}</td>
                  <td class="cell-actions">
                    <div class="table-actions" @click.stop>
                      <button class="link-action" type="button" @click="openDetail(device)">查看详情</button>
                      <button class="link-action" type="button" @click="control(device)">远程控制</button>
                      <button class="link-action link-action--danger" type="button" @click="removeDevice(device)">删除</button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>

        <div v-if="groups.length === 0" class="card">
          <div class="empty">
            <div class="empty__mark">空</div>
            <span>没有符合筛选条件的设备</span>
          </div>
        </div>
      </div>

      <!-- 右侧详情面板 -->
      <aside class="side-panel">
        <template v-if="selectedDevice">
          <div class="side-panel__head">
            <div>
              <div class="side-panel__title">{{ selectedDevice.name }}</div>
              <div class="side-panel__sub">{{ selectedDevice.no ?? selectedDevice.id }} · {{ selectedDevicePlot }}</div>
            </div>
            <span class="pill" :class="`pill--${statusTone(selectedDevice.status)}`">
              {{ selectedDevice.status === '故障' ? '告警' : selectedDevice.status }}
            </span>
          </div>
          <div class="side-panel__body">
            <div class="side-panel__section" style="padding-top: 0; margin-top: 0; border-top: 0">
              <div class="side-panel__section-title">设备参数</div>
              <div class="kv">
                <div class="kv__item"><span>设备类型</span><b>{{ selectedDevice.type }}</b></div>
                <div class="kv__item"><span>通信协议</span><b>{{ selectedDevice.protocol }}</b></div>
                <div class="kv__item"><span>额定功率</span><b>{{ selectedDevice.power }} kW</b></div>
                <div class="kv__item"><span>供电方式</span><b>{{ batteryText(selectedDevice) }}</b></div>
                <div class="kv__item"><span>采集周期</span><b>{{ selectedDevice.collectInterval ?? 60 }} 秒</b></div>
                <div class="kv__item">
                  <span>{{ selectedDevice.resolution ? '分辨率' : '数据主题' }}</span>
                  <b>{{ selectedDevice.resolution ?? selectedDevice.topic ?? '—' }}</b>
                </div>
                <div class="kv__item"><span>最后上报</span><b>{{ selectedDevice.lastSeen.slice(11) }}</b></div>
              </div>
            </div>

            <div class="side-panel__section">
              <div class="side-panel__section-title">24 小时运行曲线</div>
              <LineChart :labels="runtimeLabels" :series="runtimeSeries" unit=" kW" :height="132" dense />
            </div>

            <div class="side-panel__section">
              <div class="side-panel__section-title">远程控制</div>
              <div class="control-row">
                <button
                  class="btn btn--primary"
                  type="button"
                  :disabled="selectedDevice.status !== '在线'"
                  @click="sendControl(selectedDevice, '启动')"
                >
                  下发启动
                </button>
                <button
                  class="btn"
                  type="button"
                  :disabled="selectedDevice.status !== '在线'"
                  @click="sendControl(selectedDevice, '停止')"
                >
                  下发停止
                </button>
                <button class="btn" type="button" @click="control(selectedDevice)">进入控制台</button>
              </div>
              <div v-if="selectedCommand" class="side-panel__note">
                最近命令：{{ selectedCommand.action }} · {{ selectedCommand.status }}
                <template v-if="selectedCommand.resultMessage">（{{ selectedCommand.resultMessage }}）</template>
              </div>
              <div class="side-panel__note">
                指令经 MQTT 下发，回执（成功/失败）或超时后才写入控制日志；操作全程留痕。
              </div>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="side-panel__head">
            <div>
              <div class="side-panel__title">设备概况</div>
              <div class="side-panel__sub">选择左侧设备查看详情</div>
            </div>
          </div>
          <div class="side-panel__body">
            <DonutChart
              :segments="statusSegments"
              :size="132"
              :center-value="`${onlineRate}%`"
              center-label="在线率"
            />
            <div v-if="faultDevices.length > 0" class="side-panel__section">
              <div class="side-panel__section-title">故障提醒</div>
              <div v-for="device in faultDevices" :key="device.id" class="fault-row">
                <span>{{ device.name }}</span>
                <StatusTag text="故障" tone="danger" dot />
              </div>
              <RouterLink class="btn btn--sm btn--full" to="/farm/work-orders" style="margin-top: 10px">
                去农事工单创建维修单
              </RouterLink>
              <div class="side-panel__note">
                平台未向设备接口开放执行人候选，维修单请在农事工单中按地块创建并指派。
              </div>
            </div>
          </div>
        </template>
      </aside>
    </div>

    <AppModal v-model="deleteOpen" title="删除设备">
      <div class="notice notice--danger">
        <span>删除后该设备的采集数据与控制记录将无法再关联，请确认已停止作业并完成交接。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>设备编号</span><b>{{ deleteTarget?.no ?? deleteTarget?.id }}</b></div>
        <div class="kv__item"><span>设备名称</span><b>{{ deleteTarget?.name }}</b></div>
        <div class="kv__item"><span>所属地块</span><b>{{ deleteTarget ? plotName(deleteTarget.plotId) : '—' }}</b></div>
        <div class="kv__item"><span>当前状态</span><b>{{ deleteTarget?.status }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmRemove">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.filter-bar__count {
  margin-left: auto;
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.device-row {
  cursor: pointer;
}

.cell-sub {
  margin-top: 1px;
  font-size: 11px;
  color: var(--text-tertiary);
}

.device-row .table-actions {
  gap: 10px;
}

.device-group .data-table th,
.device-group .data-table td {
  padding: 0 14px;
}

.device-row.is-active {
  background: var(--primary-softer);
}

.meter-cell {
  display: flex;
  flex-direction: column;
  gap: 1px;
  font-size: 12px;
  color: var(--text-secondary);
}

.meter-cell__state {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
}

.side-panel__note {
  margin-top: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--text-tertiary);
}

.fault-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 7px 0;
  font-size: 12.5px;
}

@media (max-width: 720px) {
  .filter-bar__count {
    width: 100%;
    margin-left: 0;
  }
}
</style>
