/**
 * 后端接口清单
 *
 * 统一以真实后端风格地址声明，接入后端时按实际接口调整本文件即可，页面无需改动。
 */
import { apiDelete, apiGet, apiPatch, apiPost } from './http'
import { callApi } from './client'
import { normalizeRow, normalizeRows } from './adapters'
import {
  alarmAlarmsList,
  controlDeviceControlLogsList,
  controlEnergyReadingsList,
  controlIrrigationPlotsList,
  controlLinkageLogsList,
  controlLinkageStrategiesList,
  farmFarmerPlotsList,
  farmMaterialsList,
  farmPlotsList,
  farmWorkOrderExecutionsList,
  farmWorkOrdersList,
  iotDevicesList,
  iotEnvReadingsList,
  iotVideoReplaysList,
  messageMessagesList,
  parkOverviewList,
  qualityPesticideLedgerList,
  superviseWarningsList,
  systemAuditLogsList,
  systemDictTypesList,
  systemExportRecordsList,
  systemFilesList,
  systemInfoList,
  systemLoginSessionsList,
  systemOpenApisList,
  systemRolesList,
  systemScreenConfigList,
  systemSettingsList,
  systemUsersList,
  traceBatchesList,
  traceInspectionsList,
  traceRecallsList,
  traceTimelineList,
} from './generated'
import type {
  Alarm,
  Device,
  DictType,
  EnvSeries,
  FarmerPlot,
  FileRecord,
  InspectReport,
  LogRecord,
  Material,
  MessageItem,
  OpenApi,
  ParkInfo,
  PesticideLedgerRow,
  PermissionModuleItem,
  Plot,
  PlotAudit,
  RecallRecord,
  Role,
  ScreenConfig,
  SupWarning,
  SysInfo,
  SysUser,
  TraceBatch,
  TraceCode,
  TraceCodeResult,
  TraceTimelineItem,
  WaterElectric,
  WorkOrder,
} from '@/data/types'

/** 集合型资源：列表接口地址 */
export const ENDPOINTS = {
  plots: '/farm/plots',
  materials: '/farm/materials',
  workOrders: '/farm/work-orders',
  /** @deprecated 已合并到 /farm/farmer-plots（审核走 PATCH /farm/farmer-plots/{id}） */
  plotAudits: '/farm/plot-audits',
  farmerPlots: '/farm/farmer-plots',
  devices: '/iot/devices',
  alarms: '/alarm/alarms',
  messages: '/message/messages',
  batches: '/trace/batches',
  inspections: '/trace/inspections',
  recalls: '/trace/recalls',
  supWarnings: '/supervise/warnings',
  users: '/system/users',
  roles: '/system/roles',
  loginLogs: '/system/login-sessions',
  operationLogs: '/system/audit-logs',
  openApis: '/system/open-apis',
  files: '/system/files',
  dictTypes: '/system/dict-types',
  pesticideLedger: '/quality/pesticide-ledger',
} as const

/** 单对象 / 聚合型资源：只读接口地址 */
export const AGGREGATE_ENDPOINTS = {
  park: '/park/overview',
  /** @deprecated 改为 /iot/env-readings 记录列表（聚合待 P1.4） */
  envSeries: '/iot/env-readings',
  /** @deprecated 改为 /control/energy-readings 记录列表 */
  waterElectric: '/control/energy-readings',
  traceTimeline: '/trace/timeline',
  sysInfo: '/system/info',
  screenConfig: '/system/screen-config',
  systemSettings: '/system/settings',
} as const

/* ---------------- 分页读取 ---------------- */

interface PageLike<T> {
  records: T[]
  total?: number
}

interface PageQuery {
  page: number
  size: number
}

const PAGE_SIZE = 200
/** 防御异常 total 导致死循环 */
const MAX_PAGES = 50

async function fetchAllPages<T>(
  load: (query: PageQuery) => Promise<PageLike<T>>,
): Promise<T[]> {
  const rows: T[] = []
  let page = 1
  let total = 0
  do {
    const result = await load({ page, size: PAGE_SIZE })
    const records = result?.records ?? []
    rows.push(...records)
    total = typeof result?.total === 'number' ? result.total : rows.length
    if (records.length === 0) break
    page += 1
  } while (rows.length < total && page <= MAX_PAGES)
  // 边界适配：BIGINT 主键/外键 → 字符串，polygon JSON → 数组
  return normalizeRows<T>(rows)
}

/* ---------------- 集合型资源：读取（生成客户端） ---------------- */

export const fetchPlots = () =>
  fetchAllPages<Plot>((query) => callApi<PageLike<Plot>>(farmPlotsList({ query }), '/farm/plots'))

export const fetchMaterials = () =>
  fetchAllPages<Material>((query) =>
    callApi<PageLike<Material>>(farmMaterialsList({ query }), '/farm/materials'),
  )

export const fetchWorkOrders = () =>
  fetchAllPages<WorkOrder>((query) =>
    callApi<PageLike<WorkOrder>>(farmWorkOrdersList({ query }), '/farm/work-orders'),
  )

