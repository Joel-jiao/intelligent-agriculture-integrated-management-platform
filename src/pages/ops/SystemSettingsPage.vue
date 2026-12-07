<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import { useToast } from '@/composables/useToast'
import { updateSystemSettings } from '@/api/endpoints'
import { reloadData, systemSettings, useLoadStatus } from '@/api/store'
import { nextScheduledRun } from '@/utils/format'

const toast = useToast()

/** 备份频率取值：与 nextScheduledRun 的分支一一对应，避免「选了没分支 → 落回每日」 */
const FREQUENCIES = ['每日', '每周', '每月', '每 6 小时']

/** 与后端 SystemSettingsController 的校验保持一致 */
const MIN_KEEP = 1
const MAX_KEEP = 365
const MAX_FREQUENCY_LENGTH = 32

const form = reactive({
  backupEnabled: true,
  backupFrequency: '每日',
  backupKeep: 30,
})

const saving = ref(false)

const loadStatus = useLoadStatus(['systemSettings'])

/**
 * 用 store 里的服务端值回填表单。
 *
 * store 容器在 `clearAll()` 后会被清成空对象（默认值丢失），所以每个字段都要兜底，
 * 不能依赖容器初始的 `true / '每日' / 30`。
 */
function applyStore() {
  form.backupEnabled = systemSettings.backupEnabled ?? true
  form.backupFrequency = systemSettings.backupFrequency || '每日'
  const keep = Number(systemSettings.backupKeep)
  form.backupKeep = Number.isFinite(keep) && keep > 0 ? keep : 30
}

/** 路由数据异步到达后只回填一次，避免覆盖用户正在编辑的内容 */
let filled = false
watch(
  loadStatus,
  (status) => {
    if (filled || status !== 'ready') return
    filled = true
    applyStore()
  },
  { immediate: true },
)

/** 按当前频率推算的预计时刻；关闭策略时不推算 */
const nextRun = computed(() =>
  form.backupEnabled ? nextScheduledRun(form.backupFrequency) : '',
)

/** 只接受 1 ~ 365 的整数（`type="number"` 的空值会变成 ''，Number('') 为 0，同样被拦下） */
function parseKeep(raw: number | string): number | null {
  const value = typeof raw === 'number' ? raw : Number(raw)
  if (!Number.isInteger(value) || value < MIN_KEEP || value > MAX_KEEP) return null
  return value
}

async function saveSettings() {
  if (saving.value) return
  const keep = parseKeep(form.backupKeep)
  if (keep === null) {
    toast.error(`保留份数需为 ${MIN_KEEP} ~ ${MAX_KEEP} 之间的整数`)
    return
  }
  const frequency = form.backupFrequency.trim()
  if (!frequency) {
    toast.error('备份频率不能为空')
    return
  }
  if (frequency.length > MAX_FREQUENCY_LENGTH) {
    toast.error(`备份频率最长 ${MAX_FREQUENCY_LENGTH} 个字符`)
    return
  }

  saving.value = true
  try {
    await updateSystemSettings({
      backupEnabled: form.backupEnabled,
      backupFrequency: frequency,
      backupKeep: keep,
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  } finally {
    saving.value = false
  }

  await reloadData(['systemSettings'])
  applyStore()
  toast.success('系统参数已保存')
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="SYSTEM SETTINGS"
      title="系统参数"
      description="登记数据库备份策略：策略开关、备份频率与保留份数"
    >
      <template #actions>
        <button class="btn btn--primary" type="button" :disabled="saving" @click="saveSettings">
          {{ saving ? '保存中…' : '保存参数' }}
        </button>
      </template>
    </PageHeader>

    <div class="grid grid--main">
      <section class="card">
        <div class="card__head">
          <div class="card__title">备份策略</div>
          <span class="tag" :class="form.backupEnabled ? 'tag--ok' : 'tag--outline'">
            策略{{ form.backupEnabled ? '已开启' : '已关闭' }}
          </span>
        </div>
        <div class="card__body">
          <div class="notice notice--warn" style="margin-bottom: 14px">
            <span>
              本页只登记备份策略。平台当前没有定时任务，不会按此配置自动执行备份；实际备份由
              <code>scripts/backup.sh</code> 配合服务器 cron 完成，脚本不读取本配置。
            </span>
          </div>

          <div class="form-grid">
            <label class="field">
              <span class="field__label">备份频率</span>
              <select v-model="form.backupFrequency" class="select">
                <option v-for="item in FREQUENCIES" :key="item" :value="item">{{ item }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field__label">保留份数</span>
              <input
                v-model="form.backupKeep"
                class="input"
                type="number"
                :min="MIN_KEEP"
                :max="MAX_KEEP"
                step="1"
              />
            </label>
          </div>

          <div class="setting-row">
            <div>
              <b>策略开关</b>
              <div class="setting-row__desc">
                关闭后仅保留策略记录，不影响手动执行 <code>scripts/backup.sh</code>
              </div>
            </div>
            <label class="switch">
              <input v-model="form.backupEnabled" type="checkbox" />
              <span class="switch__track" />
              <span>{{ form.backupEnabled ? '已开启' : '已关闭' }}</span>
            </label>
          </div>
        </div>
      </section>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">执行参考</div>
          </div>
          <div class="card__body">
            <div class="kv">
              <div class="kv__item">
                <span>预计下次执行</span>
                <b>{{ nextRun || '策略已关闭，不推算' }}</b>
              </div>
              <div class="kv__item">
                <span>保留份数</span>
                <b>{{ form.backupKeep }} 份</b>
              </div>
            </div>
            <div class="notice" style="margin-top: 14px">
              <span>
                「预计下次执行」按当前频率推算，仅供排期参考，实际执行时刻由服务器 cron 决定。
              </span>
            </div>
            <div class="notice" style="margin-top: 10px">
              <span>
                「保留份数」与 <code>scripts/backup.sh --prune</code> 的「保留天数」不是同一口径，
                清理动作需由运维自行执行。
              </span>
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}

.setting-row b {
  display: block;
  font-size: 12.5px;
  color: var(--text-primary);
}

.setting-row__desc {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--text-secondary);
}

code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
</style>
