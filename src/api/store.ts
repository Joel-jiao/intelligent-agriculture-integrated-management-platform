/**
 * 业务数据仓库
 *
 * 唯一数据来源：后端接口（src/api/endpoints.ts）。这里不保存任何业务数据，
 * 只有空容器；数据由「按需加载」机制（ensureLoaded）从后端拉取并「就地填充」，
 * 从而保持导出引用的稳定性，页面可以直接 import 使用。
 *
 * 按需加载策略：每个集合在 loaders 注册表中登记「拉取 + 填充」两步；
 * 页面（经由路由 meta.data）声明自己需要的集合，首次进入时加载并缓存，
 * 重复进入不再请求。后端不可用时该集合保持空态、状态置为 error，
 * 由全局提示条 / 页面自行呈现错误，而非整站卡在准入层。
 */
import { computed, reactive } from 'vue'
import {
  DETAIL_ENDPOINTS,
  fetchAlarms,
  fetchBackups,
  fetchBatches,
  fetchCameras,
  fetchDetailRows,
  fetchDictTypes,
  fetchDevices,
  fetchEnvSeries,
  fetchFarmerPlots,
  fetchFiles,
  fetchHarvests,
  fetchInspections,
  fetchIrrigationSummary,
  fetchLoginLogs,
  fetchMyLoginLogs,
  fetchMyOperationLogs,
  fetchMyProfile,
  fetchMaterials,
  fetchMessages,
  fetchMonthlyReport,
  fetchOpenApis,
  fetchOperationLogs,
  fetchPark,
  fetchPesticideLedger,
  fetchPlotAudits,
  fetchPlots,
  fetchQualityOverview,
  fetchRecalls,
  fetchRoles,
  fetchScreenConfig,
  fetchSystemSettings,
  fetchSupWarnings,
  fetchSysInfo,
  fetchTenants,
  fetchTraceDetail,
  fetchTraceTimeline,
  fetchUsers,
  fetchWaterElectric,
  fetchWeather,
  fetchWorkOrders,
} from './endpoints'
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
  TraceDetail,
  TraceTimelineItem,
  WaterElectric,
  WeatherInfo,
  WorkOrder,
} from '@/data/types'

export type BackendStatus = 'idle' | 'loading' | 'ready' | 'error'

/** 全局后端健康信号：非阻断，供顶部提示条使用（不再拦截页面渲染） */
export const backend = reactive<{
  status: BackendStatus
  error: string
  pending: number
}>({
  status: 'idle',
  error: '',
  pending: 0,
})

/* ------------------------------------------------------------------ *
 * 数据容器：引用稳定，加载后就地填充
 * ------------------------------------------------------------------ */

export const park = reactive<ParkInfo>({
  name: '',
  shortName: '',
  location: '',
  area: 0,
  plots: 0,
  farmers: 0,
  manager: '',
})

export const weather = reactive<WeatherInfo>({
  temperature: 0,
  humidity: 0,
  condition: '',
  wind: '',
  rainfall: 0,
  forecast: [],
})

export const sysInfo = reactive<SysInfo>({
  version: '',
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
})

export const qualityOverview = reactive<QualityOverview>({
  passRate: 0,
  inspectedBatches: 0,
  qualified: 0,
  unqualified: 0,
  recalls: 0,
  pesticideChecks: 0,
  trend: [],
  categories: [],
})

export const traceDetail = reactive<TraceDetail>({
  batchNo: '',
  crop: '',
  variety: '',
  origin: '',
  grade: '',
  weight: '',
  harvestedAt: '',
  farmer: '',
  plot: '',
  scans: 0,
  inspect: {
    reportNo: '',
    agency: '',
    testedAt: '',
    pesticide: '',
    heavyMetal: '',
    conclusion: '',
  },
})

/** 系统设置（备份策略等）；空表时后端返回默认值 */
export const systemSettings = reactive<{ backupEnabled: boolean; backupFrequency: string; backupKeep: number }>({
  backupEnabled: true,
  backupFrequency: '每日',
  backupKeep: 30,
})

export const screenConfig = reactive<ScreenConfig>({
  sections: [],
  interval: 0,
  theme: '',
  resolution: '',
  defaultScope: '',
})

