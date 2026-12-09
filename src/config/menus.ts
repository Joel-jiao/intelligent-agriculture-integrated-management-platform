export interface MenuItem {
  label: string
  to: string
}

export interface MenuGroup {
  title: string
  items: MenuItem[]
}

export const adminMenu: MenuGroup[] = [
  {
    title: '总览',
    items: [{ label: '综合数据看板', to: '/dashboard' }],
  },
  {
    title: '物联网感知',
    items: [
      { label: '环境数据监测', to: '/iot/env' },
      { label: '设备状态监控', to: '/iot/devices' },
      { label: '视频监控', to: '/iot/video' },
      { label: '水电计量统计', to: '/iot/water-elec' },
    ],
  },
  {
    title: '远程控制',
    items: [
      { label: '设备远程控制', to: '/control/device' },
      { label: '智能灌溉控制', to: '/control/irrigation' },
      { label: '自动联动策略', to: '/control/linkage' },
    ],
  },
  {
    title: '生产农事',
    items: [
      { label: 'GIS 地块档案', to: '/farm/plots' },
      { label: '农事工单管理', to: '/farm/work-orders' },
      { label: '农资库存管理', to: '/farm/materials' },
    ],
  },
  {
    title: '质量溯源',
    items: [
      { label: '溯源批次档案', to: '/trace/batches' },
      { label: '溯源码生成', to: '/trace/qrcode' },
      { label: '检测报告管理', to: '/trace/inspections' },
      { label: '产品召回登记', to: '/trace/recalls' },
    ],
  },
  {
    title: '分析与告警',
    items: [
      { label: 'GIS 综合地图', to: '/gis' },
      { label: '告警信息处理', to: '/alarms' },
      { label: '消息中心', to: '/messages' },
      { label: '综合报表导出', to: '/reports' },
      { label: '指挥中心大屏', to: '/screen' },
      { label: '大屏展示配置', to: '/screen/config' },
    ],
  },
  {
    title: '账号',
    items: [{ label: '个人信息设置', to: '/profile' }],
  },
]

export const opsMenu: MenuGroup[] = [
  {
    title: '总览',
    items: [{ label: '运维工作台', to: '/ops/workbench' }],
  },
  {
    title: '用户与权限',
    items: [
      { label: '系统用户管理', to: '/ops/users' },
      { label: '角色权限配置', to: '/ops/roles' },
    ],
  },
  {
    title: '设备与系统',
    items: [
      { label: '设备接入管理', to: '/ops/devices' },
      { label: '系统数据字典', to: '/ops/dict' },
      { label: '第三方接口管理', to: '/ops/openapi' },
      { label: '文件存储管理', to: '/ops/files' },
      { label: '系统参数', to: '/ops/settings' },
    ],
  },
  {
    title: '日志与安全',
    items: [
      { label: '登录日志', to: '/ops/logs/login' },
      { label: '操作审计日志', to: '/ops/logs/operation' },
      { label: '消息中心', to: '/ops/messages' },
    ],
  },
  {
    title: '账号',
    items: [{ label: '运维个人设置', to: '/ops/profile' }],
  },
]

export const supMenu: MenuGroup[] = [
  {
    title: '总览',
    items: [{ label: '监管数据总览', to: '/sup/overview' }],
  },
  {
    title: '质量与台账',
    items: [
      { label: '辖区质量安全', to: '/sup/quality' },
      { label: '农产品溯源查询', to: '/sup/trace' },
      { label: '农药农资台账', to: '/sup/pesticide' },
    ],
  },
  {
    title: '预警与报表',
    items: [
      { label: '监管预警管理', to: '/sup/warnings' },
      { label: '消息中心', to: '/sup/messages' },
      { label: '监管报表导出', to: '/sup/reports' },
    ],
  },
  {
    title: '账号',
    items: [{ label: '监管账号设置', to: '/sup/profile' }],
  },
]

export const mobileTabs: MenuItem[] = [
  { label: '首页', to: '/app/home' },
  { label: '任务', to: '/app/tasks' },
  { label: '地块', to: '/app/plots' },
  { label: '消息', to: '/app/messages' },
  { label: '我的', to: '/app/mine' },
]
