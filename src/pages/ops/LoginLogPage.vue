<script setup lang="ts">
import { computed, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { loginAuditLogs, reloadData } from '@/api/store'
import type { LoginAuditRow } from '@/api/endpoints'
import { buildCsv, downloadText, today } from '@/utils/format'

const toast = useToast()
const todayKey = today()

/** 后端是登录审计（auditLogs.logType=login）：只有 姓名/账号ID/门户/动作/IP/结果/时间 */
const rows = computed(() => loginAuditLogs)
const keyword = ref('')
const dateFilter = ref('')
const resultFilter = ref('')
const moduleFilter = ref('')

const moduleOptions = computed(() =>
  Array.from(new Set(rows.value.map((item) => item.module).filter(Boolean))),
)

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return rows.value.filter((item) => {
    if (dateFilter.value && !item.time.startsWith(dateFilter.value)) return false
    if (resultFilter.value && item.result !== resultFilter.value) return false
    if (moduleFilter.value && item.module !== moduleFilter.value) return false
    if (!kw) return true
    return [item.accountId, item.name, item.action, item.module, item.ip].some((field) =>
      (field ?? '').toLowerCase().includes(kw),
    )
  })
})

// 「今日登录」口径只统计登录动作；退出登录计入总记录，不抬高登录数
const todayLogs = computed(() =>
  rows.value.filter((item) => item.time.startsWith(todayKey) && item.action !== '退出登录'),
)
const todaySuccess = computed(() => todayLogs.value.filter((item) => item.result === '成功').length)
const todayFail = computed(() => todayLogs.value.filter((item) => item.result === '失败').length)

const detailTarget = ref<LoginAuditRow | null>(null)
const detailOpen = computed({
  get: () => detailTarget.value !== null,
  set: (value: boolean) => {
    if (!value) detailTarget.value = null
  },
})

function openDetail(log: LoginAuditRow) {
  detailTarget.value = log
}

function resetFilters() {
  keyword.value = ''
  dateFilter.value = ''
  resultFilter.value = ''
  moduleFilter.value = ''
}

async function refresh() {
  await reloadData(['loginAuditLogs'])
  toast.info('已重新拉取后端登录审计')
}

function exportLogs() {
  const list = filtered.value.map((item) => [
    item.time,
    item.name,
    item.accountId,
    item.module,
    item.action,
    item.ip,
    item.result,
  ])
  downloadText(
    `登录日志_${todayKey}.csv`,
    buildCsv(['时间', '姓名', '账号ID', '门户', '动作', 'IP', '结果'], list),
  )
  toast.success(`已导出 ${list.length} 条登录记录`)
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="LOGIN AUDIT"
      title="登录日志"
      description="记录各业务端的登录成功、失败尝试（含账号不存在的尝试）与退出登录，用于账号安全排查与合规审计"
    >
      <template #actions>
        <button class="btn" type="button" @click="refresh">刷新日志</button>
        <button class="btn btn--primary" type="button" @click="exportLogs">导出 CSV</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="今日登录" :value="todayLogs.length" unit="次" />
      <StatCard label="今日成功" :value="todaySuccess" unit="次" />
      <StatCard label="今日失败" :value="todayFail" unit="次" />
      <StatCard label="记录总数" :value="rows.length" unit="条" note="当前登录审计累计记录" accent />
    </div>

    <section class="card">
      <div class="card__body" style="padding-bottom: 0">
        <div class="toolbar">
          <div class="field" style="flex: 1; min-width: 180px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" placeholder="搜索姓名 / 账号ID / 动作 / 门户 / IP" />
          </div>
          <div class="field">
            <span class="field__label">结果</span>
            <select v-model="resultFilter" class="select" style="width: 120px">
              <option value="">全部</option>
              <option value="成功">成功</option>
              <option value="失败">失败</option>
            </select>
          </div>
          <div class="field">
            <span class="field__label">门户</span>
            <select v-model="moduleFilter" class="select" style="width: 132px">
              <option value="">全部</option>
              <option v-for="item in moduleOptions" :key="item" :value="item">{{ item }}</option>
            </select>
          </div>
          <div class="field">
            <span class="field__label">日期</span>
            <input v-model="dateFilter" class="input" type="date" style="width: 168px" />
          </div>
          <button class="btn btn--sm" type="button" style="margin-top: 18px" @click="resetFilters">
            重置
          </button>
          <div class="toolbar__spacer" />
          <span class="tag tag--brand" style="margin-top: 18px">{{ filtered.length }} 条记录</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>时间</th>
                <th>姓名</th>
                <th>账号ID</th>
                <th>门户</th>
                <th>动作</th>
                <th>IP 地址</th>
                <th>结果</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="log in filtered" :key="log.id">
                <td class="num">{{ log.time }}</td>
                <td class="cell-strong">{{ log.name }}</td>
                <td class="cell-muted">{{ log.accountId || '—' }}</td>
                <td>{{ log.module }}</td>
                <td class="cell-muted">{{ log.action }}</td>
                <td class="num">{{ log.ip }}</td>
                <td>
                  <StatusTag :text="log.result" :tone="log.result === '成功' ? 'ok' : 'danger'" dot />
                </td>
                <td><button class="link-action" type="button" @click="openDetail(log)">查看详情</button></td>
              </tr>
              <tr v-if="filtered.length === 0">
                <td colspan="8">
                  <div class="empty"><span class="empty__mark">空</span>没有匹配的登录记录</div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <AppModal v-model="detailOpen" title="登录日志详情" size="lg">
      <div v-if="detailTarget" class="kv kv--3">
        <div class="kv__item"><span>记录编号</span><b>{{ detailTarget.id }}</b></div>
        <div class="kv__item"><span>时间</span><b>{{ detailTarget.time }}</b></div>
        <div class="kv__item"><span>结果</span><b>{{ detailTarget.result }}</b></div>
        <div class="kv__item"><span>姓名</span><b>{{ detailTarget.name }}</b></div>
        <div class="kv__item"><span>账号ID</span><b>{{ detailTarget.accountId || '—' }}</b></div>
        <div class="kv__item"><span>门户</span><b>{{ detailTarget.module }}</b></div>
        <div class="kv__item"><span>动作</span><b>{{ detailTarget.action }}</b></div>
        <div class="kv__item"><span>IP 地址</span><b>{{ detailTarget.ip }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="detailTarget = null">关闭</button>
      </template>
    </AppModal>
  </div>
</template>
