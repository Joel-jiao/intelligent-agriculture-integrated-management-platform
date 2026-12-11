package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.joel.iaimpbackend.entity.DeviceCommand;
import com.joel.iaimpbackend.support.DeviceCommandDispatcher;
import com.joel.iaimpbackend.support.DeviceCommandService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 设备命令：下发成功/失败、回执幂等、超时兜底、日志只在终态写一次，以及农户范围与设备类型校验。
 *
 * <p>MQTT 关（测试基座固定关闭），用 mock 的 {@link DeviceCommandDispatcher} 模拟 broker 可用性；
 * 回执与超时直接调 service，保证 CI 不依赖真实 broker。
 */
class DeviceCommandIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private DeviceCommandService service;

    @MockBean
    private DeviceCommandDispatcher dispatcher;

    private String originalWangqScope;

    @BeforeEach
    void pinFarmerPlotScope() {
        // 用例显式设定 wangq 的 plotScope 为夹具 P-01，不再依赖种子值
        originalWangqScope = plotScopeOf("wangq");
        setPlotScope("wangq", "P-01");
    }

    @AfterEach
    void restoreFarmerPlotScope() {
        setPlotScope("wangq", originalWangqScope);
    }

    @Test
    void commandLifecycleDispatchesAcksAndTimesOut() throws Exception {
        String admin = login("admin", "admin");
        List<Long> plotIds = new ArrayList<>();
        List<Long> deviceIds = new ArrayList<>();
        try {
            long plotId = insertPlot("P-90", "命令测试地块", "正常");
            plotIds.add(plotId);
            long deviceId = insertDevice("DEV-CMD-01", "命令测试灌溉泵", "灌溉", plotId, "在线");
            deviceIds.add(deviceId);
            long sensorId = insertDevice("DEV-CMD-02", "命令测试传感器", "传感器", plotId, "在线");
            deviceIds.add(sensorId);

            when(dispatcher.dispatch(any())).thenReturn(true);
            long logBase = maxId("deviceControlLogs");

            // 1) 下发成功 → 已下发
            JsonNode created = createCommand(admin, "/api/v1/control/device-commands", deviceId, "启动", 200);
            long commandId = created.path("id").asLong();
            assertThat(created.path("no").asText()).startsWith("CMD-");
            assertThat(created.path("status").asText()).isEqualTo("已下发");
            assertThat(created.path("plotId").asLong()).isEqualTo(plotId);
            assertThat(created.path("operator").asText()).isEqualTo("李明");
            assertThat(created.path("dispatchedAt").isNull()).isFalse();

            mockMvc.perform(withToken(get("/api/v1/control/device-commands?deviceId=" + deviceId), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1));

            // 2) 回执成功 → 成功 + 一条日志；重复回执忽略
            assertThat(service.ack(commandId, "成功", "设备已启动")).isPresent();
            DeviceCommand done = service.get(commandId);
            assertThat(done.getStatus()).isEqualTo("成功");
            assertThat(done.getFinishedAt()).isNotNull();
            assertThat(logCountSince(logBase)).isEqualTo(1);

            assertThat(service.ack(commandId, "失败", "重复回执")).isEmpty();
            assertThat(logCountSince(logBase)).isEqualTo(1);

            // 3) 下发失败（broker 不可用）→ 失败 + 原因，仍 200 + 一条失败日志
            when(dispatcher.dispatch(any())).thenReturn(false);
            JsonNode failed = createCommand(admin, "/api/v1/control/device-commands", deviceId, "停止", 200);
            assertThat(failed.path("status").asText()).isEqualTo("失败");
            assertThat(failed.path("resultMessage").asText()).contains("MQTT");
            assertThat(logCountSince(logBase)).isEqualTo(2);

            // 4) 超时兜底：已下发超过窗口未回执 → 超时 + 失败日志，且只流转一次
            when(dispatcher.dispatch(any())).thenReturn(true);
            JsonNode pending = createCommand(admin, "/api/v1/control/device-commands", deviceId, "启动", 200);
            jdbc.update("UPDATE deviceCommands SET dispatchedAt = DATE_SUB(NOW(), INTERVAL 5 MINUTE) WHERE id = ?",
                    pending.path("id").asLong());
            assertThat(service.timeoutOnce()).isEqualTo(1);
            DeviceCommand timeout = service.get(pending.path("id").asLong());
            assertThat(timeout.getStatus()).isEqualTo("超时");
            assertThat(logCountSince(logBase)).isEqualTo(3);
            assertThat(service.timeoutOnce()).isZero();
            assertThat(logCountSince(logBase)).isEqualTo(3);

            // 5) 非可控设备（传感器）→ 400
            createCommand(admin, "/api/v1/control/device-commands", sensorId, "启动", 400);
        } finally {
            deleteByIds("deviceCommands", "deviceId", deviceIds);
            deleteByIds("devices", "id", deviceIds);
            deleteByIds("plots", "id", plotIds);
        }
    }

    @Test
    void farmerScopeAndDeviceValidation() throws Exception {
        String admin = login("admin", "admin");
        String farmer = login("app", "wangq");
        List<Long> plotIds = new ArrayList<>();
        List<Long> deviceIds = new ArrayList<>();
        try {
            // wangq 的 plotScope 已由 @BeforeEach 设定为夹具 P-01：复用夹具地块（只读，不加入待删列表）
            long ownPlot = plotIdByCode("P-01");
            long ownDevice = insertDevice("DEV-FARM-01", "农户灌溉泵", "灌溉", ownPlot, "在线");
            deviceIds.add(ownDevice);

            when(dispatcher.dispatch(any())).thenReturn(true);
            JsonNode own = createCommand(farmer, "/api/v1/farmer/device-commands", ownDevice, "启动", 200);
            assertThat(own.path("status").asText()).isEqualTo("已下发");
            assertThat(own.path("operator").asText()).isEqualTo("王强");

            mockMvc.perform(withToken(get("/api/v1/farmer/device-commands"), farmer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1));

            // 范围外设备：admin 可下发，但 wangq 创建 → 403，列表与详情也不可见
            long otherPlot = plotIdByCode("P-02");
            long otherDevice = insertDevice("DEV-FARM-02", "范围外灌溉泵", "灌溉", otherPlot, "在线");
            deviceIds.add(otherDevice);
            JsonNode other = createCommand(admin, "/api/v1/control/device-commands", otherDevice, "停止", 200);

            createCommand(farmer, "/api/v1/farmer/device-commands", otherDevice, "停止", 403);
            mockMvc.perform(withToken(get("/api/v1/farmer/device-commands?deviceId=" + otherDevice), farmer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
            mockMvc.perform(withToken(get("/api/v1/farmer/device-commands/" + other.path("id").asLong()), farmer))
                    .andExpect(status().isForbidden());

            // 动作非法 → 400
            createCommand(admin, "/api/v1/control/device-commands", ownDevice, "重启", 400);
        } finally {
            deleteByIds("deviceCommands", "deviceId", deviceIds);
            deleteByIds("devices", "id", deviceIds);
            deleteByIds("plots", "id", plotIds);
        }
    }

    /** 读取测试库共享夹具地块（见 {@link IntegrationTestDatabase}），只读复用，不得删除。 */
    private long plotIdByCode(String code) {
        return jdbc.queryForObject("SELECT id FROM plots WHERE code = ?", Long.class, code);
    }

    private long insertPlot(String code, String name, String status) {
        jdbc.update("INSERT INTO plots (code, name, crop, variety, area, greenhouse, stage, soil, manager, status, color) "
                        + "VALUES (?, ?, '番茄', '粉果', 1.50, '1号温室', '苗期', '壤土', '李明', ?, '#22c55e')",
                code, name, status);
        return jdbc.queryForObject("SELECT id FROM plots WHERE code = ?", Long.class, code);
    }

    private long insertDevice(String no, String name, String type, long plotId, String status) {
        jdbc.update("INSERT INTO devices (no, name, type, plotId, status, protocol, power, collectInterval) "
                        + "VALUES (?, ?, ?, ?, ?, 'MQTT', 1.00, 60)",
                no, name, type, plotId, status);
        return jdbc.queryForObject("SELECT id FROM devices WHERE no = ?", Long.class, no);
    }

    private JsonNode createCommand(String token, String path, long deviceId, String action, int expectedStatus)
            throws Exception {
        MvcResult result = mockMvc.perform(withToken(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceId\":" + deviceId + ",\"action\":\"" + action + "\"}"), token))
                .andExpect(status().is(expectedStatus))
                .andReturn();
        // MockMvc 的 getContentAsString() 默认按 ISO-8859-1 解码，中文断言需直接按字节解析
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return expectedStatus == 200 ? body.path("data") : body;
    }

    private long maxId(String table) {
        Long max = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM " + table, Long.class);
        return max == null ? 0 : max;
    }

    private int logCountSince(long baseline) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM deviceControlLogs WHERE id > ?", Integer.class, baseline);
        return count == null ? 0 : count;
    }

    private void deleteByIds(String table, String column, List<Long> ids) {
        for (Long id : ids) {
            jdbc.update("DELETE FROM " + table + " WHERE " + column + " = ?", id);
        }
    }
}
