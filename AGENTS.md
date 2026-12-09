# AGENTS.md

> 本文件面向在本仓库工作的 AI 编码代理（也适用于人类协作者）：说明项目全貌、架构约定、常见改造路径与踩过的坑。
> 修改代码前请先读完「必须遵守的约定」与「已知问题」。

---

## 0. 工作流铁律：plan → task → build（三次对话一个循环）

任何任务必须按 plan → task → build **三次独立对话**推进，**不得跳步、不得合并、不得在同一轮对话内跨阶段**：

| 对话 | 阶段 | 权限 | 产出（唯一） | 禁止 |
| --- | --- | --- | --- | --- |
| **第 1 次** | plan | 只读 | `plan.md`：调研结论 + 实施步骤 + 影响范围 + 风险 | 改文件、执行有副作用的命令、代写 task.md / build.md |
| **第 2 次** | task | 只读 | `task.md`：可逐条验收的任务清单（依赖顺序 + 验收标准） | 动代码、动数据、代写 plan.md / build.md |
| **第 3 次** | build | 可修改 | `build.md`：实际改动 + 验证结果 + 逐条核对 + 遗留项 | 偏离本循环 task.md 的额外改动 |

补充规则：

- **一轮对话只负责一个阶段，只输出一份 md**；三次对话构成一个完整循环。
- 进入下一阶段必须由用户**新开一轮对话**（如「进入 task」「开始 build」）并确认；上一阶段未确认，不得在本轮自行跨阶段动手。
- build 必须以本循环的 `task.md` 为准；**缺失 task.md 时禁止修改文件**。
- 纯咨询类请求：第 1 次 plan 给出结论并列出可落地事项，第 2 次 task 收敛为「无需改动」，到此结束，明确说明不进入 build。
- build.md 回填完成后循环才结束；此后新任务才开启新循环，不得提前开始下一循环的 build。

### 0.1 一个循环一个目录，三次对话各写一份

同一循环的三次对话共用一个目录，每次对话只新增/更新自己那份文件，**不能只留在聊天里**：

```
.workbuddy/worklog/YYYY-MM-DD_HHmm-<ascii-slug>/
├── plan.md      # 第 1 次对话（plan）产出：背景 / 调研结论 / 方案 / 影响范围 / 风险
├── task.md      # 第 2 次对话（task）产出：可逐条勾选的任务 + 验收标准 + 依赖顺序
└── build.md     # 第 3 次对话（build）产出：实际改动 + 验证结果 + 逐条核对 + 遗留项
```

- 目录名时间与 slug 取自**第 1 次 plan 对话**；task / build 对话直接复用该目录，不得另建。
- **只有新循环才新建目录**；历史循环目录不覆盖、不复用、不删除。
- 模板与完整约定见 `.workbuddy/worklog/README.md`。
- 该目录已被 `.gitignore` 忽略，属本地过程记录，不进版本库。

---

## 1. 项目是什么

**智慧农业平台（IAIMP）**：面向现代农业园区的综合管理系统。一个 Vue 单页应用内承载 **4 个业务门户**（管理员端 / 运维端 / 监管端 / 农户移动端），外加**指挥中心大屏**、**公开溯源 H5** 和**业务端导航页**；后端为 Spring Boot + MySQL，提供统一 REST 接口。

当前阶段（2026-12-04）：后端已基于规范化新库**整体重写**为 MyBatis-Plus，**读/写链路以新接口为准**；前端页面仍按旧契约（裸数组 + 字符串主键）编写，**尚未逐页适配**（见 §8.10）。

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3.5（`<script setup>`）、TypeScript 6、Vite 8、Vue Router 4、Ant Design Vue 4、dayjs；Hey API 生成接口客户端 |
| 后端 | Java 21、Spring Boot 3.3.13、Spring Web MVC、MyBatis-Plus 3.5.7、Knife4j 4.5 |
| 实时 | Eclipse Paho MQTT 1.2.5（订阅 `devices.topic`）+ Spring MVC `SseEmitter`（`GET /api/v1/iot/env-stream`） |
| 视频流 | MediaMTX（RTSP → WebRTC/WHEP，可选；`deploy/mediamtx.yml`，端口 8889/tcp + 8189/udp） |
| 数据库 | MySQL 8.0（库 `agri_platform`，**39 张表 + 1 个视图（`vw_parkStat`）**，utf8mb4） |
| 鉴权 | 手写 HS256 JWT（`exp` 为**毫秒**），`Authorization: Bearer <token>` |

---

## 2. 常用命令

### 前端（仓库根目录）

```bash
npm install
npm run dev          # Vite dev server，默认 5173；/api 代理到 127.0.0.1:3001
npm run type-check   # vue-tsc --build（唯一自动化门禁）
npm run build        # type-check + vite build → dist/
npm run generate-api # 拉取后端 /v3/api-docs → src/api/generated（需后端已启动在 3001）
```

### 后端（`IAIMP-Backend/`）

```bash
./mvnw spring-boot:run          # Windows PowerShell 用 .\mvnw.cmd
./mvnw -DskipTests compile
./mvnw test                     # 纯逻辑单测 + 集成测试（需要本机 MySQL 8）
```

> 本机未全局配置 `JAVA_HOME` 时需先设置，例如
> `$env:JAVA_HOME='C:\Users\joel\.jdks\corretto-21.0.12.1'`。

### 后端测试与部署

```bash
cd IAIMP-Backend && ./mvnw test              # 32 例：状态机 5 + 权限规则 12 + 文档开关 2 + 集成 13（Api 10 / 数据范围 1 / 农户自助 2）
docker compose up -d --build                 # 前端 nginx + 后端 + MySQL 一键起（需 .env）
```

