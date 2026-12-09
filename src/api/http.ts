/**
 * 统一 HTTP 客户端
 *
 * 原则：前端不再内置任何业务数据，所有数据只能来自后端接口。
 * 请求失败时直接抛错，由调用方（数据层 / 页面）显式处理，
 * 绝不做「静默回退到本地假数据」这类兜底。
 */

/** 接口前缀：默认 /api/v1，可通过 VITE_API_BASE_URL 指向真实后端 */
export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) || '/api/v1'

/** 单次请求超时时间（毫秒） */
const DEFAULT_TIMEOUT = 8000

/** 登录后由后端签发的访问令牌（登录接口写入，受保护接口请求时携带） */
export const TOKEN_KEY = 'agri_platform_token'

/**
 * 令牌过期 / 失效事件。
 *
 * 之前 401 只被包成 ApiError 抛给页面，结果是「满屏空表格 + 一条 toast」，
 * 用户必须手动刷新才能重新登录。现在由 http 层广播，App.vue 统一收口：
 * 清会话 → 跳对应门户登录页 → 带 redirect 参数回来。
 */
export const AUTH_EXPIRED_EVENT = 'agri:auth-expired'

function getToken(): string {
  try {
    return localStorage.getItem(TOKEN_KEY) ?? ''
  } catch {
    return ''
  }
}

export class ApiError extends Error {
  /** HTTP 状态码；网络不可达 / 超时为 null */
  readonly status: number | null
  /** 出错的请求地址 */
  readonly url: string

  constructor(message: string, options: { status?: number | null; url: string }) {
    super(message)
    this.name = 'ApiError'
    this.status = options.status ?? null
    this.url = options.url
  }
}

type QueryValue = string | number | boolean | null | undefined

/** 后端统一响应信封：{ code, message, data } */
export interface ApiEnvelope<T = unknown> {
  code: number
  message?: string
  data?: T
}

/**
 * 是否统一响应信封。
 *
 * 不能只看 code：登录接口返回裸 LoginResponse（没有 code），误拆会把整个登录结果丢掉。
 */
export function isApiEnvelope(value: unknown): value is ApiEnvelope {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as { code?: unknown }).code === 'number' &&
    'data' in value
  )
}

/** 从错误响应体中提取可展示文案（兼容 message / error 两种字段） */
export function apiErrorMessage(value: unknown): string {
  if (typeof value === 'string') return value
  if (typeof value === 'object' && value !== null) {
    const body = value as { message?: unknown; error?: unknown }
    if (typeof body.message === 'string' && body.message) return body.message
    if (typeof body.error === 'string' && body.error) return body.error
  }
  return ''
}

function buildUrl(path: string, query?: Record<string, QueryValue>): string {
  const base = `${API_BASE_URL.replace(/\/$/, '')}${path.startsWith('/') ? path : `/${path}`}`
  if (!query) return base
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) search.append(key, String(value))
  }
  const qs = search.toString()
  return qs ? `${base}?${qs}` : base
}

export interface RequestOptions {
  query?: Record<string, QueryValue>
  body?: unknown
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  timeout?: number
  signal?: AbortSignal
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { query, body, method = 'GET', timeout = DEFAULT_TIMEOUT, signal } = options
  const url = buildUrl(path, query)
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), timeout)
  const abortByCaller = () => controller.abort()
  signal?.addEventListener('abort', abortByCaller)

  // 仅将 fetch 网络层纳入 try/catch：网络不可达 / 超时在此统一转成 ApiError；
  // 响应状态与解析产生的 ApiError 在 try 之外抛出、直接向上穿透，避免「本地捕获后重抛」。
  let response: Response
  try {
    response = await fetch(url, {
      method,
      signal: controller.signal,
      headers: {
        Accept: 'application/json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(getToken() ? { Authorization: `Bearer ${getToken()}` } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') {
      throw new ApiError(`接口 ${path} 请求超时（${timeout}ms）`, { url })
    }
    throw new ApiError(`无法连接后端服务（${path}）`, { url })
  } finally {
    window.clearTimeout(timer)
    signal?.removeEventListener('abort', abortByCaller)
  }

  if (!response.ok) {
    // 令牌过期/被踢：广播一次，由 App.vue 统一清理会话并跳到对应门户登录页。
    // 登录接口自身的 401 是「账号或密码错误」，不能当过期处理，否则会死循环。
    if (response.status === 401 && !path.startsWith('/auth/login')) {
      window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
    }
    // 尽量把后端返回的 message / error 透传给调用方（如「原密码错误」「账号或密码错误」）
    let detail = ''
    try {
      const errText = await response.text()
      detail = errText ? apiErrorMessage(JSON.parse(errText)) : ''
    } catch {
      // 响应体不是 JSON 时忽略，回退到通用文案
    }
    throw new ApiError(detail || `接口 ${path} 响应异常（HTTP ${response.status}）`, {
      status: response.status,
      url,
    })
  }

  if (response.status === 204) return undefined as T

  const text = await response.text()
  if (!text) return undefined as T

  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    throw new ApiError(`接口 ${path} 返回内容不是合法 JSON`, { status: response.status, url })
  }

  // 统一响应：{ code, message, data } → 调用方只拿 data；业务错误（HTTP 200 + code>=400）也在这里抛出
  if (isApiEnvelope(parsed)) {
    if (parsed.code >= 400) {
      throw new ApiError(parsed.message || `接口 ${path} 响应异常（code ${parsed.code}）`, {
        status: parsed.code,
        url,
      })
    }
    return parsed.data as T
  }
  return parsed as T
}

