<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { deleteResource, requestBackup, updateSystemSettings } from '@/api/endpoints'
import { backups, reloadData, sysInfo, systemSettings } from '@/api/store'
import type { BackupRecord } from '@/data/types'
import { buildCsv, downloadText, nextScheduledRun, today } from '@/utils/format'

const toast = useToast()

const backingUp = ref(false)

/**
 * 列表直接派生自 store，按时间倒序。
 *
 * 之前是 `backups.map(...)` 的一次性快照 + 本地 unshift/filter：
 * `reloadData(['backups'])` 之后页面看到的仍是旧数组，「待执行 → 成功」的状态变化永远刷不出来。
 */
const records = computed<BackupRecord[]>(() =>
  [...backups].sort((a, b) => b.createdAt.localeCompare(a.createdAt)),
)

const lastBackup = computed(() => records.value[0]?.createdAt ?? '—')
const lastSize = computed(() => records.value[0]?.size ?? '—')

/** 数据库体积由后端 `/system/info` 实时计算（dbSize，MB）；未采集时如实显示 — */
const dbSize = computed(() => (typeof sysInfo.dbSize === 'number' ? `${sysInfo.dbSize} MB` : '—'))

/** 把 "429 MB" / "1.2 GB" 之类的文本解析成 MB；无法解析返回 null */
function sizeToMb(size: string): number | null {
  const matched = /([\d.]+)\s*(GB|MB|KB|B)/i.exec(size ?? '')
  if (!matched) return null
  const value = Number(matched[1] ?? '')
  if (!Number.isFinite(value)) return null
  const unit = (matched[2] ?? '').toUpperCase()
  if (unit === 'GB') return value * 1024
  if (unit === 'MB') return value
  if (unit === 'KB') return value / 1024
  return value / 1024 / 1024
}

const totalSize = computed(() => {
  let sum = 0
  let parsed = false
  for (const item of records.value) {
    const mb = sizeToMb(item.size)
    if (mb === null) continue
    parsed = true
    sum += mb
  }
  if (!parsed) return '—'
  return `${sum >= 100 ? sum.toFixed(0) : sum.toFixed(1)} MB`
})

/**
 * 发起手动备份。
 *
 * 真正执行 mysqldump 的是运维脚本（scripts/backup.sh），前端无法直接跑命令。
 * 此前的做法是「2 秒假进度条 → 写一条 status=成功、size=429 MB 的记录」，
 * 页面上看起来备份完了，磁盘上什么都没有 —— 这比没有按钮更危险。
 * 现在只登记一条「待执行」任务，执行结果由脚本回写，页面如实展示状态。
 */
async function startBackup() {
  if (backingUp.value) return
  backingUp.value = true
  try {
    await requestBackup('手动')
    // 等后端落库完成后重新拉取，列表状态与库保持一致（不再本地 unshift 造一条）
    await reloadData(['backups'])
    toast.success('备份任务已登记为「待执行」，由服务器 cron 调用 scripts/backup.sh 执行')
  } catch (error) {
    toast.error(`备份任务登记失败：${(error as Error).message}`)
  } finally {
    backingUp.value = false
  }
}

const restoreTarget = ref<BackupRecord | null>(null)
const restoreOpen = computed({
  get: () => restoreTarget.value !== null,
  set: (value: boolean) => {
    if (!value) restoreTarget.value = null
  },
})

function openRestore(record: BackupRecord) {
  restoreTarget.value = record
}

const deleteTarget = ref<BackupRecord | null>(null)
const deleteOpen = computed({
  get: () => deleteTarget.value !== null,
  set: (value: boolean) => {
    if (!value) deleteTarget.value = null
  },
})

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target) return
  try {
    await deleteResource('/system/backups', target.id)
    await reloadData(['backups'])
  } catch (error) {
    toast.error(`删除失败：${(error as Error).message}`)
    return
  }
  deleteTarget.value = null
  toast.success(`备份文件 ${target.name} 已删除`)
}

function downloadRecord(record: BackupRecord) {
  // 真实备份文件在服务器 backups/ 目录（scripts/backup.sh 产出），前端只能下载记录元数据
  downloadText(
    `${record.name}.meta.txt`,
    [
      `备份记录：${record.name}`,
      `生成时间：${record.createdAt}`,
      `记录大小：${record.size}`,
      `类型：${record.type}`,
      `状态：${record.status}`,
      '',
      '说明：此文件为备份记录的元数据。真实备份由服务器 scripts/backup.sh 生成，',
      '存放于部署目录的 backups/ 下，请通过运维通道取回。',
    ].join('\n'),
  )
  toast.success(`备份文件 ${record.name} 已开始下载`)
}