export const envSeries = reactive<EnvSeries>({
  labels: [],
  temperature: [],
  humidity: [],
  soilTemperature: [],
  soilMoisture: [],
  co2: [],
  light: [],
  ph: [],
  waterTemperature: [],
})

export const waterElectric = reactive<WaterElectric>({
  months: [],
  water: [],
  electric: [],
})

/** 环境曲线时间轴（由 envSeries.labels 同步，独立导出以兼容页面用法） */
export const envLabels: string[] = reactive<string[]>([])

export const plots: Plot[] = reactive<Plot[]>([])
export const cameras: Camera[] = reactive<Camera[]>([])
export const devices: Device[] = reactive<Device[]>([])
export const alarms: Alarm[] = reactive<Alarm[]>([])
export const workOrders: WorkOrder[] = reactive<WorkOrder[]>([])
export const materials: Material[] = reactive<Material[]>([])
export const harvests: HarvestRecord[] = reactive<HarvestRecord[]>([])
export const batches: TraceBatch[] = reactive<TraceBatch[]>([])
export const inspections: InspectReport[] = reactive<InspectReport[]>([])
export const recalls: RecallRecord[] = reactive<RecallRecord[]>([])
export const users: SysUser[] = reactive<SysUser[]>([])
export const roles: Role[] = reactive<Role[]>([])
export const loginLogs: LogRecord[] = reactive<LogRecord[]>([])
/** 本人登录日志（个人中心展示，按令牌账号过滤） */
export const myLoginLogs: LogRecord[] = reactive<LogRecord[]>([])
/** 本人操作日志（监管端个人中心展示，按令牌账号过滤；不需要 logs 权限） */
export const myOperationLogs: LogRecord[] = reactive<LogRecord[]>([])
/**
 * 本人用户档案（`GET /system/me`）。
 *
 * 与 `users` 集合的区别：`users` 是「用户管理」权限才能读的全量列表（监管端读会 403），
 * 这里恒为当前令牌账号那一行，登录即可读，供个人中心使用。
 */
export const myProfile = reactive<Partial<SysUser>>({})
export const operationLogs: LogRecord[] = reactive<LogRecord[]>([])
export const backups: BackupRecord[] = reactive<BackupRecord[]>([])
export const openApis: OpenApi[] = reactive<OpenApi[]>([])
export const files: FileRecord[] = reactive<FileRecord[]>([])
export const supWarnings: SupWarning[] = reactive<SupWarning[]>([])
export const messages: MessageItem[] = reactive<MessageItem[]>([])
export const monthlyReport: MonthlyReportRow[] = reactive<MonthlyReportRow[]>([])
export const traceTimeline: TraceTimelineItem[] = reactive<TraceTimelineItem[]>([])
export const pesticideLedger: PesticideLedgerRow[] = reactive<PesticideLedgerRow[]>([])
export const tenants: Tenant[] = reactive<Tenant[]>([])
export const plotAudits: PlotAudit[] = reactive<PlotAudit[]>([])
export const farmerPlots: FarmerPlot[] = reactive<FarmerPlot[]>([])
export const dictTypes: DictType[] = reactive<DictType[]>([])

/* ---------- 页面级明细记录：结构由使用页面声明，数据同样只来自后端 ---------- */

export const loginDevices = reactive<unknown[]>([])
export const controlLogs = reactive<unknown[]>([])
export const linkageStrategies = reactive<unknown[]>([])
export const linkageLogs = reactive<unknown[]>([])
export const deviceOpRecords = reactive<unknown[]>([])
export const workOrderCheckins = reactive<unknown[]>([])
export const workOrderUsages = reactive<unknown[]>([])
export const opApiKeys = reactive<unknown[]>([])
export const opSessions = reactive<unknown[]>([])
export const serviceHealth = reactive<unknown[]>([])
export const exportRecords = reactive<unknown[]>([])
export const videoReplays = reactive<unknown[]>([])
export const irrigationPlots = reactive<unknown[]>([])

export const irrigationSummary = reactive<{
  todayWater: number
  todayArea: number
  savingRate: number
}>({ todayWater: 0, todayArea: 0, savingRate: 0 })

/** 把后端返回的明细行复制成页面可自由编辑的副本（页面自行声明行类型） */
export function cloneRows<T>(rows: unknown): T[] {
  return JSON.parse(JSON.stringify(rows ?? [])) as T[]
}

