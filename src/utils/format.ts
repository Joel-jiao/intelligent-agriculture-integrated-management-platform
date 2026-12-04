export function pad(value: number): string {
  return value < 10 ? `0${value}` : String(value)
}

/** Date → yyyy-MM-dd */
function toDateString(date: Date): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/**
 * 今天（yyyy-MM-dd）。
 *
 * 之前这里返回硬编码的 '2026-11-06'，于是全站 20 多处"今天"都指向同一天：
 * 看板统计、日志筛选、导出文件名、默认日期全部对不上真实日期。
 * 这是所有演示日期的**根因**，改这一处后其余位置统一走本函数。
 */
export function today(): string {
  return toDateString(new Date())
}

/** 相对今天偏移 days 天（可为负） */
export function dateOffset(days: number): string {
  const date = new Date()
  date.setDate(date.getDate() + days)
  return toDateString(date)
}

/** 相对今月偏移 months 月，返回 yyyy-MM */
export function monthOffset(months: number): string {
  const date = new Date()
  const target = new Date(date.getFullYear(), date.getMonth() + months, 1)
  return `${target.getFullYear()}-${pad(target.getMonth() + 1)}`
}

/** 相对今天偏移 days 天并附带时刻，返回 yyyy-MM-dd HH:mm */
export function dateTimeOffset(days: number, time: string): string {
  return `${dateOffset(days)} ${time}`
}

/** 最近一个"每天 hour 点"的执行时刻（已过则取明天） */
export function nextDailyRun(hour: number): string {
  const now = new Date()
  const target = new Date(now.getFullYear(), now.getMonth(), now.getDate(), hour, 0, 0)
  if (target.getTime() <= now.getTime()) {
    target.setDate(target.getDate() + 1)
  }
  return `${toDateString(target)} ${pad(hour)}:00:00`
}

/**
 * 按备份频率推算「下次执行」时刻。
 *
 * 真实执行时间由服务器 cron 决定，这里只是按页面配置做的**预计**推算；
 * 四种频率必须各自成立——此前固定用 `nextDailyRun(2)`，选「每 6 小时」也显示次日 02:00。
 */
export function nextScheduledRun(frequency: string, hour = 2): string {
  const now = new Date()
  let target: Date
  switch (frequency) {
    case '每 6 小时': {
      // 下一个 00 / 06 / 12 / 18 点（跨天时 setHours(24) 会自动进位）
      target = new Date(now.getFullYear(), now.getMonth(), now.getDate(), now.getHours(), 0, 0)
      target.setHours((Math.floor(target.getHours() / 6) + 1) * 6)
      break
    }
    case '每周': {
      target = new Date(now.getFullYear(), now.getMonth(), now.getDate(), hour, 0, 0)
      const delta = (8 - target.getDay()) % 7 // 下一个周一；今天就是周一则取 7 天后
      target.setDate(target.getDate() + (delta === 0 ? 7 : delta))
      break
    }
    case '每月': {
      target = new Date(now.getFullYear(), now.getMonth() + 1, 1, hour, 0, 0)
      break
    }
    case '每日':
    default:
      return nextDailyRun(hour)
  }
  return `${toDateString(target)} ${pad(target.getHours())}:00:00`
}

/** 上一个自然月的区间与中文标签（用于报表默认周期） */
export function lastMonthRange(): { start: string; end: string; label: string } {
  const now = new Date()
  const start = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  const end = new Date(now.getFullYear(), now.getMonth(), 0)
  return {
    start: toDateString(start),
    end: toDateString(end),
    label: `${start.getFullYear()}年${start.getMonth() + 1}月`,
  }
}

export function nowTime(): string {
  const date = new Date()
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

export function nowDateTime(): string {
  const date = new Date()
  return `${today()} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export function formatNumber(value: number, digits = 0): string {
  // 后端字段可能缺失（如园区单例为空），非有限数字统一按 0 展示，避免 toLocaleString 崩溃
  const safe = Number.isFinite(value) ? value : 0
  return safe.toLocaleString('zh-CN', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  })
}

export function downloadText(filename: string, content: string) {
  const blob = new Blob([content], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

/**
 * 单元格转义。
 *
 * 除了常规的双引号加倍，还要防 CSV/公式注入：以 `= + - @ 制表符 回车` 开头的单元格，
 * 在 Excel 里会被当成公式执行（`=cmd|'/c calc'!A0` 这类）。前置一个单引号即可让它按文本显示。
 */
function escapeCsvCell(cell: string | number): string {
  const text = String(cell ?? '')
  const guarded = /^[=+\-@\t\r]/.test(text) ? `'${text}` : text
  return `"${guarded.replace(/"/g, '""')}"`
}

export function buildCsv(headers: string[], rows: Array<Array<string | number>>): string {
  const head = headers.map((item) => escapeCsvCell(item)).join(',')
  const body = rows.map((row) => row.map((cell) => escapeCsvCell(cell)).join(',')).join('\n')
  return `\uFEFF${head}\n${body}`
}
