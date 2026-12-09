/**
 * 后端接口清单
 *
 * 统一以真实后端风格地址声明，接入后端时按实际接口调整本文件即可，页面无需改动。
 */
import { apiDelete, apiGet, apiPatch, apiPost, apiPut, fetchBlob, postBlob } from './http'
import { callApi } from './client'
import { normalizeRow, normalizeRows } from './adapters'
import {
  alarmAlarmsList,
  controlDeviceCommandsCreate,
  controlDeviceCommandsList,
  controlDeviceControlLogsList,
  controlEnergyReadingsList,
  controlIrrigationPlotsList,
  controlLinkageLogsList,
  controlLinkageStrategiesList,
  farmFarmerPlotsList,
  farmMaterialsList,
  farmPlotsList,
  farmWorkOrderExecutionsCreate,
  farmWorkOrderExecutionsList,
  farmWorkOrderPhotosCreate,
  farmWorkOrderPhotosDelete,
  farmWorkOrderPhotosList,
  farmWorkOrdersList,
  farmerDeviceCommandsCreate,
  farmerDeviceCommandsList,
  farmerPlotsCreate,
  farmerPlotsList,
  farmerPlotsUpdate,
  iotDevicesList,
  iotEnvReadingsList,
  iotVideoReplaysList,
  messageMessagesList,
  parkOverviewList,
  qualityPesticideLedgerList,
  superviseWarningsList,
  systemAuditLogsList,
  systemDictItemsList,
  systemDictTypesList,
  systemExportRecordsList,
  systemFilesList,
  systemFilesUploadCreate,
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
import type { DeviceCommand, FarmerPlot as FarmerPlotBody } from './generated'
import type {
  Alarm,
  Device,
  DictItem,
  DictType,
  EnvReadingRow,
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
  Plot,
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
  WorkOrderExecution,
  WorkOrderPhoto,
} from '@/data/types'

/** 集合型资源：列表接口地址 */
export const ENDPOINTS = {
  plots: '/farm/plots',
  materials: '/farm/materials',
  workOrders: '/farm/work-orders',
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

export const fetchFarmerPlots = () =>
  fetchAllPages<FarmerPlot>((query) =>
    callApi<PageLike<FarmerPlot>>(farmFarmerPlotsList({ query }), '/farm/farmer-plots'),
  )

export const fetchWorkOrderExecutions = () =>
  fetchAllPages<WorkOrderExecution>((query) =>
    callApi<PageLike<WorkOrderExecution>>(
      farmWorkOrderExecutionsList({ query }),
      '/farm/work-order-executions',
    ),
  )

export const fetchWorkOrderPhotos = () =>
  fetchAllPages<WorkOrderPhoto>((query) =>
    callApi<PageLike<WorkOrderPhoto>>(farmWorkOrderPhotosList({ query }), '/farm/work-order-photos'),
  )

/** 上传工单现场照片（multipart：file + workOrderId；后端仅接受 image/*） */
export const uploadWorkOrderPhoto = (workOrderId: string, file: File) =>
  callApi<WorkOrderPhoto>(
    farmWorkOrderPhotosCreate({ body: { file }, query: { workOrderId: Number(workOrderId) } }),
    '/farm/work-order-photos',
  ).then((row) => normalizeRow<WorkOrderPhoto>(row))

/** 删除照片（照片行 + files 行 + 磁盘文件；仅 FARM） */
export const deleteWorkOrderPhoto = (id: string) =>
  apiDelete<void>(`/farm/work-order-photos/${encodeURIComponent(id)}`)

/** 照片内容（图片 inline；fetch + Bearer 返回 Blob） */
export const workOrderPhotoBlob = (id: string) =>
  fetchBlob(`/farm/work-order-photos/${encodeURIComponent(id)}/content`)

export interface ReportPdfPayload {
  /** 报表标题（页眉主标题） */
  title: string
  /** 副标题（筛选范围等） */
  subtitle?: string
  headers: string[]
  /** 页面聚合行（单元格允许 number，服务端按文本渲染） */
  rows: (string | number)[][]
  filename?: string
}

/**
 * PDF 报表导出（C6）：前端传已聚合的表头/行，服务端 OpenPDF 渲染并登记导出记录，
 * 返回 PDF Blob（application/pdf）。行数上限 2000，超出由服务端 400。
 */
export const exportReportPdf = (payload: ReportPdfPayload) =>
  postBlob('/system/export-pdf', payload)

/** 通用 Blob 保存（复用 <a download> 模式；返回真实文件名） */
export function saveBlob(filename: string, blob: Blob): void {
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 2000)
}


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
  fetchAllPages<LoginSessionRow>((query) =>
    callApi<PageLike<LoginSessionRow>>(systemLoginSessionsList({ query }), '/system/login-sessions'),
  )

/** 登录会话行（后端 system/login-sessions；无 account/name，只有 accountId） */
export interface LoginSessionRow {
  id: string
  accountId: string
  device: string
  client: string
  ip: string
  location: string
  current: boolean
  time: string
}

/** 登录审计行（`GET /system/audit-logs?logType=login`；账号不存在时 accountId 为空串） */
export interface LoginAuditRow {
  id: string
  accountId: string
  name: string
  action: string
  module: string
  ip: string
  time: string
  result: '成功' | '失败'
}

/**
 * 登录审计日志：固定按 `logType=login` 过滤。
 */
export const fetchLoginAuditLogs = async (): Promise<LoginAuditRow[]> => {
  const rows = await fetchAllPages<Record<string, unknown>>((query) =>
    callApi<PageLike<Record<string, unknown>>>(
      systemAuditLogsList({ query: { ...query, logType: 'login' } }),
      '/system/audit-logs',
    ),
  )
  return rows.map((row) => ({
    id: String(row.id ?? ''),
    accountId: row.accountId === null || row.accountId === undefined ? '' : String(row.accountId),
    name: String(row.name ?? ''),
    action: String(row.action ?? ''),
    module: String(row.module ?? ''),
    ip: String(row.ip ?? ''),
    time: String(row.time ?? ''),
    result: row.result === '失败' ? '失败' : '成功',
  }))
}

/**
 * 操作审计日志：固定按 `logType=operation` 过滤（登录记录见 `fetchLoginAuditLogs`）。
 */
export const fetchOperationLogs = async (): Promise<LogRecord[]> => {
  const rows = await fetchAllPages<Record<string, unknown>>((query) =>
    callApi<PageLike<Record<string, unknown>>>(
      systemAuditLogsList({ query: { ...query, logType: 'operation' } }),
      '/system/audit-logs',
    ),
  )
  // 后端已按 accountId 回填 account；历史行可能只有 accountId 或都为空
  return rows.map((row) => ({
    id: String(row.id ?? ''),
    account: String(row.account ?? row.accountId ?? '—'),
    name: String(row.name ?? ''),
    action: String(row.action ?? ''),
    module: String(row.module ?? ''),
    ip: String(row.ip ?? ''),
    time: String(row.time ?? ''),
    result: row.result === '失败' ? '失败' : '成功',
    detail: row.detail === null || row.detail === undefined ? '' : String(row.detail),
  }))
}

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

/** 字典项（全量；页面按 dictId 过滤） */
export const fetchDictItems = () =>
  fetchAllPages<DictItem>((query) =>
    callApi<PageLike<DictItem>>(systemDictItemsList({ query }), '/system/dict-items'),
  )

export const createDictItem = (payload: {
  dictId: number
  itemCode: string
  itemLabel: string
  sortNo: number
}) => apiPost<DictItem>('/system/dict-items', payload)

export const updateDictItem = (id: string, payload: Record<string, unknown>) =>
  apiPatch<DictItem>(`/system/dict-items/${encodeURIComponent(id)}`, payload)

export const deleteDictItem = (id: string) =>
  apiDelete<void>(`/system/dict-items/${encodeURIComponent(id)}`)

/** 角色已授权模块键 */
export const fetchRolePermissions = async (roleId: string): Promise<string[]> => {
  const rows = await apiGet<Array<{ permission?: string }>>(
    `/system/roles/${encodeURIComponent(roleId)}/permissions`,
  )
  return rows.map((row) => row.permission ?? '').filter(Boolean)
}

export const updateRolePermissions = (roleId: string, permissions: string[]) =>
  apiPut<void>(`/system/roles/${encodeURIComponent(roleId)}/permissions`, permissions)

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
 * 环境读数时序明细（页面按地块 / 设备 / 日期自行过滤）。
 */
export const fetchEnvReadings = () =>
  fetchAllPages<EnvReadingRow>((query) =>
    callApi<PageLike<EnvReadingRow>>(iotEnvReadingsList({ query }), '/iot/env-readings'),
  )

/**
 * 看板使用的聚合视图：在明细上按时间顺序抽出各指标数组。
 */
export const fetchEnvSeries = async (): Promise<EnvSeries> => {
  const rows = await fetchEnvReadings()
  type MetricKey =
    | 'temperature'
    | 'humidity'
    | 'soilTemperature'
    | 'soilMoisture'
    | 'co2'
    | 'light'
    | 'ph'
    | 'waterTemperature'
  const pick = (key: MetricKey) => rows.map((row) => Number(row[key] ?? 0))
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
 * 水电读数改为时序记录列表；按 period 升序，页面自行生成月份标签。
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
  const sorted = [...rows].sort((a, b) => String(a.period ?? '').localeCompare(String(b.period ?? '')))
  return {
    months: sorted.map((row) => row.period ?? ''),
    water: sorted.map((row) => Number(row.water ?? 0)),
    electric: sorted.map((row) => Number(row.electric ?? 0)),
  }
}

export const fetchSysInfo = async (): Promise<SysInfo> => {
  const raw = await callApi<Record<string, unknown>>(systemInfoList(), '/system/info')
  const num = (value: unknown) => (typeof value === 'number' ? value : 0)
  return {
    version: typeof raw?.version === 'string' ? raw.version : '',
    env: '',
    db: '',
    api: '',
    uptime: '',
    cpu: 0,
    memory: 0,
    disk: 0,
    onlineUsers: 0,
    mqttMessages: 0,
    apiCalls: 0,
    dbSize: num(raw?.databaseSizeMb),
  }
}

export const fetchScreenConfig = async (): Promise<ScreenConfig> =>
  (await callApi<ScreenConfig>(systemScreenConfigList(), '/system/screen-config')) as unknown as ScreenConfig

/** 溯源时间线（全量；页面按 batchId 过滤） */
export const fetchTraceTimeline = async (): Promise<TraceTimelineItem[]> =>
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

/**
 * 批量赋码。
 *
 * 后端端点为 `POST /trace/codes/assign`（body: batchId + count），
 * 没有「按批次列出单品码」的接口，因此不再提供 fetchTraceCodes。
 */
export const generateTraceCodes = (batchId: string | number, quantity: number) =>
  apiPost<TraceCode[]>('/trace/codes/assign', { batchId: Number(batchId), count: quantity })

/** 扫码入口（公开）：按单品码取详情 + 时间线，并累加扫码次数 */
export const fetchTraceByCode = (code: string) =>
  apiGet<TraceCodeResult>(`/trace/codes/${encodeURIComponent(code)}`)

/* ---------------- 控制域写操作 ---------------- */

/**
 * 管理端创建并下发启停命令（deviceId 为 devices.id）。
 *
 * 下发失败不会抛错：服务端返回 200 + status=失败 + resultMessage，
 * 调用方必须读 status 而不是把「请求成功」当成「指令成功」。
 */
export const createDeviceCommand = (payload: { deviceId: number; action: '启动' | '停止' }) =>
  callApi<DeviceCommand>(
    controlDeviceCommandsCreate({ body: payload }),
    '/control/device-commands',
  )

/** 管理端命令分页（用于展示下发状态） */
export const fetchDeviceCommands = (query: { page?: number; size?: number; deviceId?: number } = {}) =>
  callApi<{ records?: DeviceCommand[]; total?: number }>(
    controlDeviceCommandsList({ query: { page: query.page ?? 1, size: query.size ?? 100, deviceId: query.deviceId } }),
    '/control/device-commands',
  )

/** 写一条控制日志（仅历史/运维补录用；普通下发请走 createDeviceCommand） */
export const createControlLog = (payload: {
  deviceId: number
  action: string
  result: string
  operator?: string
}) => apiPost<unknown>('/control/device-control-logs', payload)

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

/** 写一条联动执行日志（strategyId 为 linkageStrategies.id） */
export const createLinkageLog = (payload: {
  strategyId: number
  detail: string
  result: '成功' | '失败'
}) => apiPost<unknown>('/control/linkage-logs', payload)

/* ---------------- 农户自助 ---------------- */

/**
 * 本人地块申报列表（`GET /farmer/plots`，仅当前登录农户）。
 *
 * 与 `fetchFarmerPlots` 的区别：后者是管理端审核用的全量列表（需要 FARM 权限），
 * 农户端读了会 403，也不能看到他人申报。
 */
export const fetchMyFarmerPlots = () =>
  fetchAllPages<FarmerPlot>((query) =>
    callApi<PageLike<FarmerPlot>>(farmerPlotsList({ query }), '/farmer/plots'),
  )

/** 提交地块申报：ownerId / 待审核 / 提交时间由服务端强制 */
export const createFarmerPlot = (payload: {
  name: string
  crop: string
  variety?: string
  area: number
  greenhouse?: string
  plantedAt?: string
  expectedHarvest?: string
  polygon?: unknown
}) =>
  callApi<FarmerPlot>(
    farmerPlotsCreate({ body: payload as unknown as FarmerPlotBody }),
    '/farmer/plots',
  ).then((row) => normalizeRow<FarmerPlot>(row))

/** 重新提交本人被驳回的申报：服务端强制回待审核并清空驳回原因 */
export const updateFarmerPlot = (id: string, payload: Record<string, unknown>) =>
  callApi<FarmerPlot>(
    farmerPlotsUpdate({
      path: { id: Number(id) },
      body: payload as unknown as FarmerPlotBody,
    }),
    '/farmer/plots',
  ).then((row) => normalizeRow<FarmerPlot>(row))

/**
 * 农户创建并下发启停命令：服务端校验设备所属地块在本人 plotScope 内。
 * 下发失败同样是 200 + status=失败，需读 resultMessage。
 */
export const createFarmerDeviceCommand = (payload: { deviceId: number; action: '启动' | '停止' }) =>
  callApi<DeviceCommand>(
    farmerDeviceCommandsCreate({ body: payload }),
    '/farmer/device-commands',
  )

/** 农户本人地块范围内的命令分页 */
export const fetchFarmerDeviceCommands = (query: { page?: number; size?: number } = {}) =>
  callApi<{ records?: DeviceCommand[]; total?: number }>(
    farmerDeviceCommandsList({ query: { page: query.page ?? 1, size: query.size ?? 100 } }),
    '/farmer/device-commands',
  )

/** 写一条工单执行记录（GPS 打卡 / 工时与农资用量） */
export const createWorkOrderExecution = (payload: {
  workOrderId: number
  type: string
  checkinTime?: string
  lat?: number
  lng?: number
  distanceNum?: number
  distanceUnit?: string
  hours?: number
  /** 农资（materials.id），后端为 BIGINT，必须传 number */
  materialId?: number
  materialName?: string
  amount?: number
  amountUnit?: string
}) =>
  callApi<WorkOrderExecution>(
    farmWorkOrderExecutionsCreate({ body: payload }),
    '/farm/work-order-executions',
  ).then((row) => normalizeRow<WorkOrderExecution>(row))

/**
 * 扫码录入：采收记录 + 溯源批次一次事务写入。
 *
 * 批次号由服务端发号（前端输入不再作为批次号）；返回的是`批次`本身。
 * 分成两次调用时，中间失败会留下「有采收、没批次」的孤儿数据，溯源页查不到。
 */
export const submitTraceScan = (payload: {
  plotId: number
  crop?: string
  variety?: string
  weight: number
  weightUnit?: string
  grade: string
  harvestedAt?: string
  origin?: string
  operator?: string
}) => apiPost<TraceBatch>('/farmer/trace-submissions', payload)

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

/** 更新大屏配置（单例） */
export const updateScreenConfig = (payload: Record<string, unknown>) =>
  apiPatch<ScreenConfig>('/system/screen-config', payload)

/** 登记一次导出（status / 操作人、时间由服务端补齐，status 列有 CHECK 约束） */
export const createExportRecord = (payload: {
  name: string
  format: string
  rows: number
  time?: string
  operator?: string
  status?: string
}) => apiPost<{ status?: string }>('/system/export-records', payload)

/** 上传文件（multipart 字段 file）：真正落盘 + 落库，返回元数据 */
export const uploadFile = (file: File) =>
  callApi<FileRecord>(systemFilesUploadCreate({ body: { file } }), '/system/files/upload').then((row) =>
    normalizeRow<FileRecord>(row),
  )

/** 下载/预览文件内容（fetch + Bearer，返回 Blob；401 仍广播过期事件） */
export const downloadFileBlob = (id: string) =>
  fetchBlob(`/system/files/${encodeURIComponent(id)}/content`)
