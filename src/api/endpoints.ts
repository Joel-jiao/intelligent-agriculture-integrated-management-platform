/**
 * 后端接口清单
 *
 * 统一以真实后端风格地址声明，接入后端时按实际接口调整本文件即可，页面无需改动。
 */
import { apiDelete, apiGet, apiPatch, apiPost } from './http'
import type {
  Alarm,
  BackupRecord,
  Camera,
  Device,
  DictType,
  EnvSeries,
  FarmerPlot,
  FileRecord,
  HarvestRecord,
  InspectReport,
  LogRecord,
  Material,
  MessageItem,
  MonthlyReportRow,
  OpenApi,
  ParkInfo,
  PesticideLedgerRow,
  PermissionModuleItem,
  Plot,
  PlotAudit,
  QualityOverview,
  RecallRecord,
  Role,
  ScreenConfig,
  SupWarning,
  SysInfo,
  SysUser,
  Tenant,
  TraceBatch,
  TraceCode,
  TraceCodeResult,
  TraceDetail,
  TraceTimelineItem,
  WaterElectric,
  WeatherInfo,
  WorkOrder,
} from '@/data/types'

/** 集合型资源：列表接口地址 */
export const ENDPOINTS = {
  plots: '/farm/plots',
  harvests: '/farm/harvests',
  materials: '/farm/materials',
  workOrders: '/farm/work-orders',
  plotAudits: '/farm/plot-audits',
  farmerPlots: '/farmer/my-plots',
  devices: '/iot/devices',
  cameras: '/iot/cameras',
  alarms: '/alarm/records',
  messages: '/message/messages',
  batches: '/trace/batches',
  inspections: '/trace/inspections',
  recalls: '/trace/recalls',
  supWarnings: '/supervise/warnings',
  users: '/system/users',
  roles: '/system/roles',
  loginLogs: '/system/login-logs',
  /** 本人登录日志（按令牌账号过滤），个人中心使用 */
  myLoginLogs: '/system/me/login-logs',
  /** 本人操作日志（按令牌账号过滤），监管端个人中心使用；不需要 logs 模块 */
  myOperationLogs: '/system/me/operation-logs',
  operationLogs: '/system/operation-logs',
  backups: '/system/backups',
  openApis: '/system/open-apis',
  files: '/system/files',
  tenants: '/system/tenants',
  dictTypes: '/system/dicts',
  pesticideLedger: '/quality/pesticide-ledger',
  monthlyReport: '/report/monthly',
} as const

/** 单对象 / 聚合型资源：只读接口地址 */
export const AGGREGATE_ENDPOINTS = {
  park: '/park/overview',
  weather: '/weather/current',
  envSeries: '/iot/env-series',
  waterElectric: '/energy/water-electric',
  traceTimeline: '/trace/timeline',
  traceDetail: '/trace/detail',
  qualityOverview: '/quality/overview',
  sysInfo: '/system/info',
  screenConfig: '/screen/config',
  systemSettings: '/system/settings',
} as const

/* ---------------- 集合型资源：读取 ---------------- */

