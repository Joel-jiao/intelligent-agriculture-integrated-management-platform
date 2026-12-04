// Hey API 客户端生成配置（由 scripts/generate-api.mjs 调用，也可单独 `npm run generate-api`）。
// input 优先取环境变量 OPENAPI_SPEC（指向本地快照），否则直接拉后端 Knife4j 的 /v3/api-docs。
import { defineConfig } from '@hey-api/openapi-ts'

export default defineConfig({
  input: process.env.OPENAPI_SPEC ?? 'http://127.0.0.1:3001/v3/api-docs',
  output: 'src/api/generated',
  plugins: [
    '@hey-api/typescript',
    '@hey-api/sdk',
    {
      name: '@hey-api/client-fetch',
      // 运行时配置（baseURL / 鉴权头）由手写的 src/api/hey-api.ts 提供；
      // 注意：必须放在生成目录之外，否则每次生成都会把输出目录整体重建而丢失。
      runtimeConfigPath: './src/api/hey-api.ts',
    },
  ],
})
