package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 主链路集成测试：登录 → 权限 → CRUD → 分页 → 乐观锁 → 召回级联 → 赋码两道闸 → 外键约束。
 */
class ApiIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void screenConfigDefaultsAndUpserts() throws Exception {
        jdbc.update("DELETE FROM `screenConfig` WHERE `id` = 1");
        String token = login("admin", "admin");
        try {
            // 空表：返回默认单例，而不是 null
            mockMvc.perform(withToken(get("/api/v1/system/screen-config"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.interval").value(15))
                    .andExpect(jsonPath("$.data.sections").isArray());

            // 首次 PATCH 自动插入 id=1
            mockMvc.perform(withToken(patch("/api/v1/system/screen-config")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"sections\":[{\"id\":\"s1\",\"name\":\"园区概览\","
                                    + "\"icon\":\"览\",\"enabled\":true}],\"interval\":20,"
                                    + "\"theme\":\"深色主题\",\"resolution\":\"1920 × 1080\","
                                    + "\"defaultScope\":\"全部地块\"}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.interval").value(20));

            // 再次读取：保存值生效
            mockMvc.perform(withToken(get("/api/v1/system/screen-config"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.interval").value(20))
                    .andExpect(jsonPath("$.data.sections[0].name").value("园区概览"));
        } finally {
            jdbc.update("DELETE FROM `screenConfig` WHERE `id` = 1");
        }
    }

    @Test
    void systemSettingsDefaultsAndUpserts() throws Exception {
        jdbc.update("DELETE FROM `systemSettings` WHERE `id` = 1");
        // 该接口落 /api/v1/system 的 USERS 兜底规则，只有 OPS 角色可访问
        String token = login("ops", "ops");
        try {
            // 空表：返回默认单例，而不是 null
            mockMvc.perform(withToken(get("/api/v1/system/settings"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(1))
                    .andExpect(jsonPath("$.data.backupEnabled").value(true))
                    .andExpect(jsonPath("$.data.backupFrequency").value("每日"))
                    .andExpect(jsonPath("$.data.backupKeep").value(30));

            // 首次 PATCH 自动插入 id=1
            mockMvc.perform(withToken(patch("/api/v1/system/settings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"backupEnabled\":false,\"backupFrequency\":\"每周\",\"backupKeep\":7}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.backupEnabled").value(false))
                    .andExpect(jsonPath("$.data.backupFrequency").value("每周"))
                    .andExpect(jsonPath("$.data.backupKeep").value(7));

            // 再次读取：保存值生效
            mockMvc.perform(withToken(get("/api/v1/system/settings"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.backupFrequency").value("每周"))
                    .andExpect(jsonPath("$.data.backupKeep").value(7));

            // 保存与现值完全相同的三项：仍 200，不能被误判成「尚无配置数据」
            mockMvc.perform(withToken(patch("/api/v1/system/settings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"backupEnabled\":false,\"backupFrequency\":\"每周\",\"backupKeep\":7}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.backupKeep").value(7));

            // 越界 / 空串 / 超长一律 400，不写库
            for (String bad : new String[]{
                    "{\"backupKeep\":0}",
                    "{\"backupKeep\":-1}",
                    "{\"backupKeep\":366}",
                    "{\"backupFrequency\":\"  \"}",
                    "{\"backupFrequency\":\"" + "x".repeat(33) + "\"}"}) {
                mockMvc.perform(withToken(patch("/api/v1/system/settings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bad), token))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(400));
            }
            mockMvc.perform(withToken(get("/api/v1/system/settings"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.backupKeep").value(7))
                    .andExpect(jsonPath("$.data.backupFrequency").value("每周"));

            // 管理员端没有 users 模块：403
            String admin = login("admin", "admin");
            mockMvc.perform(withToken(get("/api/v1/system/settings"), admin))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        } finally {
            jdbc.update("DELETE FROM `systemSettings` WHERE `id` = 1");
        }
    }

    @Test
    void auditLogPageFiltersByLogType() throws Exception {
        String token = login("ops", "ops");
        jdbc.update("INSERT INTO `auditLogs` (`id`,`logType`,`accountId`,`name`,`action`,`module`,`ip`,`result`,`detail`,`time`) "
                + "VALUES (900001,'login',1,'李明','登录系统','管理员端','127.0.0.1','成功',NULL,NOW())");
        jdbc.update("INSERT INTO `auditLogs` (`id`,`logType`,`accountId`,`name`,`action`,`module`,`ip`,`result`,`detail`,`time`) "
                + "VALUES (900002,'operation',1,'李明','PATCH /api/v1/farm/plots/1','农场管理','127.0.0.1','成功',NULL,NOW())");
        try {
            // 不传 logType：行为与现状一致（两类都在）
            assertThat(auditIds(auditPage(token, null)))
                    .contains(900001L, 900002L);

            // logType=login：只剩登录类
            JsonNode loginOnly = auditPage(token, "login");
            assertThat(auditIds(loginOnly)).contains(900001L).doesNotContain(900002L);
            assertThat(loginOnly.path("data").path("records"))
                    .allSatisfy(row -> assertThat(row.path("logType").asText()).isEqualTo("login"));

            // logType=operation：只剩操作类
            JsonNode operationOnly = auditPage(token, "operation");
            assertThat(auditIds(operationOnly)).contains(900002L).doesNotContain(900001L);
            assertThat(operationOnly.path("data").path("records"))
                    .allSatisfy(row -> assertThat(row.path("logType").asText()).isEqualTo("operation"));

            // 非法值：400，而不是静默返回空列表
            mockMvc.perform(withToken(get("/api/v1/system/audit-logs").param("logType", "foo"), token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        } finally {
            jdbc.update("DELETE FROM `auditLogs` WHERE `id` IN (900001, 900002)");
        }
    }

    @Test
    void failedLoginAttemptsAreAudited() throws Exception {
        String ops = login("ops", "ops");
        Long supId = jdbc.queryForObject("SELECT `id` FROM `users` WHERE `account` = 'sup01'", Long.class);
        long before = jdbc.queryForObject("SELECT COALESCE(MAX(`id`), 0) FROM `auditLogs`", Long.class);
        try {
            // ① 密码错误：仍 401，但要留下一条失败审计
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"portal\":\"sup\",\"account\":\"sup01\",\"password\":\"wrong-pass\"}"))
                    .andExpect(status().isUnauthorized());

            // ② 账号不存在：仍 401，且 accountId 为空、name 为尝试的账号
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"portal\":\"sup\",\"account\":\"nosuchuser\",\"password\":\"whatever\"}"))
                    .andExpect(status().isUnauthorized());

            // ③ 成功登录：仍只写一条成功审计
            login("sup", "sup01");

            List<JsonNode> rows = new ArrayList<>();
            auditPage(ops, "login").path("data").path("records").forEach(rows::add);

            assertThat(rows).anySatisfy(row -> {
                assertThat(row.path("action").asText()).isEqualTo("密码错误");
                assertThat(row.path("result").asText()).isEqualTo("失败");
                assertThat(row.path("accountId").asLong()).isEqualTo(supId);
            });
            assertThat(rows).anySatisfy(row -> {
                assertThat(row.path("action").asText()).isEqualTo("登录失败（账号不存在）");
                assertThat(row.path("result").asText()).isEqualTo("失败");
                assertThat(row.path("accountId").isNull()).isTrue();
                assertThat(row.path("name").asText()).isEqualTo("nosuchuser");
            });
            assertThat(rows).anySatisfy(row -> {
                assertThat(row.path("result").asText()).isEqualTo("成功");
                assertThat(row.path("accountId").asLong()).isEqualTo(supId);
            });

            // ④ 锁定（429）不写审计：连续 5 次失败后第 6 次被锁，行数不再增加
            for (int i = 0; i < 5; i++) {
                mockMvc.perform(post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"portal\":\"app\",\"account\":\"lockprobe\",\"password\":\"x\"}"))
                        .andExpect(status().isUnauthorized());
            }
            long afterFailures = auditCount();
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"portal\":\"app\",\"account\":\"lockprobe\",\"password\":\"x\"}"))
                    .andExpect(status().isTooManyRequests());
            assertThat(auditCount()).isEqualTo(afterFailures);
        } finally {
            jdbc.update("DELETE FROM `auditLogs` WHERE `id` > ?", before);
        }
    }

    /**
     * 拉一页审计日志。
     *
     * <p>显式按 UTF-8 解码：响应 `application/json` 不带 charset，基座的 {@code json()} 走
     * {@code getContentAsString()} 会退化成 ISO-8859-1，中文与字面量比对会失败（数据本身是对的）。
     */
    private JsonNode auditPage(String token, String logType) throws Exception {
        var request = get("/api/v1/system/audit-logs").param("size", "100");
        if (logType != null) {
            request.param("logType", logType);
        }
        MvcResult result = mockMvc.perform(withToken(request, token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private List<Long> auditIds(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.path("data").path("records").forEach(row -> ids.add(row.path("id").asLong()));
        return ids;
    }

    private long auditCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM `auditLogs`", Long.class);
    }

    @Test
    void loginIssuesTokenAndRejectsBadPassword() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"portal\":\"admin\",\"account\":\"admin\",\"password\":\"12345678\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roleCode").value("ADMIN"))
                .andExpect(jsonPath("$.user.permissions").isArray())
                .andReturn();
        assertThat(json(result).path("token").asText()).isNotBlank();

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"portal\":\"admin\",\"account\":\"admin\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void anonymousRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/farm/plots"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void permissionCatalogGatesByRole() throws Exception {
        String admin = login("admin", "admin");
        // ADMIN 角色没有 users 模块
        mockMvc.perform(withToken(get("/api/v1/system/users"), admin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // OPS 角色拥有 users 模块
        String ops = login("ops", "ops");
        mockMvc.perform(withToken(get("/api/v1/system/users"), ops))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void screenAccountIsReadOnly() throws Exception {
        String screen = login("admin", "screen");
        mockMvc.perform(withToken(get("/api/v1/farm/plots"), screen))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(post("/api/v1/farm/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(plotBody("只读账号越权地块")), screen))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void plotCrudPaginationAndDelete() throws Exception {
        String token = login("admin", "admin");
        JsonNode created = createPlot(token, "集成测试地块A");
        long id = created.path("id").asLong();
        assertThat(created.path("code").asText()).startsWith("P-");

        mockMvc.perform(withToken(get("/api/v1/farm/plots/" + id), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("集成测试地块A"));

        mockMvc.perform(withToken(patch("/api/v1/farm/plots/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"集成测试地块A-改名\"}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("集成测试地块A-改名"));

        createPlot(token, "集成测试地块B");
        createPlot(token, "集成测试地块C");
        MvcResult page = mockMvc.perform(withToken(get("/api/v1/farm/plots")
                        .param("page", "1").param("size", "2"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records.length()").value(2))
                .andExpect(jsonPath("$.data.size").value(2))
                .andReturn();
        assertThat(json(page).path("data").path("total").asLong()).isGreaterThanOrEqualTo(3);

        mockMvc.perform(withToken(delete("/api/v1/farm/plots/" + id), token))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(get("/api/v1/farm/plots/" + id), token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void staleVersionReturnsConflict() throws Exception {
        String token = login("admin", "admin");
        long id = createPlot(token, "乐观锁地块").path("id").asLong();

        int version = json(mockMvc.perform(withToken(get("/api/v1/farm/plots/" + id), token))
                .andExpect(status().isOk()).andReturn()).path("data").path("version").asInt();

        mockMvc.perform(withToken(patch("/api/v1/farm/plots/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"乐观锁地块-第一次\",\"version\":" + version + "}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(version + 1));

        mockMvc.perform(withToken(patch("/api/v1/farm/plots/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"乐观锁地块-过期版本\",\"version\":" + version + "}"), token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("他人修改")));
    }

    @Test
    void recallCascadesAndAssignmentGatesWork() throws Exception {
        String token = login("admin", "admin");
        long plotId = createPlot(token, "溯源链路地块").path("id").asLong();
        JsonNode batch = createBatch(token, plotId);
        long batchId = batch.path("id").asLong();
        String batchNo = batch.path("batchNo").asText();
        assertThat(batchNo).startsWith("TB-");

        MvcResult assigned = mockMvc.perform(withToken(post("/api/v1/trace/codes/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":" + batchId + ",\"count\":2}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();
        String code = json(assigned).path("data").get(0).path("code").asText();
        assertThat(code).isEqualTo(batchNo + "-0001");

        // 公开扫码：不需要令牌，扫码次数 +1
        mockMvc.perform(get("/api/v1/trace/codes/" + code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code.scans").value(1))
                .andExpect(jsonPath("$.data.batch.batchNo").value(batchNo));

        // 召回级联：批次置已召回、单品码置已作废
        mockMvc.perform(withToken(post("/api/v1/trace/recalls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":" + batchId + ",\"crop\":\"番茄\",\"reason\":\"农残超标\","
                                + "\"level\":\"一级\",\"status\":\"通知中\",\"affected\":2}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.no").value(org.hamcrest.Matchers.startsWith("RC-")));

        mockMvc.perform(withToken(get("/api/v1/trace/batches/" + batchId), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("已召回"));
        mockMvc.perform(get("/api/v1/trace/codes/" + code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code.status").value("已作废"));

        // 闸门一：已召回批次拒绝再次赋码
        mockMvc.perform(withToken(post("/api/v1/trace/codes/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":" + batchId + ",\"count\":1}"), token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("已召回")));

        // 闸门二：存在不合格检测报告时拒绝赋码
        long cleanBatchId = createBatch(token, plotId).path("id").asLong();
        mockMvc.perform(withToken(post("/api/v1/trace/inspections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":" + cleanBatchId + ",\"crop\":\"番茄\",\"agency\":\"区检测中心\","
                                + "\"pesticide\":\"合格\",\"heavyMetal\":\"合格\",\"result\":\"不合格\","
                                + "\"file\":\"rpt.pdf\"}"), token))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(post("/api/v1/trace/codes/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":" + cleanBatchId + ",\"count\":1}"), token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("不合格")));
    }

    @Test
    void traceTimelineAutoWrittenOnAssignInspectionAndRecall() throws Exception {
        String token = login("admin", "admin");
        long plotId = createPlot(token, "时间线自动写入地块").path("id").asLong();
        JsonNode batch = createBatch(token, plotId);
        long batchId = batch.path("id").asLong();
        String batchNo = batch.path("batchNo").asText();
        try {
            // 赋码：自动写一条「已赋码」
            mockMvc.perform(withToken(post("/api/v1/trace/codes/assign")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"count\":2}"), token))
                    .andExpect(status().isOk());
            assertThat(timelineCount(batchId, "已赋码")).isEqualTo(1);
            assertThat(timelineDesc(batchId, "已赋码")).contains("2");

            // 再次赋码：节点不重复，累计数更新为 3
            mockMvc.perform(withToken(post("/api/v1/trace/codes/assign")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"count\":1}"), token))
                    .andExpect(status().isOk());
            assertThat(timelineCount(batchId, "已赋码")).isEqualTo(1);
            assertThat(timelineDesc(batchId, "已赋码")).contains("3");

            // 检测报告：每份报告一条「质量检测」节点
            MvcResult inspection = mockMvc.perform(withToken(post("/api/v1/trace/inspections")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"crop\":\"番茄\",\"agency\":\"区检测中心\","
                                    + "\"pesticide\":\"合格\",\"heavyMetal\":\"合格\",\"result\":\"合格\","
                                    + "\"file\":\"rpt.pdf\"}"), token))
                    .andExpect(status().isOk())
                    .andReturn();
            String reportNo = json(inspection).path("data").path("reportNo").asText();
            assertThat(timelineCount(batchId, "质量检测")).isEqualTo(1);
            assertThat(timelineDesc(batchId, "质量检测")).contains(reportNo).contains("合格").contains("区检测中心");

            // 召回两次：时间线「已召回」仍只有一条
            mockMvc.perform(withToken(post("/api/v1/trace/recalls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"crop\":\"番茄\",\"reason\":\"农残超标\","
                                    + "\"level\":\"一级\",\"status\":\"通知中\",\"affected\":3}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.no").value(org.hamcrest.Matchers.startsWith("RC-")));
            mockMvc.perform(withToken(post("/api/v1/trace/recalls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"crop\":\"番茄\",\"reason\":\"复检异常\","
                                    + "\"level\":\"二级\",\"status\":\"通知中\",\"affected\":3}"), token))
                    .andExpect(status().isOk());
            assertThat(timelineCount(batchId, "已召回")).isEqualTo(1);
            assertThat(timelineDesc(batchId, "已召回")).contains("农残超标");

            // 公开扫码：三类节点齐全，按 date,id 升序
            mockMvc.perform(get("/api/v1/trace/codes/" + batchNo + "-0001"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.timeline.length()").value(3))
                    .andExpect(jsonPath("$.data.timeline[0].title").value("已赋码"))
                    .andExpect(jsonPath("$.data.timeline[1].title").value("质量检测"))
                    .andExpect(jsonPath("$.data.timeline[2].title").value("已召回"));
        } finally {
            // 级联清理：批次删除会带走 traceCodes / inspections / recalls / traceTimeline
            jdbc.update("DELETE FROM batches WHERE id = ?", batchId);
            jdbc.update("DELETE FROM plots WHERE id = ?", plotId);
        }
    }

    @Test
    void alarmCreatesMessagesAndStatusChangesWriteNewOnes() throws Exception {
        String token = login("admin", "admin");
        long baseline = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM messages", Long.class);
        long plotId = createPlot(token, "告警消息地块").path("id").asLong();
        long alarmId = 0;
        try {
            MvcResult created = mockMvc.perform(withToken(post("/api/v1/alarm/alarms")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"level\":\"重要\",\"title\":\"集成测试温度超限\",\"source\":\"环境监测\","
                                    + "\"plotId\":" + plotId + ",\"status\":\"待确认\","
                                    + "\"valueNum\":35.2,\"thresholdNum\":32}"), token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode alarm = json(created).path("data");
            alarmId = alarm.path("id").asLong();
            assertThat(alarm.path("no").asText()).startsWith("ALM-");

            // 创建告警：自动写 1 条未读消息
            assertThat(messageCountAfter(baseline)).isEqualTo(1);
            Map<String, Object> first = firstMessageAfter(baseline);
            assertThat(first.get("from_account")).isEqualTo("admin");
            assertThat(first.get("read")).isEqualTo(false);
            assertThat(first.get("level")).isEqualTo("重要");
            assertThat((String) first.get("title")).isEqualTo("集成测试温度超限");
            assertThat((String) first.get("body")).contains(alarm.path("no").asText()).contains("待确认");

            // 状态实际变化：追加 1 条
            mockMvc.perform(withToken(patch("/api/v1/alarm/alarms/" + alarmId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"处置中\",\"handlerId\":1}"), token))
                    .andExpect(status().isOk());
            assertThat(messageCountAfter(baseline)).isEqualTo(2);
            assertThat(lastMessageBodyAfter(baseline)).contains("待确认").contains("处置中");

            // 同状态重复 PATCH：不新增消息
            mockMvc.perform(withToken(patch("/api/v1/alarm/alarms/" + alarmId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"处置中\",\"handlerId\":1}"), token))
                    .andExpect(status().isOk());
            assertThat(messageCountAfter(baseline)).isEqualTo(2);

            // 归档：再追加 1 条
            mockMvc.perform(withToken(patch("/api/v1/alarm/alarms/" + alarmId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"已归档\",\"handlerId\":1}"), token))
                    .andExpect(status().isOk());
            assertThat(messageCountAfter(baseline)).isEqualTo(3);
        } finally {
            if (alarmId > 0) {
                jdbc.update("DELETE FROM alarms WHERE id = ?", alarmId);
            }
            jdbc.update("DELETE FROM messages WHERE id > ?", baseline);
            jdbc.update("DELETE FROM plots WHERE id = ?", plotId);
        }
    }

    @Test
    void urgeAndRecallWriteTargetedMessagesWithRowLevelVisibility() throws Exception {
        String admin = login("admin", "admin");
        long baseline = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM messages", Long.class);
        long plotId = createPlot(admin, "通知渠道地块").path("id").asLong();
        long workOrderId = 0;
        long batchId = 0;
        try {
            MvcResult created = mockMvc.perform(withToken(post("/api/v1/farm/work-orders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"催办测试工单\",\"plotId\":" + plotId
                                    + ",\"crop\":\"番茄\",\"type\":\"植保作业\",\"assigneeId\":2,"
                                    + "\"phone\":\"13800000000\",\"deadline\":\"2026-12-15 18:00:00\","
                                    + "\"status\":\"待接单\",\"priority\":\"中\"}"), admin))
                    .andExpect(status().isOk())
                    .andReturn();
            workOrderId = json(created).path("data").path("id").asLong();

            // 催办：定向给执行人（users.id=2 → wangq）
            MvcResult urged = mockMvc.perform(withToken(
                            post("/api/v1/farm/work-orders/" + workOrderId + "/urge"), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.toAccount").value("wangq"))
                    .andExpect(jsonPath("$.data.category").value("工单"))
                    .andExpect(jsonPath("$.data.level").value("重要"))
                    .andExpect(jsonPath("$.data.title")
                            .value(org.hamcrest.Matchers.containsString("工单催办")))
                    .andReturn();
            long urgeMessageId = json(urged).path("data").path("id").asLong();

            // 已完成工单不可催办
            jdbc.update("UPDATE workOrders SET status = '已完成' WHERE id = ?", workOrderId);
            mockMvc.perform(withToken(post("/api/v1/farm/work-orders/" + workOrderId + "/urge"), admin))
                    .andExpect(status().isBadRequest());
            jdbc.update("UPDATE workOrders SET status = '待接单' WHERE id = ?", workOrderId);

            // 召回：批次 farmerId=3（zhaom），一级 → 紧急
            MvcResult batchCreated = mockMvc.perform(withToken(post("/api/v1/trace/batches")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"plotId\":" + plotId + ",\"crop\":\"番茄\",\"variety\":\"粉果\","
                                    + "\"grade\":\"一级\",\"weight\":100,\"weightUnit\":\"kg\","
                                    + "\"warehouseStatus\":\"待入库\",\"status\":\"待赋码\",\"farmerId\":3}"), admin))
                    .andExpect(status().isOk())
                    .andReturn();
            batchId = json(batchCreated).path("data").path("id").asLong();
            String batchNo = json(batchCreated).path("data").path("batchNo").asText();
            mockMvc.perform(withToken(post("/api/v1/trace/recalls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"batchId\":" + batchId + ",\"crop\":\"番茄\",\"reason\":\"农残超标\","
                                    + "\"level\":\"一级\",\"status\":\"通知中\",\"affected\":100}"), admin))
                    .andExpect(status().isOk());

            Map<String, Object> recallRow = jdbc.queryForMap(
                    "SELECT id, `toAccount`, `category`, `level`, `title` FROM messages"
                            + " WHERE id > ? ORDER BY id DESC LIMIT 1", baseline);
            long recallMessageId = ((Number) recallRow.get("id")).longValue();
            assertThat(recallRow.get("toAccount")).isEqualTo("zhaom");
            assertThat(recallRow.get("category")).isEqualTo("召回");
            assertThat(recallRow.get("level")).isEqualTo("紧急");
            assertThat((String) recallRow.get("title")).contains(batchNo);

            // 行级可见性：只有收件人可读 / 可标记已读
            String wangq = login("app", "wangq");
            String zhaom = login("app", "zhaom");
            String ops = login("ops", "ops");
            mockMvc.perform(withToken(get("/api/v1/message/messages/" + urgeMessageId), wangq))
                    .andExpect(status().isOk());
            mockMvc.perform(withToken(get("/api/v1/message/messages/" + urgeMessageId), zhaom))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(get("/api/v1/message/messages/" + recallMessageId), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(patch("/api/v1/message/messages/" + urgeMessageId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"read\":true}"), zhaom))
                    .andExpect(status().isForbidden());

            // 全局消息（B4 告警）仅农户端可见；PC 端不可读
            jdbc.update("INSERT INTO messages (no, title, body, time, level, `read`, from_account,"
                    + " toAccount, category, version) VALUES"
                    + " ('MSG-C7-GLOBAL', '全局通知', '测试全局消息', NOW(), '重要', 0, 'system',"
                    + " NULL, '告警', 0)");
            long globalMessageId = jdbc.queryForObject(
                    "SELECT id FROM messages WHERE no = 'MSG-C7-GLOBAL'", Long.class);
            mockMvc.perform(withToken(get("/api/v1/message/messages/" + globalMessageId), wangq))
                    .andExpect(status().isOk());
            mockMvc.perform(withToken(get("/api/v1/message/messages/" + globalMessageId), ops))
                    .andExpect(status().isForbidden());

            // PC 端列表只返回本人定向消息（当前 ops 无）
            mockMvc.perform(withToken(get("/api/v1/message/messages?page=1&size=100"), ops))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        } finally {
            if (workOrderId > 0) {
                jdbc.update("DELETE FROM workOrders WHERE id = ?", workOrderId);
            }
            if (batchId > 0) {
                jdbc.update("DELETE FROM batches WHERE id = ?", batchId);
            }
            jdbc.update("DELETE FROM messages WHERE id > ?", baseline);
            jdbc.update("DELETE FROM plots WHERE id = ?", plotId);
        }
    }

    @Test
    void loginFromNewIpWritesSecurityMessage() throws Exception {
        long messageBaseline = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM messages", Long.class);
        long auditBaseline = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM auditLogs", Long.class);
        try {
            // 固定一条已知「上次登录 IP」，避免依赖其它用例的登录顺序
            jdbc.update("INSERT INTO auditLogs (logType, accountId, name, action, module, ip, result, time)"
                    + " SELECT 'login', id, name, '登录系统', '农户端', '203.0.113.10', '成功', NOW()"
                    + " FROM users WHERE account = 'wangq'");

            loginWithIp("app", "wangq", "203.0.113.10");
            assertThat(messageCountAfter(messageBaseline)).isZero();

            loginWithIp("app", "wangq", "203.0.113.11");
            assertThat(messageCountAfter(messageBaseline)).isEqualTo(1);
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT `toAccount`, `category`, `level`, `title` FROM messages"
                            + " WHERE id > ? ORDER BY id ASC LIMIT 1", messageBaseline);
            assertThat(row.get("toAccount")).isEqualTo("wangq");
            assertThat(row.get("category")).isEqualTo("安全");
            assertThat(row.get("level")).isEqualTo("重要");
            assertThat((String) row.get("title")).isEqualTo("异地登录提醒");

            // 同 IP 再次登录：不重复提醒
            loginWithIp("app", "wangq", "203.0.113.11");
            assertThat(messageCountAfter(messageBaseline)).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM messages WHERE id > ?", messageBaseline);
            jdbc.update("DELETE FROM auditLogs WHERE id > ?", auditBaseline);
        }
    }

    @Test
    void scanRateLimitReturnsTooManyRequests() throws Exception {
        String ip = "203.0.113.250";
        String code = "RATE-LIMIT-NOT-EXIST";
        for (int i = 0; i < 60; i++) {
            mockMvc.perform(get("/api/v1/trace/codes/" + code)
                            .header("X-Forwarded-For", ip))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(get("/api/v1/trace/codes/" + code)
                        .header("X-Forwarded-For", ip))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("频繁")));

        // 换一个 IP 不受影响
        mockMvc.perform(get("/api/v1/trace/codes/" + code)
                        .header("X-Forwarded-For", "203.0.113.251"))
                .andExpect(status().isNotFound());
    }

    @Test
    void openApiKeyAuthenticatesOnlyRegisteredEndpoint() throws Exception {
        String token = login("ops", "ops");
        MvcResult created = mockMvc.perform(withToken(post("/api/v1/system/open-apis")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"B6验证接口\",\"path\":\"/api/v1/farm/plots\","
                                + "\"method\":\"GET\",\"target\":\"B6测试\",\"enabled\":true,"
                                + "\"key\":\"client-supplied-key\"}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value(org.hamcrest.Matchers.startsWith("ak_")))
                .andReturn();
        JsonNode api = json(created).path("data");
        long id = api.path("id").asLong();
        String key = api.path("key").asText();
        assertThat(key).isNotEqualTo("client-supplied-key");
        try {
            // 列表与详情返回掩码，专用的密钥接口返回真实值
            MvcResult listed = mockMvc.perform(withToken(
                            get("/api/v1/system/open-apis?page=1&size=100"), token))
                    .andExpect(status().isOk())
                    .andReturn();
            String listedKey = null;
            for (JsonNode node : json(listed).path("data").path("records")) {
                if (node.path("id").asLong() == id) {
                    listedKey = node.path("key").asText();
                }
            }
            assertThat(listedKey).isEqualTo("******");
            mockMvc.perform(withToken(get("/api/v1/system/open-apis/" + id), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("******"));
            mockMvc.perform(withToken(get("/api/v1/system/open-apis/" + id + "/key"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value(key));

            // 合法 Key（无 JWT）访问已登记的方法与路径
            mockMvc.perform(get("/api/v1/farm/plots").header("X-API-Key", key))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));
            // 无 Key / 错 Key
            mockMvc.perform(get("/api/v1/farm/plots"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/farm/plots").header("X-API-Key", "ak_wrong"))
                    .andExpect(status().isUnauthorized());
            // 方法不符 / 路径不符
            mockMvc.perform(post("/api/v1/farm/plots").header("X-API-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(plotBody("B6-非法调用")))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/farm/materials").header("X-API-Key", key))
                    .andExpect(status().isUnauthorized());

            // 请求体里的 key 不生效（服务端维护密钥）
            mockMvc.perform(withToken(patch("/api/v1/system/open-apis/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"B6验证接口2\",\"key\":\"client-supplied-key-2\"}"), token))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/farm/plots").header("X-API-Key", key))
                    .andExpect(status().isOk());

            // 停用后 Key 立即失效
            mockMvc.perform(withToken(patch("/api/v1/system/open-apis/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":false}"), token))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/farm/plots").header("X-API-Key", key))
                    .andExpect(status().isUnauthorized());
        } finally {
            jdbc.update("DELETE FROM openApis WHERE id = ?", id);
        }
    }

    @Test
    void foreignKeyViolationIsMappedToBadRequest() throws Exception {
        String token = login("admin", "admin");
        mockMvc.perform(withToken(post("/api/v1/trace/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plotId\":999999999,\"crop\":\"番茄\",\"variety\":\"粉果\","
                                + "\"grade\":\"一级\",\"status\":\"待赋码\"}"), token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void batchCreateFillsMissingStatusAndKeepsExplicitOne() throws Exception {
        String token = login("admin", "admin");
        long plotId = createPlot(token, "批次缺省状态地块").path("id").asLong();

        // 不传 status / warehouseStatus：服务端补「待赋码 / 待入库」，不再因缺列报 1364
        MvcResult created = mockMvc.perform(withToken(post("/api/v1/trace/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plotId\":" + plotId + ",\"crop\":\"番茄\",\"variety\":\"粉果\","
                                + "\"grade\":\"一级\",\"weight\":12}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("待赋码"))
                .andExpect(jsonPath("$.data.warehouseStatus").value("待入库"))
                .andReturn();
        long defaultId = json(created).path("data").path("id").asLong();

        // 显式传入的状态不被兜底覆盖
        MvcResult explicit = mockMvc.perform(withToken(post("/api/v1/trace/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plotId\":" + plotId + ",\"crop\":\"番茄\",\"variety\":\"粉果\","
                                + "\"grade\":\"一级\",\"status\":\"已赋码\",\"warehouseStatus\":\"已入库\"}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("已赋码"))
                .andExpect(jsonPath("$.data.warehouseStatus").value("已入库"))
                .andReturn();
        long explicitId = json(explicit).path("data").path("id").asLong();

        jdbc.update("DELETE FROM `batches` WHERE `id` IN (?, ?)", defaultId, explicitId);
    }

    @Test
    void mePatchAcceptsNotifyFlagsAndDropsPrivilegeFields() throws Exception {
        String token = login("admin", "admin");
        try {
            // 通知偏好：三个布尔开关可保存并回显
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notifySms\":false,\"notifyWeekly\":true,\"notifyAlarm\":false}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.notifySms").value(false))
                    .andExpect(jsonPath("$.data.notifyWeekly").value(true))
                    .andExpect(jsonPath("$.data.notifyAlarm").value(false));

            // 重新读取：保存值落库
            mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.notifySms").value(false))
                    .andExpect(jsonPath("$.data.notifyAlarm").value(false));

            // 提权字段不在白名单：roleId / status / plotScope 被丢弃
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleId\":2,\"status\":\"停用\",\"plotScope\":\"P-01\"}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.roleId").value(1))
                    .andExpect(jsonPath("$.data.status").value("启用"));

            // 非布尔值一律 400
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notifySms\":\"yes\"}"), token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));

            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notifyWeekly\":1}"), token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        } finally {
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"notifySms\":true,\"notifyWeekly\":true,\"notifyAlarm\":true}"), token));
        }
    }

    @Test
    void mePatchAcceptsRegulatoryFieldsAndDropsOthers() throws Exception {
        String token = login("admin", "admin");
        JsonNode before = json(mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                .andExpect(status().isOk()).andReturn()).path("data");
        try {
            // 写四个监管字段 → 200 并回显到正确列
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"unit\":\"璧山区农业农村委\",\"jurisdiction\":\"璧山区\","
                                    + "\"address\":\"重庆市璧山区双星大道\",\"remark\":\"负责全区农产品质量安全监管\"}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.unit").value("璧山区农业农村委"))
                    .andExpect(jsonPath("$.data.jurisdiction").value("璧山区"))
                    .andExpect(jsonPath("$.data.address").value("重庆市璧山区双星大道"))
                    .andExpect(jsonPath("$.data.remark").value("负责全区农产品质量安全监管"));

            // 重新读取：落库
            mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.unit").value("璧山区农业农村委"))
                    .andExpect(jsonPath("$.data.address").value("重庆市璧山区双星大道"));

            // 四字段写入不影响 department / office / bio
            JsonNode after = json(mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                    .andExpect(status().isOk()).andReturn()).path("data");
            assertThat(after.path("department").isNull()).isEqualTo(before.path("department").isNull());
            if (!before.path("department").isNull()) {
                assertThat(after.path("department").asText()).isEqualTo(before.path("department").asText());
            }
            assertThat(after.path("office").isNull()).isEqualTo(before.path("office").isNull());
            if (!before.path("office").isNull()) {
                assertThat(after.path("office").asText()).isEqualTo(before.path("office").asText());
            }
            assertThat(after.path("bio").isNull()).isEqualTo(before.path("bio").isNull());
            if (!before.path("bio").isNull()) {
                assertThat(after.path("bio").asText()).isEqualTo(before.path("bio").asText());
            }

            // 超长 → 400
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"unit\":\"" + "x".repeat(129) + "\"}"), token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));

            // 非字符串 → 400
            for (String bad : new String[]{
                    "{\"jurisdiction\":123}",
                    "{\"address\":true}",
                    "{\"remark\":{}}",
                    "{\"unit\":[1,2]}"}) {
                mockMvc.perform(withToken(patch("/api/v1/system/me")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bad), token))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(400));
            }

            // 空串 → NULL
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"address\":\"   \"}"), token))
                    .andExpect(status().isOk());
            JsonNode nulled = json(mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                    .andExpect(status().isOk()).andReturn()).path("data");
            assertThat(nulled.path("address").isNull()).isTrue();

            // 提权字段仍被丢弃
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleId\":2,\"status\":\"停用\",\"plotScope\":\"P-01\"}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.roleId").value(1))
                    .andExpect(jsonPath("$.data.status").value("启用"));
        } finally {
            // 种子账号四个监管字段原值为 NULL，复原
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"unit\":null,\"jurisdiction\":null,\"address\":null,\"remark\":null}"), token));
        }
    }

    @Test
    void mePatchAcceptsSessionTimeoutAndLoginUsesIt() throws Exception {
        String token = login("admin", "admin");
        try {
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"sessionTimeout\":15}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionTimeout").value(15));

            mockMvc.perform(withToken(get("/api/v1/system/me"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionTimeout").value(15));

            // 重新登录：令牌 exp（毫秒）= 登录时刻 + 15 分钟
            long before = System.currentTimeMillis();
            String fresh = login("admin", "admin");
            long after = System.currentTimeMillis();
            assertThat(expOf(fresh)).isBetween(before + 15 * 60_000L, after + 15 * 60_000L);

            // 越界 / 非整数 / 字符串 / null 一律 400（<= 0 会被签发链路静默回落到 12 小时）
            for (String bad : new String[]{
                    "{\"sessionTimeout\":0}",
                    "{\"sessionTimeout\":-5}",
                    "{\"sessionTimeout\":43201}",
                    "{\"sessionTimeout\":12.5}",
                    "{\"sessionTimeout\":\"15\"}",
                    "{\"sessionTimeout\":null}"}) {
                mockMvc.perform(withToken(patch("/api/v1/system/me")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bad), token))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(400));
            }

            // 提权字段仍被丢弃
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleId\":2,\"status\":\"停用\"}"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.roleId").value(1))
                    .andExpect(jsonPath("$.data.status").value("启用"));
        } finally {
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"sessionTimeout\":720}"), token));
        }
    }

    /** 解出 JWT payload 的 exp（毫秒；签发契约是毫秒，不能按秒断言） */
    private long expOf(String token) throws Exception {
        String payload = new String(
                Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        return objectMapper.readTree(payload).path("exp").asLong();
    }

    @Test
    void userWriteRejectsInvalidSessionTimeoutAndLoginFallsBack() throws Exception {
        String ops = login("ops", "ops");
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE account = 'wangq'", Long.class);
        int version = json(mockMvc.perform(withToken(get("/api/v1/system/users/" + userId), ops))
                .andExpect(status().isOk()).andReturn()).path("data").path("version").asInt();
        try {
            // 写入侧：0 / 负数 / 超上限 / 小数 一律 400（12.5 由严格反序列化拦下）
            for (String bad : new String[]{
                    "{\"sessionTimeout\":0,\"version\":" + version + "}",
                    "{\"sessionTimeout\":-5,\"version\":" + version + "}",
                    "{\"sessionTimeout\":43201,\"version\":" + version + "}",
                    "{\"sessionTimeout\":12.5,\"version\":" + version + "}"}) {
                mockMvc.perform(withToken(patch("/api/v1/system/users/" + userId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bad), ops))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(400));
            }

            // 合法值可写
            mockMvc.perform(withToken(patch("/api/v1/system/users/" + userId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"sessionTimeout\":30,\"version\":" + version + "}"), ops))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionTimeout").value(30));

            int nextVersion = json(mockMvc.perform(withToken(get("/api/v1/system/users/" + userId), ops))
                    .andExpect(status().isOk()).andReturn()).path("data").path("version").asInt();

            // 不传 sessionTimeout：保持原值，不被判为非法
            mockMvc.perform(withToken(patch("/api/v1/system/users/" + userId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"version\":" + nextVersion + "}"), ops))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionTimeout").value(30));

            // 签发兜底：库内非法值时登录仍成功，exp 回落到 12 小时（毫秒）
            jdbc.update("UPDATE users SET sessionTimeout = 0 WHERE id = ?", userId);
            long before = System.currentTimeMillis();
            String token = login("app", "wangq");
            long after = System.currentTimeMillis();
            long twelveHours = 12 * 60 * 60 * 1000L;
            assertThat(expOf(token)).isBetween(before + twelveHours, after + twelveHours);
        } finally {
            jdbc.update("UPDATE users SET sessionTimeout = 720 WHERE id = ?", userId);
        }
    }

    @Test
    void checkConstraintViolationReturns400WithoutSqlDetails() throws Exception {
        String token = login("admin", "admin");
        long plotId = createPlot(token, "B13约束地块").path("id").asLong();

        MvcResult workOrderResult = mockMvc.perform(withToken(post("/api/v1/farm/work-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"B13约束工单\",\"plotId\":" + plotId
                                + ",\"crop\":\"番茄\",\"type\":\"施肥\",\"assigneeId\":1,"
                                + "\"phone\":\"13800000000\",\"status\":\"待接单\",\"priority\":\"中\"}"), token))
                .andExpect(status().isOk())
                .andReturn();
        long workOrderId = json(workOrderResult).path("data").path("id").asLong();

        MvcResult result = mockMvc.perform(withToken(post("/api/v1/farm/work-order-executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workOrderId\":" + workOrderId + ",\"type\":\"工时\"}"), token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body)
                .doesNotContain("ck_wex_type")
                .doesNotContain("workOrderExecutions")
                .doesNotContain("Check constraint")
                .doesNotContain("INSERT");
    }

    @Test
    void foreignKeyViolationReturns400() throws Exception {
        String token = login("admin", "admin");

        mockMvc.perform(withToken(post("/api/v1/farm/work-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"B13外键工单\",\"plotId\":999999999,\"crop\":\"番茄\","
                                + "\"type\":\"施肥\",\"assigneeId\":1,\"phone\":\"13800000000\","
                                + "\"status\":\"待接单\",\"priority\":\"中\"}"), token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("存在关联数据，无法执行该操作"));
    }

    private String loginWithIp(String portal, String account, String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "portal", portal, "account", account, "password", SEED_PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("token").asText();
    }

    private JsonNode createPlot(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/farm/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(plotBody(name)), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        return json(result).path("data");
    }

    private JsonNode createBatch(String token, long plotId) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/trace/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plotId\":" + plotId + ",\"crop\":\"番茄\",\"variety\":\"粉果\","
                                + "\"grade\":\"一级\",\"weight\":100,\"weightUnit\":\"kg\","
                                + "\"warehouseStatus\":\"待入库\",\"status\":\"待赋码\"}"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        return json(result).path("data");
    }

    private int timelineCount(long batchId, String title) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM traceTimeline WHERE batchId = ? AND title = ?",
                Integer.class, batchId, title);
        return count == null ? 0 : count;
    }

    private String timelineDesc(long batchId, String title) {
        return jdbc.queryForObject(
                "SELECT `desc` FROM traceTimeline WHERE batchId = ? AND title = ? LIMIT 1",
                String.class, batchId, title);
    }

    private int messageCountAfter(long baseline) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM messages WHERE id > ?", Integer.class, baseline);
        return count == null ? 0 : count;
    }

    private Map<String, Object> firstMessageAfter(long baseline) {
        return jdbc.queryForMap(
                "SELECT `read`, from_account, level, title, body FROM messages "
                        + "WHERE id > ? ORDER BY id ASC LIMIT 1", baseline);
    }

    @Test
    void unmatchedPathReturns404WhileApiPathsKeepAuthSemantics() throws Exception {
        // 未匹配的非 /api/v1 路径：资源映射兜底 404
        mockMvc.perform(get("/no-such-page"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));

        // /api/v1 未匹配路径先经鉴权拦截：无令牌 401
        mockMvc.perform(get("/api/v1/no-such-endpoint"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 有令牌但路径未登记 → 403（不泄露路径是否存在）
        String token = login("admin", "admin");
        mockMvc.perform(withToken(get("/api/v1/no-such-endpoint"), token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    private String lastMessageBodyAfter(long baseline) {
        return jdbc.queryForObject(
                "SELECT body FROM messages WHERE id > ? ORDER BY id DESC LIMIT 1",
                String.class, baseline);
    }

    private static String plotBody(String name) {
        return "{\"name\":\"" + name + "\",\"crop\":\"番茄\",\"variety\":\"粉果\",\"area\":1.5,"
                + "\"greenhouse\":\"1号温室\",\"stage\":\"苗期\",\"soil\":\"壤土\","
                + "\"manager\":\"李明\",\"status\":\"正常\",\"color\":\"#22c55e\"}";
    }

    @Test
    void logoutRevokesTokenAndWritesLoginAudit() throws Exception {
        String admin = login("admin", "admin");
        Long adminId = jdbc.queryForObject(
                "SELECT `id` FROM `users` WHERE `portal` = 'admin' AND `account` = 'admin'", Long.class);
        long before = jdbc.queryForObject("SELECT COALESCE(MAX(`id`), 0) FROM `auditLogs`", Long.class);
        try {
            // 登出：吊销当前 jti，返回裸 {ok:true}
            mockMvc.perform(withToken(post("/api/v1/auth/logout"), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ok").value(true));

            // 旧令牌立即失效
            mockMvc.perform(withToken(get("/api/v1/system/me"), admin))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));

            // 写一条 login 审计，形状与登录行一致
            String ops = login("ops", "ops");
            List<JsonNode> rows = new ArrayList<>();
            auditPage(ops, "login").path("data").path("records").forEach(rows::add);
            assertThat(rows).anySatisfy(row -> {
                assertThat(row.path("action").asText()).isEqualTo("退出登录");
                assertThat(row.path("result").asText()).isEqualTo("成功");
                assertThat(row.path("accountId").asLong()).isEqualTo(adminId);
                assertThat(row.path("module").asText()).isEqualTo("管理员端");
            });

            // 拦截器跳过 /api/v1/auth/：登出不产生 operation 行
            Integer operationRows = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM `auditLogs` WHERE `logType` = 'operation' "
                            + "AND `action` = 'POST /api/v1/auth/logout'", Integer.class);
            assertThat(operationRows).isZero();
        } finally {
            jdbc.update("DELETE FROM `auditLogs` WHERE `id` > ?", before);
        }
    }

    @Test
    void operationAuditCapturesAccountIdAndAccount() throws Exception {
        String admin = login("admin", "admin");
        Long adminId = jdbc.queryForObject(
                "SELECT `id` FROM `users` WHERE `portal` = 'admin' AND `account` = 'admin'", Long.class);
        long before = jdbc.queryForObject("SELECT COALESCE(MAX(`id`), 0) FROM `auditLogs`", Long.class);
        try {
            // 一次写操作：审计行应带 accountId
            mockMvc.perform(withToken(patch("/api/v1/system/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"department\":\"信息中心\"}"), admin))
                    .andExpect(status().isOk());

            Long auditedId = jdbc.queryForObject(
                    "SELECT `id` FROM `auditLogs` WHERE `action` = 'PATCH /api/v1/system/me' "
                            + "AND `id` > ? ORDER BY `id` DESC LIMIT 1", Long.class, before);
            assertThat(auditedId).isNotNull();
            Long accountId = jdbc.queryForObject(
                    "SELECT `accountId` FROM `auditLogs` WHERE `id` = ?", Long.class, auditedId);
            assertThat(accountId).isEqualTo(adminId);

            // 读取侧回填 account（ADMIN 无 LOGS 权限，用 ops 查询）
            String ops = login("ops", "ops");
            List<JsonNode> rows = new ArrayList<>();
            auditPage(ops, "operation").path("data").path("records").forEach(rows::add);
            assertThat(rows).anySatisfy(row -> {
                assertThat(row.path("id").asLong()).isEqualTo(auditedId);
                assertThat(row.path("account").asText()).isEqualTo("admin");
                assertThat(row.path("name").asText()).isEqualTo("李明");
            });
        } finally {
            jdbc.update("DELETE FROM `auditLogs` WHERE `id` > ?", before);
        }
    }
}
