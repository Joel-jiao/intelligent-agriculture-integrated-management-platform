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

export type DeviceType =
  | '传感器'
  | '摄像头'
  | '灌溉'
  | '控制器'
  | '气象站'
  /**
   * @deprecated 旧枚举值，后端 `devices.type` 的 CHECK 已不允许；
   * 仅为未适配批次（1.4.5 / 1.4.7）保留编译兼容，新页面不得使用。
   */
  | '水泵'
  | '风机'
  | '卷帘'
  | '补光灯'
  | '电磁阀'
  | '网关'

export interface Device {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 设备业务编号（后端 `devices.no`，如 DEV-101 / CAM-01） */
  no?: string
  name: string
  type: DeviceType
  plotId: string
  status: '在线' | '离线' | '故障'
  /**
   * @deprecated 后端已删除 `devices.running` 列，运行语义由 `status` 表达；
   * 仅为未适配批次保留，1.4.7 清理。
   */
  running?: boolean
  lastSeen: string
  protocol: string
  power: number
  battery?: number
  /** MQTT 上报主题（2026-12-02 新增列） */
  topic?: string | null
  /** 采集周期（秒） */
  collectInterval?: number
  /** 分辨率（仅摄像头，后端 devices.resolution） */
  resolution?: string | null
}

export type AlarmLevel = '紧急' | '重要' | '一般'
export type AlarmStatus = '待确认' | '处置中' | '已归档'

export interface Alarm {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 告警编号（alarms.no） */
  no?: string
  level: AlarmLevel
  title: string
  source: string
  /** 关联设备（alarms.deviceId） */
  deviceId?: string
  /** 关联地块（alarms.plotId） */
  plotId?: string
  createdAt: string
  status: AlarmStatus
  /** 当前值 / 告警阈值（数值列） */
  valueNum?: number
  thresholdNum?: number
  /** 处置人（users.id） */
  handlerId?: string
  /** @deprecated 后端无 device 列，改用 deviceId */
  device: string
  /** @deprecated 后端无 plot 列，改用 plotId */
  plot: string
  /** @deprecated 后端改为 valueNum */
  value: string
  /** @deprecated 后端改为 thresholdNum */
  threshold: string
  /** @deprecated 后端改为 handlerId */
  handler: string
}

export type WorkStatus = '待接单' | '进行中' | '待验收' | '已完成'

export interface WorkOrder {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 工单号，由服务端发号（WO-yyyyMMdd-###） */
  woNo: string
  title: string
  /** 作业地块（plots.id） */
  plotId: string
  crop: string
  type: string
  /** 负责人（users.id） */
  assigneeId: string
  phone: string
  createdAt: string
  deadline: string
  status: WorkStatus
  priority: '高' | '中' | '低'
  progress: number
  requirement: string
  /**
   * @deprecated 旧契约展示字段，新后端已不再返回。
   * 仅为尚未适配的页面（农户端任务列表 / 报表 / 看板）继续通过类型检查而保留；
   * 农场域页面一律使用 plotId + findPlot，不要读写本字段。
   */
  plot: string
  /** @deprecated 同上：新页面请用 assigneeId + users 解析姓名 */
  assignee: string
}

/** 工单执行记录（`farm/work-order-executions`；GPS 打卡等） */
export interface WorkOrderExecution {
  id: string
  workOrderId: string
  /** 执行类型（库约束只允许 打卡 / 用料） */
  type: string
  checkinTime?: string
  lat?: number
  lng?: number
  distanceNum?: number
  distanceUnit?: string
  /** 工时（小时）；随 `用料` 记录提交 */
  hours?: number
  /** 农资（materials.id）；读边界归一为字符串，写请求传 number */
  materialId?: string
  /** 农资名称快照（写入时由前端按所选农资填） */
  materialName?: string
  /** 用量数值 */
  amount?: number
  /** 用量单位（默认取所选农资的 unit） */
  amountUnit?: string
  createdAt?: string
}

/** 工单现场照片（二进制落 files 表 + 本地磁盘，本行只挂工单关联） */
export interface WorkOrderPhoto {
  id: string
  /** 工单（workOrders.id） */
  workOrderId: string
  /** 文件（files.id，二进制与元数据在该表） */
  fileId: string
  /** 上传人（姓名快照，来自 files.uploader） */
  uploader: string
  createdAt?: string
}

export interface Material {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 农资编号，由服务端发号 */
  code?: string
  name: string
  category: '种子' | '化肥' | '农药' | '农膜' | '工具'
  unit: string
  stock: number
  safeStock: number
  supplier: string
  updatedAt: string
}

export interface TraceBatch {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  batchNo: string
  /** 地块（plots.id） */
  plotId: string
  crop: string
  variety: string
  plantedAt: string
  harvestedAt: string
  weight: number
  weightUnit?: string
  grade: string
  origin?: string
  operator?: string
  status: '已赋码' | '待赋码' | '已召回'
  /** @deprecated 后端无 plot 列，改用 plotId */
  plot: string
  /** @deprecated 后端无 qrCount 列 */
  qrCount: number
  /** @deprecated 后端无 scans 列 */
  scans: number
}

