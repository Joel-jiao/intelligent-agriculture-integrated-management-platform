# 智慧农业平台（IAIMP）

> 一个平台 · 四类角色 · 两端一屏
> Intelligent Agriculture Integrated Management Platform

面向现代农业园区的综合管理系统：把**物联网监测、远程控制、农事生产、质量溯源、监管预警、系统运维**收进同一套前端，用四个业务门户分别服务园区管理员、运维人员、监管部门和一线农户，另配指挥中心大屏与面向消费者的扫码溯源页。

前端 **Vue 3 + TypeScript + Vite + Ant Design Vue**，后端 **Spring Boot 3 + MySQL 8**，数据全部来自真实接口，不含 mock。

---

## 功能概览

| 门户 | 使用角色 | 核心能力 |
| --- | --- | --- |
| 管理员端 `/login` | 园区业务管理员 | 综合看板、环境监测、设备/灌溉/联动控制、地块档案、农事工单、农资与采收、溯源批次与赋码、检测报告、召回、GIS、告警处置、报表导出、大屏配置 |
| 运维端 `/ops/login` | 系统运维人员 | 运维工作台、租户、用户、RBAC 角色权限、设备接入、数据字典、第三方接口、文件存储、登录/操作日志、数据库备份 |
| 监管端 `/sup/login` | 政府农业监管部门 | 辖区监管总览、质量安全总览、溯源查询、农药农资台账、监管预警、监管报表 |
| 农户移动端 `/app/login` | 一线生产人员 | 任务列表与详情、现场打卡、告警消息、环境查看、设备控制、扫码录入、我的地块与地块申报 |
| 指挥中心大屏 `/screen` | 园区管理者 | 深色可视化大屏：综合态势、环境曲线、设备状态、告警动态（需登录） |
| 溯源 H5 `/trace/h5/:code` | 消费者 | 微信扫码免登录查看产地、批次、农事时间线、检测报告 |
| 业务端总览 `/portals` | 所有人 | 各门户入口导航（免登录） |

规模化数据：**61 个 Vue 页面组件**、**REST 操作以 `/v3/api-docs` 为准**、**39 张表 + 1 个视图（`vw_parkStat`）**（`roles` / `role_permissions` / `users` + 业务表 + `idSequences` / `auditLogs` 等基础设施表）。

---

## 技术栈

| 层次 | 选型 |
| --- | --- |
| 前端框架 | Vue 3.5（`<script setup>` + Composition API） |
| 语言 / 构建 | TypeScript 6、Vite 8、`vue-tsc` |
| 路由 | Vue Router 4（History 模式 + 全局登录门禁） |
| UI | Ant Design Vue 4（按需注册）+ 自有设计系统（CSS 变量，支持明暗主题） |
| 状态 | 轻量自建仓库：`reactive` 容器 + 统一加载，无 Pinia/Vuex |
| 图表 / 地图 | 自绘 SVG 组件（LineChart / BarChart / DonutChart / GisMap），不引入图表库 |
| 后端 | Java 21、Spring Boot 3.3.13、Spring Web MVC |
| 实时 | Eclipse Paho MQTT + SSE（`GET /api/v1/iot/env-stream`，默认关闭需 broker） |
| 视频流 | MediaMTX（RTSP → WebRTC/WHEP，可选；需现场摄像头与 H.264 编码） |
| 持久化 | MyBatis-Plus 3.5.7（实体 / Mapper，分页 + 乐观锁插件） |
| 数据库 | MySQL 8.0（`utf8mb4`）：39 张表 + 1 个视图（`vw_parkStat`） |
| 认证 | 手写 HS256 JWT，`Authorization: Bearer <token>`，有效期 12 小时 |
| 接口文档 | Knife4j 4.5 / OpenAPI 3；前端客户端由 Hey API 生成 |

---

## 整体架构