/* ------------------------------------------------------------------ *
 * 就地填充工具：保证已导出的引用不失效
 * ------------------------------------------------------------------ */

function fillArray<T>(target: T[], source: T[] | null | undefined) {
  target.splice(0, target.length, ...(source ?? []))
}

function fillObject<T extends object>(target: T, source: Partial<T> | null | undefined) {
  for (const key of Object.keys(target)) {
    delete (target as Record<string, unknown>)[key]
  }
  if (source) Object.assign(target, source)
}

/**
 * 单例接口在「无数据」时后端返回 200 + 空响应体，request() 会得到 undefined。
 * 此时保留容器里的空默认值（'' / 0 / []），既避免 TypeError，也让页面呈现空态而非崩溃。
 */
function fillObjectIfPresent<T extends object>(target: T, source: Partial<T> | null | undefined) {
  if (source && typeof source === 'object') fillObject(target, source)
}

/** 清空所有容器（后端不可用时不留任何残留数据） */
function clearAll() {
  fillArray(plots, [])
  fillArray(cameras, [])
  fillArray(devices, [])
  fillArray(alarms, [])
  fillArray(workOrders, [])
  fillArray(materials, [])
  fillArray(harvests, [])
  fillArray(batches, [])
  fillArray(inspections, [])
  fillArray(recalls, [])
  fillArray(users, [])
  fillArray(roles, [])
  fillArray(loginLogs, [])
  fillArray(myLoginLogs, [])
  fillArray(myOperationLogs, [])
  fillObject(myProfile, null)
  fillArray(operationLogs, [])
  fillArray(backups, [])
  fillArray(openApis, [])
  fillArray(files, [])
  fillArray(supWarnings, [])
  fillArray(messages, [])
  fillArray(monthlyReport, [])
  fillArray(traceTimeline, [])
  fillArray(pesticideLedger, [])
  fillArray(tenants, [])
  fillArray(plotAudits, [])
  fillArray(farmerPlots, [])
  fillArray(dictTypes, [])
  fillArray(envLabels, [])
  fillArray(loginDevices, [])
  fillArray(controlLogs, [])
  fillArray(linkageStrategies, [])
  fillArray(linkageLogs, [])
  fillArray(deviceOpRecords, [])
  fillArray(workOrderCheckins, [])
  fillArray(workOrderUsages, [])
  fillArray(opApiKeys, [])
  fillArray(opSessions, [])
  fillArray(serviceHealth, [])
  fillArray(exportRecords, [])
  fillArray(videoReplays, [])
  fillArray(irrigationPlots, [])
  fillObject(irrigationSummary, null)
  fillObject(park, null)
  fillObject(weather, null)
  fillObject(sysInfo, null)
  fillObject(qualityOverview, null)
  fillObject(traceDetail, null)
  fillObject(screenConfig, null)
  fillObject(systemSettings, null)
  fillObject(envSeries, null)
  fillObject(waterElectric, null)
}

/* ------------------------------------------------------------------ *
 * 集合装载注册表：每个集合登记「拉取 + 填充」两步
 * ------------------------------------------------------------------ */

type Loader = { load: () => Promise<unknown>; fill: (data: unknown) => void }

/** 集合键名（与路由 meta.data 中的字符串一一对应） */
export type DataKey =
  | 'park'
  | 'weather'
  | 'sysInfo'
  | 'qualityOverview'
  | 'traceDetail'
  | 'screenConfig'
  | 'systemSettings'
  | 'envSeries'
  | 'waterElectric'
  | 'plots'
  | 'cameras'
  | 'devices'
  | 'alarms'
  | 'workOrders'
  | 'materials'
  | 'harvests'
  | 'batches'
  | 'inspections'
  | 'recalls'
  | 'users'
  | 'roles'
  | 'loginLogs'
  | 'myLoginLogs'
  | 'myOperationLogs'
  | 'myProfile'
  | 'operationLogs'
  | 'backups'
  | 'openApis'
  | 'files'
  | 'supWarnings'
  | 'messages'
  | 'monthlyReport'
  | 'traceTimeline'
  | 'pesticideLedger'
  | 'tenants'
  | 'plotAudits'
  | 'farmerPlots'
  | 'dictTypes'
  | 'loginDevices'
  | 'controlLogs'
  | 'linkageStrategies'
  | 'linkageLogs'
  | 'deviceOpRecords'
  | 'workOrderCheckins'
  | 'workOrderUsages'
  | 'opApiKeys'
  | 'opSessions'
  | 'serviceHealth'
  | 'exportRecords'
  | 'videoReplays'
  | 'irrigationPlots'
  | 'irrigationSummary'

