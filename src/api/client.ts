/**
 * Hey API 生成客户端的调用助手（手写，放在 generated/ 之外）。
 *
 * 生成函数返回 `{ data, error, response }`，且 `data` 仍是后端统一响应信封
 * `{ code, message, data }`。这里统一做三件事：
 *   1. 401 广播 `agri:auth-expired`（与 http.ts 同一套会话清理链路）；
 *   2. 把 error / 业务错误转成 `ApiError`，保留可展示文案；
 *   3. 拆掉信封，调用方直接拿业务数据。
 */
import { ApiError, AUTH_EXPIRED_EVENT, apiErrorMessage, isApiEnvelope } from './http'

export interface SdkResult {
  data?: unknown
  error?: unknown
  response?: Response
}

export async function callApi<T>(request: Promise<SdkResult>, label = ''): Promise<T> {
  const result = await request
  const status = result.response?.status ?? null
  const url = result.response?.url || label

  if (status === 401) {
    window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
  }

  if (result.error !== undefined && result.error !== null) {
    throw new ApiError(
      apiErrorMessage(result.error) || `接口 ${label} 响应异常（HTTP ${status ?? '未知'}）`,
      { status, url },
    )
  }

  const body = result.data
  if (isApiEnvelope(body)) {
    if (body.code >= 400) {
      throw new ApiError(body.message || `接口 ${label} 响应异常（code ${body.code}）`, {
        status: body.code,
        url,
      })
    }
    return body.data as T
  }
  return body as T
}