/** 审核已合并到农户地块：列表即待审/已审的地块申报 */
export const fetchPlotAudits = () =>
  fetchAllPages<PlotAudit>((query) =>
    callApi<PageLike<PlotAudit>>(farmFarmerPlotsList({ query }), '/farm/farmer-plots'),
  )

export const fetchFarmerPlots = () =>
  fetchAllPages<FarmerPlot>((query) =>
    callApi<PageLike<FarmerPlot>>(farmFarmerPlotsList({ query }), '/farm/farmer-plots'),
  )

export const fetchDevices = () =>
  fetchAllPages<Device>((query) =>
    callApi<PageLike<Device>>(iotDevicesList({ query }), '/iot/devices'),
  )

export const fetchAlarms = () =>
  fetchAllPages<Alarm>((query) =>
    callApi<PageLike<Alarm>>(alarmAlarmsList({ query }), '/alarm/alarms'),
  )

export const fetchMessages = () =>
  fetchAllPages<MessageItem>((query) =>
    callApi<PageLike<MessageItem>>(messageMessagesList({ query }), '/message/messages'),
  )

export const fetchBatches = () =>
  fetchAllPages<TraceBatch>((query) =>
    callApi<PageLike<TraceBatch>>(traceBatchesList({ query }), '/trace/batches'),
  )

export const fetchInspections = () =>
  fetchAllPages<InspectReport>((query) =>
    callApi<PageLike<InspectReport>>(traceInspectionsList({ query }), '/trace/inspections'),
  )

export const fetchRecalls = () =>
  fetchAllPages<RecallRecord>((query) =>
    callApi<PageLike<RecallRecord>>(traceRecallsList({ query }), '/trace/recalls'),
  )

export const fetchSupWarnings = () =>
  fetchAllPages<SupWarning>((query) =>
    callApi<PageLike<SupWarning>>(superviseWarningsList({ query }), '/supervise/warnings'),
  )

export const fetchUsers = () =>
  fetchAllPages<SysUser>((query) =>
    callApi<PageLike<SysUser>>(systemUsersList({ query }), '/system/users'),
  )

export const fetchRoles = () =>
  fetchAllPages<Role>((query) =>
    callApi<PageLike<Role>>(systemRolesList({ query }), '/system/roles'),
  )

export const fetchLoginLogs = () =>
  fetchAllPages<LogRecord>((query) =>
    callApi<PageLike<LogRecord>>(systemLoginSessionsList({ query }), '/system/login-sessions'),
  )

export const fetchOperationLogs = () =>
  fetchAllPages<LogRecord>((query) =>
    callApi<PageLike<LogRecord>>(systemAuditLogsList({ query }), '/system/audit-logs'),
  )

export const fetchOpenApis = () =>
  fetchAllPages<OpenApi>((query) =>
    callApi<PageLike<OpenApi>>(systemOpenApisList({ query }), '/system/open-apis'),
  )

export const fetchFiles = () =>
  fetchAllPages<FileRecord>((query) =>
    callApi<PageLike<FileRecord>>(systemFilesList({ query }), '/system/files'),
  )

export const fetchDictTypes = () =>
  fetchAllPages<DictType>((query) =>
    callApi<PageLike<DictType>>(systemDictTypesList({ query }), '/system/dict-types'),
  )

export const fetchPesticideLedger = () =>
  fetchAllPages<PesticideLedgerRow>((query) =>
    callApi<PageLike<PesticideLedgerRow>>(
      qualityPesticideLedgerList({ query }),
      '/quality/pesticide-ledger',
    ),
  )

/* ---------------- 单对象 / 聚合型资源 ---------------- */

/**
 * 园区概览接口返回 `{ stat, park }`：stat 是视图聚合，park 是园区单例（可能为 null）。
 * UI 的 ParkInfo 是扁平结构，这里做一次性映射，避免每个页面自己猜字段。
 */
export const fetchPark = async (): Promise<ParkInfo> => {
  const raw = await callApi<{
    stat?: Record<string, unknown>
    park?: Record<string, unknown> | null
  }>(parkOverviewList(), '/park/overview')
  const stat = raw?.stat ?? {}
  const entity = raw?.park ?? {}
  const text = (value: unknown) => (typeof value === 'string' ? value : '')
  const number = (value: unknown) => (typeof value === 'number' ? value : 0)
  return {
    name: text(entity.name),
    shortName: text(entity.shortName),
    location: text(entity.location),
    area: number(entity.area ?? entity.areaMu),
    plots: number(stat.plotCount),
    farmers: number(stat.farmerCount),
    manager: text(entity.manager),
  }
}

/**
 * 环境读数改为时序记录列表；labels/series 聚合留给 P1.4。
 */
