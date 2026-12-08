import { reactive, computed, ref } from 'vue'
import { apiPost, ApiError } from '@/api/http'
import { authLogoutCreate } from '@/api/generated'

export type Portal = 'admin' | 'ops' | 'sup' | 'app'

export interface SessionUser {
  portal: Portal
  account: string
  name: string
  role: string
  /** 角色编码（roles.code）：权限的唯一依据，旧令牌可能没有该字段 */
  roleCode?: string
  /** 权限模块键，由后端登录响应下发；老会话可能没有该字段（此时前端不做裁剪，以后端为准） */
  permissions?: string[]
}

export const portalNames: Record<Portal, string> = {
  admin: '管理员端',
  ops: '运维端',
  sup: '监管端',
  app: '农户移动端',
}

const STORAGE_KEY = 'agri_platform_sessions'
const sessions = reactive<Partial<Record<Portal, SessionUser>>>(load())

function load(): Partial<Record<Portal, SessionUser>> {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    return raw ? (JSON.parse(raw) as Partial<Record<Portal, SessionUser>>) : {}
  } catch {
    return {}
  }
}

function persist() {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(sessions))
  } catch {
    // ignore storage failures
  }
}

/** 当前持有的访问令牌，登录后由后端签发 */
const token = ref<string>(readToken())

function readToken(): string {
  try {
    return localStorage.getItem('agri_platform_token') ?? ''
  } catch {
    return ''
  }
}

/** 解析 JWT payload（仅本地读取 exp，签名校验仍以后端为准） */
function decodeJwtPayload(tokenStr: string): Record<string, unknown> | null {
  try {
    const segment = tokenStr.split('.')[1]
    if (!segment) return null
    const b64 = segment.replace(/-/g, '+').replace(/_/g, '/')
    const padded = b64.padEnd(Math.ceil(b64.length / 4) * 4, '=')
    const binary = atob(padded)
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
    return JSON.parse(new TextDecoder('utf-8').decode(bytes)) as Record<string, unknown>
  } catch {
    return null
  }
}

/** 令牌是否仍有效：结构完整且未过期 */
function isTokenValid(tokenStr: string): boolean {
  const payload = decodeJwtPayload(tokenStr)
  if (!payload) return false
  const exp = payload.exp as number | undefined
  return typeof exp !== 'number' || Date.now() < exp
}

// 脏数据清理：两种「残留但无效」的登录态都会让 hasSession 误判为已登录，
// 从而对受保护接口发起携带无效令牌的请求、造成 401 风暴。这里在模块加载时统一归零：
//   1) 令牌已过期 / 损坏 → 清除令牌；
//   2) 无令牌但 session 残留（旧版本升级）→ 清空 session。
if (token.value !== '' && !isTokenValid(token.value)) {
  token.value = ''
  try {
    localStorage.removeItem('agri_platform_token')
  } catch {
    // ignore
  }
}
if (token.value === '' && Object.values(sessions).some(Boolean)) {
  for (const key of Object.keys(sessions)) {
    delete sessions[key as Portal]
  }
  persist()
}

export interface LoginResult {
  ok: boolean
  error?: string
}

export function useAuth() {
  /** 任一业务端已登录且持有令牌，才视为「已认证」（避免旧 session 无 token 的脏数据误判） */
  const hasSession = computed(() => token.value !== '' && Object.values(sessions).some(Boolean))

  /** 调用后端登录接口，成功则写入令牌与会话 */
  async function login(portal: Portal, account: string, password: string): Promise<LoginResult> {
    try {
      const data = await apiPost<{ token: string; user: SessionUser }>('/auth/login', {
        portal,
        account,
        password,
      })
      token.value = data.token
      try {
        localStorage.setItem('agri_platform_token', data.token)
      } catch {
        // ignore
      }
      sessions[portal] = data.user
      persist()
      return { ok: true }
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        return { ok: false, error: '账号或密码错误' }
      }
      const message = error instanceof Error ? error.message : '登录失败，请稍后重试'
      return { ok: false, error: message }
    }
  }

  /**
   * 退出某个门户。
   *
   * 所有门户共用一个令牌，因此只有「本次退出会清空令牌」时才通知服务端吊销；
   * 服务端失败（网络 / 超时 / 已失效）不阻塞本地登出。
   */
  async function logout(portal: Portal) {
    const hasOtherSession = Object.keys(sessions).some(
      (key) => key !== portal && Boolean(sessions[key as Portal]),
    )
    if (!hasOtherSession && token.value !== '') {
      const controller = new AbortController()
      const timer = window.setTimeout(() => controller.abort(), 3000)
      try {
        // Bearer 由生成客户端在请求时解析，必须等请求结束再清 localStorage
        await authLogoutCreate({ signal: controller.signal })
      } catch {
        // 服务端吊销失败不阻塞本地登出
      } finally {
        window.clearTimeout(timer)
      }
    }
    delete sessions[portal]
    persist()
    // 所有业务端都退出后，清空访问令牌
    if (!Object.values(sessions).some(Boolean)) {
      token.value = ''
      try {
        localStorage.removeItem('agri_platform_token')
      } catch {
        // ignore
      }
    }
  }

  /**
   * 强制登出（令牌过期 / 后端 401）。
   *
   * 与 {@link logout} 的区别：这里不看门户，直接把令牌与全部门户会话清空，
   * 因为 401 说明令牌本身已不可用，残留任何门户会话都会让 hasSession 误判。
   */
  function forceLogout() {
    token.value = ''
    try {
      localStorage.removeItem('agri_platform_token')
    } catch {
      // ignore
    }
    for (const key of Object.keys(sessions)) {
      delete sessions[key as Portal]
    }
    persist()
  }

  function session(portal: Portal) {
    // 未登录时返回 undefined，不再回退演示用户（避免掩盖未登录态）
    return computed(() => sessions[portal])
  }

  function isLoggedIn(portal: Portal) {
    return computed(() => token.value !== '' && Boolean(sessions[portal]))
  }

  return { sessions, login, logout, forceLogout, session, isLoggedIn, hasSession }
}