export const apiGet = <T>(path: string, query?: Record<string, QueryValue>) =>
  request<T>(path, { query })

/**
 * 二进制下载（文件内容）。
 *
 * 不能走 {@link request}：那里强制按 JSON 解析。这里保留 Bearer 与 401 广播，
 * 非 2xx 时尽量解析后端 `{ code, message }` 文案并抛 {@link ApiError}。
 */
export async function fetchBlob(path: string, timeout = DEFAULT_TIMEOUT): Promise<Blob> {
  const url = buildUrl(path)
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), timeout)
  let response: Response
  try {
    response = await fetch(url, {
      method: 'GET',
      signal: controller.signal,
      headers: {
        Accept: '*/*',
        ...(getToken() ? { Authorization: `Bearer ${getToken()}` } : {}),
      },
    })
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') {
      throw new ApiError(`接口 ${path} 请求超时（${timeout}ms）`, { url })
    }
    throw new ApiError(`无法连接后端服务（${path}）`, { url })
  } finally {
    window.clearTimeout(timer)
  }

  if (!response.ok) {
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
    }
    let detail = ''
    try {
      const errText = await response.text()
      detail = errText ? apiErrorMessage(JSON.parse(errText)) : ''
    } catch {
      // 响应体不是 JSON 时忽略，回退到通用文案
    }
    throw new ApiError(detail || `接口 ${path} 响应异常（HTTP ${response.status}）`, {
      status: response.status,
      url,
    })
  }

  return response.blob()
}

/** POST + JSON body → Blob（PDF 等二进制导出；鉴权与 401 广播口径同 fetchBlob） */
export async function postBlob(path: string, body: unknown, timeout = DEFAULT_TIMEOUT): Promise<Blob> {
  const url = buildUrl(path)
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), timeout)
  let response: Response
  try {
    response = await fetch(url, {
      method: 'POST',
      signal: controller.signal,
      headers: {
        'Content-Type': 'application/json',
        Accept: '*/*',
        ...(getToken() ? { Authorization: `Bearer ${getToken()}` } : {}),
      },
      body: JSON.stringify(body ?? {}),
    })
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') {
      throw new ApiError(`接口 ${path} 请求超时（${timeout}ms）`, { url })
    }
    throw new ApiError(`无法连接后端服务（${path}）`, { url })
  } finally {
    window.clearTimeout(timer)
  }

  if (!response.ok) {
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
    }
    let detail = ''
    try {
      const errText = await response.text()
      detail = errText ? apiErrorMessage(JSON.parse(errText)) : ''
    } catch {
      // 响应体不是 JSON 时忽略，回退到通用文案
    }
    throw new ApiError(detail || `接口 ${path} 响应异常（HTTP ${response.status}）`, {
      status: response.status,
      url,
    })
  }

  return response.blob()
}

export const apiPost = <T>(path: string, body: unknown) =>
  request<T>(path, { method: 'POST', body })

export const apiPut = <T>(path: string, body: unknown) =>
  request<T>(path, { method: 'PUT', body })

export const apiPatch = <T>(path: string, body: unknown) =>
  request<T>(path, { method: 'PATCH', body })

export const apiDelete = <T>(path: string) => request<T>(path, { method: 'DELETE' })