const loaders: Record<DataKey, Loader> = {
  /* 单对象 / 聚合型 */
  park: { load: fetchPark, fill: (d) => fillObjectIfPresent(park, d as ParkInfo) },
  weather: { load: fetchWeather, fill: (d) => fillObjectIfPresent(weather, d as WeatherInfo) },
  sysInfo: { load: fetchSysInfo, fill: (d) => fillObjectIfPresent(sysInfo, d as SysInfo) },
  qualityOverview: {
    load: fetchQualityOverview,
    fill: (d) => fillObjectIfPresent(qualityOverview, d as QualityOverview),
  },
  traceDetail: { load: () => fetchTraceDetail(), fill: (d) => fillObjectIfPresent(traceDetail, d as TraceDetail) },
  screenConfig: {
    load: fetchScreenConfig,
    fill: (d) => fillObjectIfPresent(screenConfig, d as ScreenConfig),
  },
  systemSettings: {
    load: fetchSystemSettings,
    fill: (d) => fillObjectIfPresent(systemSettings, d as typeof systemSettings),
  },
  envSeries: {
    load: fetchEnvSeries,
    fill: (d) => {
      fillObjectIfPresent(envSeries, d as EnvSeries)
      fillArray(envLabels, (d as EnvSeries | undefined)?.labels ?? [])
    },
  },
  waterElectric: {
    load: fetchWaterElectric,
    fill: (d) => fillObjectIfPresent(waterElectric, d as WaterElectric),
  },

  /* 集合型 */
  plots: { load: fetchPlots, fill: (d) => fillArray(plots, d as Plot[]) },
  cameras: { load: fetchCameras, fill: (d) => fillArray(cameras, d as Camera[]) },
  devices: { load: fetchDevices, fill: (d) => fillArray(devices, d as Device[]) },
  alarms: { load: fetchAlarms, fill: (d) => fillArray(alarms, d as Alarm[]) },
  workOrders: { load: fetchWorkOrders, fill: (d) => fillArray(workOrders, d as WorkOrder[]) },
  materials: { load: fetchMaterials, fill: (d) => fillArray(materials, d as Material[]) },
  harvests: { load: fetchHarvests, fill: (d) => fillArray(harvests, d as HarvestRecord[]) },
  batches: { load: fetchBatches, fill: (d) => fillArray(batches, d as TraceBatch[]) },
  inspections: { load: fetchInspections, fill: (d) => fillArray(inspections, d as InspectReport[]) },
  recalls: { load: fetchRecalls, fill: (d) => fillArray(recalls, d as RecallRecord[]) },
  users: { load: fetchUsers, fill: (d) => fillArray(users, d as SysUser[]) },
  roles: { load: fetchRoles, fill: (d) => fillArray(roles, d as Role[]) },
  loginLogs: { load: fetchLoginLogs, fill: (d) => fillArray(loginLogs, d as LogRecord[]) },
  myLoginLogs: { load: fetchMyLoginLogs, fill: (d) => fillArray(myLoginLogs, d as LogRecord[]) },
  myOperationLogs: {
    load: fetchMyOperationLogs,
    fill: (d) => fillArray(myOperationLogs, d as LogRecord[]),
  },
  myProfile: { load: fetchMyProfile, fill: (d) => fillObjectIfPresent(myProfile, d as SysUser) },
  operationLogs: { load: fetchOperationLogs, fill: (d) => fillArray(operationLogs, d as LogRecord[]) },
  backups: { load: fetchBackups, fill: (d) => fillArray(backups, d as BackupRecord[]) },
  openApis: { load: fetchOpenApis, fill: (d) => fillArray(openApis, d as OpenApi[]) },
  files: { load: fetchFiles, fill: (d) => fillArray(files, d as FileRecord[]) },
  supWarnings: { load: fetchSupWarnings, fill: (d) => fillArray(supWarnings, d as SupWarning[]) },
  messages: { load: fetchMessages, fill: (d) => fillArray(messages, d as MessageItem[]) },
  monthlyReport: { load: fetchMonthlyReport, fill: (d) => fillArray(monthlyReport, d as MonthlyReportRow[]) },
  traceTimeline: { load: () => fetchTraceTimeline(), fill: (d) => fillArray(traceTimeline, d as TraceTimelineItem[]) },
  pesticideLedger: {
    load: fetchPesticideLedger,
    fill: (d) => fillArray(pesticideLedger, d as PesticideLedgerRow[]),
  },
  tenants: { load: fetchTenants, fill: (d) => fillArray(tenants, d as Tenant[]) },
  plotAudits: { load: fetchPlotAudits, fill: (d) => fillArray(plotAudits, d as PlotAudit[]) },
  farmerPlots: { load: fetchFarmerPlots, fill: (d) => fillArray(farmerPlots, d as FarmerPlot[]) },
  dictTypes: { load: fetchDictTypes, fill: (d) => fillArray(dictTypes, d as DictType[]) },

  /* 页面级明细记录（结构由页面声明，这里只做搬运） */
  loginDevices: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.loginDevices), fill: (d) => fillArray(loginDevices, d as unknown[]) },
  controlLogs: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.controlLogs), fill: (d) => fillArray(controlLogs, d as unknown[]) },
  linkageStrategies: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.linkageStrategies), fill: (d) => fillArray(linkageStrategies, d as unknown[]) },
  linkageLogs: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.linkageLogs), fill: (d) => fillArray(linkageLogs, d as unknown[]) },
  deviceOpRecords: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.deviceOpRecords), fill: (d) => fillArray(deviceOpRecords, d as unknown[]) },
  workOrderCheckins: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.workOrderCheckins), fill: (d) => fillArray(workOrderCheckins, d as unknown[]) },
  workOrderUsages: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.workOrderUsages), fill: (d) => fillArray(workOrderUsages, d as unknown[]) },
  opApiKeys: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.opApiKeys), fill: (d) => fillArray(opApiKeys, d as unknown[]) },
  opSessions: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.opSessions), fill: (d) => fillArray(opSessions, d as unknown[]) },
  serviceHealth: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.serviceHealth), fill: (d) => fillArray(serviceHealth, d as unknown[]) },
  exportRecords: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.exportRecords), fill: (d) => fillArray(exportRecords, d as unknown[]) },
  videoReplays: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.videoReplays), fill: (d) => fillArray(videoReplays, d as unknown[]) },
  irrigationPlots: { load: () => fetchDetailRows(DETAIL_ENDPOINTS.irrigationPlots), fill: (d) => fillArray(irrigationPlots, d as unknown[]) },
  irrigationSummary: {
    load: fetchIrrigationSummary,
    fill: (d) => fillObject(irrigationSummary, d as { todayWater: number; todayArea: number; savingRate: number }),
  },
}