- 集成测试基座是 `src/test/java/com/joel/iaimpbackend/it/IntegrationTestDatabase.java`：
  每次测试进程启动时**删除并重建 `agri_platform_it`**，再执行 `sql/agri_platform.sql`（库名替换）。
  **不要把测试数据源指向 `agri_platform`**，否则开发库会被清空。
- CI：`.github/workflows/ci.yml`，PR 上自动跑 `type-check + build + mvn test`（后端 job 带 MySQL 8 service）。

### 数据库

```bash
# 唯一建表脚本：agri_platform.sql（40 表 + 1 视图 + 初始角色/权限/账号，密码 12345678）
mysql --default-character-set=utf8mb4 -u root -p < "IAIMP-Backend/sql/agri_platform.sql"
# 可选：业务演示数据（地块/工单/设备/批次等），生产不要执行
mysql --default-character-set=utf8mb4 -u root -p agri_platform < "IAIMP-Backend/sql/agri_platform_演示数据.sql"
# 结构变更请直接维护建表脚本；存量库按新结构人工 ALTER（项目未引入 Flyway）
```

> `--default-character-set=utf8mb4` **不可省略**：Windows 下 mysql 客户端默认字符集会导致中文首行即报 `Data too long`。

---

## 3. 目录地图

```
.
├── index.html                 # 挂载点
├── vite.config.ts             # @ 别名 + /api 代理（勿删，见 §8.1）
├── env.d.ts                   # VITE_API_BASE_URL 类型声明
├── openapi-ts.config.ts       # Hey API 配置（输入 /v3/api-docs，输出 src/api/generated）
├── scripts/generate-api.mjs   # 生成脚本：重写 operationId 为可读命名
├── src/
│   ├── main.ts                # 应用入口；AntD 组件「按需显式注册」在此
│   ├── App.vue                # ConfigProvider + 全局加载/错误提示条（非阻断）
│   ├── api/
│   │   ├── http.ts            # 统一 fetch 客户端：超时、Bearer、ApiError（旧契约）
│   │   ├── endpoints.ts       # 接口清单（旧契约，待按新接口适配）
│   │   ├── store.ts           # 全局数据仓库：空容器 + ensureLoaded 按需填充
│   │   ├── hey-api.ts         # Hey API 运行时配置（同源 baseUrl + 自动注入 token）
│   │   └── generated/         # Hey API 生成产物（181 个可读命名函数，勿手改）
│   ├── router/index.ts        # 全部路由 + 登录门禁 beforeEach
│   ├── config/menus.ts        # 三个 PC 门户菜单 + 移动端 tab
│   ├── config/permissions.ts  # 模块键与页面映射
│   ├── composables/           # useAuth / useTheme / useToast / useNetwork / useAntdTheme
│   ├── layouts/               # PortalLayout（PC 侧边栏）/ MobileLayout（手机壳）
│   ├── components/ui/         # 自有基础组件：PageHeader、StatCard、图表、GIS、弹窗、分页…
│   ├── pages/                 # 按业务域分目录（admin/ops/sup/app/iot/farm/trace/...）
│   ├── data/types.ts          # 前端业务实体类型（旧契约，适配新接口时按生成类型替换）
│   ├── utils/format.ts        # 数字/日期格式化、CSV 导出
│   └── assets/theme.css       # 设计系统：CSS 变量 + 明暗主题（唯一色板来源）
├── deploy/nginx.conf          # 生产反代（前端静态 + /api → 后端）
├── scripts/backup.sh          # 数据库备份（mysqldump + 保留策略）
├── .github/workflows/ci.yml   # type-check + build + mvn test（含 MySQL service）
├── Dockerfile / docker-compose.yml
└── IAIMP-Backend/
    ├── Dockerfile
    ├── sql/                   # agri_platform.sql（40 表 + 1 视图 + 初始账号）
    │                          # agri_platform_演示数据.sql（可选业务演示数据）
    └── src/main/java/com/joel/iaimpbackend/
        ├── account/           # 登录、注册、改密（查 users / roles）
        ├── api/               # 各领域控制器（Farm/Iot/Control/Trace/System/Open/…）
        ├── entity/            # 40 个 MyBatis-Plus 实体（@TableName 与表名一致）
        ├── mapper/            # BaseMapper 子接口 + ParkStatMapper（视图只读）
        ├── common/
        │   ├── config/        # MyBatis-Plus 分页/乐观锁、Jackson、CORS、Knife4j、拦截器注册
        │   ├── exception/     # ApiException + GlobalExceptionHandler
        │   ├── result/        # ApiResult / PageResult
        │   └── security/      # JWT、CurrentUser、AuthInterceptor、PermissionCatalog、DataScope
        └── support/           # NaturalKeyGenerator、StateMachine、ScreenAccountInitializer
```

---

## 4. 必须遵守的约定

### 4.1 数据只有一个来源：后端接口

- **禁止**新增 mock、`db.json`、本地假数据或「接口失败静默回退假数据」。`src/api/http.ts` 的原则是失败即抛 `ApiError`，由调用方显式处理。
- 页面从 `@/api/store` 读数据；store 里只有**空容器**，`ensureLoaded()` 按需从后端拉取后**就地填充**。
- 加载失败 → `backend.status = 'error'` → `App.vue` 顶部错误条提示（非阻断，页面空态呈现）。不要为了「看起来有数据」绕过加载。

### 4.2 引用稳定性

`store.ts` 导出的 `reactive([])` / `reactive({})` 被页面直接 import，**不能整体重新赋值**（会断掉引用）。新增集合时必须：