export interface InspectReport {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 所属批次（trace/batches.id） */
  batchId: string
  crop: string
  reportNo: string
  agency: string
  testedAt: string
  pesticide: string
  heavyMetal: string
  result: '合格' | '不合格'
  file: string
  /** @deprecated 后端无 batchNo 列，改用 batchId */
  batchNo: string
}

export interface RecallRecord {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 召回批次（trace/batches.id） */
  batchId: string
  crop: string
  reason: string
  level: '一级' | '二级'
  createdAt: string
  affected: number
  recovered: number
  status: '通知中' | '召回中' | '已完成'
  /** @deprecated 后端无 batchNo 列，改用 batchId */
  batchNo: string
}

export interface SysUser {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  account: string
  name: string
  role: string
  /** 角色（users.roleId → roles.id） */
  roleId?: string
  /** 所属门户 admin/ops/sup/app */
  portal?: string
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
  /** @deprecated 后端 roles 表无 members 列，成员数由 users.roleId 聚合 */
  members?: number
  description: string
  /** @deprecated 后端无该列，权限走 /system/roles/{id}/permissions */
  permissions?: string[]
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
  no?: string
  name: string
  path: string
  method: 'GET' | 'POST' | 'PUT'
  target: string
  enabled: boolean
  updatedAt: string
  key: string
  scope?: string
  /** @deprecated 后端无调用次数统计 */
  calls?: number
}

export interface FileRecord {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  no?: string
  name: string
  type: '图片' | '文档' | '视频'
  /** 文件大小（MB），后端 files.sizeMB */
  sizeMB: number
  uploader: string
  uploadedAt: string
  url: string
}

export interface SupWarning {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 预警编号（supWarnings.no） */
  no?: string
  title: string
  /** 预警类型（后端为自由文本，如 质量/台账） */
  type: string
  entity: string
  level: '高' | '中' | '低'
  createdAt: string
  status: '待处理' | '处理中' | '已办结'
}

export interface MessageItem {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  no?: string
  title: string
  body: string
  time: string
  level: '紧急' | '重要' | '一般'
  read: boolean
  /** 来源账号（messages.fromAccount） */
  fromAccount?: string
  /** 收件账号；null/缺省 = 全局消息 */
  toAccount?: string | null
  /** 分类：告警 / 工单 / 召回 / 安全 / 系统；缺省视为告警 */
  category?: '告警' | '工单' | '召回' | '安全' | '系统' | null
  /** @deprecated 后端无 from 列，改用 fromAccount */
  from: string
}

export type AuditStatus = '待审核' | '已通过' | '已驳回'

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

/** 扫码返回的单品码视图（GET /trace/codes/{code} → data.code） */
export interface TraceCodeView {
  code: string
  seq: number
  /** 该码累计扫码次数（每次查询 +1） */
  scans: number
  status: string
}

/** 扫码返回的批次视图（公开字段，不含地块关联与赋码统计） */
export interface TraceBatchView {
  batchNo: string
  crop?: string
  variety?: string
  origin?: string
  grade?: string
  weight?: number
  weightUnit?: string
  plantedAt?: string
  harvestedAt?: string
  /** 采收录入人 */
  operator?: string
  status?: string
}

/** 扫码溯源结果：单品码 + 批次 + 时间线（单次公开请求返回） */
export interface TraceCodeResult {
  code: TraceCodeView
  batch: TraceBatchView | null
  timeline: TraceTimelineItem[]
}

/** 批次号公开查询结果（GET /trace/public/batches/{batchNo} → data） */
export interface TraceBatchResult {
  batch: TraceBatchView | null
  timeline: TraceTimelineItem[]
}

export interface TraceTimelineItem {
  id: string
  /** 所属批次（trace/timeline.batchId） */
  batchId: string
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

/** 环境监测时序明细（`GET /iot/env-readings` 的 UI 边界类型） */
export interface EnvReadingRow {
  id: string
  deviceId: string
  plotId: string
  collectedAt: string
  temperature: number | null
  humidity: number | null
  soilTemperature: number | null
  soilMoisture: number | null
  co2: number | null
  light: number | null
  ph: number | null
  waterTemperature: number | null
}

/** 灌溉地块状态（后端 irrigationPlots.status 的取值） */
export type IrrigationStatus = '已执行' | '待执行' | '执行中'

export interface PesticideLedgerRow {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  date: string
  /** 地块（plots.id） */
  plotId: string
  crop: string
  name: string
  amountNum: number
  amountUnit: string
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
  /** 所属字典类型（dictTypes.id） */
  dictId: string
  /** 字典项编码 */
  itemCode: string
  /** 字典项名称 */
  itemLabel: string
  sortNo: number
}

export interface DictType {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  code: string
  name: string
  desc: string
  /** @deprecated 后端 dict-types 无 items 列，字典项在 dict-items */
  items?: DictItem[]
}

export interface FarmerPlot {
  id: string
  /** 乐观锁版本号（后端 16 张有更新接口的表返回；只读表无此字段） */
  version?: number
  /** 提交农户（users.id） */
  ownerId?: string
  /** 审核通过后回填的正式地块号（plots.id）；审核前为空 */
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
  /** 提交时是否已绘制闭合边界 */
  boundaryClosed?: boolean
  submittedAt?: string
  polygon: MapPoint[]
}
