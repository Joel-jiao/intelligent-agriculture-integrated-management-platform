<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppModal from '@/components/ui/AppModal.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { ApiError } from '@/api/http'
import { devices, plots } from '@/api/store'
import { createFarmerDeviceCommand } from '@/api/endpoints'
import type { Device } from '@/data/types'
import type { DeviceCommand } from '@/api/generated'
import { nowDateTime } from '@/utils/format'

const toast = useToast()

/** 可控类型：灌溉 / 控制器（传感器、摄像头、气象站只读） */
const CONTROLLABLE: Device['type'][] = ['灌溉', '控制器']

const selectedPlotId = ref('')
const safetyLock = ref(true)

/** 地块异步加载后补默认选中，避免 setup 快照拿到空数组 */
watch(
  () => plots.map((item) => item.id).join(','),
  () => {
    if (!plots.some((item) => item.id === selectedPlotId.value)) {
      selectedPlotId.value = plots[0]?.id ?? ''
    }
  },
  { immediate: true },
)

const filteredDevices = computed(() =>
  devices.filter((item) => item.plotId === selectedPlotId.value && CONTROLLABLE.includes(item.type)),
)

interface OpRecord {
  id: number
  time: string
  text: string
}

/** 操作流水只保留本次会话（不回读全量控制日志，避免越权与数据串扰） */
const records = ref<OpRecord[]>([])
let recordSeq = 0

function appendRecord(text: string) {
  recordSeq += 1
  records.value.unshift({ id: recordSeq, time: nowDateTime(), text })
}

function onLockChange() {
  appendRecord(safetyLock.value ? '安全锁已开启，远程控制已锁定' : '安全锁已关闭，允许远程操作')
  toast.info(safetyLock.value ? '安全锁已开启，设备控制已锁定' : '安全锁已关闭，请谨慎操作设备')
}

type ModalMode = 'toggle' | 'stopAll'
type ControlAction = '启动' | '停止'

const modalOpen = ref(false)
const modalMode = ref<ModalMode>('toggle')
const pendingId = ref('')
const pendingAction = ref<ControlAction>('启动')

const pendingDevice = computed(() => devices.find((item) => item.id === pendingId.value))
const onlineDevices = computed(() => filteredDevices.value.filter((item) => item.status === '在线'))

const modalTitle = computed(() =>
  modalMode.value === 'stopAll' ? '确认全部停止' : `确认${pendingAction.value}设备`,
)

const modalText = computed(() => {
  if (modalMode.value === 'stopAll') {
    const plotName = plots.find((item) => item.id === selectedPlotId.value)?.name ?? '当前地块'
    return `将向「${plotName}」内 ${onlineDevices.value.length} 台在线可控设备下发停止指令，请确认现场安全。`
  }
  const device = pendingDevice.value
  if (!device) return '未找到待操作的设备'
  return `确认向「${device.name}」下发${pendingAction.value}指令？`
})

/**
 * 下发指令：返回服务端命令（含 已下发/成功/失败/超时），异常返回 null。
 *
 * 请求成功但 status=失败 也要按失败提示，不能把「接口 200」当成「设备已执行」。
 */
async function sendControl(device: Device, action: ControlAction): Promise<DeviceCommand | null> {
  try {
    const command = await createFarmerDeviceCommand({ deviceId: Number(device.id), action })
    if (command.status === '失败') {
      toast.error(`「${device.name}」${action}未下发：${command.resultMessage ?? '设备或网关未响应'}`)
    }
    return command
  } catch (error) {
    const status = error instanceof ApiError ? error.status : null
    if (status === 403) {
      toast.error(`无权操作「${device.name}」：设备不属于本人地块范围`)
    } else if (status === 404) {
      toast.error(`设备「${device.name}」不存在或已删除`)
    } else {
      toast.error(`「${device.name}」${action}指令下发失败：${(error as Error).message}`)
    }
    return null
  }
}

function isDispatched(command: DeviceCommand | null): boolean {
  return command?.status === '已下发' || command?.status === '成功'
}

function requestControl(device: Device, action: ControlAction) {
  if (safetyLock.value) {
    toast.warn('安全锁已开启，请先关闭安全锁')
    return
  }
  if (device.status !== '在线') {
    toast.warn('设备当前不在线，无法下发控制指令')
    return
  }
  pendingId.value = device.id
  pendingAction.value = action
  modalMode.value = 'toggle'
  modalOpen.value = true
}

function requestStopAll() {
  if (safetyLock.value) {
    toast.warn('安全锁已开启，请先关闭安全锁')
    return
  }
  if (onlineDevices.value.length === 0) {
    toast.info('当前地块没有在线可控设备')
    return
  }
  modalMode.value = 'stopAll'
  modalOpen.value = true
}

async function confirmAction() {
  if (modalMode.value === 'stopAll') {
    const targets = [...onlineDevices.value]
    modalOpen.value = false
    if (targets.length === 0) return
    let ok = 0
    for (const item of targets) {
      if (isDispatched(await sendControl(item, '停止'))) ok += 1
    }
    if (ok === 0) return
    appendRecord(`向 ${ok} 台设备下发停止指令`)
    if (ok < targets.length) {
      toast.warn(`已下发 ${ok} 台，${targets.length - ok} 台未下发，请查看失败提示`)
    } else {
      toast.success(`已下发 ${ok} 台停止指令，等待设备回执`)
    }
    return
  }

  const device = pendingDevice.value
  const action = pendingAction.value
  modalOpen.value = false
  if (!device) return
  const command = await sendControl(device, action)
  if (!command) return
  if (!isDispatched(command)) {
    appendRecord(`${device.name} ${action}失败${command.resultMessage ? `：${command.resultMessage}` : ''}`)
    return
  }
  appendRecord(`${device.name} ${action}${command.status}${command.no ? `（${command.no}）` : ''}`)
  toast.success(`指令${command.status}，等待设备回执；超时后自动置为超时`)
}
</script>