1. 在 store 声明空容器；
2. 在 `fillArray(...)` / `fillObjectIfPresent(...)` 中填充；
3. 在 `clearAll()` 中清空；
4. 在 `loaders` 注册表中登记「拉取 + 填充」两步；
5. 若属于公开数据，同步加进 `loadPublicData()`。

### 4.3 鉴权与门禁

- 账号存 **`users`** 表：`portal`（admin/ops/sup/app）+ `account` 唯一定位，`role_id` 关联 `roles`，密码为 BCrypt。
- **模块权限的唯一数据源是 `role_permissions` 表**（`role_id` + `module`），不再读 `roles.permissions` JSON。
  **每个权限键必须被 `PermissionCatalog` 至少一条规则引用**（否则「勾选后接口不生效」），
  前后端清单（`Permissions.ALL` ↔ `permissionModules.ts`）需同步；`dashboard` / `gis` 等纯聚合页面不设键，
  页面门禁映射到其真实数据接口的模块（如 `/sup/quality` → `sup-pesticide`）。
- 令牌存 `localStorage.agri_platform_token`；会话存 `localStorage.agri_platform_sessions`。
- **JWT 的 `exp` 是毫秒时间戳**（`JwtService` 手写 HS256）。**不要替换成标准 JWT 库**——标准库 `exp` 为秒，会让前端判断立刻失效。
- `hasSession` = 有 token **且** 有 session；`useAuth` 模块加载时会清理「过期令牌 / 无 token 残留 session」两类脏数据。
- 路由守卫：`meta.requiresAuth === true` 的记录未登录则跳 `loginPaths[portal]`。**新增受保护路由必须同时带 `requiresAuth` 与 `portal`**。
- 公开白名单前后端同步，后端是 `AuthInterceptor.PUBLIC`，**只有 5 条**：
  `POST /auth/login`、`POST /auth/register`、`GET /park/overview`、`GET /system/info`、`GET /trace/codes/{code}`。
  公开接口带有效 token 时也会写入 `CurrentUser`，便于按身份做数据隔离。
- **扫码限流**：`GET /trace/codes/{code}` 按 `IP + code` 计数（`app.trace.rate-limit.*`，默认 60 次 / 60 秒），
  超限 **429**；计数在单实例内存（重启清零、多实例不共享），生产应仅经 nginx 暴露以获取真实 IP。
- **开放接口 `X-API-Key`**：仅当 `openApis` 登记行**启用**且「方法 + 路径」精确匹配时放行（登记行即授权，
  该分支**跳过 `PermissionCatalog`**，`portal=openapi` 不受农户数据范围影响）；密钥由服务端 `SecureRandom` 生成，
  列表 / 详情返回 `******`，真值仅 `GET /system/open-apis/{id}/key`；**无自助轮换 / 无过期 / 明文存库**，
  演示行 `/open/weather`、`/open/soil` 无对应处理器。
- 接口侧由 `PermissionCatalog` 判定「(方法, 路径前缀) → 允许模块集合」，**any-of 语义**；**未登记 = 默认 403**（日志 WARN）。
  → **新增接口必须登记规则**，否则前端调用会被拦。
- 数据隔离：`DataScopeService` 依据 `users.plotScope`（`P-01` / `P-02、P-06` / `全部地块`），只对 `portal == app` 生效；
  查不到范围时**返回空集而不是放行**。
- **只读大屏**：角色 `SCREEN` 的所有非 GET 请求一律 403；账号 `screen` 由 `ScreenAccountInitializer` 幂等补建
  （`app.screen.enabled=false` 可关闭）。改角色名时两处同步，否则保护失效。
- **本人资料走 `GET/PATCH /api/v1/system/me`**，权限是「登录即可」。`PATCH /me` 只接受
  `name/phone/email/department/position/office/dutyPhone/bio` 八个资料字段，
  监管专属字段 `unit/jurisdiction/address/remark`（**只接受字符串**，`trim` 后空串转 `NULL`，长度分别 ≤128/128/255/500，超长 400），
  以及通知偏好 `notifySms/notifyWeekly/notifyAlarm`（**只接受 JSON 布尔值**，其它类型 400）、
  会话超时 `sessionTimeout`（**只接受 5~43200 的整数分钟**，其它类型 / 越界 400）——**不要**把请求体透传给 Mapper，
  否则任何登录用户都能把自己改成管理员。
- **会话超时只对新登录生效**：`AuthService.sessionTimeoutMs` 在登录时读 `users.sessionTimeout` 算 TTL；
  签发链路对 `≤ 0` **不报错而是回落到全局默认 12 小时**（`app.auth.ttl-ms`）并打 **WARN**（`JwtService` 的第二重兜底保持静默），
  所以写入侧必须挡住非法值：`/system/me` 与 `/system/users` 共用 `support.SessionTimeout`（5~43200 的整数），
  实体字段用 `support.StrictIntegerDeserializer` 拒绝小数 / 字符串（否则 Jackson 会把 `12.5` 截断成 `12`）。
  已签发的令牌不受影响。
