<script setup lang="ts">
import { computed, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { loginLogs, reloadData } from '@/api/store'
import type { LoginSessionRow } from '@/api/endpoints'
import { buildCsv, downloadText, nowDateTime, today } from '@/utils/format'

const toast = useToast()
const todayKey = today()

/** 后端是「登录会话」而不是审计日志：只有 accountId/device/client/ip/location/time */
const rows = computed(() => loginLogs)
const keyword = ref('')
const dateFilter = ref('')
const lastRefresh = ref(nowDateTime())

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return rows.value.filter((item) => {
    if (dateFilter.value && !item.time.startsWith(dateFilter.value)) return false
    if (!kw) return true
    return [item.accountId, item.device, item.client, item.ip, item.location].some((field) =>
      (field ?? '').toLowerCase().includes(kw),
    )
  })
})

const todaySessions = computed(() => rows.value.filter((item) => item.time.startsWith(todayKey)))
const currentSessions = computed(() => rows.value.filter((item) => item.current).length)
const uniqueAccounts = computed(() => new Set(todaySessions.value.map((item) => item.accountId)).size)

const detailTarget = ref<LoginSessionRow | null>(null)
const detailOpen = computed({
  get: () => detailTarget.value !== null,
  set: (value: boolean) => {
    if (!value) detailTarget.value = null
  },
})

function openDetail(log: LoginSessionRow) {
  detailTarget.value = log
}

async function refresh() {
  await reloadData(['loginLogs'])
  lastRefresh.value = nowDateTime()
  toast.info('已重新拉取后端登录会话')
}

function exportLogs() {
  const list = filtered.value.map((item) => [
    item.accountId,
    item.device,
    item.client,
    item.ip,
    item.location,
    item.time,
    item.current ? '当前' : '历史',
  ])
  downloadText('登录会话_20261106.csv', buildCsv(['账号ID', '设备', '客户端', 'IP', '位置', '时间', '会话'], list))
  toast.success(`已导出 ${list.length} 条登录会话`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="LOGIN AUDIT" title="登录日志" description="记录各业务端的登录、退出与失败尝试，用于账号安全排查与合规审计">
      <template #actions>
        <button class="btn" type="button" @click="refresh">刷新日志</button>
        <button class="btn btn--primary" type="button" @click="exportLogs">导出 CSV</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="今日会话" :value="todaySessions.length" unit="次" />
      <StatCard label="独立账号" :value="uniqueAccounts" unit="个" />
      <StatCard label="当前在线会话" :value="currentSessions" unit="个" />
      <StatCard label="最近刷新" :value="lastRefresh.slice(11)" accent />
    </div>

    <section class="card">
      <div class="card__body" style="padding-bottom: 0">
        <div class="toolbar">
          <div class="field" style="flex: 1; min-width: 180px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" placeholder="搜索账号ID / 设备 / 客户端 / IP / 位置" />
          </div>
          <div class="field">
            <span class="field__label">日期</span>
            <input v-model="dateFilter" class="input" type="date" style="width: 168px" />
          </div>
          <button class="btn btn--sm" type="button" style="margin-top: 18px" @click="keyword = ''; dateFilter = ''">重置</button>
          <div class="toolbar__spacer" />
          <span class="tag tag--brand" style="margin-top: 18px">{{ filtered.length }} 条记录</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>账号ID</th>
                <th>设备</th>
                <th>客户端</th>
                <th>IP 地址</th>
                <th>位置</th>
                <th>时间</th>
                <th>会话</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="log in filtered" :key="log.id">
                <td class="cell-strong">{{ log.accountId }}</td>
                <td>{{ log.device }}</td>
                <td class="cell-muted">{{ log.client }}</td>
                <td class="num">{{ log.ip }}</td>
                <td>{{ log.location }}</td>
                <td class="num">{{ log.time }}</td>
                <td>
                  <StatusTag :text="log.current ? '当前' : '历史'" :tone="log.current ? 'ok' : 'mute'" dot />
                </td>
                <td><button class="link-action" type="button" @click="openDetail(log)">查看详情</button></td>
              </tr>
              <tr v-if="filtered.length === 0">
                <td colspan="8">
                  <div class="empty"><span class="empty__mark">空</span>没有匹配的登录会话</div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <AppModal v-model="detailOpen" title="登录日志详情" size="lg">
      <div v-if="detailTarget" class="kv kv--3">
        <div class="kv__item"><span>会话编号</span><b>{{ detailTarget.id }}</b></div>
        <div class="kv__item"><span>账号ID</span><b>{{ detailTarget.accountId }}</b></div>
        <div class="kv__item"><span>设备</span><b>{{ detailTarget.device }}</b></div>
        <div class="kv__item"><span>客户端</span><b>{{ detailTarget.client }}</b></div>
        <div class="kv__item"><span>IP 地址</span><b>{{ detailTarget.ip }}</b></div>
        <div class="kv__item"><span>位置</span><b>{{ detailTarget.location }}</b></div>
        <div class="kv__item"><span>时间</span><b>{{ detailTarget.time }}</b></div>
        <div class="kv__item"><span>会话状态</span><b>{{ detailTarget.current ? '当前会话' : '历史会话' }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="detailTarget = null">关闭</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.row--danger td {
  background: var(--danger-soft);
}

.row--danger td:first-child {
  box-shadow: inset 3px 0 0 var(--danger);
}

.row--danger:hover td {
  background: var(--danger-soft);
}
</style>
