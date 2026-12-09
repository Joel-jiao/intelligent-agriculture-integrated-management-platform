<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { callApi } from '@/api/client'
import { messageMessagesList, messageMessagesUpdate } from '@/api/generated'
import type { Message, PageResultMessage } from '@/api/generated'
import { today } from '@/utils/format'

const toast = useToast()
const todayKey = today()

const rows = ref<Message[]>([])
const loading = ref(false)
const keyword = ref('')
const categoryFilter = ref('全部')
const detail = ref<Message | null>(null)

const detailOpen = computed({
  get: () => detail.value !== null,
  set: (value: boolean) => {
    if (!value) detail.value = null
  },
})

/** 历史行没有 category，按「告警」展示（B4 语义） */
function categoryOf(item: Message): string {
  return item.category ?? '告警'
}

function levelTone(level?: string): 'danger' | 'warn' | 'info' {
  if (level === '紧急') return 'danger'
  if (level === '重要') return 'warn'
  return 'info'
}

const unreadCount = computed(() => rows.value.filter((item) => !item.read).length)
const alarmCount = computed(() => rows.value.filter((item) => categoryOf(item) === '告警').length)
const todayCount = computed(() => rows.value.filter((item) => (item.time ?? '').startsWith(todayKey)).length)

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return rows.value.filter((item) => {
    if (categoryFilter.value !== '全部' && categoryOf(item) !== categoryFilter.value) return false
    if (!kw) return true
    return [item.title, item.body, item.fromAccount, categoryOf(item)].some((field) =>
      (field ?? '').toLowerCase().includes(kw),
    )
  })
})

/** 每次按当前账号拉全量（后端已按收件人过滤），分页循环避免 size 上限截断 */
async function loadMessages() {
  loading.value = true
  try {
    const collected: Message[] = []
    let current = 1
    let pages = 1
    do {
      const result = await callApi<PageResultMessage>(
        messageMessagesList({ query: { page: current, size: 100 } }),
        '/message/messages',
      )
      collected.push(...(result.records ?? []))
      pages = result.pages ?? 1
      current += 1
    } while (current <= pages)
    rows.value = collected
  } catch (error) {
    toast.error(error instanceof Error ? error.message : '消息加载失败')
  } finally {
    loading.value = false
  }
}

async function markRead(item: Message) {
  if (item.read) return
  try {
    await callApi<Message>(
      messageMessagesUpdate({
        path: { id: Number(item.id) },
        body: { read: true, version: item.version },
      }),
      `/message/messages/${item.id}`,
    )
    item.read = true
  } catch (error) {
    toast.warn(`已读状态未能保存：${(error as Error).message}`)
  }
}

async function openDetail(item: Message) {
  detail.value = item
  await markRead(item)
}

async function markAllRead() {
  const unread = rows.value.filter((item) => !item.read)
  if (unread.length === 0) {
    toast.info('当前没有未读消息')
    return
  }
  await Promise.all(unread.map((item) => markRead(item)))
  const done = unread.filter((item) => item.read).length
  const failed = unread.length - done
  if (failed === 0) {
    toast.success(`已将 ${done} 条消息标记为已读`)
  } else {
    toast.warn(`已标记 ${done} 条，${failed} 条失败，请重试`)
  }
}

onMounted(loadMessages)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="MESSAGES"
      title="消息中心"
      description="仅展示发给当前账号的站内消息（催办 / 召回 / 异地登录提醒）；全局告警消息在农户端消息页查看"
    >
      <template #actions>
        <button class="btn" type="button" :disabled="loading" @click="loadMessages">
          {{ loading ? '加载中…' : '刷新消息' }}
        </button>
        <button class="btn btn--primary" type="button" @click="markAllRead">全部标为已读</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="消息总数" :value="rows.length" unit="条" />
      <StatCard label="未读" :value="unreadCount" unit="条" accent />
      <StatCard label="告警类" :value="alarmCount" unit="条" note="全局告警消息仅农户端可见" />
      <StatCard label="今日" :value="todayCount" unit="条" />
    </div>

    <section class="card">
      <div class="card__body" style="padding-bottom: 0">
        <div class="toolbar">
          <div class="field" style="flex: 1; min-width: 180px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" placeholder="搜索标题 / 正文 / 来源" />
          </div>
          <div class="field">
            <span class="field__label">分类</span>
            <select v-model="categoryFilter" class="select" style="width: 132px">
              <option value="全部">全部</option>
              <option value="告警">告警</option>
              <option value="工单">工单</option>
              <option value="召回">召回</option>
              <option value="安全">安全</option>
              <option value="系统">系统</option>
            </select>
          </div>
          <div class="toolbar__spacer" />
          <span class="tag tag--brand" style="margin-top: 18px">{{ filtered.length }} 条记录</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>时间</th>
                <th>分类</th>
                <th>级别</th>
                <th>标题</th>
                <th>来源</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in filtered" :key="item.id">
                <td class="num">{{ item.time }}</td>
                <td><span class="tag">{{ categoryOf(item) }}</span></td>
                <td><StatusTag :text="item.level ?? '一般'" :tone="levelTone(item.level)" dot /></td>
                <td class="cell-strong">{{ item.title }}</td>
                <td class="cell-muted">{{ item.fromAccount ?? '系统' }}</td>
                <td>
                  <StatusTag :text="item.read ? '已读' : '未读'" :tone="item.read ? 'info' : 'warn'" dot />
                </td>
                <td>
                  <div class="table-actions">
                    <button class="link-action" type="button" @click="openDetail(item)">查看详情</button>
                    <button v-if="!item.read" class="link-action" type="button" @click="markRead(item)">
                      标为已读
                    </button>
                  </div>
                </td>
              </tr>
              <tr v-if="filtered.length === 0">
                <td colspan="7">
                  <div class="empty">
                    <span class="empty__mark">空</span>
                    {{ loading ? '正在加载消息…' : '没有匹配的消息' }}
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <AppModal v-model="detailOpen" title="消息详情" size="lg">
      <div v-if="detail" class="kv kv--3">
        <div class="kv__item"><span>时间</span><b>{{ detail.time }}</b></div>
        <div class="kv__item"><span>分类</span><b>{{ categoryOf(detail) }}</b></div>
        <div class="kv__item"><span>级别</span><b>{{ detail.level ?? '一般' }}</b></div>
        <div class="kv__item"><span>来源</span><b>{{ detail.fromAccount ?? '系统' }}</b></div>
        <div class="kv__item"><span>收件账号</span><b>{{ detail.toAccount ?? '全局' }}</b></div>
        <div class="kv__item"><span>状态</span><b>{{ detail.read ? '已读' : '未读' }}</b></div>
      </div>
      <div v-if="detail" style="margin-top: 14px">
        <div class="cell-strong" style="margin-bottom: 6px">{{ detail.title }}</div>
        <p class="cell-muted" style="line-height: 1.8">{{ detail.body }}</p>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="detail = null">关闭</button>
      </template>
    </AppModal>
  </div>
</template>