- 登录失败 5 次锁定 10 分钟；登录 / 写操作审计落 `auditLogs`。
  **登录审计必须独立事务提交**：`AuthService.login` 是 `@Transactional`，失败分支抛 `ApiException` 会让外层事务回滚，
  写在同一事务里的失败记录会被一并撤销 —— 因此统一走 `account.LoginAuditWriter`（`Propagation.REQUIRES_NEW`）。
  密码错误（`action=密码错误`）与账号不存在（`action=登录失败（账号不存在）`，`accountId` 为空、`name` 记尝试的账号）都会落库；
  锁定（429）在查库前抛出，**不**写审计。`GET /api/v1/system/audit-logs` 支持可选 `logType=login|operation`
  （不传返回全量，非法值 400）；前端「登录日志」页固定传 `login`、「操作审计」页固定传 `operation`
  （均走生成函数 `systemAuditLogsList`，固定传 `logType`）。
  **退出登录**：前端 `useAuth.logout` 仅在「本次退出会清空令牌」时调用 `POST /auth/logout`（3 秒超时、失败静默），
  服务端按 `jti` 吊销当前令牌并写一条 `logType=login` / `action=退出登录` 审计（`accountId` 按 `portal+account` 回查）；
  `forceLogout`（401 / 改密）不调用；`/api/v1/auth/` 不产生 `operation` 行。
  `loginSessions` 表**无写入方、无页面消费**，属历史遗留；`/system/login-sessions` 与 `audit-logs` 同挂 `logs`
  （并保留 `workbench` 引用，避免该权限键失去唯一规则）。
  **操作审计**：`appendAudit` 按 `portal + account` 回查 `users.id` 写 `accountId`；`/api/v1/auth/*` 仍不写 operation 行
  （登出只写 `login` 审计，改密 / 注册当前无审计记录）；历史 operation 行 `accountId` 为空，前端「账号」列显示 `—`。

### 4.4 主键与状态

- **前端不生成主键**。自然键由 `NaturalKeyGenerator` 在服务端发号：`idSequences` 表 `SELECT ... FOR UPDATE` + 同事务 +1，
  游标缺失时按表内最大值自愈；号段格式集中在该类 `FORMATS`。新增号段必须登记，否则 `POST` 会 400。
- 主键为 `BIGINT AUTO_INCREMENT` 的表不传 `id`，由数据库生成；业务编号（`plots.code`、`batches.batchNo`、
  `inspections.reportNo`、`traceCodes.code`、`recalls.no` 等）由发号器生成。
- **状态流转由 `StateMachine` 统一约束**：`workOrders / alarms / batches / recalls / traceCodes` 的状态跳变非法时 400。
  新增状态枚举必须同步该类。
- **召回是级联动作**：`POST /trace/recalls` 同事务把批次置「已召回」、该批次全部单品码置「已作废」。
  不要再在前端手动 PATCH 批次状态。
- **赋码有两道闸**：批次已召回、或存在 `result=不合格` 的检测报告，都拒绝赋码。
- **时间线自动写入**：赋码 / 召回 / 检测报告创建会在同事务写 `traceTimeline`（「已赋码」按批次幂等并更新累计数、
  「已召回」幂等、「质量检测」每份报告一条）；列表与扫码时间线按 `date,id` 升序。手动 `POST /trace/timeline` 仍保留。
- **告警联动站内消息**：`POST /alarm/alarms` 与状态**实际变化**的 `PATCH` 会在同事务写 `messages`
  （`fromAccount` 取当前账号、无投递对象、全局可见；同状态 / 只改处置人不重复写）。写消息统一走
  `support/AlarmMessageWriter`，手工创建与告警引擎共用同一实现。
- **告警引擎（定时扫描）**：`alarmRules` 配「地块 + 指标 + 比较符 + 阈值 + 等级 + cooldown」，
  `support/AlarmEngine` 按 `app.alarm.engine.interval-ms`（默认 60s）读取**最近 `max-age-minutes`**
  （默认 30min）内的 `envReadings`，命中即生成 `待确认` 告警并写站内消息；去重按规则
  `lastTriggered + cooldownMinutes`。调度为**单实例内存**（无分布式锁、多实例会重复扫描），
  `app.alarm.engine.enabled=false` 可整体关闭；**不做采集**（C2）——没有新读数就不会产生告警。

### 4.5 乐观锁与统一响应

- 15 张有更新接口的表带 `version INT NOT NULL DEFAULT 0`；实体字段标 `@Version`，分页与乐观锁插件在 `MybatisPlusConfig` 注册。
- `PATCH` 请求体带 `version` → 追加 `WHERE version = ?`；不匹配时 **`assertUpdated` 返回 409**（行不存在才 404）。
  判定依据是列类型，不是列名（`sysInfo.version VARCHAR` 是展示字段）。
- 所有接口返回 `ApiResult{code,message,data}`，`code` 与 HTTP 状态码同值；列表为 `PageResult{records,total,current,size,pages}`。
- 校验失败 400、唯一键 409、外键/CHECK 400、未登录 401、越权 403、无匹配 handler 404、乐观锁冲突 409、兜底 500。

### 4.6 多门户

`Portal = 'admin' | 'ops' | 'sup' | 'app'`。新增/调整门户要同步改动 6 处：

1. `composables/useAuth.ts` → `Portal` 类型、`portalNames`
2. `router/index.ts` → `loginPaths` + 门户路由块
3. `components/ui/PortalLogin.vue` → `portalPath` 与 `otherPortals` 文案
4. `config/menus.ts` → 菜单分组
5. `pages/PortalsPage.vue` → 门户卡片
6. 后端 `AuthService.PORTAL_NAMES`

### 4.7 样式与主题

- 设计系统唯一来源：`src/assets/theme.css`（`:root` 与 `[data-theme="dark"]` 的 CSS 变量）。
- 页面样式优先用变量：`--primary`、`--text-primary`、`--bg-card`、`--border-card`、`--radius-card`…；**不要硬编码文本色/背景色**。
- AntD 的局部覆盖写在 `assets/antd-overrides.css`，不要塞进 SFC 的 `<style>`。
- AntD 组件在 `main.ts` **按需显式注册**：新用 `Tooltip`/`Select`/`Table` 等必须同步 `import` + `.use()`。

