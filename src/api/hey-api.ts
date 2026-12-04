// Hey API 运行时配置（手写，放在生成目录之外，避免被重新生成时清空）。
// 说明：
//   1) 生成的服务路径已带 /api/v1 前缀，baseUrl 置空走同源：
//      开发时由 Vite 代理转发，生产由 Nginx 反向代理；
//   2) 鉴权沿用现有约定：localStorage.agri_platform_token 存 JWT，
//      这里自动注入 Authorization: Bearer <token>（对应 OpenAPI 的 BearerAuth）。
import type { CreateClientConfig } from './generated/client.gen.ts'

/** 与 src/composables/useAuth.ts 使用同一个存储键 */
const TOKEN_KEY = 'agri_platform_token'

export const createClientConfig: CreateClientConfig = (config) => ({
  ...config,
  baseUrl: '',
  auth: () => localStorage.getItem(TOKEN_KEY) ?? undefined,
})