```
┌──────────────────────────── 浏览器 ────────────────────────────┐
│  Vue SPA (5173)                                                │
│  ├─ App.vue        数据准入层：ready 才渲染业务页               │
│  ├─ router         按 portal 做登录门禁                         │
│  ├─ pages          4 门户 + 大屏 + 溯源 H5 + 导航页             │
│  └─ api/store      空容器 → ensureLoaded() 按需填充             │
└───────────────────────────┬────────────────────────────────────┘
                            │ /api/v1/**（dev 由 Vite 代理）
┌───────────────────────────▼────────────────────────────────────┐
│  Spring Boot (3001)                                            │
│  ├─ AuthInterceptor  白名单 + JWT + PermissionCatalog 模块鉴权  │
│  ├─ api/*Controller  39 张表对应的领域控制器（操作见 api-docs）  │
│  ├─ entity / mapper  MyBatis-Plus 实体与 Mapper（分页/乐观锁）  │
│  └─ support          NaturalKeyGenerator 发号 / StateMachine   │
└───────────────────────────┬────────────────────────────────────┘
                            │ JDBC
                  ┌────────────────────────────┐
                  │  MySQL 8 · agri_platform   │   39 张表 + 1 个视图（`vw_parkStat`）
                  └────────────────────────────┘
```

数据流：**登录 → 拿 JWT → 按路由 `meta.data` 声明的集合 `ensureLoaded()` 按需拉取 → 填充 store → 页面渲染**。任一请求失败即标记该集合 `error`，顶部提示条提示，页面以空态呈现，不展示任何残留/假数据。

---

## 目录结构

```
intelligent-agriculture-integrated-management-platform/
├── src/
│   ├── api/            http 客户端、接口清单、全局数据仓库
│   │   └── generated/  Hey API 生成的类型与 SDK（npm run generate-api）
│   ├── router/         全部路由与登录门禁
│   ├── layouts/        PortalLayout（PC 侧边栏）/ MobileLayout（手机视口）
│   ├── pages/          admin / ops / sup / app / iot / farm / trace / supervise / screen …
│   ├── components/ui/  PageHeader、StatCard、图表、GisMap、AppModal、Pager、NetworkStatusBar…
│   ├── composables/    useAuth / useTheme / useToast / useNetwork / useAntdTheme
│   ├── config/menus.ts 各门户菜单与移动端 tab
│   ├── data/types.ts   全部实体类型
│   ├── utils/format.ts 格式化与 CSV 导出
│   └── assets/theme.css 设计系统（CSS 变量 + 明暗主题）
├── IAIMP-Backend/
│   ├── sql/            agri_platform.sql（39 表 + 1 视图 + 初始账号）/ agri_platform_演示数据.sql
│   ├── src/main/java/com/joel/iaimpbackend/
│   │   ├── account/    登录、注册、改密（查 users / roles）
│   │   ├── api/        各领域控制器（地块/工单/溯源/控制/系统/概览…）
│   │   ├── entity/     MyBatis-Plus 实体（@TableName 与表名一致）
│   │   ├── mapper/     BaseMapper 子接口
│   │   ├── common/     统一响应、异常、配置、鉴权（JWT/权限/数据隔离）
│   │   └── support/    自然键发号、状态机、大屏账号初始化
│   └── src/main/resources/application.yaml
├── AGENTS.md           工程约定与改造指南（协作者/AI 必读）
├── vite.config.ts
└── package.json
```

---

## 快速开始

### 1. 环境要求

| 依赖 | 版本 |
| --- | --- |
| Node.js | `^22.18.0` 或 `>= 24.12.0`（见 `package.json` engines） |
| JDK | 21 |
| MySQL | 8.0+ |
| Maven | 随仓库附带 `mvnw`，无需单独安装 |

### 2. 初始化数据库

```bash
cd IAIMP-Backend

# 1) 建库 + 39 张表 + 1 个视图（`vw_parkStat`）+ 初始角色/账号（密码统一 12345678）
mysql --default-character-set=utf8mb4 -u root -p < "sql/agri_platform.sql"

# 2) 可选：导入业务演示数据（地块/工单/设备/批次/溯源码等）
mysql --default-character-set=utf8mb4 -u root -p agri_platform < "sql/agri_platform_演示数据.sql"
```