export const fetchEnvSeries = async (): Promise<EnvSeries> => {
  interface EnvReadingRow {
    collectedAt?: string
    temperature?: number
    humidity?: number
    soilTemperature?: number
    soilMoisture?: number
    co2?: number
    light?: number
    ph?: number
    waterTemperature?: number
  }
  const rows = await fetchAllPages<EnvReadingRow>((query) =>
    callApi<PageLike<EnvReadingRow>>(iotEnvReadingsList({ query }), '/iot/env-readings'),
  )
  const pick = (key: keyof EnvReadingRow) => rows.map((row) => Number(row[key] ?? 0))
  return {
    labels: rows.map((row) => (row.collectedAt ?? '').slice(11, 16)),
    temperature: pick('temperature'),
    humidity: pick('humidity'),
    soilTemperature: pick('soilTemperature'),
    soilMoisture: pick('soilMoisture'),
    co2: pick('co2'),
    light: pick('light'),
    ph: pick('ph'),
    waterTemperature: pick('waterTemperature'),
  }
}

/**
 * 水电读数改为时序记录列表；聚合留给 P1.4。
 */
export const fetchWaterElectric = async (): Promise<WaterElectric> => {
  interface EnergyRow {
    period?: string
    water?: number
    electric?: number
  }
  const rows = await fetchAllPages<EnergyRow>((query) =>
    callApi<PageLike<EnergyRow>>(controlEnergyReadingsList({ query }), '/control/energy-readings'),
  )
  return {
    months: rows.map((row) => row.period ?? ''),
    water: rows.map((row) => Number(row.water ?? 0)),
    electric: rows.map((row) => Number(row.electric ?? 0)),
  }
}

export const fetchSysInfo = async (): Promise<SysInfo> =>
  (await callApi<SysInfo>(systemInfoList(), '/system/info')) as unknown as SysInfo

export const fetchScreenConfig = async (): Promise<ScreenConfig> =>
  (await callApi<ScreenConfig>(systemScreenConfigList(), '/system/screen-config')) as unknown as ScreenConfig

/** 溯源时间线（当前后端列表不支持按批次过滤，batchNo 待 P1.4 用二维码接口替代） */
export const fetchTraceTimeline = async (_batchNo?: string): Promise<TraceTimelineItem[]> =>
  (await fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(traceTimelineList({ query }), '/trace/timeline'),
  )) as unknown as TraceTimelineItem[]

/* ---------------- 页面级明细记录 ---------------- */

/**
 * 各业务面板的明细数据（联动策略、控制日志、导出记录等）。
 */
export const DETAIL_ENDPOINTS = {
  controlLogs: '/control/device-control-logs',
  irrigationPlots: '/control/irrigation-plots',
  linkageStrategies: '/control/linkage-strategies',
  linkageLogs: '/control/linkage-logs',
  exportRecords: '/system/export-records',
  videoReplays: '/iot/video-replays',
} as const

/** @deprecated 仅用于旧页面兜底；新代码请用下方具名 fetch。 */
export const fetchDetailRows = (path: string) => apiGet<unknown[]>(path)

export const fetchControlLogs = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(
      controlDeviceControlLogsList({ query }),
      '/control/device-control-logs',
    ),
  )

export const fetchLinkageStrategies = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(
      controlLinkageStrategiesList({ query }),
      '/control/linkage-strategies',
    ),
  )

export const fetchLinkageLogs = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(controlLinkageLogsList({ query }), '/control/linkage-logs'),
  )

export const fetchIrrigationPlots = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(controlIrrigationPlotsList({ query }), '/control/irrigation-plots'),
  )

export const fetchExportRecords = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(systemExportRecordsList({ query }), '/system/export-records'),
  )

export const fetchVideoReplays = () =>
  fetchAllPages<unknown>((query) =>
    callApi<PageLike<unknown>>(iotVideoReplaysList({ query }), '/iot/video-replays'),
  )

/* ---------------- 写操作（按需扩展） ---------------- */

export function createResource<T>(path: string, payload: unknown) {
  return apiPost<T>(path, payload).then((row) => normalizeRow<T>(row))
}

/** 修改当前登录账号的密码（需携带登录令牌，校验原密码后更新后端） */
export const changePassword = (oldPassword: string, newPassword: string) =>
  apiPost<{ ok: boolean }>('/auth/change-password', { oldPassword, newPassword })

export function updateResource<T>(path: string, id: string, payload: unknown) {
  return apiPatch<T>(`${path}/${encodeURIComponent(id)}`, payload).then((row) => normalizeRow<T>(row))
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
}) => apiPost<{ batch: TraceBatch }>('/farmer/trace-submissions', payload)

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
export const fetchMyProfile = () => apiGet<SysUser>('/system/me').then((row) => normalizeRow<SysUser>(row))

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

/* ---------------- 系统设置 ---------------- */

/** 系统设置（单例配置） */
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
  apiPatch<ScreenConfig>('/system/screen-config', payload)

/** 登记一次导出（操作人、时间由服务端补齐） */
export const createExportRecord = (payload: {
  name: string
  format: string
  rows: number
  time?: string
  operator?: string
  status?: string
}) => apiPost<unknown>('/system/export-records', payload)

/** 登记文件元数据（二进制由对象存储处理） */
export const createFileRecord = (payload: {
  name: string
  type: string
  size: string
  uploader: string
  url: string
  uploadedAt?: string
}) => apiPost<FileRecord>('/system/files', payload)