### 4.8 组件与 GIS

- 表格、分页、弹窗、图表、GIS 一律使用 `src/components/ui/*`，**不要引入 ECharts / Element Plus**。
- 全局提示统一 `useToast()`，不要直接调 antd 静态 `message`。
- 地图唯一入口 `src/components/ui/GisMap.vue`：坐标以 `lng`/`lat`（WGS84）为准，出入口经 `utils/geo.ts`
  做 `wgs84↔gcj02` 转换（高德瓦片为 GCJ-02）。去掉纠偏会整体偏移 100~600 米。
- 面积/周长统一走 `utils/geo.ts`，不要手写像素比或引入 turf。

### 4.9 实时采集与推送

- **MQTT 采集**：`MqttEnvSubscriber` 订阅 `app.mqtt.topic`（默认 `iot/#`），按 `devices.topic`
  **精确匹配且必须唯一**定位设备；报文统一走 `EnvIngestService`（HTTP `POST /iot/env-readings` 也复用），
  8 个指标至少填 1 个，payload >4KB / 坏 JSON / 未知 topic 一律丢弃并 WARN。
- **SSE 推送**：`GET /api/v1/iot/env-stream`（需 `IOT` 或 `APP_ENV`），订阅时固化 `DataScope` 地块范围；
  事件 `event: env / id / data` 只推本实例订阅者，心跳 15s。前端用 **fetch 流式读取 + Bearer**
  （`EventSource` 不能带请求头），不要改成 Cookie / 查询参数令牌。
- **默认关闭**：`MQTT_ENABLED=false` 时后端不连 broker；模拟器 `MQTT_SIMULATOR_ENABLED=false` 且仅在
  MQTT 已连接时发布，**生产禁用**。单实例假设：多实例会重复入库、推送不跨实例。
- **反代要求**：nginx 的 `/api/v1/iot/env-stream` 必须 `proxy_buffering off` + 长 `proxy_read_timeout`，
  否则事件被攒批或 60s 断开；改 nginx 后要用 `curl -N` 实测 >60s。
- 采集不更新 `devices.status/lastSeen`，也不即时触发告警（告警仍由 `AlarmEngine` 60s 轮询）。

### 4.10 设备下发（命令）

- **命令主题** `iot/cmd/{deviceId}`（`app.mqtt.command-topic-prefix`），payload `{commandId,no,deviceId,action,issuedAt}`；
  **回执固定** `iot/cmd/ack`（`app.mqtt.command-ack-topic`），payload `{commandId,result,message}`。命令主题**不得**复用 `devices.topic`（那是遥测主题）。
- **分流是硬要求**：C2 订阅 `iot/#`，`MqttEnvSubscriber` 必须先把回执主题交给 Spring 事件、把命令前缀直接忽略，否则每条命令都会被 `EnvIngestService` 当坏读数刷 WARN。
- **状态枚举** `待下发 / 已下发 / 成功 / 失败 / 超时`，已登记 `StateMachine`（`deviceCommands`）。终态不可再变；回执幂等靠状态机 + 乐观锁，不做 ack 去重表。
- **下发失败不是接口失败**：`POST` 仍返回 200 + `status=失败` + `resultMessage`（broker 未连接属可预期降级），前端必须读 `status` 而不是把 200 当成执行成功。
- **日志口径**：`deviceControlLogs.result` 只有 成功/失败，仅在命令进入终态时补写一条（超时记失败）；不再「点一下立即写日志」。
- **不更新** `devices.status/lastSeen`；在线/离线仍属设备管理语义。
- **单实例假设**：超时扫描与 MQTT 订阅均为进程内；不做重发、批量事务、优先级队列。
- **演示回执**：`app.mqtt.simulator.auto-ack=true`（且 `simulator.enabled=true`）时命令约 1.5s 自动回成功，默认关闭、生产禁用。
- 农户端走 `/api/v1/farmer/device-commands`（`APP_DEVICE`，按 `plotScope` 校验与分页）；管理端走 `/api/v1/control/device-commands`（`CONTROL`）。

### 4.11 文件存储（本地磁盘）

- 二进制落在 `app.storage.root`（默认 `./uploads`；Docker 为命名卷 `uploads-data` 挂载的 `/app/uploads`），
  按 `yyyy/MM/F-xx.ext` 分目录；`files.url` 只存**相对路径**，不是公网 URL，也不做静态目录映射。
- 上传 `POST /api/v1/system/files/upload`（multipart，字段 `file`，上限 `app.storage.max-file-mb` 默认 50MB，
  需与 `spring.servlet.multipart.max-file-size` 一致）；原 JSON `POST /system/files` 已删除。
- 下载 `GET /api/v1/system/files/{id}/content`（`FILES` 权限，必须带 Bearer）。仅 `png/jpeg/webp/gif` 用 `inline`，
  其余一律 `attachment`，禁止 svg/html 内联；文件名经 `filename*=UTF-8''` 编码并过滤控制字符。
- 删除是**物理删除**：先删库再尽力删文件（失败仅 WARN，不回滚）；无回收站/软删除，页面文案不得写「可恢复」。
- 演示数据 2 条 `files` 行没有对应二进制，下载 404 属预期；Docker 卷与 `scripts/backup.sh` 的 `UPLOAD_DIR`
  必须同批维护。本地盘不共享：多实例部署需共享卷或换对象存储，否则跨实例下载 404。

### 4.12 工单现场照片