> **注意**：`--default-character-set=utf8mb4` 不能省，否则 Windows 下会因字符集不匹配报 `Data too long`。

建表脚本末尾只写入**初始角色、权限与账号**，执行完第 1 步即可登录；业务演示数据全部在独立的
`agri_platform_演示数据.sql` 中（`INSERT IGNORE` 幂等），生产环境**不要执行**第 2 步。

**存量库升级**：已有数据库不要重跑建表脚本。当前仓库只保留一份
`IAIMP-Backend/sql/agri_platform.sql`，结构变更请直接维护该脚本，存量库按新结构人工执行对应的 `ALTER TABLE`。

> 变更记录见 `docs/changes/`。


### 3. 启动后端

```bash
cd IAIMP-Backend
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

默认端口 **3001**。数据库账号走环境变量 `DB_USERNAME` / `DB_PASSWORD`（默认 `root` / `password`），库 `agri_platform`。

> 生产部署请通过环境变量覆盖：`DB_USERNAME`、`DB_PASSWORD`、`AUTH_SECRET`（>= 32 字符），
> 并设置 `AUTH_ENFORCE_SECRET=true`（默认密钥直接拒绝启动）。

初始角色与账号由建表脚本末尾写入；业务演示数据在独立的 `agri_platform_演示数据.sql`，按需手动导入。

测试（单测 + 集成测试，需要本机 MySQL 8）：

```bash
cd IAIMP-Backend
./mvnw test        # Windows: .\mvnw.cmd test
```

> 集成测试会重建独立库 `agri_platform_it` 并执行建表脚本，不会触碰开发库 `agri_platform`。

### 3.1 实时环境采集（可选）

后端默认 `MQTT_ENABLED=false`，不连 broker 也能正常启动。需要演示实时数据时：

```bash
# 方式一：只起内置 mosquitto（开发配置见 deploy/mosquitto.conf）
docker compose up -d mosquitto

# 方式二：使用外部 broker，启动后端前覆盖地址
#   MQTT_ENABLED=true MQTT_URL=tcp://127.0.0.1:1883
#   需要演示数据再加 MQTT_SIMULATOR_ENABLED=true（生产禁用）
#   演示设备回执：MQTT_SIMULATOR_AUTO_ACK=true（需同时开启模拟器，生产禁用）
#   命令超时：COMMAND_TIMEOUT_MS=60000（已下发超过该时长未回执置「超时」）
```

设备档案的 `topic` 必须与发布主题一致（演示数据为 `iot/temp/1`、`iot/soil/2`…）。
浏览器订阅 `GET /api/v1/iot/env-stream`，nginx 已为该路径关闭缓冲并放宽读超时。

### 3.2 视频监控（MediaMTX，可选）

视频监控页通过 **MediaMTX** 把海康摄像头的 RTSP 流转为浏览器可直接播放的 **WebRTC/WHEP**，不依赖 ActiveX 或播放器插件。

```text
海康摄像头（RTSP/TCP 554） → MediaMTX（8554 / 8889 / 8189udp） → 浏览器 WebRTC（/webrtc/<path>/whep）
```

**摄像头侧要求**（必须先做）：

1. 固定 IP、开启 RTSP（默认 554），使用只读账号，不要用 `admin` 长期跑流。
2. 视频编码改为 **H.264**（1080p / 25fps / CBR 2~4Mbps / I 帧 1~2s），关闭 H.264+、Smart Codec、SVC。
3. 海康主码流地址通常为 `rtsp://<user>:<password>@<ip>:554/Streaming/Channels/101`，子码流为 `/102`。

**启动 MediaMTX**：