<template>
  <div class="mobile-page">
    <header class="page-head">
      <div>
        <h2>设备控制</h2>
        <p>远程启停 · 当前 {{ filteredDevices.length }} 台可控设备</p>
      </div>
      <span class="lock-badge" :class="{ 'lock-badge--off': !safetyLock }">
        {{ safetyLock ? '控制锁定' : '已解锁' }}
      </span>
    </header>

    <label class="mobile-field plot-field">
      <span>选择地块</span>
      <select v-model="selectedPlotId">
        <option v-for="plot in plots" :key="plot.id" :value="plot.id">{{ plot.name }}（{{ plot.crop }}）</option>
      </select>
    </label>

    <div class="mobile-card lock-card">
      <div class="lock-main">
        <div class="lock-title">安全锁</div>
        <div class="lock-desc">开启后禁止下发远程控制指令，避免误操作</div>
      </div>
      <label class="switch">
        <input v-model="safetyLock" type="checkbox" @change="onLockChange" />
        <span class="switch__track" />
      </label>
    </div>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>设备列表</h3>
        <span>{{ filteredDevices.length }} 台可控设备</span>
      </div>

      <div v-for="device in filteredDevices" :key="device.id" class="mobile-card device-card">
        <div class="device-card__top">
          <div class="device-head">
            <span class="mobile-icon">设</span>
            <div class="device-text">
              <div class="device-name">{{ device.name }}</div>
              <div class="device-meta">{{ device.type }} · {{ device.protocol }} · {{ device.power }} kW</div>
            </div>
          </div>
          <StatusTag
            :text="device.status"
            :tone="device.status === '在线' ? 'ok' : device.status === '故障' ? 'danger' : 'warn'"
            dot
          />
        </div>
        <div class="device-card__foot">
          <div class="run-state">
            <span class="last-seen font-num">最近在线 {{ (device.lastSeen ?? '').slice(11) || '—' }}</span>
          </div>
          <div class="device-actions">
            <button
              class="mobile-btn device-btn"
              type="button"
              :disabled="safetyLock || device.status !== '在线'"
              @click="requestControl(device, '启动')"
            >
              启动
            </button>
            <button
              class="mobile-btn mobile-btn--danger device-btn"
              type="button"
              :disabled="safetyLock || device.status !== '在线'"
              @click="requestControl(device, '停止')"
            >
              停止
            </button>
          </div>
        </div>
      </div>

      <div v-if="filteredDevices.length === 0" class="mobile-card empty-card">
        <span class="empty-mark">空</span>
        <p>该地块暂无可远程控制的设备</p>
      </div>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>批量操作</h3>
        <span>需关闭安全锁</span>
      </div>
      <button
        class="mobile-btn mobile-btn--danger mobile-btn--full"
        type="button"
        :disabled="onlineDevices.length === 0"
        @click="requestStopAll"
      >
        全部停止
      </button>
    </section>

    <section class="mobile-section">
      <div class="mobile-section__head">
        <h3>操作记录</h3>
        <span>{{ records.length }} 条</span>
      </div>
      <div class="mobile-card">
        <div v-for="record in records" :key="record.id" class="mobile-list-item">
          <span class="mobile-icon">记</span>
          <div class="record-main">
            <div class="record-text">{{ record.text }}</div>
            <div class="record-time font-num">{{ record.time }}</div>
          </div>
        </div>
      </div>
    </section>

    <div class="page-spacer" />

    <AppModal v-model="modalOpen" :title="modalTitle">
      <p class="modal-text">{{ modalText }}</p>
      <p class="modal-hint">确认后服务端创建命令并经 MQTT 下发；回执（成功/失败）或超时后写入控制日志。</p>
      <template #footer>
        <button class="mobile-btn mobile-btn--ghost" type="button" @click="modalOpen = false">取消</button>
        <button class="mobile-btn" type="button" @click="confirmAction">确认执行</button>
      </template>
    </AppModal>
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

.lock-badge {
  padding: 5px 10px;
  border-radius: 12px;
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 11px;
  white-space: nowrap;
}

.lock-badge--off {
  background: var(--ok-soft);
  color: var(--ok);
}

.plot-field {
  margin-bottom: 12px;
}

.lock-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.lock-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--ink);
}

.lock-desc {
  margin-top: 2px;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--muted);
}

.device-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.device-head {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.device-text {
  min-width: 0;
}

.device-name {
  font-size: 13px;
  font-weight: 650;
  color: var(--ink);
}

.device-meta {
  margin-top: 1px;
  font-size: 10.5px;
  color: var(--faint);
}

.device-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
}

.run-state {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: var(--muted);
}

.run-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--faint);
}

.run-dot--on {
  background: var(--ok);
  box-shadow: 0 0 0 3px rgba(47, 158, 90, 0.16);
}

.last-seen {
  margin-left: 4px;
  font-size: 10px;
  color: var(--faint);
}

.device-actions {
  display: flex;
  gap: 8px;
}

.device-btn {
  height: 44px;
  padding: 0 16px;
  font-size: 13px;
}

.record-main {
  flex: 1;
  min-width: 0;
}

.record-text {
  font-size: 11.5px;
  color: var(--ink-2);
}

.record-time {
  margin-top: 1px;
  font-size: 10px;
  color: var(--faint);
}

.empty-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  padding: 28px 16px;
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

.modal-text {
  font-size: 13px;
  line-height: 1.7;
  color: var(--ink-2);
}

.modal-hint {
  margin-top: 8px;
  font-size: 11px;
  color: var(--muted);
}

.page-spacer {
  height: 20px;
}
</style>
