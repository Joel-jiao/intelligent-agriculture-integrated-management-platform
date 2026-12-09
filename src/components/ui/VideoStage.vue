<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps<{
  title?: string
  plot?: string
  live?: boolean
  /** MediaMTX 通道名，如 cam01（由 devices.no 归一化得到） */
  streamPath?: string
}>()

type PlayerStatus = 'idle' | 'connecting' | 'playing' | 'error'

const videoEl = ref<HTMLVideoElement | null>(null)
const status = ref<PlayerStatus>('idle')
const errorText = ref('')
const retryTick = ref(0)

let peer: RTCPeerConnection | null = null
let abortController: AbortController | null = null
let sessionUrl: string | null = null
let session = 0

const whepUrl = computed(() => {
  const path = props.streamPath?.trim()
  return path ? `/webrtc/${encodeURIComponent(path)}/whep` : ''
})

const idleText = computed(() => {
  if (!props.live) return '设备离线'
  if (!whepUrl.value) return '未配置视频流路径'
  return '等待视频流'
})

function setError(message: string) {
  status.value = 'error'
  errorText.value = message
}

/** WHEP 使用非 Trickle ICE：等候选收集完成（或超时）后再提交 offer */
function waitForIceGathering(connection: RTCPeerConnection, timeoutMs = 3000): Promise<void> {
  if (connection.iceGatheringState === 'complete') return Promise.resolve()

  return new Promise((resolve) => {
    const timer = window.setTimeout(done, timeoutMs)

    function done() {
      window.clearTimeout(timer)
      connection.removeEventListener('icegatheringstatechange', onChange)
      resolve()
    }

    function onChange() {
      if (connection.iceGatheringState === 'complete') done()
    }

    connection.addEventListener('icegatheringstatechange', onChange)
  })
}

function stopPlayback() {
  session += 1
  abortController?.abort()
  abortController = null

  if (sessionUrl) {
    void fetch(sessionUrl, { method: 'DELETE' }).catch(() => undefined)
    sessionUrl = null
  }

  if (peer) {
    peer.ontrack = null
    peer.onconnectionstatechange = null
    peer.close()
    peer = null
  }

  if (videoEl.value) {
    videoEl.value.srcObject = null
  }
}

async function startPlayback() {
  stopPlayback()

  if (!props.live || !whepUrl.value) {
    status.value = 'idle'
    errorText.value = ''
    return
  }

  const currentSession = session
  status.value = 'connecting'
  errorText.value = ''

  const connection = new RTCPeerConnection()
  peer = connection
  const remoteStream = new MediaStream()

  connection.ontrack = (event) => {
    if (currentSession !== session) return

    const stream = event.streams[0]
    if (stream) {
      if (videoEl.value) videoEl.value.srcObject = stream
    } else {
      remoteStream.addTrack(event.track)
      if (videoEl.value) videoEl.value.srcObject = remoteStream
    }

    if (event.track.kind !== 'video') return

    status.value = 'playing'
    void videoEl.value?.play().catch(() => {
      if (currentSession === session) {
        setError('浏览器阻止了自动播放，请点击画面或重新连接')
      }
    })
  }

  connection.onconnectionstatechange = () => {
    if (currentSession !== session) return
    if (connection.connectionState === 'failed') {
      setError('媒体通道建立失败，请检查流媒体服务与 UDP 8189 是否放通')
    } else if (connection.connectionState === 'disconnected') {
      setError('视频连接已断开，请重新连接')
    }
  }

  connection.addTransceiver('video', { direction: 'recvonly' })
  connection.addTransceiver('audio', { direction: 'recvonly' })

  const controller = new AbortController()
  abortController = controller
  const timeout = window.setTimeout(() => controller.abort(), 10000)

  try {
    const offer = await connection.createOffer()
    await connection.setLocalDescription(offer)
    await waitForIceGathering(connection)

    if (currentSession !== session) return
    const localSdp = connection.localDescription?.sdp ?? offer.sdp ?? ''

    const response = await fetch(whepUrl.value, {
      method: 'POST',
      headers: { 'Content-Type': 'application/sdp' },
      body: localSdp,
      signal: controller.signal,
    })

    if (currentSession !== session) return
    if (!response.ok) {
      if (response.status === 404) {
        throw new Error('流媒体未找到该摄像头通道')
      }
      throw new Error(`流媒体服务异常（HTTP ${response.status}）`)
    }

    const location = response.headers.get('Location')
    if (location) {
      // MediaMTX 返回的 Location 形如 /cam01/whep/{id}；统一补回 /webrtc 前缀，
      // 保证 DELETE 仍走同源代理，而不是落到前端 SPA 或跨域直连 MediaMTX。
      const resolved = new URL(location, new URL(whepUrl.value, window.location.href))
      const path = resolved.pathname.startsWith('/webrtc/')
        ? resolved.pathname
        : `/webrtc${resolved.pathname}`
      sessionUrl = `${path}${resolved.search}`
    }

    const answerSdp = await response.text()
    if (currentSession !== session) return
    await connection.setRemoteDescription({ type: 'answer', sdp: answerSdp })
  } catch (error) {
    if (currentSession !== session) return
    if (error instanceof DOMException && error.name === 'AbortError') {
      setError('连接流媒体超时，请检查服务是否启动')
    } else if (error instanceof Error) {
      setError(error.message || '视频连接失败')
    } else {
      setError('视频连接失败')
    }
  } finally {
    window.clearTimeout(timeout)
    if (currentSession === session) abortController = null
  }
}