- 照片 = `workOrderPhotos` 关联行（workOrderId + fileId + uploader 快照）+ `files` 行 + 本地磁盘文件，
  三者一体；**删除照片**（`DELETE /api/v1/farm/work-order-photos/{id}`，仅 FARM）同事务删两行、尽力删文件。
- 接口形状与 work-order-executions 一致：`GET/POST /api/v1/farm/work-order-photos` → `FARM, APP_TASKS`，
  其余 `FARM`；`GET /{id}/content` 服务端按照片 → files → `FileStorageService.resolve` 流式转发（图片 inline），
  **不放开** `/system/files/*` 给农户。所有读写都按 工单 → plotId 做数据范围校验。
- `POST` 仅接受 `image/*`（其余 400）；二进制走共用 `FileUploadService`（发号 `F-`、落盘、插 files 行、失败删文件），
  `/system/files/upload` 与照片上传共用该服务，改上传口径两处同步。
- **验收门禁**：`PATCH /farm/work-orders/{id}` 状态流转到 `待验收` 时校验照片数 ≥ 1（否则 400「提交验收前需至少上传 1 张现场照片」）；
  接单 / 进行中 / 验收通过不受影响。前端提交按钮同步拦截。
- 管理端详情页只预览/删除照片（不上传）；上传是执行农户的动作。工单删除级联只删照片行（FK CASCADE），
  `files` 行与磁盘文件会残留（运维可在文件存储页手动清理）——页面不得宣称「随工单一并删除」。

### 4.13 PDF 报表导出

- `POST /api/v1/system/export-pdf`（`REPORT` / `SUP_REPORT`，any-of）：**通用「数据集 → PDF」端点**——前端传
  已聚合的 `title / subtitle / headers / rows / filename`，后端 OpenPDF 只做渲染 + 同事务登记
  `exportRecords`（operator 取 CurrentUser、status='已完成'），**不在后端重写任何报表查询**。
- 字体随包：`resources/fonts/NotoSansSC-Regular.ttf`（SIL OFL，~17MB，TrueType）。OpenPDF（iText 2.x 分支）
  **读不了 CFF 轮廓的 OTF**，必须 TTF；`PdfFontService` 用 `IDENTITY_H + EMBEDDED` 加载并缓存，漏参数中文全空白。
- `rows` 上限 **2000**（超出 400「请改用 Excel 导出」）；列数上限 20，参差行按表头截断/补空；空 rows 出「无数据」行。
- `ExportRecordController.create` **不透传请求体的 status / operator / time**（服务端补齐）：
  `status` 列有 CHECK（待处理/进行中/已完成/失败），历史前端传 `成功` 会 500——前端登记只传 name/format/rows。
- 前端下载走 `postBlob`（POST + JSON → Blob，`fetchBlob` 只支持 GET）+ `saveBlob`（`<a download>`，revoke）；
  PDF 渲染在服务端，前端不再重复登记（ReportExportPage 的本地记录列表仅展示）。
- 后端渲染异常由 `GlobalExceptionHandler` 兜底 500，不写「失败」登记行。

---

### 4.14 站内消息与通知

- 写入统一走 `support/NotificationWriter`：`toAccount=null` 表示**全局消息**（B4 告警语义，仅农户端可见），非空表示**仅该账号可见**（`users.account` 全局唯一）；`category` 取 `告警/工单/召回/安全/系统`，为空的历史行按「告警」展示。
- 三个发送端：
  1. **催办** `POST /api/v1/farm/work-orders/{id}/urge`（仅 `FARM`）：状态须为 `待接单/进行中/待验收`，执行人须存在且启用；
  2. **召回**：`RecallController.create` 同事务写，接收人优先 `batches.farmerId`，为空时按 `plotScope` 反查农户；等级 `一级→紧急`、`二级→重要`；找不到接收人不报错；
  3. **异地登录**：`AuthService.login` 成功后比较「当前 IP」与「上一次成功登录审计的 IP」，不同则写一条 `category=安全` 消息。必须走 `support/LoginAlertWriter`（`REQUIRES_NEW`）且在写本次登录审计**之前**调用；失败只 WARN，绝不影响登录。只比 IP，XFF 可伪造 / NAT 会误报，仅作提醒。
- 可见性在 `MessageController` 行级过滤：定向消息仅收件账号；全局消息仅 `portal=app`。`GET / PATCH /api/v1/message` 登录即可（PATCH 只允许改 `read`），`POST / DELETE` 仍需 `ALARM`。
- `messages.read` 仍是**整行共享**：全局消息任一农户点开即全员已读（B4 遗留），定向消息不受影响。
- **不做**短信 / 邮件 / 推送 / 模板配置；`notifySms / notifyWeekly / notifyAlarm` 仍只记录偏好。

---

### 4.15 视频流播放（MediaMTX）

