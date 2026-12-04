<script setup lang="ts">
import { onBeforeUnmount, onMounted, watch } from 'vue'
import { RouterView, useRouter } from 'vue-router'
import { App as AntApp } from 'ant-design-vue'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import dayjs from 'dayjs'
import AntdFeedbackBridge from '@/components/ui/AntdFeedbackBridge.vue'
import { backend, loadPublicData, retryFailed, resetData } from '@/api/store'
import { AUTH_EXPIRED_EVENT } from '@/api/http'
import { useAntdTheme } from '@/composables/useAntdTheme'
import { useAuth, type Portal } from '@/composables/useAuth'

import 'dayjs/locale/zh-cn'

dayjs.locale('zh-cn')

const { antdThemeConfig } = useAntdTheme()
const { hasSession, forceLogout } = useAuth()
const router = useRouter()

const loginPaths: Record<Portal, string> = {
  admin: '/login',
  ops: '/ops/login',
  sup: '/sup/login',
  app: '/app/login',
}

function portalOfPath(path: string): Portal {
  if (path.startsWith('/ops')) return 'ops'
  if (path.startsWith('/sup')) return 'sup'
  if (path.startsWith('/app')) return 'app'
  return 'admin'
}

/**
 * 令牌过期统一收口：清会话 + 跳对应门户登录页（带 redirect 回跳）。
 *
 * 不做这个兜底时，12 小时的令牌一过期，用户看到的是「所有表格变空 + 偶尔一条 toast」，
 * 刷新后才会被恢复——这是之前最容易被当成"系统坏了"的缺陷。
 */
function handleAuthExpired() {
  if (!hasSession.value) return
  const current = router.currentRoute.value
  const portal = portalOfPath(current.path)
  forceLogout()
  void router.replace({
    path: loginPaths[portal],
    query: { redirect: current.fullPath, expired: '1' },
  })
}

onMounted(() => {
  window.addEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired)
  // 未登录：仅加载公开数据（登录页 / 溯源 H5 等公开场景）；
  // 已登录：业务数据改为按需加载（见 router afterEach），这里不再全量拉取。
  if (!hasSession.value) void loadPublicData()
})

onBeforeUnmount(() => {
  window.removeEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired)
})

// 全部退出登录后清空缓存数据与加载状态，避免残留上一账号的数据
watch(hasSession, (value, previous) => {
  if (previous && !value) resetData()
})

function retryLoad() {
  void retryFailed()
}
</script>

<template>
  <a-config-provider :theme="antdThemeConfig" :locale="zhCN">
    <AntApp>
      <AntdFeedbackBridge />

      <!-- 全局加载 / 错误提示：非阻断，页面照常渲染（空态 → 填充） -->
      <div v-if="backend.status === 'loading'" class="app-loading-bar" />
      <div v-else-if="backend.status === 'error'" class="app-error-bar">
        <span>后端数据加载失败：{{ backend.error }}</span>
        <button type="button" @click="retryLoad">重试</button>
      </div>

      <RouterView />
    </AntApp>
  </a-config-provider>
</template>

<style scoped>
.app-loading-bar {
  position: fixed;
  top: 0;
  left: 0;
  z-index: 1000;
  width: 100%;
  height: 2px;
  background: linear-gradient(90deg, var(--primary), var(--primary-soft, #5ac8fa));
  animation: app-loading 0.9s ease-in-out infinite;
}

@keyframes app-loading {
  0% {
    opacity: 0.25;
  }
  50% {
    opacity: 1;
  }
  100% {
    opacity: 0.25;
  }
}

.app-error-bar {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  padding: 8px 16px;
  font-size: 12.5px;
  color: #8a5a00;
  background: #fff6e5;
  border-bottom: 1px solid #f3d9a4;
}

.app-error-bar button {
  padding: 3px 12px;
  font-size: 12px;
  color: #fff;
  background: var(--primary);
  border: 0;
  border-radius: 6px;
  cursor: pointer;
}

.app-error-bar button:hover {
  opacity: 0.9;
}
</style>
