package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 农户端数据隔离：列表 / 详情 / 写操作都必须落在本人 plotScope 内。
 *
 * <p>测试库无演示数据，这里用 SQL 造两个地块及附属设备/工单/读数/告警，
 * 再临时改 wangq / cheng 的 plotScope 后验证；finally 还原并清理。
 */
class DataScopeListTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void farmerSeesOnlyOwnPlotScopeAcrossListsAndWrites() throws Exception {
        String wangq = login("app", "wangq");
        String cheng = login("app", "cheng");
        String admin = login("admin", "admin");

        String wangqScope = jdbc.queryForObject(
                "SELECT `plotScope` FROM `users` WHERE `account` = ?", String.class, "wangq");
        String chengScope = jdbc.queryForObject(
                "SELECT `plotScope` FROM `users` WHERE `account` = ?", String.class, "cheng");

        cleanFixtures();
        long plotA;
        long plotB;
        long devA;
        long devB;
        long woA;
        long woB;
        try {
            plotA = insertPlot("IT-SCOPE-A", "隔离地块A");
            plotB = insertPlot("IT-SCOPE-B", "隔离地块B");
            devA = insertDevice("IT-DEV-A", "隔离设备A", plotA);
            devB = insertDevice("IT-DEV-B", "隔离设备B", plotB);
            woA = insertWorkOrder("IT-WO-A", "隔离工单A", plotA);
            woB = insertWorkOrder("IT-WO-B", "隔离工单B", plotB);
            insertEnvReading(devA, plotA);
            insertEnvReading(devB, plotB);
            insertAlarm("IT-ALM-A", devA, plotA);
            insertAlarm("IT-ALM-B", devB, plotB);
            long execA = insertExecution(woA);
            insertExecution(woB);

            jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", "IT-SCOPE-A", "wangq");
            jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", "IT-SCOPE-B", "cheng");

            // 列表：wangq 仅 A，cheng 仅 B，admin 全部
            assertThat(ids(records("/api/v1/farm/plots", wangq))).containsExactly(plotA);
            assertThat(ids(records("/api/v1/farm/plots", cheng))).containsExactly(plotB);
            assertThat(ids(records("/api/v1/farm/plots", admin))).contains(plotA, plotB);

            assertThat(ids(records("/api/v1/iot/devices", wangq))).containsExactly(devA);
            assertThat(ids(records("/api/v1/iot/devices", cheng))).containsExactly(devB);
            assertThat(ids(records("/api/v1/iot/devices", admin))).contains(devA, devB);

            assertThat(ids(records("/api/v1/farm/work-orders", wangq))).containsExactly(woA);
            assertThat(ids(records("/api/v1/farm/work-orders", cheng))).containsExactly(woB);

            assertThat(ids(records("/api/v1/farm/work-order-executions", wangq))).containsExactly(execA);
            assertThat(ids(records("/api/v1/farm/work-order-executions", cheng))).hasSize(1);

            assertThat(ids(records("/api/v1/iot/env-readings", wangq))).hasSize(1);
            assertThat(ids(records("/api/v1/alarm/alarms", wangq))).hasSize(1);
            assertThat(ids(records("/api/v1/alarm/alarms", cheng))).hasSize(1);

            // 跨范围详情 403
            mockMvc.perform(withToken(get("/api/v1/farm/plots/" + plotB), wangq))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
            mockMvc.perform(withToken(get("/api/v1/iot/devices/" + devB), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(get("/api/v1/farm/work-orders/" + woB), wangq))
                    .andExpect(status().isForbidden());

            // 跨范围写 403
            mockMvc.perform(withToken(patch("/api/v1/farm/work-orders/" + woB)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"进行中\"}"), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(post("/api/v1/farm/work-order-executions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"workOrderId\":" + woB + ",\"type\":\"打卡\"}"), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(post("/api/v1/farmer/trace-submissions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"plotId\":" + plotB + ",\"crop\":\"番茄\",\"weight\":1}"), wangq))
                    .andExpect(status().isForbidden());

            // app 写权限收窄：设备写、工单增删 403
            mockMvc.perform(withToken(post("/api/v1/iot/devices")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(post("/api/v1/farm/work-orders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"), wangq))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(delete("/api/v1/farm/work-orders/" + woA), wangq))
                    .andExpect(status().isForbidden());

            // 空范围 → 空分页，不退化为全量
            jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", "无", "wangq");
            MvcResult empty = mockMvc.perform(withToken(get("/api/v1/farm/plots")
                            .param("page", "1").param("size", "10"), wangq))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(json(empty).path("data").path("total").asLong()).isZero();
            assertThat(json(empty).path("data").path("records").size()).isZero();
        } finally {
            jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", wangqScope, "wangq");
            jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", chengScope, "cheng");
            cleanFixtures();
        }
    }

    private long insertPlot(String code, String name) {
        jdbc.update("INSERT INTO `plots` (`code`,`name`,`crop`,`variety`,`area`,`greenhouse`,`stage`,"
                        + "`soil`,`manager`,`status`,`color`) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                code, name, "番茄", "粉果", 1.0, "1号温室", "苗期", "壤土", "王强", "正常", "#22c55e");
        return jdbc.queryForObject("SELECT `id` FROM `plots` WHERE `code` = ?", Long.class, code);
    }

    private long insertDevice(String no, String name, long plotId) {
        jdbc.update("INSERT INTO `devices` (`no`,`name`,`type`,`plotId`,`status`,`protocol`,`power`) "
                        + "VALUES (?,?,?,?,?,?,?)",
                no, name, "灌溉", plotId, "在线", "MQTT", 1.5);
        return jdbc.queryForObject("SELECT `id` FROM `devices` WHERE `no` = ?", Long.class, no);
    }

    private long insertWorkOrder(String woNo, String title, long plotId) {
        jdbc.update("INSERT INTO `workOrders` (`woNo`,`title`,`plotId`,`crop`,`type`,`assigneeId`,"
                        + "`phone`,`status`,`priority`,`progress`,`requirement`) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                woNo, title, plotId, "番茄", "施肥", 2, "13900000000", "待接单", "中", 0, "集成测试");
        return jdbc.queryForObject("SELECT `id` FROM `workOrders` WHERE `woNo` = ?", Long.class, woNo);
    }

    private void insertEnvReading(long deviceId, long plotId) {
        jdbc.update("INSERT INTO `envReadings` (`deviceId`,`plotId`,`collectedAt`,`temperature`) "
                + "VALUES (?,?,NOW(),20.5)", deviceId, plotId);
    }

    private void insertAlarm(String no, long deviceId, long plotId) {
        jdbc.update("INSERT INTO `alarms` (`no`,`level`,`title`,`source`,`deviceId`,`plotId`,`status`) "
                        + "VALUES (?,?,?,?,?,?,?)",
                no, "一般", "隔离告警" + no, "集成测试", deviceId, plotId, "待确认");
    }

    private long insertExecution(long workOrderId) {
        jdbc.update("INSERT INTO `workOrderExecutions` (`workOrderId`,`type`,`checkinTime`) "
                + "VALUES (?,?,NOW())", workOrderId, "打卡");
        return jdbc.queryForObject("SELECT MAX(`id`) FROM `workOrderExecutions` WHERE `workOrderId` = ?",
                Long.class, workOrderId);
    }

    private void cleanFixtures() {
        jdbc.update("DELETE FROM `workOrderExecutions` WHERE `workOrderId` IN "
                + "(SELECT `id` FROM `workOrders` WHERE `woNo` LIKE 'IT-WO-%')");
        jdbc.update("DELETE FROM `alarms` WHERE `no` LIKE 'IT-ALM-%'");
        jdbc.update("DELETE FROM `envReadings` WHERE `plotId` IN "
                + "(SELECT `id` FROM `plots` WHERE `code` LIKE 'IT-SCOPE-%')");
        jdbc.update("DELETE FROM `workOrders` WHERE `woNo` LIKE 'IT-WO-%'");
        jdbc.update("DELETE FROM `devices` WHERE `no` LIKE 'IT-DEV-%'");
        jdbc.update("DELETE FROM `plots` WHERE `code` LIKE 'IT-SCOPE-%'");
    }

    private JsonNode records(String path, String token) throws Exception {
        MvcResult result = mockMvc.perform(withToken(get(path).param("page", "1").param("size", "50"), token))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("data").path("records");
    }

    private Set<Long> ids(JsonNode rows) {
        Set<Long> ids = new HashSet<>();
        for (JsonNode row : rows) {
            ids.add(row.path("id").asLong());
        }
        return ids;
    }
}