function retry() {
  retryTick.value += 1
}

watch(
  () => [props.streamPath, props.live, retryTick.value] as const,
  () => {
    void startPlayback()
  },
)

onMounted(() => {
  void startPlayback()
})

onBeforeUnmount(stopPlayback)
</script>

<template>
  <div class="video-stage">
    <video
      ref="videoEl"
      class="video-stage__video"
      autoplay
      muted
      playsinline
    />

    <div v-if="status === 'playing'" class="video-stage__caption">
      <b>{{ title }}</b>
      <span>{{ plot }}</span>
    </div>

    <div v-else class="video-stage__empty">
      <template v-if="status === 'connecting'">
        <b>正在连接视频流…</b>
        <span>{{ title }} · {{ plot }}</span>
        <small>WebRTC · {{ streamPath }}</small>
      </template>

      <template v-else-if="status === 'error'">
        <b>{{ errorText }}</b>
        <span>{{ title }} · {{ plot }}</span>
        <button class="video-stage__retry" type="button" @click="retry">重新连接</button>
      </template>

      <template v-else>
        <b>{{ idleText }}</b>
        <span>{{ title }} · {{ plot }}</span>
        <small v-if="live">设备在线，等待流媒体通道接入</small>
      </template>
    </div>
  </div>
</template>

<style scoped>
.video-stage {
  position: relative;
  display: grid;
  place-items: center;
  width: 100%;
  aspect-ratio: 16 / 9;
  border-radius: 12px;
  background: #16211c;
  overflow: hidden;
}

.video-stage__video {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  background: #000;
}

.video-stage__empty {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 16px;
  text-align: center;
}

.video-stage__empty b {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.82);
}

.video-stage__empty span {
  font-size: 11.5px;
  color: rgba(255, 255, 255, 0.55);
}

.video-stage__empty small {
  font-size: 10.5px;
  color: rgba(255, 255, 255, 0.4);
}

.video-stage__retry {
  margin-top: 4px;
  padding: 5px 12px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.08);
  color: rgba(255, 255, 255, 0.86);
  font-size: 11.5px;
  cursor: pointer;
}

.video-stage__retry:hover {
  border-color: rgba(255, 255, 255, 0.5);
  background: rgba(255, 255, 255, 0.14);
}

.video-stage__caption {
  position: absolute;
  inset: auto 0 0 0;
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 18px 12px 10px;
  background: linear-gradient(to top, rgba(0, 0, 0, 0.55), transparent);
  pointer-events: none;
}

.video-stage__caption b {
  font-size: 12px;
  color: #fff;
}

.video-stage__caption span {
  font-size: 10.5px;
  color: rgba(255, 255, 255, 0.65);
}
</style>