- **链路固定**：海康摄像头（RTSP）→ MediaMTX → 浏览器 **WebRTC/WHEP**；Spring Boot 不参与媒体转发，不新增后端流接口。
- **MediaMTX 不原生输出 HTTP-FLV**：主路径只用 WebRTC；HTTP-FLV 需 SRS/nginx-rtmp/FFmpeg 网关，延迟 1~3s，不作为 <1s 验收路径。
- **通道命名**：`devices.no` 归一化（小写、去掉所有非字母数字字符，如 `CAM-01 → cam01`，**不能含下划线**），必须与 `deploy/mediamtx.yml` 的 `paths` 一致；**不新增 `devices.streamPath` 列**。
- **RTSP 必须走 TCP**：每个 path 显式 `rtspTransport: tcp`，否则 UDP 丢包会花屏/卡顿；摄像头编码必须是 **H.264**，H.265 在浏览器 WebRTC 下兼容性很差。
- **端口**：WHEP 信令 `8889/tcp`，媒体 `8189/udp`（必须放通）；Docker/NAT 下配置 `webrtcAdditionalHosts`；生产 HTTPS 页面必须同源反代 WHEP，避免混合内容。
- **前端**：`VideoStage.vue` 用原生 `RTCPeerConnection` + WHEP，不引入播放器库；`<video autoplay muted playsinline>`；切换/卸载必须关闭 PeerConnection。
- **网格上限**：同屏最多 4 路 WebRTC；预览优先子码流；无摄像头/未启动 MediaMTX 时显示明确空态或错误，**禁止假画面**。
- **部署**：`deploy/mediamtx.yml` + docker compose `mediamtx` 服务；摄像头密码走环境变量（`MEDIAMTX_CAM01_SOURCE`），仓库只留占位符。
- **单实例假设**：MediaMTX 与前端连接均为单实例/进程内语义；多实例扩容需另行设计共享媒体与 ICE 方案。

---

## 5. 常见改造路径

### 5.1 新增一个业务页面

1. 在 `src/pages/<域>/XxxPage.vue` 新建，顶部用 `PageHeader`。
2. `src/router/index.ts` 对应门户 `children` 加一条（必带 `meta.title`、`requiresAuth`、`portal`）。
3. `src/config/menus.ts` 加菜单项；`config/permissions.ts` 映射模块键。
4. 数据优先用 `src/api/generated` 的生成函数（见 5.3）；新集合按 4.2 扩展 store。
5. `npm run type-check` 通过后再交付。

### 5.2 新增一个后端接口 / 表

**后端**

1. `sql/agri_platform.sql` 加表（或复用现有表），`entity/` 加实体（`@TableName` 与表名一致，保留字列加反引号）。
2. `mapper/` 加 `BaseMapper` 子接口。
3. 在对应域 Controller 加接口；写接口补 `@PostMapping/@PatchMapping/@DeleteMapping`；
   需要发号就注入 `NaturalKeyGenerator`，需要状态流转就登记 `StateMachine`。
4. 在 `PermissionCatalog` 登记「(方法, 路径前缀) → 模块」，否则默认 403。
5. 方法加 `@Operation(summary=...)`，域上加 `@Tag`；公开接口同步 `AuthInterceptor.PUBLIC`（仅限确有必要的 5 类）。
6. 跑 `./mvnw test`（会重建 `agri_platform_it`）。

**前端**

1. `npm run generate-api` 重新生成客户端（后端需已启动）。
   生成客户端已覆盖农户自助（`/farmer/plots`、`/farmer/device-controls`）、审计日志 `logType`、
   开放接口密钥（`/system/open-apis/{id}/key`）；这些路径不要再写裸 `apiGet` / `apiPost`。
2. 页面直接调用生成函数，或按 4.2 扩展 store + loaders。

### 5.3 前端适配新接口（当前阶段任务）

新库主键为 BIGINT、响应统一为 `ApiResult` 包装，旧页面（`endpoints.ts` + `store.ts` + `http.ts`）**尚未适配**。
适配时以 `src/api/generated` 为准，逐门户替换：

```ts
import { farmPlotsList, farmPlotsCreate } from '@/api/generated'

const { data } = await farmPlotsList({ query: { page: 1, size: 10 } })
// data: PageResult<Plot>，不再是裸数组
```

规则：失败必须 `toast.error`；不要假装保存成功；不要在前端生成主键。

---

## 6. 后端约定

- **实体 / 表**：`entity.Xxx` 的 `@TableName` 与物理表名严格一致（camelCase）；接口路径按域分组（`/farm/plots`、`/trace/codes`）。
- **列名是驼峰**：`application.yaml` 必须保持 `mybatis-plus.configuration.map-underscore-to-camel-case: false`，
  否则 `plotScope` / `batchNo` 会被映射成 `plot_scope` / `batch_no` 而报 `Unknown column`。
- **保留字列**：`read` / `key` / `window` / `rows` / `format` / `interval` / `desc` 必须在 `@TableField` 中写反引号。
- **视图只读**：`ParkStatMapper` 只做查询，不提供写方法。
- **分页**：`PageResult` 由分页插件产出；列表接口统一 `page` / `size` 参数。
- **JSON 列**：实体字段用 `JacksonTypeHandler`；日期格式统一由 `JacksonConfig` 输出 `yyyy-MM-dd HH:mm:ss`。
- **单例 / 聚合**：`systemSettings`、`screenConfig` 用固定 `id` 读写；公开概览 `vw_parkStat` 只提供实时统计，
  园区名称/地址/面积/负责人等静态信息由前端 `src/config/park.ts` 维护（不落库、不调接口）。
  **新增单例接口必须自带「空表默认值 + upsert」**（`GET` 不返回 null、`PATCH` 在 `updateById == 0` 时 `insert`，
  并捕获 `DuplicateKeyException` 回退更新），否则空库下写入会 404 —— `SystemSettingsController` 与
  `ScreenConfigController` 都是这个形状。`systemSettings` 只登记备份策略（开关 / 频率 / 保留份数），
  **后端没有任何定时任务消费它**，真实备份由 `scripts/backup.sh` + cron 执行且脚本不读库；
  页面文案不得暗示平台会按该配置自动备份。
- **SQL 安全**：表名、列名只能来自实体/Mapper 常量或控制器字面量，**绝不能**来自请求参数。
- 表结构由 `sql/` 脚本管理，项目不引入 Flyway；改表后维护脚本并人工 ALTER 存量库。

