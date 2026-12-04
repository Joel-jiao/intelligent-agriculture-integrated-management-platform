/**
 * 资源写操作封装
 *
 * 目的：把「调后端 → 失败提示 → 成功后同步内存」这一套固定动作收敛到一处，
 * 避免页面各自手写 try/catch 后「只 toast 不改数据」或「只改数据不落库」。
 *
 * 约定：
 *  - 只有后端返回成功才改内存；失败一定 toast.error 并返回 null/false，调用方据此中止后续 UI 动作。
 *  - 成功后同时更新页面本地列表与 @/api/store 里的集合，避免两个数据源分叉。
 */
import { createResource, deleteResource, updateResource } from '@/api/endpoints'
import { ApiError } from '@/api/http'
import { useToast } from '@/composables/useToast'

/** 后端集合行必须具备业务主键 */
export interface Identified {
  id: string | number
}

/**
 * 需要同步的内存列表（页面本地副本 / store 集合）。
 * store 里有若干集合声明为 unknown[]，这里放宽为 unknown[]，
 * 内部按「行都有 id」的约定处理。
 */
export type SyncList = unknown[] | undefined

/** store 里的集合类型较松散（unknown[]），统一按行对象处理 */
function asRows(list: unknown[]): Identified[] {
  return list as Identified[]
}

/** 把接口异常翻译成用户可读文案 */
export function describeApiError(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 401) return '登录已过期，请重新登录'
    if (error.status === 403) return '当前账号没有该操作权限'
    if (error.status === 404) return '记录已不存在，请刷新后重试'
    if (error.status === 409) return '记录已被他人修改，请刷新后重试'
    return error.message
  }
  return error instanceof Error ? error.message : '操作失败，请稍后重试'
}

/** 行上的乐观锁版本号（后端 GET 会带回，类型里未声明，这里做安全读取） */
function versionOf(row: Identified | undefined): number | undefined {
  const value = (row as { version?: unknown } | undefined)?.version
  return typeof value === 'number' ? value : undefined
}

export function useResourceWrite() {
  const toast = useToast()

  function fail(error: unknown) {
    toast.error(describeApiError(error))
  }

  /**
   * 新增：提交成功后把本地行插入本地列表与 store（默认置顶）。
   *
   * `payload` 是真正发给后端的字段（可能少于本地行，例如不提交库里的默认列）；
   * `local` 是要插入内存列表的行对象，两者分开是为了避免把「—」这类展示占位符写进 DATETIME 列。
   */
  /**
   * 新增：主键由**服务端发号**（见后端 IdService），所以提交前要把前端算的 id 去掉。
   *
   * 响应是插入后的真实行，用它覆盖本地行（拿到真正的 id、默认值、version），
   * 这样「列表长度 + 1」这类前端造号方式不再可能撞主键。
   *
   * `success` 需要带上服务端 id 时传函数，例如 `(row) => \`已创建 ${row.id}\``。
   */
  async function createRow<T extends Identified>(
    path: string,
    payload: object,
    lists: SyncList[],
    options: { success: string | ((row: T) => string); local: T; position?: 'prepend' | 'append' },
  ): Promise<T | null> {
    const body: Record<string, unknown> = { ...payload }
    delete body.id
    if (body.version === undefined) body.version = 0

    let created: unknown
    try {
      created = await createResource<unknown>(path, body)
    } catch (error) {
      fail(error)
      return null
    }

    const local = options.local as unknown as Record<string, unknown>
    if (local.version === undefined) local.version = 0
    if (created && typeof created === 'object') {
      Object.assign(local, created as Record<string, unknown>)
    }

    for (const list of lists) {
      if (!list) continue
      // 已经挂在列表里（同一对象引用）就不再重复插入
      if (list.includes(options.local)) continue
      if (options.position === 'append') list.push(options.local)
      else list.unshift(options.local)
    }
    toast.success(typeof options.success === 'function' ? options.success(options.local) : options.success)
    return options.local
  }

  /**
   * 修改：提交时带上行上的 `version`（乐观锁），成功后用**服务端返回的整行**覆盖本地行。
   *
   * 必须用返回值覆盖而不是只合并 patch：服务端会把 `version` 加 1，
   * 本地不跟着变的话，第二次保存会被判成冲突。若后端未启用版本列（老接口/未迁移的表），
   * 返回值仍是合并后的行，覆盖同样安全。
   */
  async function patchRow(
    path: string,
    id: string | number,
    patch: Record<string, unknown>,
    lists: SyncList[],
    options: { success: string | ((row: Identified) => string); silent?: boolean },
  ): Promise<boolean> {
    const key = String(id)
    const source = lists
      .map((list) => (list ? asRows(list).find((item) => String(item.id) === key) : undefined))
      .find((row) => row !== undefined)
    const version = versionOf(source)
    const payload: Record<string, unknown> = version === undefined ? patch : { ...patch, version }

    let updated: unknown
    try {
      updated = await updateResource<unknown>(path, key, payload)
    } catch (error) {
      fail(error)
      return false
    }
    for (const list of lists) {
      if (!list) continue
      const row = asRows(list).find((item) => String(item.id) === key)
      if (!row) continue
      if (updated && typeof updated === 'object') Object.assign(row, updated as Record<string, unknown>)
      else Object.assign(row, patch)
    }
    // silent：批量操作时逐条弹提示会刷屏，由调用方汇总后提示一次
    if (!options.silent) {
      const row = source ?? { id: key }
      toast.success(typeof options.success === 'function' ? options.success(row) : options.success)
    }
    return true
  }

  /** 删除：DELETE 成功后从本地列表与 store 同时移除 */
  async function removeRow(
    path: string,
    id: string | number,
    lists: SyncList[],
    options: { success: string; silent?: boolean },
  ): Promise<boolean> {
    try {
      await deleteResource(path, String(id))
    } catch (error) {
      fail(error)
      return false
    }
    const key = String(id)
    for (const list of lists) {
      if (!list) continue
      const index = asRows(list).findIndex((item) => String(item.id) === key)
      if (index >= 0) list.splice(index, 1)
    }
    // silent：批量操作时逐条弹提示会刷屏，由调用方汇总后提示一次
    if (!options.silent) toast.success(options.success)
    return true
  }

  return { createRow, patchRow, removeRow, describeApiError }
}
