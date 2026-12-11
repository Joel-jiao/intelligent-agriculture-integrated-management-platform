import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import PortalLayout from '@/layouts/PortalLayout.vue'
import MobileLayout from '@/layouts/MobileLayout.vue'
import { adminMenu, opsMenu, supMenu } from '@/config/menus'
import { can, firstAccessiblePath, moduleOf } from '@/config/permissions'
import { useAuth, type Portal } from '@/composables/useAuth'
import { ensureLoaded, type DataKey } from '@/api/store'

/**
 * PC 门户的布局级数据：侧边栏 / 顶栏的品牌、网关在线数、告警角标等。
 *
 * 按门户分别声明，而不是三端共用一套：布局里用了 `chips[portal]` / `alertCount[portal]`，
 * 每个门户只消费自己那一项。共用会让管理员端去拉监管预警、运维端去拉告警——
 * 那些接口按权限本就该 403，只会制造无谓的报错与 403 日志。
 */
const LAYOUT_BASE: DataKey[] = ['park', 'sysInfo']
const ADMIN_LAYOUT_DATA: DataKey[] = [...LAYOUT_BASE, 'devices', 'alarms']
const OPS_LAYOUT_DATA: DataKey[] = [...LAYOUT_BASE, 'devices']
const SUP_LAYOUT_DATA: DataKey[] = [...LAYOUT_BASE, 'supWarnings']

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/portals' },
  {
    path: '/portals',
    name: 'portals',
    component: () => import('@/pages/PortalsPage.vue'),
    meta: { title: '业务端总览' },
  },
  {
    path: '/login',
    name: 'admin-login',
    component: () => import('@/pages/public/LoginPage.vue'),
    meta: { title: '管理员登录' },
  },
  {
    path: '/ops/login',
    name: 'ops-login',
    component: () => import('@/pages/ops/OpsLoginPage.vue'),
    meta: { title: '运维登录' },
  },
  {
    path: '/sup/login',
    name: 'sup-login',
    component: () => import('@/pages/supervise/SupLoginPage.vue'),
    meta: { title: '监管端登录' },
  },
  {
    path: '/app/login',
    name: 'app-login',
    component: () => import('@/pages/login/LoginPage.vue'),
    meta: { title: '农户移动端登录' },
  },
  {
    path: '/screen',
    name: 'command-screen',
    component: () => import('@/pages/screen/CommandScreenPage.vue'),
    meta: {
      title: '指挥中心大屏',
      requiresAuth: true,
      portal: 'admin',
      data: ['alarms', 'batches', 'devices', 'envSeries', 'park', 'plots', 'screenConfig', 'sysInfo', 'waterElectric', 'workOrders'],
    },
  },
  {
    path: '/trace/h5',
    name: 'trace-query',
    component: () => import('@/pages/trace/TraceQueryPage.vue'),
    meta: { title: '农产品溯源查询' },
  },
  {
    path: '/trace/h5/batch/:batchNo',
    name: 'trace-batch-h5',
    component: () => import('@/pages/trace/TraceBatchH5Page.vue'),
    meta: { title: '批次溯源档案' },
  },
  {
    path: '/trace/h5/:code',
    name: 'trace-h5',
    component: () => import('@/pages/trace/TraceH5Page.vue'),
    meta: { title: '农产品溯源查询' },
  },
  {
    path: '/trace/h5/invalid',
    name: 'trace-invalid',
    component: () => import('@/pages/trace/TraceInvalidPage.vue'),
    meta: { title: '溯源码失效提示' },
  },
  {
    path: '/',
    component: PortalLayout,
    props: { portal: 'admin', menu: adminMenu },
    meta: { requiresAuth: true, portal: 'admin', data: ADMIN_LAYOUT_DATA },
    children: [
      { path: '', redirect: '/login' },
      { path: 'dashboard', name: 'dashboard', component: () => import('@/pages/home/DashboardPage.vue'), meta: { title: '综合数据看板', data: ['alarms', 'batches', 'devices', 'envSeries', 'park', 'plots', 'workOrders'] } },
      { path: 'iot/env', name: 'iot-env', component: () => import('@/pages/iot/EnvMonitorPage.vue'), meta: { title: '环境数据监测', data: ['devices', 'envReadings', 'plots'] } },
      { path: 'iot/devices', name: 'iot-devices', component: () => import('@/pages/iot/DeviceStatusPage.vue'), meta: { title: '设备管理', data: ['devices', 'plots'] } },
      { path: 'iot/video', name: 'iot-video', component: () => import('@/pages/iot/VideoMonitorPage.vue'), meta: { title: '视频监控', data: ['devices', 'videoReplays', 'plots'] } },
      { path: 'iot/water-elec', name: 'iot-water-elec', component: () => import('@/pages/iot/WaterElecStatPage.vue'), meta: { title: '水电计量统计', data: ['waterElectric'] } },
      { path: 'control/device', name: 'control-device', component: () => import('@/pages/control/DeviceControlPage.vue'), meta: { title: '设备远程控制', data: ['devices', 'plots', 'controlLogs'] } },
      { path: 'control/irrigation', name: 'control-irrigation', component: () => import('@/pages/control/IrrigationPage.vue'), meta: { title: '智能灌溉控制', data: ['plots', 'irrigationPlots'] } },
      { path: 'control/linkage', name: 'control-linkage', component: () => import('@/pages/control/LinkageStrategyPage.vue'), meta: { title: '自动联动策略', data: ['plots', 'linkageStrategies', 'linkageLogs'] } },
      { path: 'farm/plots', name: 'farm-plots', component: () => import('@/pages/farm/PlotProfilePage.vue'), meta: { title: 'GIS 地块管理', data: ['devices', 'plots'] } },
      { path: 'farm/plot-audit', name: 'farm-plot-audit', component: () => import('@/pages/farm/PlotAuditPage.vue'), meta: { title: '地块档案审核', data: ['farmerPlots'] } },
      { path: 'farm/work-orders', name: 'farm-work-orders', component: () => import('@/pages/farm/WorkOrderListPage.vue'), meta: { title: '农事工单列表', data: ['plots', 'workOrders'] } },
      { path: 'farm/work-orders/:id', name: 'farm-work-order-detail', component: () => import('@/pages/farm/WorkOrderDetailPage.vue'), meta: { title: '农事工单详情', data: ['materials', 'plots', 'workOrders', 'workOrderExecutions', 'workOrderPhotos'] } },
      { path: 'farm/materials', name: 'farm-materials', component: () => import('@/pages/farm/MaterialStockPage.vue'), meta: { title: '农资库存管理', data: ['materials'] } },
      { path: 'trace/batches', name: 'trace-batches', component: () => import('@/pages/trace/BatchListPage.vue'), meta: { title: '溯源批次档案', data: ['batches', 'plots', 'traceTimeline'] } },
      { path: 'trace/qrcode', name: 'trace-qrcode', component: () => import('@/pages/trace/QrcodeGeneratePage.vue'), meta: { title: '溯源码生成', data: ['batches'] } },
      { path: 'trace/inspections', name: 'trace-inspections', component: () => import('@/pages/trace/InspectReportPage.vue'), meta: { title: '检测报告管理', data: ['batches', 'inspections'] } },
      { path: 'trace/recalls', name: 'trace-recalls', component: () => import('@/pages/trace/RecallRegisterPage.vue'), meta: { title: '产品召回登记', data: ['batches', 'recalls'] } },
      { path: 'gis', name: 'gis', component: () => import('@/pages/gis/GisMapOverviewPage.vue'), meta: { title: 'GIS 综合地图', flush: true, data: ['devices', 'envSeries', 'park', 'plots'] } },
      { path: 'alarms', name: 'alarms', component: () => import('@/pages/alarm/AlarmHandlePage.vue'), meta: { title: '告警信息处理', data: ['alarms', 'devices', 'myProfile', 'plots'] } },
      { path: 'messages', name: 'messages', component: () => import('@/pages/message/MessageCenterPage.vue'), meta: { title: '消息中心' } },
      { path: 'reports', name: 'reports', component: () => import('@/pages/report/ReportExportPage.vue'), meta: { title: '综合报表导出', data: ['batches', 'park', 'plots', 'waterElectric', 'workOrders', 'exportRecords'] } },
      { path: 'screen/config', name: 'screen-config', component: () => import('@/pages/screen/ScreenConfigPage.vue'), meta: { title: '大屏展示配置', data: ['plots', 'screenConfig'] } },
      { path: 'profile', name: 'profile', component: () => import('@/pages/admin/ProfilePage.vue'), meta: { title: '个人信息修改', data: ['myProfile'] } },
    ],
  },
  {
    path: '/ops',
    component: PortalLayout,
    props: { portal: 'ops', menu: opsMenu },
    meta: { requiresAuth: true, portal: 'ops', data: OPS_LAYOUT_DATA },
    children: [
      { path: '', redirect: '/ops/workbench' },
      { path: 'workbench', name: 'ops-workbench', component: () => import('@/pages/ops/OpsWorkbenchPage.vue'), meta: { title: '运维工作台', data: ['operationLogs', 'sysInfo'] } },
      { path: 'users', name: 'ops-users', component: () => import('@/pages/ops/UserManagePage.vue'), meta: { title: '系统用户管理', data: ['plots', 'roles', 'users'] } },
      { path: 'roles', name: 'ops-roles', component: () => import('@/pages/ops/RolePermissionPage.vue'), meta: { title: 'RBAC 角色权限配置', data: ['roles', 'users'] } },
      { path: 'devices', name: 'ops-devices', component: () => import('@/pages/ops/DeviceAccessPage.vue'), meta: { title: '设备接入管理', data: ['devices', 'plots'] } },
      { path: 'dict', name: 'ops-dict', component: () => import('@/pages/ops/DataDictPage.vue'), meta: { title: '系统数据字典', data: ['dictTypes'] } },
      { path: 'openapi', name: 'ops-openapi', component: () => import('@/pages/ops/OpenApiConfigPage.vue'), meta: { title: '第三方接口管理', data: ['openApis', 'sysInfo'] } },
      { path: 'files', name: 'ops-files', component: () => import('@/pages/ops/FileStoragePage.vue'), meta: { title: '文件存储管理', data: ['files'] } },
      { path: 'settings', name: 'ops-settings', component: () => import('@/pages/ops/SystemSettingsPage.vue'), meta: { title: '系统参数', data: ['systemSettings'] } },
      { path: 'logs/login', name: 'ops-login-logs', component: () => import('@/pages/ops/LoginLogPage.vue'), meta: { title: '登录日志', data: ['loginAuditLogs'] } },
      { path: 'logs/operation', name: 'ops-operation-logs', component: () => import('@/pages/ops/OperationLogPage.vue'), meta: { title: '操作审计日志', data: ['operationLogs'] } },
      { path: 'messages', name: 'ops-messages', component: () => import('@/pages/message/MessageCenterPage.vue'), meta: { title: '消息中心' } },
      { path: 'profile', name: 'ops-profile', component: () => import('@/pages/ops/OpsProfilePage.vue'), meta: { title: '运维个人设置' } },
    ],
  },
  {
    path: '/sup',
    component: PortalLayout,
    props: { portal: 'sup', menu: supMenu },
    meta: { requiresAuth: true, portal: 'sup', data: SUP_LAYOUT_DATA },
    children: [
      { path: '', redirect: '/sup/overview' },
      { path: 'overview', name: 'sup-overview', component: () => import('@/pages/supervise/SupOverviewPage.vue'), meta: { title: '监管数据总览', data: ['batches', 'inspections', 'plots', 'recalls', 'supWarnings'] } },
      { path: 'quality', name: 'sup-quality', component: () => import('@/pages/supervise/QualityOverviewPage.vue'), meta: { title: '辖区质量安全总览', data: ['inspections'] } },
      { path: 'trace', name: 'sup-trace', component: () => import('@/pages/supervise/TraceQueryPage.vue'), meta: { title: '农产品溯源查询', data: ['batches', 'inspections', 'traceTimeline', 'plots'] } },
      { path: 'pesticide', name: 'sup-pesticide', component: () => import('@/pages/supervise/PesticideLedgerPage.vue'), meta: { title: '农药农资使用记录', data: ['pesticideLedger', 'plots'] } },
      { path: 'warnings', name: 'sup-warnings', component: () => import('@/pages/supervise/WarningListPage.vue'), meta: { title: '监管预警管理', data: ['supWarnings'] } },
      { path: 'reports', name: 'sup-reports', component: () => import('@/pages/supervise/SupReportPage.vue'), meta: { title: '监管报表导出', data: ['batches', 'exportRecords', 'inspections', 'pesticideLedger', 'supWarnings', 'plots'] } },
      { path: 'messages', name: 'sup-messages', component: () => import('@/pages/message/MessageCenterPage.vue'), meta: { title: '消息中心' } },
      { path: 'profile', name: 'sup-profile', component: () => import('@/pages/supervise/SupProfilePage.vue'), meta: { title: '监管账号设置', data: ['myProfile'] } },
    ],
  },
  {
    path: '/app',
    component: MobileLayout,
    meta: { requiresAuth: true, portal: 'app' },
    children: [
      { path: '', redirect: '/app/home' },
      { path: 'home', name: 'app-home', component: () => import('@/pages/home/HomePage.vue'), meta: { title: '农户工作台', data: ['alarms', 'envSeries', 'park', 'plots', 'workOrders'] } },
      { path: 'tasks', name: 'app-tasks', component: () => import('@/pages/task/TaskListPage.vue'), meta: { title: '农事任务列表', data: ['workOrders', 'plots'] } },
      { path: 'tasks/:id', name: 'app-task-detail', component: () => import('@/pages/task/TaskDetailPage.vue'), meta: { title: '农事任务详情', data: ['materials', 'myProfile', 'plots', 'workOrders', 'workOrderExecutions', 'workOrderPhotos'] } },
      { path: 'messages', name: 'app-messages', component: () => import('@/pages/message/AlarmMessagePage.vue'), meta: { title: '告警消息', data: ['messages'] } },
      { path: 'env', name: 'app-env', component: () => import('@/pages/env/EnvDataPage.vue'), meta: { title: '环境数据查看', data: ['devices', 'envReadings', 'plots'] } },
      { path: 'devices', name: 'app-devices', component: () => import('@/pages/device/DeviceControlPage.vue'), meta: { title: '移动端设备控制', data: ['devices', 'plots'] } },
      { path: 'trace-scan', name: 'app-trace-scan', component: () => import('@/pages/trace/TraceScanPage.vue'), meta: { title: '扫码溯源录入', data: ['plots'] } },
      { path: 'plots', name: 'app-plots', component: () => import('@/pages/mine/MyPlotsPage.vue'), meta: { title: '我的地块', data: ['devices', 'myFarmerPlots'] } },
      { path: 'plots/submit', name: 'app-plot-submit', component: () => import('@/pages/mine/PlotSubmitPage.vue'), meta: { title: '地块录入', data: ['myFarmerPlots'] } },
      { path: 'plots/submit/:id', name: 'app-plot-resubmit', component: () => import('@/pages/mine/PlotSubmitPage.vue'), meta: { title: '地块重新提交', data: ['myFarmerPlots'] } },
      { path: 'mine', name: 'app-mine', component: () => import('@/pages/mine/MinePage.vue'), meta: { title: '个人中心', data: ['myProfile', 'park', 'plots', 'sysInfo'] } },
    ],
  },
  { path: '/error', name: 'error', component: () => import('@/pages/error/StatusPage.vue'), meta: { title: '状态提示', data: ['sysInfo'] } },
  { path: '/:pathMatch(.*)*', name: 'not-found', component: () => import('@/pages/error/StatusPage.vue'), meta: { title: '页面不存在' } },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

