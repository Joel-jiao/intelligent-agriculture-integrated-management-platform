package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公开批次查询（消费者 H5）：无需登录、只返回白名单字段、未命中 404。
 *
 * <p>同时确认公开白名单没有把受保护的批次列表一起放开。
 */
class PublicTraceQueryIntegrationTest extends AbstractIntegrationTest {

    @Test
    void publicBatchQueryReturnsWhitelistedFieldsWithoutToken() throws Exception {
        String admin = login("admin", "admin");
        long plotId = createPlot(admin);
        String batchNo = createBatch(admin, plotId);

        MvcResult result = mockMvc.perform(get("/api/v1/trace/public/batches/" + batchNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.batch.batchNo").value(batchNo))
                .andExpect(jsonPath("$.data.batch.crop").value("番茄"))
                .andExpect(jsonPath("$.data.batch.id").doesNotExist())
                .andExpect(jsonPath("$.data.batch.plotId").doesNotExist())
                .andExpect(jsonPath("$.data.batch.farmerId").doesNotExist())
                .andExpect(jsonPath("$.data.timeline").isArray())
                .andReturn();
        assertThat(json(result).path("data").path("timeline").size()).isZero();
    }

    @Test
    void publicBatchQueryReturns404ForUnknownBatchNo() throws Exception {
        mockMvc.perform(get("/api/v1/trace/public/batches/TB-NOT-EXIST"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void batchListStaysProtectedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/trace/batches"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    private long createPlot(String token) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/farm/plots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"公开查询测试地块\",\"crop\":\"番茄\",\"variety\":\"粉果\",\"area\":1.5,"
                                + "\"greenhouse\":\"1号温室\",\"stage\":\"苗期\",\"soil\":\"壤土\","
                                + "\"manager\":\"李明\",\"status\":\"正常\",\"color\":\"#22c55e\"}"), token))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("data").path("id").asLong();
    }

    private String createBatch(String token, long plotId) throws Exception {
        MvcResult result = mockMvc.perform(withToken(post("/api/v1/trace/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plotId\":" + plotId + ",\"crop\":\"番茄\",\"variety\":\"粉果\","
                                + "\"grade\":\"一级\",\"weight\":100,\"weightUnit\":\"kg\","
                                + "\"origin\":\"重庆示范园区\",\"operator\":\"李明\","
                                + "\"warehouseStatus\":\"待入库\",\"status\":\"待赋码\"}"), token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = json(result).path("data");
        assertThat(data.path("batchNo").asText()).isNotBlank();
        return data.path("batchNo").asText();
    }
}
