package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.joel.iaimpbackend.entity.EnvReading;
import com.joel.iaimpbackend.support.EnvIngestService;
import com.joel.iaimpbackend.support.EnvStreamHub;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 实时环境采集：MQTT 报文入库（按 devices.topic 匹配）、异常报文丢弃、HTTP 校验、SSE 鉴权。
 */
class EnvIngestIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EnvIngestService ingestService;

    @Autowired
    private EnvStreamHub streamHub;

    @Test
    void ingestWritesReadingAndStreamIsAuthorized() throws Exception {
        String admin = login("admin", "admin");
        long plotId = createPlot(admin);
        long readingBase = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM envReadings", Long.class);
        try {
            jdbc.update("INSERT INTO devices (no, name, type, plotId, status, protocol, power, collectInterval, "
                            + "topic, version) VALUES ('DEV-C2-01', '实时测试传感器', '传感器', ?, '在线', 'MQTT', "
                            + "0.50, 60, 'iot/test/c2', 0)", plotId);
            long deviceId = jdbc.queryForObject(
                    "SELECT id FROM devices WHERE no = 'DEV-C2-01'", Long.class);

            Optional<EnvReading> reading = ingestService.ingest("iot/test/c2",
                    "{\"temperature\":26.5,\"humidity\":61,\"collectedAt\":\"2026-12-08 10:00:00\"}");
            assertThat(reading).isPresent();
            assertThat(reading.orElseThrow().getDeviceId()).isEqualTo(deviceId);
            assertThat(reading.orElseThrow().getPlotId()).isEqualTo(plotId);

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT deviceId, plotId, temperature, humidity, collectedAt FROM envReadings "
                            + "WHERE id > ? ORDER BY id ASC LIMIT 1", readingBase);
            assertThat(((Number) row.get("deviceId")).longValue()).isEqualTo(deviceId);
            assertThat(((Number) row.get("plotId")).longValue()).isEqualTo(plotId);
            assertThat(((BigDecimal) row.get("temperature")).compareTo(new BigDecimal("26.5"))).isZero();
            assertThat(((BigDecimal) row.get("humidity")).compareTo(BigDecimal.valueOf(61))).isZero();

            // 未知 topic / 坏报文：不写库
            assertThat(ingestService.ingest("iot/test/unknown", "{\"temperature\":1}")).isEmpty();
            assertThat(ingestService.ingest("iot/test/c2", "not-json")).isEmpty();
            assertThat(readingCount(plotId, readingBase)).isEqualTo(1);

            // HTTP 空指标：400（不再静默插空行）
            mockMvc.perform(withToken(post("/api/v1/iot/env-readings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":" + deviceId + ",\"plotId\":" + plotId + "}"), admin))
                    .andExpect(status().isBadRequest());

            // SSE 鉴权：无令牌 401、监管端 403、农户（APP_ENV）可订阅
            mockMvc.perform(get("/api/v1/iot/env-stream"))
                    .andExpect(status().isUnauthorized());
            String sup = login("sup", "sup01");
            mockMvc.perform(withToken(get("/api/v1/iot/env-stream"), sup))
                    .andExpect(status().isForbidden());
            String farmer = login("app", "wangq");
            MvcResult stream = mockMvc.perform(withToken(get("/api/v1/iot/env-stream"), farmer))
                    .andExpect(status().isOk())
                    .andExpect(request().asyncStarted())
                    .andReturn();
            streamHub.completeAll();
            mockMvc.perform(asyncDispatch(stream)).andExpect(status().isOk());
        } finally {
            jdbc.update("DELETE FROM envReadings WHERE plotId = ?", plotId);
            jdbc.update("DELETE FROM devices WHERE plotId = ?", plotId);
            jdbc.update("DELETE FROM plots WHERE id = ?", plotId);
        }
    }

    private long createPlot(String token) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/farm/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"实时采集中\",\"crop\":\"番茄\",\"variety\":\"粉果\",\"area\":1.5,"
                                + "\"greenhouse\":\"1号温室\",\"stage\":\"苗期\",\"soil\":\"壤土\","
                                + "\"manager\":\"李明\",\"status\":\"正常\",\"color\":\"#22c55e\"}"), token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = json(result).path("data");
        return data.path("id").asLong();
    }

    private int readingCount(long plotId, long baseline) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM envReadings WHERE plotId = ? AND id > ?", Integer.class, plotId, baseline);
        return count == null ? 0 : count;
    }
}
