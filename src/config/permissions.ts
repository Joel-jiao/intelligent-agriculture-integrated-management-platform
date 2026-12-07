/**
 * 前端权限映射：路由路径 → 权限模块键。
 *
 * 模块键与后端 `PermissionCatalog` 共用同一套命名（见后端 `Permissions` 常量类），
 * 前端这份只用于「裁剪菜单 / 拦截手工输入 URL」，真正的鉴权在后端。
 *
 * 匹配规则：最长前缀优先，且必须落在路径边界上（`/alarms` 不会匹配 `/alarms-archive`）。
 */
import { useAuth, type Portal } from '@/composables/useAuth'

interface ModuleRule {
  prefix: string
  module: string
}

/** 未列出的路径返回 null，表示「不按模块限制」（如个人中心、登录页、门户选择页） */
const RULES: ModuleRule[] = [
  // 管理员端
  { prefix: '/dashboard', module: 'dashboard' },
  { prefix: '/iot', module: 'iot' },
  { prefix: '/control', module: 'control' },
  { prefix: '/farm', module: 'farm' },
  { prefix: '/trace', module: 'trace' },
  { prefix: '/gis', module: 'gis' },
  { prefix: '/alarms', module: 'alarm' },
  { prefix: '/reports', module: 'report' },
  { prefix: '/screen', module: 'screen' },

  // 运维端
  { prefix: '/ops/workbench', module: 'workbench' },
  { prefix: '/ops/users', module: 'users' },
  { prefix: '/ops/roles', module: 'roles' },
  { prefix: '/ops/devices', module: 'device-access' },
  { prefix: '/ops/dict', module: 'dict' },
  { prefix: '/ops/openapi', module: 'openapi' },
  { prefix: '/ops/files', module: 'files' },
  // 系统参数读写 /api/v1/system/settings，后端落 /api/v1/system 的 USERS 兜底规则
  { prefix: '/ops/settings', module: 'users' },
  { prefix: '/ops/logs', module: 'logs' },

  // 监管端
  { prefix: '/sup/overview', module: 'sup-overview' },
  { prefix: '/sup/quality', module: 'sup-quality' },
  { prefix: '/sup/trace', module: 'sup-trace' },
  { prefix: '/sup/pesticide', module: 'sup-pesticide' },
  { prefix: '/sup/warnings', module: 'sup-warning' },
  { prefix: '/sup/reports', module: 'sup-report' },

  // 农户端
  { prefix: '/app/home', module: 'app-home' },
  { prefix: '/app/tasks', module: 'app-tasks' },
  { prefix: '/app/messages', module: 'app-home' },
  { prefix: '/app/env', module: 'app-env' },
  { prefix: '/app/devices', module: 'app-device' },
  { prefix: '/app/trace-scan', module: 'app-trace' },
  { prefix: '/app/plots', module: 'app-plot' },
  { prefix: '/app/mine', module: 'app-mine' },
]

const SORTED = [...RULES].sort((a, b) => b.prefix.length - a.prefix.length)

/** 路由路径对应的模块键；无对应规则时返回 null（不限制） */
export function moduleOf(path: string): string | null {
  for (const rule of SORTED) {
    if (path === rule.prefix || path.startsWith(`${rule.prefix}/`)) {
      return rule.module
    }
  }
  return null
}

/**
 * 当前门户是否有某模块的访问权。
 *
 * 注意：本地会话里没有 `permissions` 字段时（老会话、会话在加权限前写入）**一律放行**，
 * 避免升级瞬间把已登录用户挡在门外；后端仍会 403，属于安全侧由后端兜底。
 */
export function can(portal: Portal, module: string | null): boolean {
  if (!module) return true
  const perms = useAuth().sessions[portal]?.permissions
  if (!perms) return true
  return perms.includes(module)
}

/** 该门户下第一个可访问的页面，用于「无权访问」时的友好跳转 */
export function firstAccessiblePath(portal: Portal): string {
  const candidates: Record<Portal, string[]> = {
    admin: ['/dashboard', '/farm/plots', '/alarms', '/gis', '/reports'],
    ops: ['/ops/workbench', '/ops/users', '/ops/devices', '/ops/dict'],
    sup: ['/sup/overview', '/sup/warnings', '/sup/quality'],
    app: ['/app/home', '/app/tasks', '/app/plots', '/app/mine'],
  }
  const list = candidates[portal] ?? []
  const hit = list.find((path) => can(portal, moduleOf(path)))
  return hit ?? '/portals'
}