```bash
# 1) 在 .env 中填写摄像头源（示例占位见 .env.example）
#    MEDIAMTX_CAM01_SOURCE=rtsp://viewer:password@192.168.1.64:554/Streaming/Channels/101
# 2) 启动（Docker 方式需先按“Docker 一键部署”创建 .env）
docker compose up -d mediamtx
# 3) 调试页：浏览器打开 http://<host>:8889/cam01
```

> 不使用 Docker 时，可直接下载 MediaMTX 二进制并把 `deploy/mediamtx.yml` 放到同目录运行；
> Windows 运行 `mediamtx.exe`，Linux 运行 `./mediamtx`。

- 通道名由 `devices.no` 归一化：`CAM-01 → cam01`（小写、去掉所有非字母数字字符，不能含下划线），需与 `deploy/mediamtx.yml` 的 `paths` 一致。
- `deploy/mediamtx.yml` 已对每个通道强制 `rtspTransport: tcp`，避免 RTSP UDP 丢包导致花屏。
- 前端开发环境通过 `/webrtc` 代理到 `127.0.0.1:8889`；生产由 nginx 反代到 `mediamtx:8889`。
- **必须放通 8189/udp**（WebRTC 媒体）；Docker/NAT 下还需在 `mediamtx.yml` 配置 `webrtcAdditionalHosts`。
- MediaMTX 不原生输出 HTTP-FLV；本项目主路径为 WebRTC。HLS 仅作兜底，延迟 1~3s，不用于 <1s 验收。

无摄像头、未启动 MediaMTX 或编码不是 H.264 时，页面显示「设备离线 / 流媒体未找到通道」等空态，不显示假画面。

### 4. 启动前端

```bash
npm install
npm run dev
```

打开 <http://localhost:5173>。开发环境下 `/api` 由 Vite 代理到 `http://127.0.0.1:3001`，无需处理跨域。

### 5. 访问地址

| 地址 | 说明 |
| --- | --- |
| <http://localhost:5173/portals> | 业务端总览（免登录） |
| <http://localhost:5173/login> | 管理员端登录 |
| <http://localhost:5173/ops/login> | 运维端登录 |
| <http://localhost:5173/sup/login> | 监管端登录 |
| <http://localhost:5173/app/login> | 农户移动端登录 |
| `http://localhost:5173/trace/h5/{批次号}` | 溯源 H5（免登录，批次号取自批次档案） |
| <http://localhost:5173/screen> | 指挥中心大屏（需登录） |
| <http://127.0.0.1:3001/doc.html> | Knife4j 接口文档 |
| <http://127.0.0.1:3001/v3/api-docs> | OpenAPI JSON（Hey API 生成输入） |

---

## 账号与注册

- **注册接口**：`POST /api/v1/auth/register`，支持所有角色，但按调用者身份分权：

  | 调用者 | 可注册角色 |
  | --- | --- |
  | 匿名（无令牌） | 仅农户（`app` / `FARMER`） |
  | 携带运维端令牌（拥有 `users` 权限） | 任意角色（管理员 / 运维 / 监管 / 大屏 / 农户 / 自定义角色） |

  ```json
  { "account": "farmer01", "password": "至少8位", "name": "张三", "phone": "13800000000", "role": "农户" }
  ```

  `role` 可填角色中文名或编码（如 `农户` / `FARMER`、`运维` / `OPS`），留空按农户处理；
  角色以 `roles` 表为准，新库无角色数据时使用内置兜底表。账号需为 4-20 位字母、数字或下划线。
- **管理员 / 运维 / 监管账号**：除上述分权注册外，也可在运维端「系统用户管理」创建或调整；
  运维角色拥有 `users` 模块，可查看与管理全部门户账号。
- **初始演示账号**（由建表脚本末尾写入，密码统一 `12345678`，仅限本地/演示）：

  | 角色 | 账号 | 登录入口 |
  | --- | --- | --- |
  | 园区管理员 | `admin` | `/login` |
  | 运维 | `ops` | `/ops/login` |
  | 监管人员 | `sup01` | `/sup/login` |
  | 农户 | `wangq` | `/app/login` |
  | 访客 | `guest` | 公开溯源 H5（无需登录） |
  | 只读大屏 | `screen` | `/screen` |

  生产环境请删除脚本末尾的初始账号数据，或首次登录后立即修改全部初始密码。