export const fetchPlots = () => apiGet<Plot[]>(ENDPOINTS.plots)
export const fetchHarvests = () => apiGet<HarvestRecord[]>(ENDPOINTS.harvests)
export const fetchMaterials = () => apiGet<Material[]>(ENDPOINTS.materials)
export const fetchWorkOrders = () => apiGet<WorkOrder[]>(ENDPOINTS.workOrders)
export const fetchPlotAudits = () => apiGet<PlotAudit[]>(ENDPOINTS.plotAudits)
export const fetchFarmerPlots = () => apiGet<FarmerPlot[]>(ENDPOINTS.farmerPlots)
export const fetchDevices = () => apiGet<Device[]>(ENDPOINTS.devices)
export const fetchCameras = () => apiGet<Camera[]>(ENDPOINTS.cameras)
export const fetchAlarms = () => apiGet<Alarm[]>(ENDPOINTS.alarms)
export const fetchMessages = () => apiGet<MessageItem[]>(ENDPOINTS.messages)
export const fetchBatches = () => apiGet<TraceBatch[]>(ENDPOINTS.batches)
export const fetchInspections = () => apiGet<InspectReport[]>(ENDPOINTS.inspections)
export const fetchRecalls = () => apiGet<RecallRecord[]>(ENDPOINTS.recalls)
export const fetchSupWarnings = () => apiGet<SupWarning[]>(ENDPOINTS.supWarnings)
export const fetchUsers = () => apiGet<SysUser[]>(ENDPOINTS.users)
export const fetchRoles = () => apiGet<Role[]>(ENDPOINTS.roles)
export const fetchLoginLogs = () => apiGet<LogRecord[]>(ENDPOINTS.loginLogs)
export const fetchMyLoginLogs = () => apiGet<LogRecord[]>(ENDPOINTS.myLoginLogs)
export const fetchMyOperationLogs = () => apiGet<LogRecord[]>(ENDPOINTS.myOperationLogs)
export const fetchOperationLogs = () => apiGet<LogRecord[]>(ENDPOINTS.operationLogs)
export const fetchBackups = () => apiGet<BackupRecord[]>(ENDPOINTS.backups)
export const fetchOpenApis = () => apiGet<OpenApi[]>(ENDPOINTS.openApis)
export const fetchFiles = () => apiGet<FileRecord[]>(ENDPOINTS.files)
export const fetchTenants = () => apiGet<Tenant[]>(ENDPOINTS.tenants)
export const fetchDictTypes = () => apiGet<DictType[]>(ENDPOINTS.dictTypes)
export const fetchPesticideLedger = () => apiGet<PesticideLedgerRow[]>(ENDPOINTS.pesticideLedger)
export const fetchMonthlyReport = () => apiGet<MonthlyReportRow[]>(ENDPOINTS.monthlyReport)

/* ---------------- 单对象 / 聚合型资源 ---------------- */

export const fetchPark = () => apiGet<ParkInfo>(AGGREGATE_ENDPOINTS.park)
export const fetchWeather = () => apiGet<WeatherInfo>(AGGREGATE_ENDPOINTS.weather)
export const fetchEnvSeries = () => apiGet<EnvSeries>(AGGREGATE_ENDPOINTS.envSeries)
export const fetchWaterElectric = () => apiGet<WaterElectric>(AGGREGATE_ENDPOINTS.waterElectric)
export const fetchQualityOverview = () => apiGet<QualityOverview>(AGGREGATE_ENDPOINTS.qualityOverview)
export const fetchSysInfo = () => apiGet<SysInfo>(AGGREGATE_ENDPOINTS.sysInfo)
export const fetchScreenConfig = () => apiGet<ScreenConfig>(AGGREGATE_ENDPOINTS.screenConfig)

/** 指定批次的溯源时间线（无参数时取默认批次） */
export const fetchTraceTimeline = (batchNo?: string) =>
  apiGet<TraceTimelineItem[]>(
    batchNo ? `/trace/${encodeURIComponent(batchNo)}/timeline` : AGGREGATE_ENDPOINTS.traceTimeline,
  )

/** 指定批次的溯源详情（无参数时取默认批次） */
export const fetchTraceDetail = (batchNo?: string) =>
  apiGet<TraceDetail>(
    batchNo ? `/trace/${encodeURIComponent(batchNo)}/detail` : AGGREGATE_ENDPOINTS.traceDetail,
  )

/* ---------------- 页面级明细记录 ---------------- */

/**
 * 各业务面板的明细数据（联动策略、控制日志、打卡、导出记录等）。
 * 结构由对应页面声明，这里只负责按地址取回。
 */
export const DETAIL_ENDPOINTS = {
  loginDevices: '/system/me/login-devices',
  controlLogs: '/control/logs',
  irrigationPlots: '/control/irrigation-plots',
  irrigationSummary: '/control/irrigation-summary',
  linkageStrategies: '/control/linkage-strategies',
  linkageLogs: '/control/linkage-logs',
  deviceOpRecords: '/iot/op-records',
  workOrderCheckins: '/farm/work-order-checkins',
  workOrderUsages: '/farm/work-order-usages',
  opApiKeys: '/system/api-keys',
  opSessions: '/system/sessions',
  serviceHealth: '/system/services',
  exportRecords: '/report/exports',
  videoReplays: '/iot/video-replays',
} as const

