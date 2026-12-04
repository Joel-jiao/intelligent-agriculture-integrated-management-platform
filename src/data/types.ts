/**
 * 地块边界顶点
 *
 * 真实 GIS 数据以 lng / lat（WGS84）为准；x / y 是历史虚拟画布坐标，
 * 新数据由经纬度反算得到，保留是为了兼容仍按像素取值的旧代码（见 utils/geo.ts）。
 */
export interface MapPoint {
  x: number
  y: number
  lng?: number
  lat?: number
}

export interface Plot {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  code: string
  name: string
  crop: string
  variety: string
  area: number
  greenhouse: string
  stage: string
  soil: string
  manager: string
  plantedAt: string
  expectedHarvest: string
  status: '正常' | '预警' | '休耕'
  color: string
  polygon: MapPoint[]
}

export type DeviceType = '水泵' | '风机' | '卷帘' | '补光灯' | '电磁阀' | '传感器' | '摄像头' | '网关'

export interface Device {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  type: DeviceType
  plotId: string
  status: '在线' | '离线' | '故障'
  running: boolean
  lastSeen: string
  protocol: string
  power: number
  battery?: number
  /** MQTT 上报主题（2026-12-02 新增列） */
  topic?: string | null
  /** 采集周期（秒） */
  collectInterval?: number
}

export type AlarmLevel = '紧急' | '重要' | '一般'
export type AlarmStatus = '待确认' | '处置中' | '已归档'

export interface Alarm {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  level: AlarmLevel
  title: string
  source: string
  device: string
  plot: string
  createdAt: string
  status: AlarmStatus
  value: string
  threshold: string
  handler: string
}

export type WorkStatus = '待接单' | '进行中' | '待验收' | '已完成'

export interface WorkOrder {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  title: string
  plot: string
  crop: string
  type: string
  assignee: string
  phone: string
  createdAt: string
  deadline: string
  status: WorkStatus
  priority: '高' | '中' | '低'
  progress: number
  requirement: string
}

export interface Material {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  category: '种子' | '化肥' | '农药' | '农膜' | '工具'
  unit: string
  stock: number
  safeStock: number
  supplier: string
  batchNo: string
  updatedAt: string
}

export interface TraceBatch {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  batchNo: string
  plot: string
  crop: string
  variety: string
  plantedAt: string
  harvestedAt: string
  weight: number
  grade: string
  status: '已赋码' | '待赋码' | '已召回'
  qrCount: number
  scans: number
}

export interface InspectReport {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  batchNo: string
  crop: string
  reportNo: string
  agency: string
  testedAt: string
  pesticide: string
  heavyMetal: string
  result: '合格' | '不合格'
  file: string
}

export interface RecallRecord {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  batchNo: string
  crop: string
  reason: string
  level: '一级' | '二级'
  createdAt: string
  affected: number
  recovered: number
  status: '通知中' | '召回中' | '已完成'
}

export interface SysUser {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  account: string
  name: string
  role: string
  phone: string
  plotScope: string
  status: '启用' | '停用'
  lastLogin: string
  createdAt: string
  /** 个人资料（2026-12-01 新增列，可能为 null） */
  email?: string | null
  department?: string | null
  position?: string | null
  office?: string | null
  dutyPhone?: string | null
  bio?: string | null
  /** 会话超时（分钟），登录时决定令牌有效期 */
  sessionTimeout?: number
  notifySms?: boolean
  notifyWeekly?: boolean
  notifyAlarm?: boolean
  /** 监管端：所属单位 / 管辖范围 / 办公地址 / 职责说明 */
  unit?: string | null
  jurisdiction?: string | null
  address?: string | null
  remark?: string | null
}

export interface Role {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  code: string
  members: number
  description: string
  permissions: string[]
}

export interface LogRecord {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  account: string
  name: string
  action: string
  module: string
  ip: string
  time: string
  result: '成功' | '失败'
  detail?: string
}

export interface OpenApi {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  path: string
  method: 'GET' | 'POST' | 'PUT'
  target: string
  enabled: boolean
  calls: number
  updatedAt: string
  key: string
}

