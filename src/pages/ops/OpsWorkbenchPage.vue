<script setup lang="ts">
import { computed } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { operationLogs, reloadData, serviceHealth, sysInfo } from '@/api/store'
import { buildCsv, dateTimeOffset, downloadText, formatNumber } from '@/utils/format'

const toast = useToast()

interface ServiceItem {
  name: string
  desc: string
  port: number
  version: string
  uptime: string
  latency: number
  status: '运行中' | '告警'
}

const services = computed(() => serviceHealth as ServiceItem[])

const healthStats = computed(() => [
  { label: 'CPU 使用率', value: sysInfo.cpu, danger: sysInfo.cpu >= 80 },
  { label: '内存使用率', value: sysInfo.memory, danger: sysInfo.memory >= 80 },
  { label: '磁盘使用率', value: sysInfo.disk, danger: sysInfo.disk >= 80 },
])

const recentLogs = computed(() => operationLogs.slice(0, 5))

async function refresh() {
  await reloadData(['sysInfo', 'serviceHealth', 'operationLogs'])
  toast.info('已重新拉取系统健康与服务数据')
}

function exportServices() {
  const rows = services.value.map((item) => [item.name, item.desc, item.port, item.version, item.status, item.uptime, `${item.latency}ms`])
  downloadText('运维服务巡检表_20261106.csv', buildCsv(['服务名称', '说明', '端口', '版本', '状态', '运行时长', '延迟'], rows))
  toast.success('服务巡检表已导出为 CSV 文件')
}
</script>

<template>
  <div>
    <PageHeader eyebrow="OPS WORKBENCH" title="运维工作台" description="系统健康、服务运行与操作审计一屏总览">
      <template #actions>
        <button class="btn" type="button" @click="refresh">刷新指标</button>
        <RouterLink class="btn" to="/ops/backup">备份恢复</RouterLink>
        <button class="btn btn--primary" type="button" @click="exportServices">导出巡检表</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="在线用户" :value="sysInfo.onlineUsers" unit="人" />
      <StatCard label="MQTT 消息累计" :value="formatNumber(sysInfo.mqttMessages)" unit="条" />
      <StatCard label="接口调用累计" :value="formatNumber(sysInfo.apiCalls)" unit="次" accent />
    </div>

    <div class="grid grid--main">
      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">系统健康统计 <span class="card__sub">{{ sysInfo.env }} · {{ sysInfo.uptime }}</span></div>
            <span class="tag tag--ok">运行平稳</span>
          </div>
          <div class="card__body health">
            <div v-for="item in healthStats" :key="item.label" class="health__row">
              <span class="health__label">{{ item.label }}</span>
              <div class="progress">
                <div class="progress__bar" :class="{ 'progress__bar--warn': item.danger }" :style="{ width: `${item.value}%` }" />
              </div>
              <b>{{ item.value }}%</b>
            </div>
            <div class="kv kv--3" style="margin-top: 4px">
              <div class="kv__item"><span>部署环境</span><b>{{ sysInfo.env }}</b></div>
              <div class="kv__item"><span>运行时长</span><b>{{ sysInfo.uptime }}</b></div>
              <div class="kv__item"><span>核心服务</span><b>{{ services.length }} 个</b></div>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">服务运行状态 <span class="card__sub">共 {{ services.length }} 个核心服务</span></div>
            <RouterLink class="link-action" to="/ops/logs/operation">查看操作审计</RouterLink>
          </div>
          <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
            <table class="data-table">
              <thead>
                <tr>
                  <th>服务</th>
                  <th>说明</th>
                  <th>端口</th>
                  <th>版本</th>
                  <th>运行时长</th>
                  <th>延迟</th>
                  <th>状态</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="service in services" :key="service.name">
                  <td class="cell-strong">{{ service.name }}</td>
                  <td class="cell-muted">{{ service.desc }}</td>
                  <td class="num">{{ service.port }}</td>
                  <td>{{ service.version }}</td>
                  <td>{{ service.uptime }}</td>
                  <td class="num">{{ service.latency }} ms</td>
                  <td>
                    <StatusTag :text="service.status" :tone="service.status === '运行中' ? 'ok' : 'warn'" dot />
                  </td>
                </tr>
                <tr v-if="services.length === 0">
                  <td colspan="7"><div class="empty">暂无服务运行数据</div></td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">最近操作日志</div>
            <RouterLink class="link-action" to="/ops/logs/operation">全部日志</RouterLink>
          </div>
          <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
            <table class="data-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>操作人</th>
                  <th>动作</th>
                  <th>模块</th>
                  <th>结果</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="log in recentLogs" :key="log.id">
                  <td class="num">{{ log.time }}</td>
                  <td>{{ log.name }}<span class="cell-muted"> · {{ log.account }}</span></td>
                  <td>{{ log.action }}</td>
                  <td><span class="tag">{{ log.module }}</span></td>
                  <td><StatusTag :text="log.result" :tone="log.result === '成功' ? 'ok' : 'danger'" dot /></td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </div>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">快捷入口</div>
          </div>
          <div class="card__body entry-grid">
            <RouterLink v-for="entry in [
              { to: '/ops/users', name: '用户管理', desc: '账号启停与权限归属' },
              { to: '/ops/roles', name: '角色权限', desc: 'RBAC 权限矩阵配置' },
              { to: '/ops/devices', name: '设备接入', desc: '网关与协议参数' },
              { to: '/ops/backup', name: '备份恢复', desc: '数据库全量备份' },
              { to: '/ops/openapi', name: '接口配置', desc: '第三方接口与密钥' },
              { to: '/ops/files', name: '文件存储', desc: '附件与配额管理' },
            ]" :key="entry.to" class="entry" :to="entry.to">
              <b>{{ entry.name }}</b>
              <small>{{ entry.desc }}</small>
            </RouterLink>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.health {
  display: grid;
  gap: 13px;
}

.health__row {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: var(--ink-2);
}

.health__label {
  width: 92px;
  color: var(--muted);
}

.health__row .progress {
  flex: 1;
}

.health__row b {
  width: 44px;
  text-align: right;
  font-family: var(--font-num), monospace;
}

.entry-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.entry {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  transition: 0.18s;
}

.entry:hover {
  border-color: var(--brand);
  background: var(--brand-softer);
}

.entry b {
  font-size: 12.5px;
  color: var(--ink);
}

.entry small {
  font-size: 10.5px;
  color: var(--faint);
}
</style>
