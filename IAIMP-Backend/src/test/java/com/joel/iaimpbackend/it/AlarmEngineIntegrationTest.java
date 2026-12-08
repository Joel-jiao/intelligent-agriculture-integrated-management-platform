package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.joel.iaimpbackend.support.AlarmEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 告警引擎：阈值命中生成告警 + 站内消息、冷却期去重、停用/陈旧读数不触发，以及规则接口的鉴权与校验。
 */
class AlarmEngineIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AlarmEngine engine;

    @Test
    void alarmEngineCreatesAlarmOncePerCooldownAndWritesMessage() throws Exception {
        String admin = login("admin", "admin");
        long alarmBase = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM alarms", Long.class);
        long messageBase = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM messages", Long.class);
        long plotId = 0;
        long ruleId = 0;
        try {
            plotId = createPlot(admin);
            jdbc.update("INSERT INTO devices (no, name, type, plotId, status, protocol, power, collectInterval) "
                            + "VALUES ('DEV-ENG-01', '引擎测试传感器', '传感器', ?, '在线', 'MQTT', 1.00, 60)",
                    plotId);
            long deviceId = jdbc.queryForObject(
                    "SELECT id FROM devices WHERE no = 'DEV-ENG-01'", Long.class);

            // 规则：温度 > 30 触发，冷却 60 分钟
            MvcResult created = mockMvc.perform(withToken(post("/api/v1/alarm/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"引擎测试高温\",\"title\":\"引擎测试高温\",\"plotId\":" + plotId
                                    + ",\"metric\":\"temperature\",\"operator\":\">\",\"thresholdNum\":30,"
                                    + "\"level\":\"重要\",\"cooldownMinutes\":60}"), admin))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode rule = json(created).path("data");
            ruleId = rule.path("id").asLong();
            assertThat(rule.path("no").asText()).startsWith("AR-");

            // 新鲜读数：35.5 > 30
            jdbc.update("INSERT INTO envReadings (deviceId, plotId, collectedAt, temperature) "
                    + "VALUES (?, ?, NOW(), 35.5)", deviceId, plotId);
            assertThat(engine.scanOnce()).isEqualTo(1);

            Map<String, Object> alarm = jdbc.queryForMap(
                    "SELECT no, level, title, source, status, valueNum, thresholdNum FROM alarms "
                            + "WHERE plotId = ? AND id > ? ORDER BY id ASC LIMIT 1", plotId, alarmBase);
            assertThat((String) alarm.get("no")).startsWith("ALM-");
            assertThat(alarm.get("level")).isEqualTo("重要");
            assertThat(alarm.get("source")).isEqualTo("环境监测");
            assertThat(alarm.get("status")).isEqualTo("待确认");
            assertThat(((BigDecimal) alarm.get("valueNum")).compareTo(new BigDecimal("35.5"))).isZero();
            assertThat(((BigDecimal) alarm.get("thresholdNum")).compareTo(BigDecimal.valueOf(30))).isZero();

            Map<String, Object> message = jdbc.queryForMap(
                    "SELECT level, title, from_account FROM messages WHERE id > ? ORDER BY id ASC LIMIT 1",
                    messageBase);
            assertThat(message.get("from_account")).isEqualTo("system");
            assertThat(message.get("level")).isEqualTo("重要");
            assertThat(message.get("title")).isEqualTo("引擎测试高温");

            // 冷却期内：不重复生成
            jdbc.update("INSERT INTO envReadings (deviceId, plotId, collectedAt, temperature) "
                    + "VALUES (?, ?, NOW(), 36.0)", deviceId, plotId);
            assertThat(engine.scanOnce()).isZero();
            assertThat(alarmCount(plotId, alarmBase)).isEqualTo(1);

            // 冷却过期后：可再次生成
            jdbc.update("UPDATE alarmRules SET lastTriggered = DATE_SUB(NOW(), INTERVAL 2 HOUR) WHERE id = ?",
                    ruleId);
            assertThat(engine.scanOnce()).isEqualTo(1);
            assertThat(alarmCount(plotId, alarmBase)).isEqualTo(2);

            // 规则停用：不再生成
            jdbc.update("UPDATE alarmRules SET enabled = 0 WHERE id = ?", ruleId);
            jdbc.update("INSERT INTO envReadings (deviceId, plotId, collectedAt, temperature) "
                    + "VALUES (?, ?, NOW(), 40.0)", deviceId, plotId);
            assertThat(engine.scanOnce()).isZero();
            assertThat(alarmCount(plotId, alarmBase)).isEqualTo(2);

            // 规则接口鉴权与校验
            String farmer = login("app", "wangq");
            mockMvc.perform(withToken(get("/api/v1/alarm/rules"), farmer))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(post("/api/v1/alarm/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"非法指标\",\"plotId\":" + plotId
                                    + ",\"metric\":\"wind\",\"operator\":\">\",\"thresholdNum\":1,"
                                    + "\"level\":\"重要\"}"), admin))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(withToken(post("/api/v1/alarm/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"非法冷却\",\"plotId\":" + plotId
                                    + ",\"metric\":\"temperature\",\"operator\":\">\",\"thresholdNum\":1,"
                                    + "\"level\":\"重要\",\"cooldownMinutes\":0}"), admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        } finally {
            jdbc.update("DELETE FROM messages WHERE id > ?", messageBase);
            jdbc.update("DELETE FROM alarms WHERE id > ?", alarmBase);
            if (plotId > 0) {
                jdbc.update("DELETE FROM envReadings WHERE plotId = ?", plotId);
                jdbc.update("DELETE FROM alarmRules WHERE plotId = ?", plotId);
                jdbc.update("DELETE FROM devices WHERE plotId = ?", plotId);
                jdbc.update("DELETE FROM plots WHERE id = ?", plotId);
            }
        }
        assertThat(ruleId).isPositive();
    }

    private long createPlot(String token) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/farm/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"告警引擎地块\",\"crop\":\"番茄\",\"variety\":\"粉果\",\"area\":1.5,"
                                + "\"greenhouse\":\"1号温室\",\"stage\":\"苗期\",\"soil\":\"壤土\","
                                + "\"manager\":\"李明\",\"status\":\"正常\",\"color\":\"#22c55e\"}"), token))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("data").path("id").asLong();
    }

    private int alarmCount(long plotId, long baseline) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM alarms WHERE plotId = ? AND id > ?", Integer.class, plotId, baseline);
        return count == null ? 0 : count;
    }
}