export const fetchDetailRows = (path: string) => apiGet<unknown[]>(path)

/** 灌溉今日统计 */
export const fetchIrrigationSummary = () =>
  apiGet<{ todayWater: number; todayArea: number; savingRate: number }>(
    DETAIL_ENDPOINTS.irrigationSummary,
  )

/* ---------------- 写操作（按需扩展） ---------------- */

export function createResource<T>(path: string, payload: unknown) {
  return apiPost<T>(path, payload)
}

/** 修改当前登录账号的密码（需携带登录令牌，校验原密码后更新后端） */
export const changePassword = (oldPassword: string, newPassword: string) =>
  apiPost<{ ok: boolean }>('/auth/change-password', { oldPassword, newPassword })

export function updateResource<T>(path: string, id: string, payload: unknown) {
  return apiPatch<T>(`${path}/${encodeURIComponent(id)}`, payload)
}

export function deleteResource(path: string, id: string) {
  return apiDelete<void>(`${path}/${encodeURIComponent(id)}`)
}

/* ---------------- 单品溯源码 ---------------- */

/** 某批次下的单品码列表 */
export const fetchTraceCodes = (batchNo: string) =>
  apiGet<TraceCode[]>(`/trace/batches/${encodeURIComponent(batchNo)}/codes`)

/** 批量赋码：返回新建的码，并同步累加批次 qrCount */
export const generateTraceCodes = (batchNo: string, quantity: number) =>
  apiPost<TraceCode[]>(`/trace/batches/${encodeURIComponent(batchNo)}/codes`, { quantity })

/** 扫码入口（公开）：按单品码取详情 + 时间线，并累加扫码次数 */
export const fetchTraceByCode = (code: string) =>
  apiGet<TraceCodeResult>(`/trace/codes/${encodeURIComponent(code)}`)

/* ---------------- 控制域写操作 ---------------- */

/** 写一条控制日志（下发/停止指令后调用） */
export const createControlLog = (payload: {
  device: string
  action: string
  result: string
  time?: string
}) => apiPost<unknown>('/control/logs', payload)

/** 更新灌溉地块（启停 / 计划灌溉量） */
export const updateIrrigationPlot = (id: string, payload: Record<string, unknown>) =>
  updateResource<Record<string, unknown>>('/control/irrigation-plots', id, payload)

/** 更新灌溉今日统计（单例） */
export const updateIrrigationSummary = (payload: {
  todayWater?: number
  todayArea?: number
  savingRate?: number
}) => apiPatch<unknown>('/control/irrigation-summary', payload)

/** 联动策略 CRUD */
export const createLinkageStrategy = (payload: Record<string, unknown>) =>
  apiPost<Record<string, unknown>>('/control/linkage-strategies', payload)

export const updateLinkageStrategy = (id: string, payload: Record<string, unknown>) =>
  updateResource<Record<string, unknown>>('/control/linkage-strategies', id, payload)

export const deleteLinkageStrategy = (id: string) =>
  deleteResource('/control/linkage-strategies', id)

/** 写一条联动执行日志 */
export const createLinkageLog = (payload: {
  strategy: string
  detail: string
  result: '成功' | '失败'
}) => apiPost<unknown>('/control/linkage-logs', payload)

/** 设备操作记录（移动端 / PC 远程控制每次动作一条） */
export const createDeviceOpRecord = (payload: { text: string; time?: string }) =>
  apiPost<unknown>('/iot/op-records', payload)

/* ---------------- 农户自助 ---------------- */

/**
 * 提交地块审核。
 *
 * 走后端专用端点而不是直接 POST /farm/plot-audits：
 * 后者接受请求体任意列，农户可以自己传 status:'已通过' 完成自审自批。
 * 这里 status / farmerId / submitBy / submittedAt 全部由服务端强制。
 */
export const submitFarmerPlotAudit = (payload: {
  plotCode: string
  name: string
  crop?: string
  variety?: string
  area?: number
  greenhouse?: string
  plantedAt?: string
  expectedHarvest?: string
  polygon?: unknown
}) => apiPost<PlotAudit>('/farmer/plot-audits', payload)

