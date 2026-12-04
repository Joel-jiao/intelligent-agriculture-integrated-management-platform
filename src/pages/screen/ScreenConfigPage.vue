<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import { useToast } from '@/composables/useToast'
import { updateScreenConfig } from '@/api/endpoints'
import { plots, reloadData, screenConfig } from '@/api/store'

const toast = useToast()
const router = useRouter()

interface Section {
  id: string
  name: string
  icon: string
  enabled: boolean
}

/** 空库兜底板块（与指挥大屏焦点顺序一致） */
const DEFAULT_SECTIONS: Section[] = [
  { id: 'overview', name: '园区概览', icon: '览', enabled: true },
  { id: 'env', name: '环境趋势', icon: '环', enabled: true },
  { id: 'gis', name: 'GIS 地块', icon: '图', enabled: true },
  { id: 'alarm', name: '实时告警', icon: '警', enabled: true },
]

function defaultSections(): Section[] {
  return DEFAULT_SECTIONS.map((item) => ({ ...item }))
}

function normalizeSections(source: unknown): Section[] {
  if (!Array.isArray(source)) return []
  return source
    .filter((item): item is Record<string, unknown> => Boolean(item) && typeof item === 'object')
    .map((item, index) => ({
      id: String(item.id ?? `s${index + 1}`),
      name: String(item.name ?? `板块${index + 1}`),
      icon: String(item.icon ?? '板'),
      enabled: item.enabled !== false,
    }))
}

const sections = ref<Section[]>(defaultSections())
const form = reactive({
  interval: 15,
  theme: '深色主题',
  resolution: '1920 × 1080',
  defaultScope: '全部地块',
})

const enabledCount = computed(() => sections.value.filter((item) => item.enabled).length)

/** 用后端配置回填表单；sections 为空时使用内置默认板块 */
function applyConfig(source: {
  sections?: unknown
  interval?: number
  theme?: string
  resolution?: string
  defaultScope?: string
}) {
  const loaded = normalizeSections(source.sections)
  sections.value = loaded.length > 0 ? loaded : defaultSections()
  form.interval = Number(source.interval) || 15
  form.theme = source.theme || '深色主题'
  form.resolution = source.resolution || '1920 × 1080'
  form.defaultScope = source.defaultScope || '全部地块'
}

/** 路由数据异步到达后再回填（只回填一次，避免覆盖用户编辑） */
let filled = false
function configLoaded(): boolean {
  return Boolean(screenConfig.theme) || Number(screenConfig.interval) > 0 || screenConfig.sections.length > 0
}

watch(
  () => [screenConfig.sections, screenConfig.interval, screenConfig.theme],
  () => {
    if (filled || !configLoaded()) return
    filled = true
    applyConfig(screenConfig)
  },
  { immediate: true },
)

function toggleSection(section: Section) {
  section.enabled = !section.enabled
}

function moveUp(index: number) {
  if (index === 0) return
  const [item] = sections.value.splice(index, 1)
  if (item) sections.value.splice(index - 1, 0, item)
}

function moveDown(index: number) {
  if (index === sections.value.length - 1) return
  const [item] = sections.value.splice(index, 1)
  if (item) sections.value.splice(index + 1, 0, item)
}

/** 恢复为已加载配置；后端仍为空时回退内置默认板块 */
function resetDefaults() {
  if (configLoaded()) {
    applyConfig(screenConfig)
  } else {
    sections.value = defaultSections()
    form.interval = 15
    form.theme = '深色主题'
    form.resolution = '1920 × 1080'
    form.defaultScope = '全部地块'
  }
  toast.success('已恢复默认配置')
}