---

## 环境变量

### 前端（`.env` / `.env.local`，可选）

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `/api/v1` | 接口前缀。留空走 Vite 代理；生产可指向完整域名 |

### 后端（环境变量可覆盖 `application.yaml`）

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `3001` | 服务端口 |
| `DB_URL` | `jdbc:mysql://127.0.0.1:3306/agri_platform?...` | JDBC 连接串 |
| `DB_USERNAME` | `root` | 数据库用户名 |
| `DB_PASSWORD` | `password` | 数据库密码（生产必须覆盖） |
| `AUTH_SECRET` | 空 | JWT 签名密钥。留空时启动生成一次性随机密钥（重启后令牌失效）；生产必须设置 **>= 32 字符**随机串 |
| `AUTH_ENFORCE_SECRET` | `false` | `true` 时，密钥缺失/过短/仍是公开示例会直接拒绝启动（生产建议开启） |
| `AUTH_TTL_MS` | `43200000` | 令牌默认有效期（12 小时，毫秒）。用户级 `users.sessionTimeout`（5~43200 分钟）优先；`≤ 0` 时回落此默认值。仅新登录生效 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://127.0.0.1:5173` | 允许的前端来源，逗号分隔 |
| `STORAGE_ROOT` | `./uploads` | 文件二进制本地存储根目录；Docker 由 compose 固定为 `/app/uploads`（命名卷 `uploads-data`） |
| `STORAGE_MAX_FILE_MB` | `50` | 单文件大小上限（MB），同时作用于 Spring multipart 与超限提示 |

> 数据库账号已改为环境变量 `${DB_USERNAME:root}` / `${DB_PASSWORD:password}`，换机或上生产时请覆盖。

---

## 登录与密码

- 账号存于 `users` 表，按 `portal`（`admin`/`ops`/`sup`/`app`）+ `account` 唯一定位，密码为 BCrypt 哈希；
  角色通过 `role_id` 关联 `roles`，模块权限来自 `role_permissions`。
- 登录流程：`POST /api/v1/auth/login` → 校验账号状态与密码 → 签发 JWT 并写入登录日志 → 前端保存 `token` + `session` → 全量拉取业务数据 → 跳转门户首页。
- 修改密码：`POST /api/v1/auth/change-password`（需携带令牌，校验原密码）。
- 连续失败 5 次锁定 10 分钟；令牌过期或损坏时，前端会在启动时自动清理登录态，回到登录页。

---

## 接口说明

### 基础约定

- **前缀**：`/api/v1`
- **统一响应**：`{"code":200,"message":"ok","data":...}`；列表接口 `data` 为分页对象 `{records,total,current,size,pages}`，单例接口 `data` 为对象（无数据为 `null`）。
- **鉴权**：除白名单外需 `Authorization: Bearer <token>`；缺失/失效 401，未登记或越权 403。
- **错误**：`code` 与 HTTP 状态码同值（400/401/403/404/409/500）；唯一键重复 409、外键/CHECK 违规 400、乐观锁版本不匹配 409。
- **写接口**：`POST` 新增、`PATCH /{id}` 浅合并更新（带 `version` 时校验乐观锁）、`DELETE /{id}` 删除；路径与表名一一对应。
- **在线调试**：<http://127.0.0.1:3001/doc.html>，先调登录接口拿 token，再在全局参数里填 `Bearer <token>`。
- **前端客户端**：后端启动后执行 `npm run generate-api`（Hey API），生成 `src/api/generated`（187 个可读命名函数）。

### 公开白名单（免登录）

```
POST /auth/login
POST /auth/register
GET  /park/overview
GET  /system/info
GET  /trace/codes/{code}
```

### 接口域划分

