<script setup lang="ts">
import { computed, ref } from 'vue'
import dayjs from 'dayjs'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import VideoStage from '@/components/ui/VideoStage.vue'
import { useToast } from '@/composables/useToast'
import { devices, plotName, reloadData, videoReplays } from '@/api/store'
import type { Device } from '@/data/types'
import { buildCsv, downloadText } from '@/utils/format'

const toast = useToast()

const cameraList = computed(() => devices.filter((item) => item.type === '摄像头'))
const selectedId = ref(cameraList.value[0]?.id ?? '')
const viewMode = ref<'single' | 'grid'>('single')
const period = ref<'today' | '3d' | '7d'>('7d')

const hues = [145, 165, 182, 120, 205, 132]

const selectedCamera = computed(() => cameraList.value.find((item) => item.id === selectedId.value) ?? cameraList.value[0])

/** 网格模式最多同时建立 4 路 WebRTC，避免打满摄像头连接数 */
const gridCameras = computed(() => cameraList.value.slice(0, 4))

/** devices.no 归一化为 MediaMTX 通道名：CAM-01 -> cam01（不能含下划线） */
function streamPathOf(no?: string | null): string {
  return (no ?? '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '')
}

const onlineCount = computed(() => cameraList.value.filter((item) => item.status === '在线').length)
const offlineCount = computed(() => cameraList.value.filter((item) => item.status !== '在线').length)
const onlineRate = computed(() =>
  cameraList.value.length === 0 ? 0 : Math.round((onlineCount.value / cameraList.value.length) * 100),
)

function hueOf(id: string): number {
  const index = cameraList.value.findIndex((item) => item.id === id)
  return hues[index] ?? 145
}

function cameraName(cameraId: string): string {
  return devices.find((item) => item.id === cameraId)?.name ?? `摄像头#${cameraId}`
}

function selectCamera(camera: Device) {
  selectedId.value = camera.id
  if (camera.status !== '在线') {
    toast.warn(`${camera.name} 当前离线，画面可能无法加载`)
  } else {
    toast.info(`已切换至 ${camera.name}`)
  }
}

async function refreshCameras() {
  await reloadData(['devices', 'videoReplays'])
  toast.info('已重新拉取摄像头与录像记录')
}

/** 后端 videoReplays 行（adapters 已把 cameraId 转成字符串） */
interface ReplayRow {
  id: string
  no: string
  cameraId: string
  start: string
  sizeMB: number
  durationMin: number
}

const replayRecords = computed(() => videoReplays as ReplayRow[])

const thresholdDays = computed(() => {
  if (period.value === 'today') return 0
  if (period.value === '3d') return 3
  return 7
})

function daysAgoOf(start: string): number {
  if (!start) return Number.MAX_SAFE_INTEGER
  return dayjs().startOf('day').diff(dayjs(start).startOf('day'), 'day')
}

const filteredRecords = computed(() =>
  replayRecords.value.filter((item) => {
    if (!item.start) return false
    const days = daysAgoOf(item.start)
    return days >= 0 && days <= thresholdDays.value
  }),
)

function exportList() {
  const rows = cameraList.value.map((camera) => [
    camera.no ?? camera.id,
    camera.name,
    plotName(camera.plotId),
    camera.status,
    camera.protocol,
    camera.topic ?? '—',
  ])
  downloadText(
    '视频监控摄像头清单_20261106.csv',
    buildCsv(['摄像头编号', '名称', '所属地块', '状态', '通信协议', '数据主题'], rows),
  )
  toast.success(`已导出 ${rows.length} 路摄像头清单`)
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="IOT · VIDEO"
      title="视频监控"
      :description="`共 ${cameraList.length} 路摄像头 · 在线率 ${onlineRate}%`"
    >
      <template #actions>
        <button class="btn" type="button" @click="refreshCameras">刷新状态</button>
        <button class="btn" type="button" @click="exportList">导出摄像头清单</button>
      </template>
    </PageHeader>

    <div class="grid grid--sidebar">
      <section class="card">
        <div class="card__head">
          <div class="card__title">摄像头列表</div>
          <span class="tag tag--ok">{{ onlineCount }} / {{ cameraList.length }} 在线</span>
        </div>
        <div class="card__body camera-list">
          <button
            v-for="camera in cameraList"
            :key="camera.id"
            class="camera-item"
            :class="{ 'is-active': camera.id === selectedId }"
            type="button"
            @click="selectCamera(camera)"
          >
            <span class="camera-item__thumb" :style="{ background: `hsl(${hueOf(camera.id)}, 32%, 18%)` }">
              <i class="dot" :class="camera.status === '在线' ? 'dot--ok' : 'dot--danger'" />
            </span>
            <span class="camera-item__text">
              <b>{{ camera.name }}</b>
              <small>{{ camera.no ?? camera.id }} · {{ plotName(camera.plotId) }}</small>
            </span>
            <StatusTag :text="camera.status" :tone="camera.status === '在线' ? 'ok' : 'danger'" />
          </button>
          <div v-if="cameraList.length === 0" class="empty">暂无摄像头设备</div>
        </div>
        <div class="card__body" style="border-top: 1px solid var(--line)">
          <div class="kv kv--3">
            <div class="kv__item"><span>在线</span><b>{{ onlineCount }} 路</b></div>
            <div class="kv__item"><span>离线</span><b>{{ offlineCount }} 路</b></div>
            <div class="kv__item"><span>在线率</span><b>{{ onlineRate }}%</b></div>
          </div>
        </div>
      </section>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">
              实时画面
              <span class="card__sub">{{ selectedCamera?.no ?? selectedCamera?.id }} · {{ selectedCamera?.protocol }}</span>
            </div>
            <div class="segmented">
              <button type="button" :class="{ 'is-active': viewMode === 'single' }" @click="viewMode = 'single'">单画面</button>
              <button type="button" :class="{ 'is-active': viewMode === 'grid' }" @click="viewMode = 'grid'">网格</button>
            </div>
          </div>
          <div class="card__body">
            <template v-if="viewMode === 'single'">
              <VideoStage
                :key="selectedCamera?.id ?? 'none'"
                :title="selectedCamera?.name ?? '未选择摄像头'"
                :plot="selectedCamera ? plotName(selectedCamera.plotId) : '—'"
                :live="selectedCamera?.status === '在线'"
                :stream-path="streamPathOf(selectedCamera?.no)"
              />
              <div class="row wrap" style="margin-top: 12px">
                <div class="toolbar__spacer" />
                <span class="tag tag--info">数据主题 {{ selectedCamera?.topic ?? '—' }}</span>
                <span class="tag" :class="selectedCamera?.status === '在线' ? 'tag--ok' : 'tag--danger'">
                  {{ selectedCamera?.status === '在线' ? '实时在线' : '设备离线' }}
                </span>
              </div>
            </template>
            <div v-else>
              <div class="video-grid">
                <button
                  v-for="camera in gridCameras"
                  :key="camera.id"
                  class="video-cell"
                  type="button"
                  @click="selectCamera(camera)"
                >
                  <VideoStage
                    :title="camera.name"
                    :plot="plotName(camera.plotId)"
                    :live="camera.status === '在线'"
                    :stream-path="streamPathOf(camera.no)"
                  />
                </button>
              </div>
              <div v-if="cameraList.length > gridCameras.length" class="empty" style="margin-top: 10px">
                网格最多同时播放 4 路，另有 {{ cameraList.length - gridCameras.length }} 路请在左侧列表选择单画面查看
              </div>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">录像回放</div>
            <div class="segmented">
              <button type="button" :class="{ 'is-active': period === 'today' }" @click="period = 'today'">今日</button>
              <button type="button" :class="{ 'is-active': period === '3d' }" @click="period = '3d'">近 3 日</button>
              <button type="button" :class="{ 'is-active': period === '7d' }" @click="period = '7d'">近 7 日</button>
            </div>
          </div>
          <div class="table-wrap" style="border: 0; border-radius: 0">
            <table class="data-table">
              <thead>
                <tr>
                  <th>录像编号</th>
                  <th>摄像头</th>
                  <th>开始时间</th>
                  <th>时长</th>
                  <th>文件大小</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="record in filteredRecords" :key="record.id">
                  <td class="num cell-strong">{{ record.no }}</td>
                  <td>{{ cameraName(record.cameraId) }}</td>
                  <td class="num">{{ record.start }}</td>
                  <td>{{ record.durationMin }} 分钟</td>
                  <td class="num cell-muted">{{ record.sizeMB }} MB</td>
                </tr>
                <tr v-if="filteredRecords.length === 0">
                  <td colspan="5"><div class="empty">该时间段暂无录像文件</div></td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.camera-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 10px;
}

.camera-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: var(--surface-2);
  text-align: left;
  transition: 0.16s;
}

.camera-item:hover {
  border-color: var(--line-strong);
  background: var(--surface);
}

.camera-item.is-active {
  border-color: var(--brand);
  background: var(--brand-softer);
  box-shadow: inset 3px 0 0 var(--brand);
}

.camera-item__thumb {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 38px;
  height: 30px;
  border-radius: 6px;
}

.camera-item__text {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.camera-item__text b {
  overflow: hidden;
  font-size: 12px;
  font-weight: 600;
  color: var(--ink);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.camera-item__text small {
  font-size: 10px;
  color: var(--faint);
}

.video-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.video-cell {
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: none;
  overflow: hidden;
}

.video-cell:hover {
  border-color: var(--brand);
}

@media (max-width: 720px) {
  .video-grid {
    grid-template-columns: 1fr;
  }
}
</style>