---

## 7. 数据库

- MySQL 8.0+，库 `agri_platform`，`utf8mb4` / `utf8mb4_unicode_ci`，**39 张表 + 1 个视图（`vw_parkStat`）**。
- 初始数据在 `agri_platform.sql` 末尾：`roles`、`role_permissions`、`users`（BCrypt，密码 `12345678`）。
- 演示数据在 `agri_platform_演示数据.sql`：按外键依赖顺序插入，`INSERT IGNORE` 幂等，结尾回写 `idSequences` 防撞号；
  **生产不要执行**。
- 集成测试库 `agri_platform_it` 由测试基座自动重建，**不要手工指向它做开发**。
- `schemaMigrations` 是历史遗留表（旧迁移器已删除，当前无代码读写），保留仅为未来迁移框架复用，不要写入业务数据。
- 新加字段顺序：`sql/agri_platform.sql` → 存量库人工 `ALTER` → `entity` → 前端类型（适配后由生成类型覆盖）。

---

## 8. 已知问题与陷阱（都真实踩过）

1. **不要删 Vite 代理**。删掉后 `/api/v1/*` 会落到 dev server 自身、返回 `index.html` + HTTP 200，全站数据加载失败。
2. **中文 SQL 导入必须带 `--default-character-set=utf8mb4`**，否则首条 insert 即 `Data too long`。
3. **登录态脏数据**：无 token 但有 session 会被误判为已登录 → 受保护接口 401 风暴。`useAuth` 顶部的清理逻辑不要移除。
4. **令牌过期不再"静默变空"**：`http.ts` 收到 401（非登录接口）会广播 `agri:auth-expired`，`App.vue` 清会话并跳登录页。
5. **数据库账号走 env**：`${DB_USERNAME:root}` / `${DB_PASSWORD:password}`；`AUTH_SECRET` 仍是示例串，
   启动会打 ERROR 级安全告警，生产请设 `AUTH_ENFORCE_SECRET=true`。
6. **死文件已清理**：旧 `account/Account`、`resource/` 包、11 个旧 Controller 已删除，不要再从旧文档/旧分支找回。
7. **页面里仍有演示性交互**：`OpsWorkbenchPage` 的健康抖动、`CommandScreenPage` 的轮播。
   环境页已接 SSE 实时状态与最新读数（C2），但历史曲线仍来自 `envReadings` 拉取，且 `DashboardPage`
   的环境聚合不走推送。
8. **没有 ESLint / Prettier**，唯一自动门禁是 `vue-tsc`；交付前务必 `npm run type-check`（必要时 `npm run build`）。
9. 前端同时存在 `pages/control/DeviceControlPage.vue` 与 `pages/device/DeviceControlPage.vue`、
   `pages/public/LoginPage.vue` 与 `pages/login/LoginPage.vue`——改错文件不会有报错，只会「没生效」。
10. **前端阶段断裂（当前最大缺口）**：页面仍按旧契约（裸数组、字符串主键、`{"error":...}`）编写，
    新后端返回 `ApiResult` + BIGINT 主键，多数页面会空态/报错。适配是独立任务，不要在后端改动里顺手"兼容旧格式"。
11. **驼峰列映射**：见 §6；漏配会报 `Unknown column 'plot_scope'`。
12. **保留字列**：`interval` / `desc` 等漏写反引号会导致 SQL 语法错误。
13. **集成测试会删库重建**：`IntegrationTestDatabase` 只操作 `agri_platform_it`，务必不要改指开发库。
14. **docker initdb 只对新数据卷生效**：已存在的 `mysql-data` 卷不会重跑 `agri_platform.sql`，升级需手动执行或重建卷。

---

## 9. 完工检查清单

- [ ] `npm run type-check` 通过（交付前再跑一次 `npm run build`）
- [ ] 后端 `./mvnw -DskipTests compile` 通过
- [ ] `cd IAIMP-Backend && ./mvnw test` 通过（含真实 MySQL 集成测试）
- [ ] 后端在 3001 启动，`GET /v3/api-docs` 正常；需要时已执行 `npm run generate-api`
- [ ] 新增接口已在 `PermissionCatalog` 登记；新增页面已在 `config/permissions.ts` 映射模块
- [ ] 新增发号段已在 `NaturalKeyGenerator.FORMATS` 登记；前端没有用「长度 + 1」造主键
- [ ] 新增状态枚举已同步 `StateMachine`
- [ ] 新增 AntD 组件已写入 `main.ts`
- [ ] 明暗主题切换后新页面文字/背景仍可读
- [ ] 地图相关改动经过 `toDisplay` / `fromDisplay`（WGS84 ↔ GCJ-02）
- [ ] 视频流改动已验证摄像头 H.264、RTSP over TCP、8189/udp；未配置时页面为空态而非假画面
- [ ] 提交信息用中文短句（与仓库现有风格一致）

---

## 10. 红线

- 不把 plan / task / build 合并到一轮对话、不跳阶段就动代码（见 §0）。
- 不删除 `.workbuddy/`（项目记忆与工作日志）。
- 不把令牌、数据库密码、`AUTH_SECRET` 等密钥写入代码或提交。
- 不恢复 mock 后端，不引入第二套数据源。
- 不改「实体 `@TableName` ↔ 物理表名」的对应关系。
- 不把用户输入拼进 SQL 标识符。
- 不擅自替换鉴权实现（毫秒 `exp` 是前后端契约）。
- 不把摄像头 RTSP 地址 / 密码下发给浏览器，也不把真实凭据写入仓库。
