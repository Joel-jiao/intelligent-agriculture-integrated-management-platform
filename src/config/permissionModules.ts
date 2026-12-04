/**
 * 权限模块清单（前端唯一来源）。
 *
 * 后端没有 `GET /system/permissions` 控制器，这里按 `Permissions.java` 的 33 个
 * 模块键维护分组与中文标签；真正的鉴权仍以后端 `role_permissions` 为准。
 */
export interface PermissionModuleItem {
  /** 模块键，必须与后端 Permissions.ALL 一致 */
  key: string
  label: string
  group: string
}

export const PERMISSION_MODULES: PermissionModuleItem[] = [
  // 管理员端
  { key: 'dashboard', label: '综合数据看板', group: '管理员端' },
  { key: 'iot', label: '物联网监测', group: '管理员端' },
  { key: 'control', label: '远程控制', group: '管理员端' },
  { key: 'farm', label: '农场管理', group: '管理员端' },
  { key: 'trace', label: '溯源管理', group: '管理员端' },
  { key: 'gis', label: 'GIS 地图', group: '管理员端' },
  { key: 'alarm', label: '告警处理', group: '管理员端' },
  { key: 'report', label: '报表导出', group: '管理员端' },
  { key: 'screen', label: '指挥大屏', group: '管理员端' },

  // 运维端
  { key: 'workbench', label: '运维工作台', group: '运维端' },
  { key: 'users', label: '用户管理', group: '运维端' },
  { key: 'roles', label: '角色权限', group: '运维端' },
  { key: 'tenants', label: '租户管理', group: '运维端' },
  { key: 'device-access', label: '设备接入', group: '运维端' },
  { key: 'dict', label: '数据字典', group: '运维端' },
  { key: 'logs', label: '日志审计', group: '运维端' },
  { key: 'backup', label: '数据备份', group: '运维端' },
  { key: 'openapi', label: '开放接口', group: '运维端' },
  { key: 'files', label: '文件存储', group: '运维端' },

  // 监管端
  { key: 'sup-overview', label: '监管总览', group: '监管端' },
  { key: 'sup-quality', label: '质量安全', group: '监管端' },
  { key: 'sup-trace', label: '溯源查询', group: '监管端' },
  { key: 'sup-pesticide', label: '农药台账', group: '监管端' },
  { key: 'sup-warning', label: '监管预警', group: '监管端' },
  { key: 'sup-report', label: '监管报表', group: '监管端' },

  // 农户端
  { key: 'app-home', label: '农户工作台', group: '农户端' },
  { key: 'app-tasks', label: '农事任务', group: '农户端' },
  { key: 'app-env', label: '环境查看', group: '农户端' },
  { key: 'app-device', label: '设备控制', group: '农户端' },
  { key: 'app-trace', label: '扫码录入', group: '农户端' },
  { key: 'app-plot', label: '我的地块', group: '农户端' },
  { key: 'app-mine', label: '个人中心', group: '农户端' },

  // 公开
  { key: 'h5-trace', label: '公开溯源 H5', group: '公开访问' },
]

export const PERMISSION_KEYS = PERMISSION_MODULES.map((item) => item.key)
