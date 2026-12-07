<script setup lang="ts">
import { computed } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { operationLogs, reloadData, sysInfo } from '@/api/store'

const toast = useToast()

/** 后端 `/system/info` 只有 version + databaseSizeMb，其余健康指标没有数据源 */
const dbSizeText = computed(() =>
  typeof sysInfo.dbSize === 'number' && sysInfo.dbSize >= 0 ? `${sysInfo.dbSize} MB` : '—',
)

const recentLogs = computed(() => operationLogs.slice(0, 5))

async function refresh() {
  await reloadData(['sysInfo', 'operationLogs'])
  toast.info('已重新拉取系统信息与审计日志')
}
</script>

<template>
  <div>
    <PageHeader eyebrow="OPS WORKBENCH" title="运维工作台" description="系统健康、服务运行与操作审计一屏总览">
      <template #actions>
        <button class="btn" type="button" @click="refresh">刷新指标</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="系统版本" :value="sysInfo.version || '—'" unit="" />
      <StatCard label="数据库体积" :value="dbSizeText" unit="" />
      <StatCard label="操作审计条数" :value="operationLogs.length" unit="条" note="不含登录记录" accent />
    </div>

    <div class="grid grid--main">
      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">系统信息</div>
            <span class="tag tag--ok">实时</span>
          </div>
          <div class="card__body">
            <div class="kv kv--3">
              <div class="kv__item"><span>系统版本</span><b>{{ sysInfo.version || '—' }}</b></div>
              <div class="kv__item"><span>数据库体积</span><b>{{ dbSizeText }}</b></div>
              <div class="kv__item"><span>操作审计</span><b>{{ operationLogs.length }} 条</b></div>
            </div>
            <div class="card__sub" style="margin-top: 12px">
              当前后端仅提供版本与数据库体积；CPU、内存、在线用户等指标尚无采集接口。
            </div>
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
