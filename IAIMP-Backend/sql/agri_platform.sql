    -- =====================================================================
-- 智慧农业综合管理平台 · 数据库建表脚本
-- 目标版本：MySQL 8.0.30+（utf8mb4 / InnoDB / ROW_FORMAT DYNAMIC）
--
-- 本版依据《数据库逐列处置清单（36 表 / 346 列）》逐条落地，共处置 118 列：
--   · 统一代理主键   28 列：业务表 id 全部改为 BIGINT UNSIGNED AUTO_INCREMENT；
--                       业务自然键（account/code/batchNo/reportNo）降级为 UNIQUE。
--   · 删除冗余列     17 列：展示串双份存储 + 可实时聚合的快照 + singletonFlag 伪列。
--   · 改视图/删表     7 列：monthlyReport 整表改只读视图 vw_monthlyReport（该视图已于 2026-12-07 移除）。
--   · 改类型          6 列：坐标/用量/周期/阈值由 VARCHAR/INT 改 DECIMAL/DATE。
--   · 改名            1 列：messages.from（保留字）→ from_account。
--   · 拆子表          3 列：roles.permissions→role_permissions；
--                       dictTypes.items→dict_items；
--                       batches.inspectInfo→删列，关系复用 inspections。
--   · 补外键         28 列：跨表关联全部落 FOREIGN KEY（指向目标表代理主键 id）。
--   · 加 CHECK       28 列：稳定枚举加取值域约束。
--
-- 设计口径（统一规则）：
--   1) 所有业务表主键统一 id BIGINT UNSIGNED AUTO_INCREMENT，无业务含义；
--   2) 表间外键一律引用「目标表的代理主键 id」（列名以 _id 结尾），类型对齐 BIGINT UNSIGNED，
--      避免以业务码字符串作外键（改名/大小写/编码风险）；
--   3) 业务自然键保留为 UNIQUE，仅供业务展示与检索；
--   4) 统计快照（singletonFlag/role/calls/环境值/设备数等）一律不建列，改 JOIN 或视图聚合；
--   5) 展示串与数值双份存储的，删除字符串列，仅保留数值列 + 单位列。
--
--
-- 执行： mysql --default-character-set=utf8mb4 -u root -p < agri_platform.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS `agri_platform`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE `agri_platform`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- =====================================================================
-- 一、认证与人员
-- =====================================================================

CREATE TABLE IF NOT EXISTS `roles` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `name` VARCHAR(64) NOT NULL COMMENT '角色名',
    `code` VARCHAR(32) NOT NULL COMMENT '角色编码（业务自然键）',
    `description` VARCHAR(255) NOT NULL COMMENT '描述',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_code` (`code`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '角色（permissions 拆出 role_permissions）';

CREATE TABLE IF NOT EXISTS `role_permissions` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `role_id` BIGINT UNSIGNED NOT NULL COMMENT '所属角色（roles.id）',
    `permission` VARCHAR(64) NOT NULL COMMENT '权限编码',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_perm` (`role_id`, `permission`),
    KEY `idx_rp_role` (`role_id`),
    CONSTRAINT `fk_rp_role` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '角色-权限明细（替代 roles.permissions JSON）';

