import { onBeforeUnmount, reactive, readonly } from 'vue'
import { openEnvStream, type EnvStreamState, type LiveEnvReading } from '@/api/envStream'

/**
 * 环境实时推送订阅：连接状态 + 各地块最新一条读数。
 *
 * 只做「最新值」覆盖，不写入 store 的历史 `envReadings`（旧契约类型把 id 声明为 string）。
 * 组件卸载时自动断开；同一页面内不要重复调用。
 */
export function useEnvStream() {
  const state = reactive({
    status: 'connecting' as EnvStreamState,
    latestByPlot: {} as Record<number, LiveEnvReading>,
    lastEventAt: '',
  })

  const close = openEnvStream({
    onReading(reading) {
      state.latestByPlot[reading.plotId] = reading
      state.lastEventAt = reading.collectedAt
    },
    onState(status) {
      state.status = status
    },
  })

  onBeforeUnmount(close)

  return {
    envStream: readonly(state),
    latestOf: (plotId: number | string): LiveEnvReading | undefined =>
      state.latestByPlot[Number(plotId)],
  }
}
