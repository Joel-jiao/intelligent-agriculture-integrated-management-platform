<script setup lang="ts">
/**
 * 公开批次溯源页（消费者 H5，无需登录）。
 *
 * 数据来自 `GET /trace/public/batches/{batchNo}`：批次档案 + 农事时间线。
 * 码不存在 / 失效统一跳状态页，不在公开页展示技术报错。
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchTraceBatchByNo } from '@/api/endpoints'
import { ApiError } from '@/api/http'
import { park } from '@/api/store'
import type { TraceBatchResult } from '@/data/types'

const route = useRoute()
const router = useRouter()

const batchNo = computed(() => {
  const raw = route.params.batchNo
  const value = Array.isArray(raw) ? raw[0] : raw
  return (value ?? '').trim()
})

const result = ref<TraceBatchResult | null>(null)
const loading = ref(false)

async function load() {
  const value = batchNo.value
  if (!value) {
    void router.replace({ name: 'error', query: { code: '404' } })
    return
  }
  loading.value = true
  try {
    result.value = await fetchTraceBatchByNo(value)
  } catch (error) {
    const status = error instanceof ApiError ? error.status : null
    void router.replace({ name: 'error', query: { code: status === 404 ? '404' : '500' } })
  } finally {
    loading.value = false
  }
}

watch(batchNo, load, { immediate: true })

const display = computed(() => {
  const batch = result.value?.batch
  if (!batch) {
    return {
      batchNo: batchNo.value || '—',
      crop: loading.value ? '加载中' : '未知作物',
      variety: '',
      origin: '',
      grade: '—',
      weightText: '—',
      harvestedAt: '—',
      plantedAt: '—',
      operator: '—',
      status: '—',
    }
  }
  return {
    batchNo: batch.batchNo || '—',
    crop: batch.crop || '未知作物',
    variety: batch.variety || '',
    origin: batch.origin || park.name || '—',
    grade: batch.grade || '—',
    weightText: batch.weight != null ? `${batch.weight} ${batch.weightUnit ?? 'kg'}` : '—',
    harvestedAt: batch.harvestedAt || '—',
    plantedAt: batch.plantedAt || '—',
    operator: batch.operator || '—',
    status: batch.status || '—',
  }
})

const timeline = computed(() => result.value?.timeline ?? [])
const recalled = computed(() => result.value?.batch?.status === '已召回')
</script>

<template>
  <div class="h5-page">
    <div class="h5-shell">
      <div class="h5-hero">
        <span class="h5-hero__badge">批次溯源 · 全程可追溯</span>
        <h1>{{ display.crop }}</h1>
        <p>{{ display.variety }} · {{ display.origin }}</p>
        <p class="batch-no">批次号：{{ display.batchNo }}</p>
        <div class="h5-hero__stats">
          <div class="h5-hero__stat">
            <span>产品等级</span>
            <b>{{ display.grade }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>批次重量</span>
            <b>{{ display.weightText }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>批次状态</span>
            <b>{{ display.status }}</b>
          </div>
          <div class="h5-hero__stat">
            <span>采收录入</span>
            <b>{{ display.operator }}</b>
          </div>
        </div>
      </div>

      <div class="h5-body">
        <div v-if="recalled" class="notice notice--danger" style="margin-bottom: 13px">
          召回提示：该批次已启动产品召回，请勿继续食用；如已购买，请联系商家或园区办理退换。
        </div>

        <section class="h5-card">
          <h2>产地信息</h2>
          <div class="h5-report">
            <div class="h5-report__row"><span>产地</span><b>{{ display.origin }}</b></div>
            <div class="h5-report__row"><span>采收录入</span><b>{{ display.operator }}</b></div>
            <div class="h5-report__row"><span>定植日期</span><b>{{ display.plantedAt }}</b></div>
            <div class="h5-report__row"><span>采收日期</span><b>{{ display.harvestedAt }}</b></div>
          </div>
        </section>

        <section class="h5-card">
          <h2>批次档案</h2>
          <div class="h5-report">
            <div class="h5-report__row"><span>批次号</span><b>{{ display.batchNo }}</b></div>
            <div class="h5-report__row"><span>作物品种</span><b>{{ display.crop }} · {{ display.variety || '—' }}</b></div>
            <div class="h5-report__row"><span>等级 / 重量</span><b>{{ display.grade }} · {{ display.weightText }}</b></div>
            <div class="h5-report__row"><span>批次状态</span><b>{{ display.status }}</b></div>
          </div>
        </section>

        <section class="h5-card">
          <h2>生长农事记录</h2>
          <div v-if="timeline.length > 0" class="h5-timeline">
            <div v-for="item in timeline" :key="item.id" class="h5-timeline__item">
              <div class="h5-timeline__date">{{ item.date }}</div>
              <div class="h5-timeline__title">{{ item.title }}</div>
              <div class="h5-timeline__desc">{{ item.desc }}</div>
            </div>
          </div>
          <p v-else class="timeline-empty">暂无农事记录</p>
        </section>

        <div class="h5-footer">
          数据由{{ park.name }}提供 · 本页面无需登录
          <div style="margin-top: 6px">
            <RouterLink class="h5-footer__link" to="/trace/h5">继续查询其他批次</RouterLink>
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

.batch-no {
  margin-top: 8px;
  font-size: 11px;
  color: var(--muted);
  font-family: var(--font-num), monospace;
  word-break: break-all;
}

.timeline-empty {
  font-size: 11.5px;
  color: var(--muted);
}

.h5-footer__link {
  color: var(--brand);
  border-bottom: 1px dashed var(--line-strong);
}
</style>
