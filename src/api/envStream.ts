import { API_BASE_URL, AUTH_EXPIRED_EVENT, TOKEN_KEY } from '@/api/http'

/** 实时读数（后端 BIGINT 主键，运行时为 number） */
export interface LiveEnvReading {
  id: number
  deviceId: number
  plotId: number
  collectedAt: string
  temperature: number | null
  humidity: number | null
  soilTemperature: number | null
  soilMoisture: number | null
  co2: number | null
  light: number | null
  ph: number | null
  waterTemperature: number | null
}

export type EnvStreamState = 'connecting' | 'connected' | 'reconnecting' | 'forbidden'

export interface EnvStreamOptions {
  onReading: (reading: LiveEnvReading) => void
  onState: (state: EnvStreamState) => void
}

function endpoint(): string {
  return `${API_BASE_URL.replace(/\/$/, '')}/iot/env-stream`
}

/** 解析单个 SSE 帧：只处理 `event: env`，忽略注释帧与 ready 帧 */
function handleFrame(frame: string, options: EnvStreamOptions) {
  let event = 'message'
  const data: string[] = []
  for (const raw of frame.split('\n')) {
    const line = raw.replace(/\r$/, '')
    if (!line || line.startsWith(':')) continue
    const index = line.indexOf(':')
    const field = index === -1 ? line : line.slice(0, index)
    const value = index === -1 ? '' : line.slice(index + 1).replace(/^ /, '')
    if (field === 'event') event = value
    else if (field === 'data') data.push(value)
  }
  if (event !== 'env' || data.length === 0) return
  try {
    options.onReading(JSON.parse(data.join('\n')) as LiveEnvReading)
  } catch {
    // 坏帧直接丢弃，不打断流
  }
}

/**
 * 订阅环境实时推送（SSE）。
 *
 * 不用 `EventSource`：它不能带 `Authorization` 头，而登录态只认 Bearer。
 * 返回的 close 会中止连接并停止重连；401 走全局过期事件，403 停止重连。
 */
export function openEnvStream(options: EnvStreamOptions): () => void {
  let closed = false
  let controller: AbortController | null = null
  let timer: number | null = null
  let attempt = 0

  const sleep = (ms: number) =>
    new Promise<void>((resolve) => {
      timer = window.setTimeout(resolve, ms)
    })

  const run = async () => {
    while (!closed) {
      options.onState(attempt === 0 ? 'connecting' : 'reconnecting')
      controller = new AbortController()
      try {
        const token = localStorage.getItem(TOKEN_KEY) ?? ''
        const response = await fetch(endpoint(), {
          headers: {
            Accept: 'text/event-stream',
            ...(token ? { Authorization: `Bearer ${token}` } : {}),
          },
          signal: controller.signal,
        })
        if (response.status === 401) {
          window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
          return
        }
        if (response.status === 403) {
          options.onState('forbidden')
          return
        }
        if (!response.ok || !response.body) throw new Error(`HTTP ${response.status}`)

        attempt = 0
        options.onState('connected')
        const reader = response.body.getReader()
        const decoder = new TextDecoder()
        let buffer = ''
        while (!closed) {
          const { value, done } = await reader.read()
          if (done) break
          buffer += decoder.decode(value, { stream: true })
          let index = buffer.indexOf('\n\n')
          while (index >= 0) {
            handleFrame(buffer.slice(0, index), options)
            buffer = buffer.slice(index + 2)
            index = buffer.indexOf('\n\n')
          }
        }
      } catch (error) {
        if (closed) return
        if ((error as Error)?.name === 'AbortError') return
      } finally {
        controller = null
      }
      if (closed) return
      attempt = Math.min(attempt + 1, 4)
      options.onState('reconnecting')
      await sleep(Math.min(3000 * 2 ** (attempt - 1), 30000))
    }
  }

  void run()

  return () => {
    closed = true
    controller?.abort()
    if (timer !== null) window.clearTimeout(timer)
  }
}