/* ------------------------------------------------------------------ *
 * 按需加载：inflight 去重 + loaded 缓存 + 每集合状态
 * ------------------------------------------------------------------ */

type LoadStatus = 'idle' | 'loading' | 'ready' | 'error'

const loadState = reactive<Record<string, { status: LoadStatus; error: string }>>({})
const inflight = new Map<string, Promise<void>>()
const loaded = new Set<string>()

/** 缓存有效期：超过后下次 ensureLoaded 会重新拉取，避免「永久缓存」导致新数据看不到 */
const CACHE_TTL_MS = 60_000
const loadedAt = new Map<string, number>()

function keyState(key: string): { status: LoadStatus; error: string } {
  let st = loadState[key]
  if (!st) {
    st = reactive({ status: 'idle' as LoadStatus, error: '' })
    loadState[key] = st
  }
  return st
}

async function loadOne(key: string): Promise<void> {
  const loader = loaders[key as DataKey]
  if (!loader) return
  if (loaded.has(key)) {
    const since = loadedAt.get(key) ?? 0
    if (Date.now() - since < CACHE_TTL_MS) return
    loaded.delete(key) // 缓存已过期，允许重新拉取
  }

  const existing = inflight.get(key)
  if (existing) return existing

  const st = keyState(key)
  st.status = 'loading'
  st.error = ''
  backend.pending += 1
  backend.status = 'loading'

  const task = (async () => {
    try {
      const data = await loader.load()
      loader.fill(data)
      loaded.add(key)
      loadedAt.set(key, Date.now())
      st.status = 'ready'
      st.error = ''
    } catch (error) {
      st.status = 'error'
      st.error = error instanceof Error ? error.message : '加载失败'
    } finally {
      inflight.delete(key)
      backend.pending -= 1
      recomputeBackendStatus()
    }
  })()

  inflight.set(key, task)
  return task
}