| 前缀 | 内容 |
| --- | --- |
| `/auth` | 登录、注册、改密、登出 |
| `/farm` | 地块、农户地块审核、农资、工单、工单执行（打卡/用料） |
| `/farmer` | 农户地块申报、采收提交 |
| `/iot` | 设备、环境读数、录像回放 |
| `/control` | 设备控制日志、联动策略/日志、灌溉计划、水电读数 |
| `/alarm`、`/message` | 告警、消息 |
| `/trace` | 批次、溯源码（赋码/扫码）、时间线、检测报告、召回 |
| `/quality` | 农药农资台账 |
| `/supervise` | 监管预警 |
| `/system` | 用户、角色/权限、字典、开放接口、文件、导出记录、审计日志、登录会话、本人资料、系统设置、大屏配置、系统信息 |
| `/park/overview` | 公开园区概览：仅返回 `vw_parkStat` 实时统计；园区名称/地址/面积等静态信息由前端常量维护 |

---

## Docker 一键部署

```bash
cp .env.example .env      # 填入 AUTH_SECRET（>= 32 字符）与 DB_PASSWORD
docker compose up -d --build
```

- **首次账号**：MySQL initdb 执行 `IAIMP-Backend/sql/agri_platform.sql`（39 表 + 1 视图 + 初始角色/账号），
  可直接用 `admin` / `ops` / `sup01` / `wangq` / `guest` / `screen` 登录，密码统一 `12345678`。
  业务演示数据不随容器自动导入，需要时手动执行：
  `docker compose exec -T mysql mysql -uroot -p"$DB_PASSWORD" agri_platform < IAIMP-Backend/sql/agri_platform_演示数据.sql`。
  生产环境请删除脚本末尾的初始账号数据，或首次登录后立即修改全部初始密码；也可继续用
  `POST /api/v1/auth/register` 注册新账号（匿名仅农户，运维令牌可注册任意角色）。

- **生产环境**：必须设置强随机 `AUTH_SECRET` 并开启 `AUTH_ENFORCE_SECRET=true`，
  收紧 `CORS_ALLOWED_ORIGINS`，并设置 `API_DOCS_ENABLED=false`、`KNIFE4J_ENABLED=false` 关闭接口文档
  （两项同开同关；关闭后 `/v3/api-docs`、`/doc.html` 与 `/webjars/**` 均返回 404；执行 `npm run generate-api` 前须临时开启）。
- **建表与升级**：MySQL 容器 initdb 只执行 `sql/agri_platform.sql`（表 + 视图 + 初始账号）；
  `agri_platform_演示数据.sql` 为可选业务数据，按需手动导入。
- **实时采集**：compose 内置 `mosquitto` 并默认给后端注入 `MQTT_ENABLED=true`；
  演示数据用 `MQTT_SIMULATOR_ENABLED=true` 开启模拟器（默认关闭）。生产请改 broker 认证、
  不要对公网暴露 1883，并按需替换 `MQTT_URL`。
  结构变更直接维护该脚本，存量库按新结构人工执行 `ALTER`（项目未引入 Flyway）。
- **initdb 只对新数据卷生效**：已存在的 `mysql-data` 卷不会重跑脚本；升级时请手动执行脚本或重建卷。
- **文件二进制**：后端写入命名卷 `uploads-data`（容器内 `/app/uploads`），`docker compose down` 不会丢文件；
  备份时给 `scripts/backup.sh` 设置 `UPLOAD_DIR`（如 `/opt/iaimp/uploads`）会同时生成 `uploads_*.tar.gz`，
  并与数据库备份共用 `--prune` 保留策略。多实例部署必须共享该卷，否则会出现「A 上传、B 下载 404」。
- **视频监控**：compose 内含 `mediamtx` 服务（8889/tcp、8189/udp、8554/tcp、8888/tcp）；
  在 `.env` 配置 `MEDIAMTX_CAM01_SOURCE`，并把摄像头编码改为 H.264。生产不要直接把 8554/8889 暴露到公网。