export interface FileRecord {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  type: '图片' | '文档' | '视频'
  size: string
  uploader: string
  uploadedAt: string
  url: string
}

export interface SupWarning {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  title: string
  type: '质量异常' | '农事违规' | '设备告警' | '台账缺失'
  entity: string
  level: '高' | '中' | '低'
  createdAt: string
  status: '待处理' | '处理中' | '已办结'
}

export interface MessageItem {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  title: string
  body: string
  time: string
  level: '紧急' | '重要' | '一般'
  read: boolean
  from: string
}

export type AuditStatus = '待审核' | '已通过' | '已驳回'

export interface PlotAudit {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  plotCode: string
  plotName: string
  crop: string
  variety: string
  area: number
  greenhouse: string
  submitBy: string
  farmerId: string
  submittedAt: string
  status: AuditStatus
  boundaryClosed: boolean
  polygon: MapPoint[]
  rejectReason?: string
}

/* ---------- 以下为聚合类接口返回结构（园区概览、系统信息、统计看板等） ---------- */

export interface ParkInfo {
  name: string
  shortName: string
  location: string
  area: number
  plots: number
  farmers: number
  manager: string
}

export interface SysInfo {
  version: string
  env: string
  db: string
  api: string
  uptime: string
  cpu: number
  memory: number
  disk: number
  onlineUsers: number
  mqttMessages: number
  apiCalls: number
  /** 数据库实时体积（MB），由后端 information_schema 计算；取不到时该字段缺失 */
  dbSize?: number
}

export interface TraceInspect {
  reportNo: string
  agency: string
  testedAt: string
  pesticide: string
  heavyMetal: string
  conclusion: string
}

/** 单品溯源码：一物一码，扫码次数按码累计 */
export interface TraceCode {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  code: string
  batchNo: string
  seq: number
  status: '已赋码' | '已打印' | '已作废'
  scans: number
  printedAt: string
  createdAt: string
}

/** 扫码溯源结果：详情 + 批次时间线（单次公开请求返回） */
export interface TraceCodeResult {
  batchNo: string
  crop: string
  variety: string
  origin: string
  grade: string
  weight: string
  harvestedAt: string
  farmer: string
  plot: string
  scans: number
  inspect: TraceInspect
  /** 以下字段由后端按批次补齐 */
  plantedAt?: string
  plotName?: string
  qrCount?: number
  weightKg?: number
  status?: string
  code: string
  codeScans: number
  seq: number
  timeline: TraceTimelineItem[]
}

/** 权限模块项（角色权限矩阵用，由后端统一下发） */
export interface PermissionModuleItem {
  key: string
  label: string
  group: string
}

export interface TraceTimelineItem {
  date: string
  title: string
  desc: string
}

export interface ScreenSection {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  name: string
  icon: string
  enabled: boolean
}

export interface ScreenConfig {
  sections: ScreenSection[]
  interval: number
  theme: string
  resolution: string
  defaultScope: string
}

export interface EnvSeries {
  labels: string[]
  temperature: number[]
  humidity: number[]
  soilTemperature: number[]
  soilMoisture: number[]
  co2: number[]
  light: number[]
  ph: number[]
  waterTemperature: number[]
}

export interface WaterElectric {
  months: string[]
  water: number[]
  electric: number[]
}

export interface PesticideLedgerRow {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  date: string
  plot: string
  crop: string
  name: string
  amount: string
  operator: string
  method: string
  safetyDays: number
  compliant: boolean
  note?: string
}

export interface DictItem {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  code: string
  name: string
  sort: number
  status: '启用' | '停用'
  note: string
}

export interface DictType {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  code: string
  name: string
  desc: string
  items: DictItem[]
}

export interface FarmerPlot {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 提交人登录账号：新提交的地块还没有正式地块号，靠它判断归属 */
  ownerAccount?: string
  /** 审核通过后回填的正式地块号（plots.id）；历史数据等于 id */
  plotId?: string
  name: string
  crop: string
  variety: string
  area: number
  greenhouse: string
  plantedAt: string
  expectedHarvest: string
  auditStatus: AuditStatus
  rejectReason?: string
  deviceCount: number
  envTemp: number
  envHumidity: number
  polygon: MapPoint[]
}