const autoForm = reactive({
  frequency: systemSettings.backupFrequency,
  keep: systemSettings.backupKeep,
  enabled: systemSettings.backupEnabled,
})

// store 是按需加载的，进入页面后数据才到，这里跟着同步一次
watch(
  () => [systemSettings.backupEnabled, systemSettings.backupFrequency, systemSettings.backupKeep] as const,
  ([enabled, frequency, keep]) => {
    autoForm.enabled = enabled
    autoForm.frequency = frequency
    autoForm.keep = keep
  },
  { immediate: true },
)

/**
 * 保存自动备份策略。
 *
 * 之前只弹 toast，刷新即丢。现在写 `systemSettings` 单例表；
 * 真正执行仍是 `scripts/backup.sh`（平台负责配置，脚本负责跑）。
 */
async function saveAuto() {
  if (autoForm.keep < 3 || autoForm.keep > 365) {
    toast.error('保留份数需在 3 到 365 之间')
    return
  }
  try {
    await updateSystemSettings({
      backupEnabled: autoForm.enabled,
      backupFrequency: autoForm.frequency,
      backupKeep: autoForm.keep,
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  toast.success(`自动备份设置已保存：${autoForm.frequency}执行，保留 ${autoForm.keep} 份`)
}

/** 下次执行时刻按「备份频率」推算，不再固定成次日 02:00 */
const nextRun = computed(() => (autoForm.enabled ? nextScheduledRun(autoForm.frequency) : '未排期'))

function exportBackups() {
  const list = records.value.map((item) => [item.name, item.size, item.type, item.createdAt, item.status])
  downloadText(`数据库备份记录_${today().replace(/-/g, '')}.csv`, buildCsv(['文件名', '大小', '类型', '时间', '状态'], list))
  toast.success(`已导出 ${list.length} 条备份记录`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="BACKUP & RESTORE" title="数据库备份恢复" description="管理业务数据库全量备份、恢复演练与保留策略，保障数据可回溯">
      <template #actions>
        <button class="btn" type="button" @click="exportBackups">导出记录</button>
        <button class="btn btn--primary" type="button" :disabled="backingUp" @click="startBackup">
          {{ backingUp ? '登记中…' : '立即备份' }}
        </button>
      </template>
    </PageHeader>

    <div class="grid grid--main">
      <div class="stack">
        <section class="card card--tint">
          <div class="card__head">
            <div class="card__title">数据库状态 <span class="card__sub">{{ sysInfo.db }}</span></div>
            <StatusTag :text="sysInfo.db ? '已连接' : '未知'" :tone="sysInfo.db ? 'ok' : 'mute'" dot />
          </div>
          <div class="card__body">
            <div class="kv kv--3">
              <div class="kv__item"><span>数据库版本</span><b>{{ sysInfo.db || '—' }}</b></div>
              <div class="kv__item"><span>数据大小</span><b>{{ dbSize }}</b></div>
              <div class="kv__item"><span>上次备份</span><b>{{ lastBackup }}</b></div>
              <div class="kv__item"><span>最新备份文件</span><b>{{ lastSize }}</b></div>
              <div class="kv__item">
                <span>保留策略</span>
                <b>保留 {{ autoForm.keep }} 份 · {{ autoForm.frequency }}全量{{ autoForm.enabled ? '' : '（已停用）' }}</b>
              </div>
              <div class="kv__item"><span>备份总量</span><b>{{ records.length }} 份</b></div>
              <div class="kv__item"><span>累计备份体积</span><b>{{ totalSize }}</b></div>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">备份记录 <span class="card__sub">共 {{ records.length }} 份</span></div>
            <span class="tag tag--brand">本地备份目录 · 脚本产出</span>
          </div>
          <div class="card__body" style="padding-bottom: 8px">
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>文件名</th>
                    <th>大小</th>
                    <th>类型</th>
                    <th>时间</th>
                    <th>状态</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="record in records" :key="record.id">
                    <td class="cell-strong">{{ record.name }}</td>
                    <td class="num">{{ record.size }}</td>
                    <td><span class="tag" :class="record.type === '手动' ? 'tag--warn' : 'tag--info'">{{ record.type }}</span></td>
                    <td class="num">{{ record.createdAt }}</td>
                    <td><StatusTag :text="record.status" :tone="record.status === '成功' ? 'ok' : record.status === '进行中' ? 'warn' : 'danger'" dot /></td>
                    <td>
                      <div class="table-actions">
                        <button class="link-action" type="button" @click="openRestore(record)">查看恢复指引</button>
                        <button class="link-action" type="button" @click="downloadRecord(record)">下载</button>
                        <button class="link-action link-action--danger" type="button" @click="deleteTarget = record">删除</button>
                      </div>
                    </td>
                  </tr>
                  <tr v-if="records.length === 0">
                    <td colspan="6">
                      <div class="empty"><span class="empty__mark">空</span>暂无备份记录，建议立即执行一次全量备份</div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>
      </div>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">自动备份设置</div>
            <span class="tag" :class="autoForm.enabled ? 'tag--ok' : ''">{{ autoForm.enabled ? '已启用' : '已停用' }}</span>
          </div>
          <div class="card__body">
            <div class="form-grid">
              <label class="field">
                <span class="field__label">备份频率</span>
                <select v-model="autoForm.frequency" class="select">
                  <option value="每 6 小时">每 6 小时</option>
                  <option value="每日">每日</option>
                  <option value="每周">每周</option>
                  <option value="每月">每月</option>
                </select>
              </label>
              <label class="field">
                <span class="field__label">保留份数</span>
                <input v-model.number="autoForm.keep" class="input" type="number" min="3" max="365" />
              </label>
            </div>
            <label class="switch" style="margin-top: 14px">
              <input v-model="autoForm.enabled" type="checkbox" />
              <span class="switch__track" />
              <span>启用定时自动备份</span>
            </label>
            <div class="notice notice--brand" style="margin-top: 14px">
              <span>预计下次执行：{{ nextRun }}（按页面频率推算，实际由服务器 cron 决定），执行结果通过运维告警通道通知。</span>
            </div>
            <div class="form-foot">
              <button class="btn btn--primary" type="button" @click="saveAuto">保存设置</button>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">恢复须知</div>
          </div>
          <div class="card__body">
            <div class="timeline">
              <div class="timeline__item">
                <div class="timeline__title">确认目标备份</div>
                <div class="timeline__desc">在备份记录里选定文件，先执行 <code>gzip -t</code> 校验完整性</div>
              </div>
              <div class="timeline__item">
                <div class="timeline__title">维护窗口内执行</div>
                <div class="timeline__desc">由运维停应用后导入，窗口时长按库体积评估，期间业务不可用</div>
              </div>
              <div class="timeline__item">
                <div class="timeline__title">核对并恢复服务</div>
                <div class="timeline__desc">抽查行数与最近更新时间，确认无误后再启动应用</div>
              </div>
            </div>
          </div>
        </section>
      </div>
    </div>

    <AppModal v-model="restoreOpen" title="恢复数据库备份">
      <div class="notice notice--danger">
        <span>恢复会覆盖当前数据库全部数据并中断业务，平台不提供一键恢复：请由运维在维护窗口按下列步骤执行。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>备份文件</span><b>{{ restoreTarget?.name }}</b></div>
        <div class="kv__item"><span>文件大小</span><b>{{ restoreTarget?.size }}</b></div>
        <div class="kv__item"><span>备份时间</span><b>{{ restoreTarget?.createdAt }}</b></div>
        <div class="kv__item"><span>备份类型</span><b>{{ restoreTarget?.type }}备份</b></div>
      </div>
      <ol class="restore-steps">
        <li>停止应用：<code>docker compose stop app</code></li>
        <li>校验备份完整性：<code>gzip -t {{ restoreTarget?.name }}</code></li>
        <li>
          导入数据库：
          <code>zcat {{ restoreTarget?.name }} | mysql --default-character-set=utf8mb4 -u root -p agri_platform</code>
        </li>
        <li>抽查关键表行数与最近更新时间，确认无误后 <code>docker compose start app</code></li>
      </ol>
      <template #footer>
        <button class="btn btn--primary" type="button" @click="restoreTarget = null">我已了解</button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除备份文件">
      <div class="notice notice--danger">
        <span>删除后该备份文件不可找回，请确认保留策略允许清理此时间点的数据。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>文件名</span><b>{{ deleteTarget?.name }}</b></div>
        <div class="kv__item"><span>大小</span><b>{{ deleteTarget?.size }}</b></div>
        <div class="kv__item"><span>备份类型</span><b>{{ deleteTarget?.type }}</b></div>
        <div class="kv__item"><span>备份时间</span><b>{{ deleteTarget?.createdAt }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.restore-steps {
  margin: 12px 0 0;
  padding-left: 20px;
  font-size: 12px;
  line-height: 2;
  color: var(--ink-2);
}

.restore-steps code {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--brand-softer);
  font-family: var(--font-num), monospace;
  font-size: 11.5px;
  color: var(--brand-dark);
}

.link-action--danger {
  color: var(--danger);
}
</style>