- 前端映射 80 端口，`/api` 由 nginx 反代到后端 3001，`/webrtc/` 反代到 mediamtx:8889。

---

## 构建与部署

```bash
# 前端产物 → dist/
npm run build

# 后端产物 → IAIMP-Backend/target/*.jar
cd IAIMP-Backend && ./mvnw -DskipTests package
java -jar target/IAIMP-Backend-0.0.1-SNAPSHOT.jar
```

Nginx 参考（History 路由需回退到 `index.html`，接口反代到后端）：

```nginx
server {
    listen 80;
    root /var/www/iaimp;
    index index.html;

    location / {
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:3001;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

生产部署请务必：覆盖 `AUTH_SECRET`、收紧 `CORS_ALLOWED_ORIGINS`、修改数据库默认口令、关闭或限制 Knife4j 文档访问。

---

## 开发约定（摘要）

完整约定与「踩坑清单」见 [AGENTS.md](./AGENTS.md)，要点：

1. **不写假数据**：页面只从 `@/api/store` 取数，接口失败就显式报错，不做静默兜底。
2. **store 引用稳定**：新增集合要同步 `clearAll()` / `loaders` 登记，不能整体重新赋值。
3. **受保护路由必带** `meta.requiresAuth` + `meta.portal`。
4. **新增 AntD 组件必须在 `main.ts` 注册**。
5. **样式只用 `theme.css` 的 CSS 变量**，保证明暗主题一致。
6. **提交前跑** `npm run type-check`。

---

## 已知限制与后续计划

**当前状态（2026-12-04）**

- 后端已整体迁移到 MyBatis-Plus + 统一响应 + `users` / `roles` / `role_permissions` 权限模型，39 张表均有接口；仅保留 `vw_parkStat` 视图供公开概览使用
- 自然键服务端发号（`NaturalKeyGenerator`）、状态机、乐观锁 409、召回级联、赋码两道闸均已落地
- Knife4j 文档与 Hey API 客户端生成可用；纯逻辑单测 + 真实 MySQL 集成测试全绿（`./mvnw test`）

**仍待完成**

- **前端页面适配**：新库主键为 BIGINT、响应为 `ApiResult` 包装，现有 Vue 页面需按门户逐页改造（独立任务）
- **实时能力**：环境数据已支持 MQTT 采集 + SSE 推送（默认关闭，需 broker）；大屏/看板仍为接口拉取
- **设备下发**：控制只到「平台受理」，缺 MQTT 网关与命令状态机
- **告警引擎**：阈值规则 + 定时扫描尚未实现
- **文件二进制**：本地磁盘存储已接入 —— `POST /api/v1/system/files/upload` 真正落盘，`GET /api/v1/system/files/{id}/content` 鉴权下载，删除为物理删除；Docker 用命名卷 `uploads-data` 持久化，`scripts/backup.sh` 可同步打包上传目录。对象存储（MinIO/OSS）、断点续传、病毒扫描与回收站仍未实现
- **PDF 导出**：服务端 OpenPDF 渲染已接入 —— `POST /api/v1/system/export-pdf`（`REPORT`/`SUP_REPORT`），前端传已聚合表头/行，服务端渲染 A4 横向中文表格并同事务登记导出记录；Noto Sans SC 字体随包（OFL，~17MB），行数上限 2000。PDF 图表渲染、公文式模板与异步导出仍未实现
- **视频**：已接入 MediaMTX（RTSP → WebRTC/WHEP），需现场配置摄像头 H.264 与 RTSP，并部署 MediaMTX；未配置时页面为空态/错误提示。录像回放、PTZ 仍未实现

---

## 项目信息

- 项目名：智慧农业平台（IAIMP）
- 类型：本科毕业设计 / 课程综合实践
- 作者：重庆工程学院 · 人工智能与计算机学院 · 计算机科学与技术 · 24 计科 2 班 · 吴鸿宇
- 时间：2026