CREATE TABLE IF NOT EXISTS `users` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `account` VARCHAR(64) NOT NULL COMMENT '登录账号（业务自然键）',
    `password` VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    `portal` VARCHAR(16) NOT NULL COMMENT '门户：admin/ops/sup/app',
    `name` VARCHAR(64) NOT NULL COMMENT '姓名',
    `role_id` BIGINT UNSIGNED NOT NULL COMMENT '角色ID（roles.id）',
    `phone` VARCHAR(32) NOT NULL COMMENT '手机号',
    `plotScope` VARCHAR(64) NOT NULL COMMENT '地块范围（快照/范围描述文本，非规范化关联）',
    `status` VARCHAR(16) NOT NULL DEFAULT '启用' COMMENT '状态：启用/停用',
    `email` VARCHAR(128) NULL COMMENT '邮箱',
    `department` VARCHAR(64) NULL COMMENT '所属部门',
    `position` VARCHAR(64) NULL COMMENT '岗位/职位',
    `office` VARCHAR(128) NULL COMMENT '办公地点',
    `dutyPhone` VARCHAR(32) NULL COMMENT '值班电话',
    `bio` VARCHAR(500) NULL COMMENT '个人简介',
    `sessionTimeout` INT NOT NULL DEFAULT 720 COMMENT '会话超时（分钟）',
    `notifySms` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '短信通知开关',
    `notifyWeekly` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '周报通知开关',
    `notifyAlarm` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '告警通知开关',
    `unit` VARCHAR(128) NULL COMMENT '所属单位（监管端）',
    `jurisdiction` VARCHAR(128) NULL COMMENT '管辖范围（监管端）',
    `address` VARCHAR(255) NULL COMMENT '办公地址',
    `remark` VARCHAR(500) NULL COMMENT '备注/职责说明',
    `lastLogin` DATETIME NULL COMMENT '最近登录',
    `createdAt` DATE NULL DEFAULT (CURRENT_DATE) COMMENT '创建日期',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_account` (`account`),
    KEY `idx_user_role` (`role_id`),
    KEY `idx_user_status` (`status`),
    KEY `idx_user_lastlogin` (`lastLogin`),
    CONSTRAINT `ck_user_portal` CHECK (`portal` IN ('admin','ops','sup','app')),
    CONSTRAINT `ck_user_status` CHECK (`status` IN ('启用','停用')),
    CONSTRAINT `fk_user_role` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统用户与登录账号（删 role 快照；role_code 改 role_id 外键）';

-- =====================================================================
-- 二、园区与展示配置（singletonFlag 全部删除，约定单行表 id=1）
-- =====================================================================

CREATE TABLE IF NOT EXISTS `park` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name` VARCHAR(64) NOT NULL COMMENT '园区名称',
    `shortName` VARCHAR(32) NOT NULL COMMENT '简称',
    `location` VARCHAR(128) NOT NULL COMMENT '地址',
    `area` INT NOT NULL DEFAULT 0 COMMENT '园区面积（亩）',
    `manager` VARCHAR(32) NOT NULL COMMENT '负责人（姓名快照，非规范化关联）',
    PRIMARY KEY (`id`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '园区基础信息（单行表，约定 id=1；删 singletonFlag）';

CREATE TABLE IF NOT EXISTS `systemSettings` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `backupEnabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用定时自动备份',
    `backupFrequency` VARCHAR(32) NOT NULL DEFAULT '每日' COMMENT '备份频率',
    `backupKeep` INT NOT NULL DEFAULT 30 COMMENT '保留份数',
    PRIMARY KEY (`id`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统设置（单行表，约定 id=1；删 singletonFlag）';

CREATE TABLE IF NOT EXISTS `screenConfig` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `sections` JSON NOT NULL COMMENT '大屏分区配置（整取整存的展示布局，保留 JSON）',
    `interval` INT NOT NULL DEFAULT 15 COMMENT '刷新间隔（秒）',
    `theme` VARCHAR(32) NOT NULL COMMENT '主题',
    `resolution` VARCHAR(32) NOT NULL COMMENT '分辨率',
    `defaultScope` VARCHAR(32) NOT NULL COMMENT '默认范围',
    PRIMARY KEY (`id`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '大屏展示配置（单行表，约定 id=1；删 singletonFlag）';

-- =====================================================================
-- 三、农场与地块
-- =====================================================================

CREATE TABLE IF NOT EXISTS `plots` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `code` VARCHAR(32) NOT NULL COMMENT '地块编码（业务自然键，原 P-01）',
    `name` VARCHAR(64) NOT NULL COMMENT '地块名称',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `variety` VARCHAR(64) NOT NULL COMMENT '品种',
    `area` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '面积',
    `greenhouse` VARCHAR(64) NOT NULL COMMENT '温室类型',
    `stage` VARCHAR(32) NOT NULL COMMENT '生长阶段',
    `soil` VARCHAR(32) NOT NULL COMMENT '土壤',
    `manager` VARCHAR(32) NOT NULL COMMENT '负责人（姓名快照，非规范化关联）',
    `plantedAt` DATE NULL COMMENT '定植日期',
    `expectedHarvest` DATE NULL COMMENT '预计采收',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：正常/预警/休耕',
    `color` VARCHAR(16) NOT NULL COMMENT '地图颜色',
    `polygon` JSON NULL COMMENT '边界多边形坐标（几何整体存取，保留 JSON）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_plot_code` (`code`),
    KEY `idx_plot_crop` (`crop`),
    KEY `idx_plot_status` (`status`),
    KEY `idx_plot_planted` (`plantedAt`),
    CONSTRAINT `ck_plot_status` CHECK (`status` IN ('正常','预警','休耕'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '地块档案';

CREATE TABLE IF NOT EXISTS `farmerPlots` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `ownerId` BIGINT UNSIGNED NULL COMMENT '提交人（users.id）',
    `plotId` BIGINT UNSIGNED NULL COMMENT '审核通过后回填的正式地块（plots.id）',
    `name` VARCHAR(64) NOT NULL COMMENT '地块名称',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `variety` VARCHAR(64) NOT NULL COMMENT '品种',
    `area` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '面积',
    `greenhouse` VARCHAR(64) NOT NULL COMMENT '温室类型',
    `plantedAt` DATE NULL COMMENT '定植日期',
    `expectedHarvest` DATE NULL COMMENT '预计采收',
    `auditStatus` VARCHAR(16) NOT NULL COMMENT '审核状态',
    `boundaryClosed` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '边界是否闭合',
    `rejectReason` VARCHAR(255) NULL COMMENT '驳回原因',
    `submittedAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
    `polygon` JSON NULL COMMENT '边界多边形',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    KEY `idx_fp_owner` (`ownerId`),
    KEY `idx_fp_plot` (`plotId`),
    KEY `idx_fp_audit` (`auditStatus`),
    KEY `idx_fp_crop` (`crop`),
    CONSTRAINT `ck_fp_audit` CHECK (`auditStatus` IN ('待审核','已通过','已驳回')),
    CONSTRAINT `fk_fp_owner` FOREIGN KEY (`ownerId`) REFERENCES `users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
    CONSTRAINT `fk_fp_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '农户地块与审核（删 deviceCount/envTemp/envHumidity 快照列）';

-- =====================================================================
-- 四、农资、工单与农事执行
-- =====================================================================

CREATE TABLE IF NOT EXISTS `materials` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `code` VARCHAR(64) NOT NULL COMMENT '农资编码（业务自然键，原 MAT-01）',
    `name` VARCHAR(128) NOT NULL COMMENT '名称',
    `category` VARCHAR(16) NOT NULL COMMENT '分类：种子/化肥/农药/农膜/工具',
    `unit` VARCHAR(16) NOT NULL COMMENT '单位',
    `stock` INT NOT NULL DEFAULT 0 COMMENT '库存',
    `safeStock` INT NOT NULL DEFAULT 0 COMMENT '安全库存',
    `supplier` VARCHAR(64) NOT NULL COMMENT '供应商',
    `updatedAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mat_code` (`code`),
    KEY `idx_mat_cat` (`category`),
    CONSTRAINT `ck_mat_cat` CHECK (`category` IN ('种子','化肥','农药','农膜','工具'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '农资库存';

CREATE TABLE IF NOT EXISTS `workOrders` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `woNo` VARCHAR(64) NOT NULL COMMENT '工单号（业务自然键，原 WO-...）',
    `title` VARCHAR(128) NOT NULL COMMENT '标题',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `type` VARCHAR(32) NOT NULL COMMENT '类型',
    `assigneeId` BIGINT UNSIGNED NOT NULL COMMENT '执行人（users.id）',
    `phone` VARCHAR(32) NOT NULL COMMENT '联系电话',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `deadline` DATETIME NULL COMMENT '截止时间',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：待接单/进行中/待验收/已完成',
    `priority` VARCHAR(16) NOT NULL COMMENT '优先级：高/中/低',
    `progress` INT NOT NULL DEFAULT 0 COMMENT '进度（%）',
    `requirement` TEXT NULL COMMENT '作业要求',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_wo_no` (`woNo`),
    KEY `idx_wo_assignee` (`assigneeId`),
    KEY `idx_wo_status` (`status`),
    KEY `idx_wo_deadline` (`deadline`),
    KEY `idx_wo_created` (`createdAt`),
    CONSTRAINT `ck_wo_status` CHECK (`status` IN ('待接单','进行中','待验收','已完成')),
    CONSTRAINT `ck_wo_priority` CHECK (`priority` IN ('高','中','低')),
    CONSTRAINT `fk_wo_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `fk_wo_assignee` FOREIGN KEY (`assigneeId`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '农事工单';

CREATE TABLE IF NOT EXISTS `workOrderExecutions` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '执行记录ID',
    `workOrderId` BIGINT UNSIGNED NOT NULL COMMENT '工单（workOrders.id）',
    `type` VARCHAR(16) NOT NULL COMMENT '明细类型：打卡/用料',
    `checkinTime` DATETIME NULL COMMENT '打卡时间',
    `lat` DECIMAL(10,7) NULL COMMENT '纬度',
    `lng` DECIMAL(10,7) NULL COMMENT '经度',
    `distanceNum` DECIMAL(12,2) NULL COMMENT '与地块距离数值',
    `distanceUnit` VARCHAR(16) NULL COMMENT '距离单位',
    `hours` DECIMAL(6,2) NULL DEFAULT 0 COMMENT '工时（小时）',
    `materialId` BIGINT UNSIGNED NULL COMMENT '农资（materials.id），可为空',
    `materialName` VARCHAR(64) NULL COMMENT '农资名称（快照）',
    `amount` DECIMAL(12,3) NULL COMMENT '用量数值',
    `amountUnit` VARCHAR(16) NULL COMMENT '用量单位',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '填报时间',
    PRIMARY KEY (`id`),
    KEY `idx_wex_order` (`workOrderId`),
    KEY `idx_wex_type` (`type`),
    KEY `idx_wex_created` (`createdAt`),
    CONSTRAINT `ck_wex_type` CHECK (`type` IN ('打卡','用料')),
    CONSTRAINT `fk_wex_order` FOREIGN KEY (`workOrderId`) REFERENCES `workOrders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_wex_material` FOREIGN KEY (`materialId`) REFERENCES `materials` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '工单执行明细（删 distance 展示串；lat/lng/amount 改数值）';

CREATE TABLE IF NOT EXISTS `pesticideLedger` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '台账编号（业务自然键，原 PL-01）',
    `date` DATE NULL COMMENT '用药日期',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `name` VARCHAR(128) NOT NULL COMMENT '农药名称',
    `amountNum` DECIMAL(12,3) NOT NULL COMMENT '用量数值',
    `amountUnit` VARCHAR(16) NOT NULL COMMENT '用量单位',
    `operator` VARCHAR(32) NOT NULL COMMENT '操作人（姓名快照）',
    `method` VARCHAR(32) NOT NULL COMMENT '施药方式',
    `safetyDays` INT NOT NULL DEFAULT 0 COMMENT '安全间隔期（天）',
    `compliant` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否合规',
    `note` VARCHAR(255) NULL COMMENT '备注',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_pl_no` (`no`),
    KEY `idx_pl_date` (`date`),
    KEY `idx_pl_plot` (`plotId`),
    CONSTRAINT `fk_pl_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '农药使用台账（删 amount 展示串，保留 amountNum+amountUnit）';

-- =====================================================================
-- 五、物联网设备
-- =====================================================================

CREATE TABLE IF NOT EXISTS `devices` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '设备编号（业务自然键，原 DEV-101/CAM-01）',
    `name` VARCHAR(64) NOT NULL COMMENT '设备名称',
    `type` VARCHAR(32) NOT NULL COMMENT '类型（含摄像头）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '所属地块（plots.id）',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：在线/离线/故障',
    `lastSeen` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最后在线时间',
    `protocol` VARCHAR(32) NOT NULL COMMENT '协议',
    `power` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '功率/能耗',
    `battery` INT NULL COMMENT '电量（%）',
    `topic` VARCHAR(128) NULL COMMENT 'MQTT 主题 / 视频流地址',
    `resolution` VARCHAR(32) NULL COMMENT '分辨率（仅摄像头）',
    `collectInterval` INT NOT NULL DEFAULT 60 COMMENT '采集周期（秒）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dev_no` (`no`),
    KEY `idx_dev_status` (`status`),
    KEY `idx_dev_plot` (`plotId`),
    KEY `idx_dev_seen` (`lastSeen`),
    CONSTRAINT `ck_dev_type` CHECK (`type` IN ('传感器','摄像头','灌溉','控制器','气象站')),
    CONSTRAINT `ck_dev_status` CHECK (`status` IN ('在线','离线','故障')),
    CONSTRAINT `fk_dev_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '设备（删 running 列，状态由 status 表达）';

CREATE TABLE IF NOT EXISTS `envReadings` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '采集读数ID',
    `deviceId` BIGINT UNSIGNED NOT NULL COMMENT '采集设备（devices.id）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `collectedAt` DATETIME NOT NULL COMMENT '采集时间',
    `temperature` DECIMAL(8,2) NULL COMMENT '温度',
    `humidity` DECIMAL(8,2) NULL COMMENT '湿度',
    `soilTemperature` DECIMAL(8,2) NULL COMMENT '土壤温度',
    `soilMoisture` DECIMAL(8,2) NULL COMMENT '土壤湿度',
    `co2` DECIMAL(10,2) NULL COMMENT 'CO2',
    `light` DECIMAL(10,2) NULL COMMENT '光照',
    `ph` DECIMAL(6,2) NULL COMMENT 'pH',
    `waterTemperature` DECIMAL(8,2) NULL COMMENT '水温',
    PRIMARY KEY (`id`),
    KEY `idx_env_plot_time` (`plotId`, `collectedAt`),
    KEY `idx_env_dev_time` (`deviceId`, `collectedAt`),
    CONSTRAINT `fk_env_device` FOREIGN KEY (`deviceId`) REFERENCES `devices` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_env_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '环境监测时序明细';

CREATE TABLE IF NOT EXISTS `videoReplays` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '录像编号（业务自然键，原 R-01）',
    `cameraId` BIGINT UNSIGNED NOT NULL COMMENT '摄像头设备（devices.id）',
    `start` DATETIME NULL COMMENT '开始时间',
    `sizeMB` DECIMAL(12,3) NOT NULL COMMENT '容量数值（MB）',
    `durationMin` INT NOT NULL COMMENT '时长数值（分钟）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_vr_no` (`no`),
    KEY `idx_vr_camera` (`cameraId`),
    KEY `idx_vr_start` (`start`),
    CONSTRAINT `fk_vr_camera` FOREIGN KEY (`cameraId`) REFERENCES `devices` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '视频录像回放（删 duration/size 展示串与 daysAgo 派生列；cameraName 由 devices JOIN）';

-- =====================================================================
-- 六、能源计量
-- =====================================================================

CREATE TABLE IF NOT EXISTS `energyReadings` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `period` DATE NOT NULL COMMENT '统计周期（月首日，如 2026-01-01）',
    `water` DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '用水量',
    `electric` DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '用电量',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_energy_period` (`period`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '水电计量明细（period 改 DATE，便于范围索引）';

-- =====================================================================
-- 七、设备控制与联动
-- =====================================================================

CREATE TABLE IF NOT EXISTS `deviceControlLogs` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '日志ID',
    `deviceId` BIGINT UNSIGNED NOT NULL COMMENT '设备（devices.id）',
    `action` VARCHAR(64) NOT NULL COMMENT '动作 / 操作内容',
    `result` VARCHAR(16) NOT NULL COMMENT '结果：成功/失败',
    `operator` VARCHAR(32) NULL COMMENT '操作人（姓名快照）',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    PRIMARY KEY (`id`),
    KEY `idx_dcl_device` (`deviceId`),
    KEY `idx_dcl_time` (`time`),
    KEY `idx_dcl_result` (`result`),
    CONSTRAINT `ck_dcl_result` CHECK (`result` IN ('成功','失败')),
    CONSTRAINT `fk_dcl_device` FOREIGN KEY (`deviceId`) REFERENCES `devices` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '设备控制与操作日志';

-- 设备控制命令：待下发 → 已下发 → 成功/失败/超时。
-- 与 deviceControlLogs 解耦：日志只在终态补写一条（result 仅 成功/失败），
-- 命令生命周期（含已下发/超时）由本表承载；不存 payload 大字段（动作仅启停）。
CREATE TABLE IF NOT EXISTS `deviceCommands` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '命令ID',
    `no` VARCHAR(64) NOT NULL COMMENT '命令编号（业务自然键，CMD-yyyyMMdd-0001）',
    `deviceId` BIGINT UNSIGNED NOT NULL COMMENT '目标设备（devices.id）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块快照（plots.id）',
    `action` VARCHAR(16) NOT NULL COMMENT '动作：启动/停止',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：待下发/已下发/成功/失败/超时',
    `operator` VARCHAR(32) NULL COMMENT '操作人（姓名快照）',
    `requestedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '请求时间',
    `dispatchedAt` DATETIME NULL COMMENT '下发时间',
    `finishedAt` DATETIME NULL COMMENT '终态时间',
    `resultMessage` VARCHAR(255) NULL COMMENT '结果说明 / 失败原因',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dc_no` (`no`),
    KEY `idx_dc_device` (`deviceId`),
    KEY `idx_dc_status` (`status`),
    KEY `idx_dc_requested` (`requestedAt`),
    CONSTRAINT `ck_dc_action` CHECK (`action` IN ('启动','停止')),
    CONSTRAINT `ck_dc_status` CHECK (`status` IN ('待下发','已下发','成功','失败','超时')),
    CONSTRAINT `fk_dc_device` FOREIGN KEY (`deviceId`) REFERENCES `devices` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_dc_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '设备控制命令（下发/回执/超时生命周期）';

CREATE TABLE IF NOT EXISTS `linkageStrategies` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '策略编号（业务自然键，原 LS-01）',
    `name` VARCHAR(64) NOT NULL COMMENT '策略名称',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `tempMin` DECIMAL(8,2) NULL COMMENT '温度下限',
    `tempMax` DECIMAL(8,2) NULL COMMENT '温度上限',
    `humidityMin` DECIMAL(8,2) NULL COMMENT '湿度下限',
    `humidityMax` DECIMAL(8,2) NULL COMMENT '湿度上限',
    `soilMin` DECIMAL(8,2) NULL COMMENT '土壤湿度下限',
    `soilMax` DECIMAL(8,2) NULL COMMENT '土壤湿度上限',
    `action` VARCHAR(64) NOT NULL COMMENT '触发动作',
    `window` VARCHAR(32) NOT NULL COMMENT '生效时段',
    `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    `lastTriggered` DATETIME NULL COMMENT '最近触发时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ls_no` (`no`),
    KEY `idx_ls_plot` (`plotId`),
    KEY `idx_ls_enabled` (`enabled`),
    CONSTRAINT `fk_ls_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '自动联动策略（阈值改 DECIMAL 并补 soilMax，与 envReadings 对齐）';

CREATE TABLE IF NOT EXISTS `linkageLogs` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `strategyId` BIGINT UNSIGNED NOT NULL COMMENT '策略（linkageStrategies.id）',
    `detail` VARCHAR(255) NOT NULL COMMENT '触发详情',
    `result` VARCHAR(16) NOT NULL COMMENT '结果',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '触发时间',
    PRIMARY KEY (`id`),
    KEY `idx_llg_strategy` (`strategyId`),
    KEY `idx_llg_time` (`time`),
    CONSTRAINT `fk_llg_strategy` FOREIGN KEY (`strategyId`) REFERENCES `linkageStrategies` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '联动执行日志';

CREATE TABLE IF NOT EXISTS `irrigationPlots` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '灌溉记录编号（业务自然键，原 IR-01）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `moisture` INT NOT NULL DEFAULT 0 COMMENT '土壤湿度',
    `planned` INT NOT NULL DEFAULT 0 COMMENT '计划灌溉量',
    `status` VARCHAR(16) NOT NULL COMMENT '状态',
    `lastRun` DATETIME NULL COMMENT '最近灌溉时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_irp_no` (`no`),
    KEY `idx_irp_plot` (`plotId`),
    KEY `idx_irp_status` (`status`),
    CONSTRAINT `fk_irp_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '灌溉地块明细';

-- =====================================================================
-- 八、告警与消息
-- =====================================================================

CREATE TABLE IF NOT EXISTS `alarms` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '告警编号（业务自然键，原 ALM-...）',
    `level` VARCHAR(16) NOT NULL COMMENT '级别：紧急/重要/一般',
    `title` VARCHAR(128) NOT NULL COMMENT '标题',
    `source` VARCHAR(32) NOT NULL COMMENT '来源',
    `deviceId` BIGINT UNSIGNED NULL COMMENT '设备（devices.id）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：待确认/处置中/已归档',
    `valueNum` DECIMAL(14,3) NULL COMMENT '当前值数值',
    `thresholdNum` DECIMAL(14,3) NULL COMMENT '阈值数值',
    `handlerId` BIGINT UNSIGNED NULL COMMENT '处理人（users.id）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_alm_no` (`no`),
    KEY `idx_al_level` (`level`),
    KEY `idx_al_status` (`status`),
    KEY `idx_al_device` (`deviceId`),
    KEY `idx_al_created` (`createdAt`),
    CONSTRAINT `ck_al_level` CHECK (`level` IN ('紧急','重要','一般')),
    CONSTRAINT `ck_al_status` CHECK (`status` IN ('待确认','处置中','已归档')),
    CONSTRAINT `fk_al_device` FOREIGN KEY (`deviceId`) REFERENCES `devices` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
    CONSTRAINT `fk_al_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `fk_al_handler` FOREIGN KEY (`handlerId`) REFERENCES `users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '告警记录（删 value/threshold 展示串）';

CREATE TABLE IF NOT EXISTS `messages` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '消息编号（业务自然键，原 MSG-01）',
    `title` VARCHAR(128) NOT NULL COMMENT '标题',
    `body` TEXT NULL COMMENT '内容',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '时间',
    `level` VARCHAR(16) NOT NULL COMMENT '级别：紧急/重要/一般',
    `read` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已读',
    `from_account` VARCHAR(64) NOT NULL COMMENT '来源账号（原保留字 from 改名）',
    `toAccount` VARCHAR(64) NULL COMMENT '收件账号（users.account；NULL=全局消息，原 B4 语义）',
    `category` VARCHAR(16) NULL COMMENT '分类：告警/工单/召回/安全/系统（NULL 视为告警，兼容历史行）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_no` (`no`),
    KEY `idx_msg_level` (`level`),
    KEY `idx_msg_read` (`read`),
    KEY `idx_msg_time` (`time`),
    KEY `idx_msg_to` (`toAccount`),
    CONSTRAINT `ck_msg_level` CHECK (`level` IN ('紧急','重要','一般')),
    CONSTRAINT `ck_msg_category` CHECK (`category` IS NULL OR `category` IN ('告警','工单','召回','安全','系统'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '站内消息（from→from_account + 定向收件人/分类）';

CREATE TABLE IF NOT EXISTS `alarmRules` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '规则编号（业务自然键，AR-NN）',
    `name` VARCHAR(64) NOT NULL COMMENT '规则名称',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `metric` VARCHAR(32) NOT NULL COMMENT '指标：temperature/humidity/soilTemperature/soilMoisture/co2/light/ph/waterTemperature',
    `operator` VARCHAR(4) NOT NULL COMMENT '比较符：> / >= / < / <=',
    `thresholdNum` DECIMAL(14,3) NOT NULL COMMENT '阈值',
    `level` VARCHAR(16) NOT NULL COMMENT '级别：紧急/重要/一般',
    `title` VARCHAR(128) NULL COMMENT '告警标题（空则按指标与阈值自动生成）',
    `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    `cooldownMinutes` INT NOT NULL DEFAULT 60 COMMENT '去重冷却（分钟）',
    `lastTriggered` DATETIME NULL COMMENT '最近触发时间（调度器维护）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ar_no` (`no`),
    KEY `idx_ar_plot` (`plotId`),
    KEY `idx_ar_enabled` (`enabled`),
    CONSTRAINT `ck_ar_level` CHECK (`level` IN ('紧急', '重要', '一般')),
    CONSTRAINT `ck_ar_metric` CHECK (`metric` IN ('temperature', 'humidity', 'soilTemperature',
        'soilMoisture', 'co2', 'light', 'ph', 'waterTemperature')),
    CONSTRAINT `ck_ar_operator` CHECK (`operator` IN ('>', '>=', '<', '<=')),
    CONSTRAINT `ck_ar_cooldown` CHECK (`cooldownMinutes` > 0),
    CONSTRAINT `fk_ar_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '告警规则（引擎按地块+指标+阈值扫描 envReadings）';

-- =====================================================================
-- 九、产品溯源
-- =====================================================================

CREATE TABLE IF NOT EXISTS `batches` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `batchNo` VARCHAR(64) NOT NULL COMMENT '批次号（业务自然键）',
    `plotId` BIGINT UNSIGNED NOT NULL COMMENT '地块（plots.id）',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `variety` VARCHAR(64) NOT NULL COMMENT '品种',
    `plantedAt` DATE NULL COMMENT '定植日期',
    `harvestedAt` DATETIME NULL COMMENT '采收时间',
    `operator` VARCHAR(32) NULL COMMENT '采收操作人（姓名快照）',
    `weight` DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '重量数值',
    `weightUnit` VARCHAR(16) NOT NULL DEFAULT 'kg' COMMENT '重量单位',
    `grade` VARCHAR(16) NOT NULL COMMENT '等级：特级/一级/二级',
    `origin` VARCHAR(128) NULL COMMENT '产地',
    `farmerId` BIGINT UNSIGNED NULL COMMENT '农户（users.id）',
    `warehouseStatus` VARCHAR(16) NOT NULL DEFAULT '待入库' COMMENT '入库状态',
    `status` VARCHAR(16) NOT NULL COMMENT '赋码状态：已赋码/待赋码/已召回',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_batch_no` (`batchNo`),
    KEY `idx_batch_plot` (`plotId`),
    KEY `idx_batch_status` (`status`),
    KEY `idx_batch_crop` (`crop`),
    KEY `idx_batch_farmer` (`farmerId`),
    CONSTRAINT `ck_batch_grade` CHECK (`grade` IN ('特级','一级','二级')),
    CONSTRAINT `ck_batch_wh` CHECK (`warehouseStatus` IN ('待入库','已入库')),
    CONSTRAINT `ck_batch_status` CHECK (`status` IN ('已赋码','待赋码','已召回')),
    CONSTRAINT `fk_batch_plot` FOREIGN KEY (`plotId`) REFERENCES `plots` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `fk_batch_farmer` FOREIGN KEY (`farmerId`) REFERENCES `users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '采收与溯源批次（weight 改 DECIMAL+单位；删 inspectInfo，检测复用 inspections）';

CREATE TABLE IF NOT EXISTS `traceCodes` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `code` VARCHAR(64) NOT NULL COMMENT '单品溯源码（业务自然键，批次号-序号）',
    `batchId` BIGINT UNSIGNED NOT NULL COMMENT '所属批次（batches.id）',
    `seq` INT NOT NULL COMMENT '批次内序号',
    `status` VARCHAR(16) NOT NULL DEFAULT '已赋码' COMMENT '已赋码/已打印/已作废',
    `scans` INT NOT NULL DEFAULT 0 COMMENT '该码扫码次数',
    `printedAt` DATETIME NULL COMMENT '打印时间',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tc_code` (`code`),
    UNIQUE KEY `uk_tc_batch_seq` (`batchId`, `seq`),
    KEY `idx_tc_status` (`status`),
    CONSTRAINT `ck_tc_status` CHECK (`status` IN ('已赋码','已打印','已作废')),
    CONSTRAINT `fk_tc_batch` FOREIGN KEY (`batchId`) REFERENCES `batches` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '单品溯源码（原 id 与 code 同值冗余，现 id 作代理主键、code 作业务键）';

CREATE TABLE IF NOT EXISTS `traceTimeline` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `batchId` BIGINT UNSIGNED NULL COMMENT '所属批次（batches.id）；为空表示通用流程模板',
    `date` DATE NULL COMMENT '日期',
    `title` VARCHAR(64) NOT NULL COMMENT '节点标题',
    `desc` TEXT NULL COMMENT '节点描述',
    PRIMARY KEY (`id`),
    KEY `idx_ttl_batch` (`batchId`),
    KEY `idx_ttl_date` (`date`),
    CONSTRAINT `fk_ttl_batch` FOREIGN KEY (`batchId`) REFERENCES `batches` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '溯源时间线';

CREATE TABLE IF NOT EXISTS `inspections` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `reportNo` VARCHAR(64) NOT NULL COMMENT '报告编号（业务自然键）',
    `batchId` BIGINT UNSIGNED NOT NULL COMMENT '批次（batches.id）',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `agency` VARCHAR(128) NOT NULL COMMENT '检测机构',
    `testedAt` DATE NULL COMMENT '检测日期',
    `pesticide` VARCHAR(64) NOT NULL COMMENT '农药残留',
    `heavyMetal` VARCHAR(32) NOT NULL COMMENT '重金属',
    `result` VARCHAR(16) NOT NULL COMMENT '结果：合格/不合格',
    `file` VARCHAR(128) NOT NULL COMMENT '报告文件',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ins_report` (`reportNo`),
    KEY `idx_ins_batch` (`batchId`),
    KEY `idx_ins_result` (`result`),
    KEY `idx_ins_tested` (`testedAt`),
    CONSTRAINT `ck_ins_result` CHECK (`result` IN ('合格','不合格')),
    CONSTRAINT `fk_ins_batch` FOREIGN KEY (`batchId`) REFERENCES `batches` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '检测报告（替代 batches.inspectInfo 的关系化承载）';

CREATE TABLE IF NOT EXISTS `recalls` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '召回编号（业务自然键，原 RC-01）',
    `batchId` BIGINT UNSIGNED NOT NULL COMMENT '批次（batches.id）',
    `crop` VARCHAR(32) NOT NULL COMMENT '作物',
    `reason` VARCHAR(255) NOT NULL COMMENT '召回原因',
    `level` VARCHAR(16) NOT NULL COMMENT '级别：一级/二级',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发起时间',
    `affected` INT NOT NULL DEFAULT 0 COMMENT '受影响数量',
    `recovered` INT NOT NULL DEFAULT 0 COMMENT '已召回数量',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：通知中/召回中/已完成',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_rc_no` (`no`),
    KEY `idx_rc_batch` (`batchId`),
    KEY `idx_rc_status` (`status`),
    KEY `idx_rc_created` (`createdAt`),
    CONSTRAINT `ck_rc_level` CHECK (`level` IN ('一级','二级')),
    CONSTRAINT `ck_rc_status` CHECK (`status` IN ('通知中','召回中','已完成')),
    CONSTRAINT `fk_rc_batch` FOREIGN KEY (`batchId`) REFERENCES `batches` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '产品召回记录';

-- =====================================================================
-- 十、监管
-- =====================================================================

CREATE TABLE IF NOT EXISTS `supWarnings` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '预警编号（业务自然键，原 SW-01）',
    `title` VARCHAR(255) NOT NULL COMMENT '标题',
    `type` VARCHAR(32) NOT NULL COMMENT '类型',
    `entity` VARCHAR(128) NOT NULL COMMENT '主体',
    `level` VARCHAR(16) NOT NULL COMMENT '级别：高/中/低',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    `status` VARCHAR(16) NOT NULL COMMENT '状态：待处理/处理中/已办结',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sw_no` (`no`),
    KEY `idx_sw_status` (`status`),
    KEY `idx_sw_level` (`level`),
    KEY `idx_sw_created` (`createdAt`),
    CONSTRAINT `ck_sw_level` CHECK (`level` IN ('高','中','低')),
    CONSTRAINT `ck_sw_status` CHECK (`status` IN ('待处理','处理中','已办结'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '监管预警';

-- =====================================================================
-- 十一、审计日志与在线会话
-- =====================================================================

CREATE TABLE IF NOT EXISTS `auditLogs` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `logType` VARCHAR(16) NOT NULL COMMENT '日志类型：login/operation',
    `accountId` BIGINT UNSIGNED NULL COMMENT '账号（users.id）',
    `name` VARCHAR(64) NOT NULL COMMENT '姓名（快照）',
    `action` VARCHAR(128) NOT NULL COMMENT '动作',
    `module` VARCHAR(32) NOT NULL COMMENT '模块',
    `ip` VARCHAR(64) NOT NULL COMMENT 'IP',
    `result` VARCHAR(16) NOT NULL COMMENT '结果：成功/失败',
    `detail` VARCHAR(255) NULL COMMENT '详情',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '时间',
    PRIMARY KEY (`id`),
    KEY `idx_alog_account` (`accountId`),
    KEY `idx_alog_type` (`logType`),
    KEY `idx_alog_time` (`time`),
    CONSTRAINT `ck_alog_type` CHECK (`logType` IN ('login','operation')),
    CONSTRAINT `ck_alog_result` CHECK (`result` IN ('成功','失败')),
    CONSTRAINT `fk_alog_account` FOREIGN KEY (`accountId`) REFERENCES `users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '登录与操作审计日志';

CREATE TABLE IF NOT EXISTS `loginSessions` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `accountId` BIGINT UNSIGNED NULL COMMENT '所属账号（users.id）',
    `device` VARCHAR(128) NOT NULL COMMENT '设备名',
    `client` VARCHAR(128) NOT NULL COMMENT '客户端 / 浏览器',
    `ip` VARCHAR(64) NOT NULL COMMENT 'IP',
    `location` VARCHAR(64) NULL COMMENT '位置',
    `current` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否当前会话',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    PRIMARY KEY (`id`),
    KEY `idx_ls_account` (`accountId`),
    KEY `idx_ls_time` (`time`),
    CONSTRAINT `fk_ls_account` FOREIGN KEY (`accountId`) REFERENCES `users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '登录设备与在线会话';

-- =====================================================================
-- 十二、系统与运营
-- =====================================================================

CREATE TABLE IF NOT EXISTS `openApis` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '接口编号（业务自然键，原 API-01）',
    `name` VARCHAR(128) NOT NULL COMMENT '名称',
    `path` VARCHAR(128) NOT NULL COMMENT '路径',
    `method` VARCHAR(16) NOT NULL COMMENT 'HTTP 方法',
    `target` VARCHAR(64) NOT NULL COMMENT '目标服务',
    `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    `key` VARCHAR(64) NOT NULL COMMENT '密钥',
    `scope` VARCHAR(128) NULL COMMENT '权限范围',
    `updatedAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_api_no` (`no`),
    KEY `idx_api_target` (`target`),
    KEY `idx_api_updated` (`updatedAt`),
    CONSTRAINT `ck_api_method` CHECK (`method` IN ('GET','POST','PUT','DELETE','PATCH'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '开放接口与 API 密钥（删 calls 累计数，改由调用日志聚合）';

CREATE TABLE IF NOT EXISTS `files` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `no` VARCHAR(64) NOT NULL COMMENT '文件编号（业务自然键，原 F-01）',
    `name` VARCHAR(128) NOT NULL COMMENT '文件名',
    `type` VARCHAR(16) NOT NULL COMMENT '类型：图片/文档/视频',
    `sizeMB` DECIMAL(12,3) NOT NULL COMMENT '文件大小（MB）',
    `uploader` VARCHAR(64) NOT NULL COMMENT '上传人（账号/姓名快照）',
    `uploadedAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    `url` VARCHAR(255) NOT NULL COMMENT '访问地址',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_file_no` (`no`),
    KEY `idx_file_type` (`type`),
    KEY `idx_file_uploaded` (`uploadedAt`),
    CONSTRAINT `ck_file_type` CHECK (`type` IN ('图片','文档','视频'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '文件存储（删 size 展示串，留 sizeMB）';

CREATE TABLE IF NOT EXISTS `workOrderPhotos` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `workOrderId` BIGINT UNSIGNED NOT NULL COMMENT '工单（workOrders.id）',
    `fileId` BIGINT UNSIGNED NOT NULL COMMENT '文件（files.id，二进制与元数据在该表）',
    `uploader` VARCHAR(64) NOT NULL COMMENT '上传人（姓名快照，取当前登录用户）',
    `createdAt` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    PRIMARY KEY (`id`),
    KEY `idx_wop_order` (`workOrderId`),
    KEY `idx_wop_file` (`fileId`),
    CONSTRAINT `fk_wop_order` FOREIGN KEY (`workOrderId`) REFERENCES `workOrders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_wop_file` FOREIGN KEY (`fileId`) REFERENCES `files` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '工单现场照片（二进制落 files + 本地磁盘，删除时两行同删）';

CREATE TABLE IF NOT EXISTS `exportRecords` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `name` VARCHAR(128) NOT NULL COMMENT '文件名',
    `format` VARCHAR(32) NOT NULL COMMENT '格式',
    `rows` INT NOT NULL DEFAULT 0 COMMENT '行数',
    `operator` VARCHAR(32) NOT NULL COMMENT '操作人（姓名快照）',
    `status` VARCHAR(16) NOT NULL COMMENT '状态',
    `time` DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '导出时间',
    PRIMARY KEY (`id`),
    KEY `idx_er_time` (`time`),
    KEY `idx_er_status` (`status`),
    CONSTRAINT `ck_er_status` CHECK (`status` IN ('待处理','进行中','已完成','失败'))
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '报表导出记录';

CREATE TABLE IF NOT EXISTS `dictTypes` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '代理主键',
    `code` VARCHAR(64) NOT NULL COMMENT '字典编码（业务自然键）',
    `name` VARCHAR(64) NOT NULL COMMENT '字典名称',
    `desc` VARCHAR(255) NOT NULL COMMENT '描述',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dict_code` (`code`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据字典（items 拆出 dict_items）';

CREATE TABLE IF NOT EXISTS `dict_items` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `dictId` BIGINT UNSIGNED NOT NULL COMMENT '所属字典（dictTypes.id）',
    `itemCode` VARCHAR(64) NOT NULL COMMENT '字典项编码',
    `itemLabel` VARCHAR(128) NOT NULL COMMENT '字典项显示名',
    `sortNo` INT NOT NULL DEFAULT 0 COMMENT '排序',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dict_item` (`dictId`, `itemCode`),
    KEY `idx_di_dict` (`dictId`),
    CONSTRAINT `fk_di_dict` FOREIGN KEY (`dictId`) REFERENCES `dictTypes` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '字典项明细（替代 dictTypes.items JSON）';

-- =====================================================================
-- 十三、基础设施（非业务表，保留）
-- =====================================================================

CREATE TABLE IF NOT EXISTS `idSequences` (
    `collection` VARCHAR(64) NOT NULL COMMENT '集合名（= 物理表名）',
    `nextValue` BIGINT NOT NULL DEFAULT 0 COMMENT '最近一次发出的序号',
    PRIMARY KEY (`collection`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '主键发号游标（基础设施）';

-- 历史遗留：旧 MigrationRunner 已删除，当前无任何代码读写此表；
-- 保留仅为兼容未来引入 Flyway/Liquibase 等迁移框架，不要在此表写入业务数据。
CREATE TABLE IF NOT EXISTS `schemaMigrations` (
    `filename` VARCHAR(255) NOT NULL COMMENT '迁移文件名',
    `appliedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`filename`)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '已执行的增量迁移（基础设施）';

SET FOREIGN_KEY_CHECKS = 1;

-- =====================================================================
-- 十四、统计视图（仅保留 vw_parkStat，供公开概览使用）
-- =====================================================================
-- 说明：质量 / 灌溉 / 赋码 / 月度报表等统计已由前端基于列表接口本地聚合；
-- 原 4 个预留视图（vw_qualityOverview / vw_irrigationSummary / vw_batchCodeStat /
-- vw_monthlyReport）于 2026-12-07 移除，如需服务端聚合请重新评估后再加视图与接口。

CREATE OR REPLACE VIEW `vw_parkStat` AS
SELECT
    (SELECT COUNT(*) FROM `plots`)                         AS `plotCount`,
    (SELECT COUNT(*) FROM `users` WHERE `status`='启用')   AS `farmerCount`,
    (SELECT COUNT(*) FROM `devices`)                       AS `deviceCount`,
    (SELECT COUNT(*) FROM `devices` WHERE `status`='在线') AS `onlineDeviceCount`;

-- =====================================================================
-- 十五、初始角色 / 权限 / 账号
--   密码统一 12345678（BCrypt），仅用于本地开发与演示，弱口令禁止生产。
--   代理主键 id 显式指定，便于子表与外键引用明确。
-- =====================================================================

INSERT INTO `roles` (`id`, `name`, `code`, `description`) VALUES
(1, '园区管理员', 'ADMIN', '业务运营、设备控制、工单派发、报表统计'),
(2, '运维', 'OPS', '底层运维、用户权限、设备接入、日志审计'),
(3, '农户', 'FARMER', '移动端任务执行、打卡上报、设备控制'),
(4, '监管人员', 'SUPERVISE', '辖区质量数据、溯源台账、预警与报表'),
(5, '访客', 'GUEST', '只读查看公开溯源数据'),
(6, '只读大屏', 'SCREEN', '大屏只读展示，禁止任何写操作');

INSERT INTO `role_permissions` (`role_id`, `permission`) VALUES
(1, 'iot'),(1, 'control'),(1, 'farm'),(1, 'trace'),(1, 'alarm'),(1, 'report'),(1, 'screen'),
(2, 'workbench'),(2, 'users'),(2, 'roles'),(2, 'device-access'),(2, 'dict'),(2, 'logs'),(2, 'openapi'),(2, 'files'),
(3, 'app-home'),(3, 'app-tasks'),(3, 'app-env'),(3, 'app-device'),(3, 'app-trace'),(3, 'app-plot'),(3, 'app-mine'),
(4, 'sup-overview'),(4, 'sup-trace'),(4, 'sup-pesticide'),(4, 'sup-warning'),(4, 'sup-report'),
(5, 'h5-trace');

INSERT INTO `users` (`id`, `account`, `password`, `portal`, `name`, `role_id`, `phone`, `plotScope`, `status`, `lastLogin`, `createdAt`) VALUES
(1, 'admin', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'admin', '李明', 1, '138****0001', '全部地块', '启用', '2026-11-06 09:32', '2026-03-01'),
(2, 'wangq', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '王强', 3, '139****8832', 'P-01', '启用', '2026-11-06 08:12', '2026-03-12'),
(3, 'zhaom', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '赵敏', 3, '137****4109', 'P-02、P-06', '启用', '2026-11-06 07:48', '2026-03-12'),
(4, 'cheng', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '陈刚', 3, '138****6210', 'P-03', '启用', '2026-11-06 08:02', '2026-04-08'),
(5, 'ops', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'ops', '张运维', 2, '136****5521', '系统全部', '启用', '2026-11-06 09:10', '2026-03-01'),
(6, 'liuy', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '刘洋', 3, '136****7521', 'P-05', '停用', '2026-10-28 16:22', '2026-04-15'),
(7, 'sup01', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'sup', '监管员 · 黄洁', 4, '135****1180', '璧山区辖区', '启用', '2026-11-06 09:01', '2026-06-20'),
(8, 'zhout', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '周涛', 3, '135****3390', 'P-04', '启用', '2026-11-06 07:55', '2026-04-02'),
(9, 'guest', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'app', '访客体验', 5, '—', '无', '启用', NULL, '2026-01-01'),
(10, 'screen', '$2a$10$mXsejWwPUqCf/0I/1OHVb.EVwCKKAA/p7a3cYJr00I6lGJRWmTIc2', 'admin', '大屏展示', 6, '—', '系统全部', '启用', NULL, '2026-01-01');

-- 初始数据结束。
