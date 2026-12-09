package com.joel.iaimpbackend.it;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PDF 报表导出（C6）：admin 渲染 + 服务端留痕；匿名 401 / ops 403 / 超限 400；
 * export-records 的 status 由服务端补齐（存量 '成功' 不再违反 CHECK）。
 */
class ExportPdfIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> recordIds = new java.util.ArrayList<>();

    private Map<String, Object> payload(List<List<String>> rows) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "环境数据报表");
        body.put("subtitle", "2026-12-01 至 2026-12-08");
        body.put("headers", List.of("地块", "温度", "湿度"));
        body.put("rows", rows);
        body.put("filename", "环境报表.pdf");
        return body;
    }

    private long recordCount() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM exportRecords", Long.class);
        return count == null ? 0 : count;
    }

    @Test
    void adminRendersPdfAndExportIsLogged() throws Exception {
        String admin = login("admin", "admin");
        long before = recordCount();
        MvcResult result = mockMvc.perform(withToken(
                        post("/api/v1/system/export-pdf")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsBytes(payload(List.of(List.of("P-01", "24.5", "60%"))))),
                        admin))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        byte[] pdf = result.getResponse().getContentAsByteArray();
        assertThat(pdf.length).isGreaterThan(1024);
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains("attachment");
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains("UTF-8''");

        assertThat(recordCount()).isEqualTo(before + 1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT id, format, status, operator, `rows` FROM exportRecords ORDER BY id DESC LIMIT 1");
        recordIds.add(((Number) row.get("id")).longValue());
        assertThat(row.get("format")).isEqualTo("PDF");
        assertThat(row.get("status")).isEqualTo("已完成");
        assertThat((String) row.get("operator")).isNotBlank();
        assertThat(((Number) row.get("rows")).intValue()).isEqualTo(1);
    }

    @Test
    void rejectsAnonymousOpsAndOversize() throws Exception {
        // 未登录 → 401
        mockMvc.perform(post("/api/v1/system/export-pdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(payload(List.of()))))
                .andExpect(status().isUnauthorized());
        // ops（role 2，无 REPORT/SUP_REPORT）→ 403
        String ops = login("ops", "ops");
        mockMvc.perform(withToken(post("/api/v1/system/export-pdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(payload(List.of()))), ops))
                .andExpect(status().isForbidden());
        // 超过 2000 行 → 400
        List<List<String>> big = IntStream.rangeClosed(1, 2001)
                .mapToObj(i -> List.of("r" + i, "v", "w")).toList();
        mockMvc.perform(withToken(post("/api/v1/system/export-pdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(payload(big))), ops))
                .andExpect(status().isForbidden());
        String admin = login("admin", "admin");
        mockMvc.perform(withToken(post("/api/v1/system/export-pdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(payload(big))), admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("数据量过大（2001 行），请改用 Excel 导出"));
    }

    @Test
    void exportRecordStatusIsNormalizedServerSide() throws Exception {
        String admin = login("admin", "admin");
        long before = recordCount();
        // 存量口径：前端传 status='成功'（不在 CHECK 枚举内）——服务端必须补齐而不是透传
        mockMvc.perform(withToken(post("/api/v1/system/export-records")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "name", "农事报表.csv", "format", "CSV", "rows", 12, "status", "成功"))), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("已完成"));
        assertThat(recordCount()).isEqualTo(before + 1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT id, status, operator FROM exportRecords ORDER BY id DESC LIMIT 1");
        recordIds.add(((Number) row.get("id")).longValue());
        assertThat(row.get("status")).isEqualTo("已完成");
    }

    @AfterEach
    void cleanupTestData() {
        for (Long id : recordIds) {
            jdbc.update("DELETE FROM exportRecords WHERE id = ?", id);
        }
        recordIds.clear();
    }
}