/** 依据所有集合的加载状态重算全局后端状态（有任一失败即 error，不再随最后完成的请求跳变） */
function recomputeBackendStatus() {
  if (backend.pending > 0) {
    backend.status = 'loading'
    return
  }
  const states = Object.values(loadState)
  const firstError = states.find((s) => s.status === 'error')
  if (firstError) {
    backend.status = 'error'
    backend.error = firstError.error ?? ''
    return
  }
  backend.status = states.some((s) => s.status === 'ready') ? 'ready' : 'idle'
  backend.error = ''
}

/** 仅重试加载失败的集合（不再对成功的集合发越权请求） */
export function retryFailed(): Promise<void> {
  const failedKeys = Object.entries(loadState)
    .filter(([, st]) => st.status === 'error')
    .map(([key]) => key as DataKey)
  return reloadData(failedKeys.length > 0 ? failedKeys : undefined)
}

/** 按需加载并缓存指定集合（幂等：已加载/加载中不会重复请求） */
export function ensureLoaded(keys: DataKey | DataKey[]): Promise<void> {
  const list = Array.isArray(keys) ? keys : [keys]
  return Promise.all(list.map((key) => loadOne(key))).then(() => undefined)
}

/** 强制重新拉取（写操作后刷新 / 失败重试）；不传则重载全部 */
export function reloadData(keys?: DataKey[]): Promise<void> {
  const list = keys ?? (Object.keys(loaders) as DataKey[])
  for (const key of list) {
    loaded.delete(key)
    loadedAt.delete(key)
  }
  return ensureLoaded(list)
}

/** 清空所有容器与加载缓存（全部退出登录后调用，避免残留上一账号的数据） */
export function resetData(): void {
  clearAll()
  loaded.clear()
  loadedAt.clear()
  inflight.clear()
  for (const key of Object.keys(loadState)) {
    const st = loadState[key]
    if (!st) continue
    st.status = 'idle'
    st.error = ''
  }
  backend.status = 'idle'
  backend.error = ''
  backend.pending = 0
}

/** 供页面读取一组集合的加载状态（loading / ready / error），用于呈现局部加载态 */
export function useLoadStatus(keys: DataKey[]) {
  return computed<LoadStatus>(() => {
    const states = keys.map((key) => keyState(key).status)
    if (states.includes('error')) return 'error'
    if (states.includes('loading')) return 'loading'
    if (states.length > 0 && states.every((s) => s === 'ready')) return 'ready'
    return 'idle'
  })
}

/* ------------------------------------------------------------------ *
 * 公开数据加载（无需登录）：供登录页 / 溯源 H5 / 业务端总览使用
 * 不设置 backend.status，失败静默降级为空数据
 * ------------------------------------------------------------------ */

let publicInflight: Promise<void> | null = null

/**
 * 公开数据加载（无需登录）：供登录页 / 业务端总览使用。
 *
 * 2026-12-01 收窄：后端公开白名单只保留 `park/overview`、`system/info` 与
 * `trace/codes/{code}`，地块、批次、检测报告不再匿名可读。
 * 溯源 H5 改为按码请求（见 `fetchTraceByCode`），因此这里不再预载业务数据。
 */
export function loadPublicData(): Promise<void> {
  if (publicInflight) return publicInflight

  publicInflight = (async () => {
    try {
      const [parkData, sysInfoData] = await Promise.all([fetchPark(), fetchSysInfo()])
      fillObjectIfPresent(park, parkData)
      fillObjectIfPresent(sysInfo, sysInfoData)
    } catch {
      // 公开数据加载失败不阻塞（未登录用户仅看到空数据兜底）
    } finally {
      publicInflight = null
    }
  })()

  return publicInflight
}

/* ------------------------------------------------------------------ *
 * 派生查询
 * ------------------------------------------------------------------ */

export function findPlot(id: string): Plot | undefined {
  return plots.find((item) => item.id === id)
}

export function plotName(id: string): string {
  return findPlot(id)?.name ?? id
}
