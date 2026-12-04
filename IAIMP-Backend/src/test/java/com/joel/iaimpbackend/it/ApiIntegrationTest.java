package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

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

    private static String plotBody(String name) {
        return "{\"name\":\"" + name + "\",\"crop\":\"番茄\",\"variety\":\"粉果\",\"area\":1.5,"
                + "\"greenhouse\":\"1号温室\",\"stage\":\"苗期\",\"soil\":\"壤土\","
                + "\"manager\":\"李明\",\"status\":\"正常\",\"color\":\"#22c55e\"}";
    }
}
