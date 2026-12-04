/**
 * 后端行 → 前端 UI 类型的边界适配。
 *
 * 背景：
 *  - 新库主键/外键是 BIGINT（JSON 里是 number），前端路由、选中态、比较逻辑仍以字符串为准；
 *  - 生成类型字段普遍可选，UI 类型是必填。
 *
 * 约定：只在「接口数据进入前端」的边界调用本适配器，页面内部继续使用字符串 id，
 * 避免把 number/string 混用扩散到 61 个页面。
 */

/** 视为 id 的字段：id 本身与所有 *Id（plotId/batchId/farmerId…） */
const ID_FIELD = /^(id|[a-z][a-zA-Z]*Id)$/

function normalizeValue(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(normalizeValue)
  if (value && typeof value === 'object') {
    const source = value as Record<string, unknown>
    const next: Record<string, unknown> = {}
    for (const [key, item] of Object.entries(source)) {
      if (typeof item === 'number' && ID_FIELD.test(key)) {
        next[key] = String(item)
        continue
      }
      // polygon：库里为 NULL 时页面按空数组处理（地图组件直接读 .length/.map）
      if (key === 'polygon' && (item === null || item === undefined)) {
        next[key] = []
        continue
      }
      // polygon 等 JSON 列若被驱动返回字符串，这里还原成数组
      if (key === 'polygon' && typeof item === 'string' && item.trim().startsWith('[')) {
        try {
          next[key] = JSON.parse(item)
          continue
        } catch {
          next[key] = item
          continue
        }
      }
      next[key] = normalizeValue(item)
    }
    return next
  }
  return value
}

export function normalizeRow<T>(row: unknown): T {
  return normalizeValue(row) as T
}

export function normalizeRows<T>(rows: unknown[]): T[] {
  return rows.map((row) => normalizeRow<T>(row))
}