/**
 * 扫码录入：采收记录 + 溯源批次一次事务写入。
 *
 * 分成两次调用时，中间失败会留下「有采收、没批次」的孤儿数据，溯源页查不到。
 */
export const submitTraceScan = (payload: {
  plotId: string
  crop?: string
  variety?: string
  weight: number
  grade: string
  batchNo?: string
}) => apiPost<{ harvest: HarvestRecord; batch: TraceBatch }>('/farmer/trace-submissions', payload)

/* ---------------- 库存 ---------------- */

/**
 * 库存增减（原子）。
 *
 * 不要用 updateResource 直接写 stock 绝对值：两个并发请求会互相覆盖，
 * 并发足够高时还会把库存扣成负数。这里只提交增量，由数据库累加。
 */
export const adjustMaterialStock = (id: string, delta: number, reason?: string) =>
  apiPost<Material>(`/farm/materials/${encodeURIComponent(id)}/adjust`, { delta, reason })

/* ---------------- 系统 / 报表 / 大屏 ---------------- */

/* ---------------- 本人资料 ---------------- */

/** 读取本人用户档案（登录即可，不要求用户管理权限） */
export const fetchMyProfile = () => apiGet<SysUser>('/system/me')

/**
 * 修改本人资料。
 *
 * 后端只接受 name / phone / email / department / position / office / dutyPhone / bio，
 * role / status / plotScope / account 会被丢弃（防提权）。
 */
export const updateMyProfile = (payload: {
  name?: string
  phone?: string
  email?: string
  department?: string
  position?: string
  office?: string
  dutyPhone?: string
  bio?: string
  /** 会话超时（分钟）：后端按此签发令牌有效期，下次登录生效 */
  sessionTimeout?: number
  notifySms?: boolean
  notifyWeekly?: boolean
  notifyAlarm?: boolean
  /** 监管端专属资料 */
  unit?: string
  jurisdiction?: string
  address?: string
  remark?: string
}) => apiPatch<SysUser>('/system/me', payload)

/* ---------------- API 密钥 / 系统设置 ---------------- */

/** 生成密钥（密钥由服务端随机生成，仅创建时返回明文） */
export const createApiKey = (payload: { name: string; scope?: string }) =>
  apiPost<{ id: string; name: string; key: string; scope: string; createdAt: string }>(
    '/system/api-keys',
    payload,
  )

/** 吊销密钥 */
export const revokeApiKey = (id: string) => deleteResource('/system/api-keys', id)

/** 系统设置（备份策略等单例配置） */
export interface SystemSettings {
  backupEnabled: boolean
  backupFrequency: string
  backupKeep: number
}

export const fetchSystemSettings = () => apiGet<SystemSettings>('/system/settings')

export const updateSystemSettings = (payload: Partial<SystemSettings>) =>
  apiPatch<SystemSettings>('/system/settings', payload)

/** 权限模块清单（角色权限矩阵唯一数据源） */
export const fetchPermissionModules = () =>
  apiGet<PermissionModuleItem[]>('/system/permissions')

/** 更新大屏配置（单例） */
export const updateScreenConfig = (payload: Record<string, unknown>) =>
  apiPatch<ScreenConfig>('/screen/config', payload)

/** 登记一次导出（操作人、时间由服务端补齐） */
export const createExportRecord = (payload: {
  name: string
  format: string
  rows: number
  time?: string
  operator?: string
  status?: string
}) => apiPost<unknown>('/report/exports', payload)

/** 登记一次备份 */
export const createBackupRecord = (payload: {
  name: string
  size: string
  type: string
  status: string
  createdAt?: string
}) => apiPost<unknown>('/system/backups', payload)

/**
 * 登记一次「待执行」备份任务。
 *
 * 不用 createBackupRecord：那个接口允许调用方自报 status/size，
 * 前端曾在假进度条后写「成功 + 429MB」，实际没备份。这里服务端强制 待执行。
 */
export const requestBackup = (type = '手动') =>
  apiPost<BackupRecord>('/system/backups/request', { type })

/** 登记文件元数据（二进制由对象存储处理） */
export const createFileRecord = (payload: {
  name: string
  type: string
  size: string
  uploader: string
  url: string
  uploadedAt?: string
}) => apiPost<FileRecord>('/system/files', payload)
