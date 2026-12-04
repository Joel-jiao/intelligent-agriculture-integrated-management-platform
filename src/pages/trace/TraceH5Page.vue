<script setup lang="ts">
/**
 * 公开溯源 H5。
 *
 * 2026-12-01 改造：
 *  - 数据来源从「匿名拉全量批次 + 前端按 batchNo 匹配」改为「按单品码请求一条」
 *    （GET /trace/codes/{code}），后端同时累加扫码次数；
 *  - 后端已收窄公开面，未登录不再能下载地块/检测/召回全表；
 *  - 码不存在时直接跳失效页，不再回退展示某个示例批次。
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import QrCode from '@/components/ui/QrCode.vue'
import { fetchTraceByCode } from '@/api/endpoints'
import { ApiError } from '@/api/http'
import { park } from '@/api/store'
import type { TraceCodeResult } from '@/data/types'
import { formatNumber } from '@/utils/format'

interface TraceDisplay {
  batchNo: string
  crop: string
  variety: string
  origin: string
  grade: string
  weightText: string
  harvestedAt: string
  plantedAt: string
  farmer: string
  plotName: string
  plotCode: string
  scans: number
  qrCount: number
  status: string
  certified: boolean
}

const route = useRoute()
const router = useRouter()

const code = computed(() => {
  const raw = route.params.code
  const value = Array.isArray(raw) ? raw[0] : raw
  return (value ?? '').trim()
})

const result = ref<TraceCodeResult | null>(null)
const loading = ref(false)

async function load() {
  const value = code.value
  if (!value) {
    router.replace({ name: 'error', query: { code: '404' } })
    return
  }
  loading.value = true
  try {
    result.value = await fetchTraceByCode(value)
  } catch (error) {
    // 404 = 码不存在 / 已作废；其余错误也按失效处理，避免公开页出现技术报错
    if (error instanceof ApiError && error.status === 404) {
      router.replace({ name: 'error', query: { code: '404' } })
    } else {
      router.replace({ name: 'error', query: { code: '500' } })
    }
  } finally {
    loading.value = false
  }
}

watch(code, load, { immediate: true })

const display = computed<TraceDisplay>(() => {
  const data = result.value
  if (!data) {
    return {
      batchNo: '',
      crop: '加载中',
      variety: '',
      origin: '',
      grade: '—',
      weightText: '—',
      harvestedAt: '—',
      plantedAt: '—',
      farmer: '—',
      plotName: '—',
      plotCode: '—',
      scans: 0,
      qrCount: 0,
      status: '—',
      certified: false,
    }
  }
  return {
    batchNo: data.batchNo,
    crop: data.crop,
    variety: data.variety,
    origin: data.origin || park.name,
    grade: data.grade || '—',
    weightText: data.weight || '—',
    harvestedAt: data.harvestedAt || '—',
    plantedAt: data.plantedAt || '—',
    farmer: data.farmer || '—',
    plotName: data.plotName || data.plot,
    plotCode: data.plot,
    scans: data.scans ?? 0,
    qrCount: data.qrCount ?? 0,
    status: data.status || '—',
    certified: (data.inspect?.conclusion ?? '合格') === '合格',
  }
})

/** 时间线随扫码接口一起返回，不再单独请求 */
const timeline = computed(() => result.value?.timeline ?? [])

const report = computed(() => {
  const inspect = result.value?.inspect
  return {
    reportNo: inspect?.reportNo || '—',
    agency: inspect?.agency || '—',
    testedAt: inspect?.testedAt || '—',
    pesticide: inspect?.pesticide || '—',
    heavyMetal: inspect?.heavyMetal || '—',
    conclusion: inspect?.conclusion || '—',
  }
})

const recalled = computed(() => result.value?.status === '已召回')
</script>

<template>
  <div class="h5-page">
    <div class="h5-shell">
      <div class="h5-hero">
        <span class="h5-hero__badge">{{ display.certified ? '绿色食品认证' : '常规种植' }} · 全程可追溯</span>
        <h1>{{ display.crop }}</h1>
        <p>{{ display.variety }} · {{ display.origin }}</p>
        <p class="trace-code">溯源码：{{ code }} · 批次号：{{ display.batchNo }}</p>
        <div class="h5-hero__stats">
          <div class="h5-hero__stat">
            <span>批次号</span>
            <b class="stat-batch">{{ display.batchNo }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>产品等级</span>
            <b>{{ display.grade }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>批次重量</span>
            <b>{{ display.weightText }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>扫码次数</span>
            <b>{{ formatNumber(display.scans) }}</b>
          </div>
        </div>
      </div>

      <div class="h5-body">
        <div v-if="recalled" class="notice notice--danger" style="margin-bottom: 13px">
          召回提示：该批次因农残检测结果超出内部验收标准，已启动产品召回，请勿继续食用；如已购买，请联系园区办理退换。
        </div>

        <section class="h5-card">
          <h2>产地信息</h2>
          <div class="h5-report">
            <div class="h5-report__row"><span>产地</span><b>{{ display.origin }}</b></div>
            <div class="h5-report__row"><span>地块</span><b>{{ display.plotName }}（{{ display.plotCode }}）</b></div>
            <div class="h5-report__row"><span>种植农户</span><b>{{ display.farmer }}</b></div>
            <div class="h5-report__row"><span>定植日期</span><b>{{ display.plantedAt }}</b></div>
            <div class="h5-report__row"><span>采收日期</span><b>{{ display.harvestedAt }}</b></div>
          </div>
        </section>

        <section class="h5-card">
          <h2>批次档案</h2>
          <div class="h5-report">
            <div class="h5-report__row"><span>批次号</span><b>{{ display.batchNo }}</b></div>
            <div class="h5-report__row"><span>作物品种</span><b>{{ display.crop }} · {{ display.variety }}</b></div>
            <div class="h5-report__row"><span>地块编号</span><b>{{ display.plotCode }}</b></div>
            <div class="h5-report__row"><span>等级 / 重量</span><b>{{ display.grade }} · {{ display.weightText }}</b></div>
            <div class="h5-report__row"><span>赋码数量</span><b>{{ formatNumber(display.qrCount) }} 枚</b></div>
            <div class="h5-report__row"><span>扫码次数</span><b>{{ formatNumber(display.scans) }} 次</b></div>
            <div class="h5-report__row"><span>批次状态</span><b>{{ display.status }}</b></div>
          </div>
        </section>

        <div class="h5-footer">
          数据由{{ park.name }}提供 · 本页面无需登录
          <div style="margin-top: 6px">
            <RouterLink class="h5-footer__link" to="/portals">返回平台总览</RouterLink>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.h5-shell .h5-hero__stats {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.trace-code {
  margin-top: 8px;
  font-size: 11px;
  color: var(--muted);
  font-family: var(--font-num), monospace;
}

.stat-batch {
  word-break: break-all;
  font-size: 12px;
}

.qr-wrap {
  display: flex;
  justify-content: center;
  padding: 6px 0 12px;
}

.qr-note {
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
  text-align: center;
}

.h5-footer__link {
  color: var(--brand);
  border-bottom: 1px dashed var(--line-strong);
}
</style>