/** 保存到后端单例表（空表时后端 upsert）；成功后重拉，刷新仍保留 */
async function saveConfig() {
  const interval = Math.min(Math.max(Number(form.interval) || 15, 5), 120)
  try {
    await updateScreenConfig({
      sections: sections.value.map(({ id, name, icon, enabled }) => ({ id, name, icon, enabled })),
      interval,
      theme: form.theme,
      resolution: form.resolution,
      defaultScope: form.defaultScope,
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  form.interval = interval
  await reloadData(['screenConfig'])
  toast.success('大屏配置已保存，指挥中心大屏下次刷新时生效')
}

function preview() {
  router.push('/screen')
}
</script>

<template>
  <div>
    <PageHeader eyebrow="SCREEN CONFIG" title="大屏展示配置" description="配置大屏板块启停、轮播时间与顺序、默认展示范围，保存后指挥中心大屏即时生效">
      <template #actions>
        <button class="btn" type="button" @click="resetDefaults">恢复默认</button>
        <button class="btn" type="button" @click="preview">打开大屏</button>
        <button class="btn btn--primary" type="button" @click="saveConfig">保存配置</button>
      </template>
    </PageHeader>

    <div class="config-grid">
      <section class="card">
        <div class="card__head">
          <div class="card__title">板块开关与播放顺序</div>
          <span class="tag tag--brand">{{ enabledCount }} / {{ sections.length }} 已启用</span>
        </div>
        <div class="card__body">
          <div class="notice notice--brand" style="margin-bottom: 12px">
            <span>已启用的板块将按下方顺序在指挥大屏中轮播展示。</span>
          </div>
          <div class="section-list">
            <div v-for="(section, index) in sections" :key="section.id" class="section-row" :class="{ 'is-disabled': !section.enabled }">
              <span class="section-row__icon">{{ section.icon }}</span>
              <div class="section-row__main">
                <b>{{ section.name }}</b>
                <span class="cell-muted">{{ index + 1 }} 号位</span>
              </div>
              <button class="section-row__arrow" type="button" :disabled="index === 0" @click="moveUp(index)">↑</button>
              <button class="section-row__arrow" type="button" :disabled="index === sections.length - 1" @click="moveDown(index)">↓</button>
              <button class="switch" :class="{ 'is-on': section.enabled }" type="button" @click="toggleSection(section)">
                <span class="switch__thumb" />
              </button>
            </div>
          </div>
        </div>
      </section>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">轮播与主题</div>
          </div>
          <div class="card__body">
            <div class="form-grid">
              <label class="field">
                <span class="field__label">轮播间隔（秒）</span>
                <input v-model.number="form.interval" class="input" type="number" min="5" max="120" />
              </label>
              <label class="field">
                <span class="field__label">大屏主题</span>
                <select v-model="form.theme" class="select">
                  <option>深色主题</option>
                  <option>浅色主题</option>
                  <option>科技蓝主题</option>
                </select>
              </label>
              <label class="field">
                <span class="field__label">分辨率适配</span>
                <select v-model="form.resolution" class="select">
                  <option>1920 × 1080</option>
                  <option>2560 × 1440</option>
                  <option>3840 × 2160</option>
                </select>
              </label>
              <label class="field">
                <span class="field__label">默认展示范围</span>
                <select v-model="form.defaultScope" class="select">
                  <option>全部地块</option>
                  <option v-for="plot in plots" :key="plot.id" :value="plot.name">{{ plot.name }}</option>
                </select>
              </label>
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.config-grid {
  display: grid;
  grid-template-columns: 1.1fr 1fr;
  gap: 16px;
  align-items: start;
}

.section-list {
  display: grid;
  gap: 8px;
}

.section-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--bg-card-solid);
  transition: 0.18s;
}

.section-row.is-disabled {
  opacity: 0.55;
}

.section-row__icon {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 14px;
  font-weight: 700;
}

.section-row__main {
  flex: 1;
  min-width: 0;
}

.section-row__main b {
  display: block;
  font-size: 12.5px;
  color: var(--ink);
}

.section-row__main .cell-muted {
  font-size: 10.5px;
}

.section-row__arrow {
  width: 24px;
  height: 24px;
  border: 1px solid var(--line);
  border-radius: 6px;
  background: var(--bg-card-solid);
  color: var(--muted);
  cursor: pointer;
}

.section-row__arrow:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.switch {
  position: relative;
  width: 40px;
  height: 22px;
  border: 0;
  border-radius: 999px;
  background: var(--line-strong);
  cursor: pointer;
  transition: 0.2s;
}

.switch.is-on {
  background: var(--brand);
}

.switch__thumb {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--bg-card-solid);
  transition: 0.2s;
}

.switch.is-on .switch__thumb {
  transform: translateX(18px);
}

.screen-preview {
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--bg-subtle);
  padding: 12px;
  color: var(--ink);
}

.screen-preview__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--line);
  font-size: 11px;
  color: var(--muted);
}

.screen-preview__clock {
  font-family: var(--font-num), monospace;
  color: var(--brand);
}

.screen-preview__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  padding: 12px 0;
}

.screen-preview__cell {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 12px 6px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--bg-card-solid);
}

.screen-preview__cell em {
  font-style: normal;
  font-size: 10px;
  color: var(--muted);
}

.screen-preview__foot {
  padding-top: 10px;
  border-top: 1px solid var(--line);
  text-align: center;
  font-size: 10px;
  color: var(--muted);
}

@media (max-width: 900px) {
  .config-grid {
    grid-template-columns: 1fr;
  }
}
</style>