const loginPaths: Record<Portal, string> = {
  admin: '/login',
  ops: '/ops/login',
  sup: '/sup/login',
  app: '/app/login',
}

/** 登录门禁：受保护路由未登录时，一律重定向到对应业务端的登录页；已登录但无模块权限时回到可访问页面 */
router.beforeEach((to) => {
  const guard = to.matched.find((record) => record.meta.requiresAuth === true)
  if (!guard) return true
  const portal = guard.meta.portal as Portal
  if (!useAuth().isLoggedIn(portal).value) {
    return { path: loginPaths[portal], query: { redirect: to.fullPath } }
  }
  const module = moduleOf(to.path)
  if (!can(portal, module)) {
    const fallback = firstAccessiblePath(portal)
    // 兜底页也无权限时不再跳转，避免重定向死循环（页面数据接口会由后端 403 拦住）
    if (fallback !== to.path) return { path: fallback }
  }
  return true
})

/** 按需加载：进入页面后，拉取该路由（含父级布局）声明的集合数据 */
router.afterEach((to) => {
  const deps = to.matched.flatMap((record) => (record.meta.data as DataKey[] | undefined) ?? [])
  if (deps.length) void ensureLoaded(deps)
})

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : '智慧农业平台'
  document.title = `${title} · 智慧农业平台`
})

export default router
