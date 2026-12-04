// Hey API 客户端生成入口。
//
// 为什么需要这一步预处理：
//   后端 Controller 的方法名较通用（page/create/update…），springdoc 生成的 operationId
//   会退化成 page、page1、create2 这类无意义名字。这里在生成前把 operationId
//   重写为「路径 + 动作」的可读形式，例如：
//     GET  /api/v1/farm/plots        → farmPlotsList
//     POST /api/v1/farm/plots        → farmPlotsCreate
//     GET  /api/v1/farm/plots/{id}   → farmPlotsGet
//     PATCH/api/v1/farm/plots/{id}   → farmPlotsUpdate
//     DELETE/api/v1/farm/plots/{id}  → farmPlotsDelete
//     GET  /api/v1/trace/codes/{code}→ traceCodesGet
//
// 用法：先启动后端（默认 3001），再执行 `npm run generate-api`。
// 可用 OPENAPI_URL 覆盖拉取地址。
import { spawnSync } from 'node:child_process'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const SPEC_URL = process.env.OPENAPI_URL ?? 'http://127.0.0.1:3001/v3/api-docs'
const SPEC_FILE = resolve(ROOT, '.openapi/iaimp.json')

async function loadSpec() {
  try {
    const res = await fetch(SPEC_URL)
    if (!res.ok) {
      throw new Error(`HTTP ${res.status}`)
    }
    return await res.json()
  } catch (error) {
    console.error(`[generate-api] 拉取 OpenAPI 失败：${SPEC_URL}`)
    console.error(`[generate-api] 请先启动后端（cd IAIMP-Backend && ./mvnw spring-boot:run），再重试。`)
    console.error(`[generate-api] 原始错误：${error.message}`)
    process.exit(1)
  }
}

/** 路径 → 驼峰前缀，例如 /api/v1/farm/plots/{id} → farmPlots */
function pathPrefix(path) {
  const segments = path
    .replace(/^\/api\/v1\//, '')
    .split('/')
    .filter((s) => s && !s.startsWith('{'))
  return segments
    .map((s, i) => (i === 0 ? s : s.charAt(0).toUpperCase() + s.slice(1)))
    .join('')
}

/** 动作名：GET 带路径参数为 Get，否则 List；POST Create；PUT/PATCH Update；DELETE Delete。 */
function actionName(method, path) {
  const hasParam = path.includes('{')
  switch (method) {
    case 'get':
      return hasParam ? 'Get' : 'List'
    case 'post':
      return hasParam ? 'Action' : 'Create'
    case 'put':
    case 'patch':
      return 'Update'
    case 'delete':
      return 'Delete'
    default:
      return method.charAt(0).toUpperCase() + method.slice(1)
  }
}

function rewriteOperationIds(spec) {
  const used = new Set()
  for (const [path, operations] of Object.entries(spec.paths ?? {})) {
    const prefix = pathPrefix(path)
    for (const [method, operation] of Object.entries(operations ?? {})) {
      if (!operation || typeof operation !== 'object') {
        continue
      }
      let id = `${prefix}${actionName(method, path)}`
      let counter = 2
      while (used.has(id)) {
        id = `${prefix}${actionName(method, path)}${counter++}`
      }
      used.add(id)
      operation.operationId = id
    }
  }
  return used.size
}

const spec = await loadSpec()
const total = rewriteOperationIds(spec)
mkdirSync(dirname(SPEC_FILE), { recursive: true })
writeFileSync(SPEC_FILE, JSON.stringify(spec, null, 2), 'utf8')
console.log(`[generate-api] 已重写 ${total} 个 operationId，快照写入 ${SPEC_FILE}`)

// 直接调用本地 CLI 入口（Windows 下 spawn npx.cmd 需要 shell，直接跑 node 更稳）
const cliEntry = resolve(ROOT, 'node_modules/@hey-api/openapi-ts/bin/run.js')
const result = spawnSync(process.execPath, [cliEntry], {
  cwd: ROOT,
  stdio: 'inherit',
  env: { ...process.env, OPENAPI_SPEC: SPEC_FILE },
})
process.exit(result.status ?? 1)
