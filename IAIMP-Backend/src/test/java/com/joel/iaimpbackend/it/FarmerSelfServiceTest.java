package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 农户自助端点：地块申报（B1）与设备启停留痕（B2）。
 *
 * <p>覆盖：服务端强制 ownerId / 待审核 / 提交时间、跨用户修改 403、
 * 设备所属地块不在本人 plotScope 内 403、非法 action 400。
 */
class FarmerSelfServiceTest extends AbstractIntegrationTest {

    @Test
    void farmerPlotSubmitForcesServerFieldsAndBlocksCrossUserEdit() throws Exception {
        String wangq = login("app", "wangq");
        String cheng = login("app", "cheng");

        MvcResult created = mockMvc.perform(withToken(post("/api/v1/farmer/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":999999,\"ownerId\":4,\"plotId\":1,\"auditStatus\":\"已通过\","
                                + "\"rejectReason\":\"伪造驳回\",\"name\":\"王强集成测试地块\",\"crop\":\"番茄\","
                                + "\"variety\":\"粉果\",\"area\":1.2,\"greenhouse\":\"1号温室\","
                                + "\"plantedAt\":\"2026-12-01\",\"expectedHarvest\":\"2027-03-01\","
                                + "\"polygon\":[]}"), wangq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerId").value(2))
                .andExpect(jsonPath("$.data.auditStatus").value("待审核"))
                .andExpect(jsonPath("$.data.plotId").value(nullValue()))
                .andExpect(jsonPath("$.data.rejectReason").value(nullValue()))
                .andReturn();
        JsonNode data = json(created).path("data");
        assertThat(data.path("id").asLong()).isNotEqualTo(999999L);
        assertThat(data.path("submittedAt").asText()).isNotBlank();

        long id = data.path("id").asLong();

        // 本人列表可见，他人列表不可见
        MvcResult mine = mockMvc.perform(withToken(get("/api/v1/farmer/plots")
                        .param("page", "1").param("size", "50"), wangq))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(recordsContain(mine, id)).isTrue();

        MvcResult others = mockMvc.perform(withToken(get("/api/v1/farmer/plots")
                        .param("page", "1").param("size", "50"), cheng))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(recordsContain(others, id)).isFalse();

        // 他人修改 403
        mockMvc.perform(withToken(patch("/api/v1/farmer/plots/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"越权改名\"}"), cheng))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 本人重提：强制回待审核并清空驳回原因
        mockMvc.perform(withToken(patch("/api/v1/farmer/plots/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"王强集成测试地块-重提\",\"auditStatus\":\"已通过\","
                                + "\"rejectReason\":\"伪造驳回\",\"ownerId\":4}"), wangq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("王强集成测试地块-重提"))
                .andExpect(jsonPath("$.data.auditStatus").value("待审核"))
                .andExpect(jsonPath("$.data.rejectReason").value(nullValue()))
                .andExpect(jsonPath("$.data.ownerId").value(2));
    }

    @Test
    void farmerDeviceControlEnforcesPlotScope() throws Exception {
        String cheng = login("app", "cheng");
        String wangq = login("app", "wangq");

        // 测试库无演示数据：造一个地块（编码与发号器格式不同，避免撞号）+ 一台灌溉设备
        jdbc.update("INSERT INTO `plots` (`code`,`name`,`crop`,`variety`,`area`,`greenhouse`,`stage`,"
                        + "`soil`,`manager`,`status`,`color`) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                "IT-SCOPE-03", "集成测试隔离地块", "番茄", "粉果", 1.0,
                "1号温室", "苗期", "壤土", "陈刚", "正常", "#22c55e");
        Long plotId = jdbc.queryForObject("SELECT `id` FROM `plots` WHERE `code` = ?", Long.class, "IT-SCOPE-03");
        jdbc.update("INSERT INTO `devices` (`no`,`name`,`type`,`plotId`,`status`,`protocol`,`power`) "
                        + "VALUES (?,?,?,?,?,?,?)",
                "IT-DEV-99", "集成测试灌溉阀", "灌溉", plotId, "在线", "MQTT", 3.5);
        Long deviceId = jdbc.queryForObject("SELECT `id` FROM `devices` WHERE `no` = ?", Long.class, "IT-DEV-99");

        String originalScope = plotScopeOf("cheng");
        setPlotScope("cheng", "IT-SCOPE-03");
        try {
            // 本人范围内：200 且 operator / result 由服务端决定
            mockMvc.perform(withToken(post("/api/v1/farmer/device-controls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":" + deviceId + ",\"action\":\"启动\",\"operator\":\"伪造人\"}"), cheng))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.action").value("启动"))
                    .andExpect(jsonPath("$.data.result").value("成功"))
                    .andExpect(jsonPath("$.data.operator").value("陈刚"));
            Integer logs = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM `deviceControlLogs` WHERE `deviceId` = ?", Integer.class, deviceId);
            assertThat(logs).isEqualTo(1);

            // 不在本人 plotScope：403
            mockMvc.perform(withToken(post("/api/v1/farmer/device-controls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":" + deviceId + ",\"action\":\"启动\"}"), wangq))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));

            // 非法 action：400
            mockMvc.perform(withToken(post("/api/v1/farmer/device-controls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":" + deviceId + ",\"action\":\"暂停\"}"), cheng))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));

            // 未登录：401
            mockMvc.perform(post("/api/v1/farmer/device-controls")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":" + deviceId + ",\"action\":\"启动\"}"))
                    .andExpect(status().isUnauthorized());
        } finally {
            setPlotScope("cheng", originalScope);
            // 清理自建数据：日志 → 设备 → 地块（deviceControlLogs.deviceId 外键 RESTRICT）
            jdbc.update("DELETE FROM `deviceControlLogs` WHERE `deviceId` = ?", deviceId);
            jdbc.update("DELETE FROM `devices` WHERE `no` = ?", "IT-DEV-99");
            jdbc.update("DELETE FROM `plots` WHERE `code` = ?", "IT-SCOPE-03");
        }
    }

    private boolean recordsContain(MvcResult result, long id) throws Exception {
        for (JsonNode row : json(result).path("data").path("records")) {
            if (row.path("id").asLong() == id) return true;
        }
        return false;
    }
}
