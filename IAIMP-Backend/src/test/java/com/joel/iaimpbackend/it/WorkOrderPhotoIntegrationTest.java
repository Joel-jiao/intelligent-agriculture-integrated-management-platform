package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 工单现场照片：农户上传 → 管理端可见、越权与类型校验、验收门禁、删除联动（照片行 + files 行 + 磁盘文件）。
 *
 * <p>照片落在 {@link AbstractIntegrationTest#STORAGE_ROOT} 临时目录，JVM 退出时清理。
 * MockMvc 的 multipart 文件名按 ISO-8859-1 解析，集成测试文件名只用 ASCII。
 */
class WorkOrderPhotoIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> workOrderIds = new ArrayList<>();

    @AfterEach
    void cleanupTestData() {
        // 先删照片行（files 行已由删除接口联动清理），再删工单与地块
        for (Long id : workOrderIds) {
            jdbc.update("DELETE FROM workOrderPhotos WHERE workOrderId = ?", id);
            jdbc.update("DELETE FROM workOrders WHERE id = ?", id);
        }
        workOrderIds.clear();
        // 清理用例自建的地块（wangq 的 plotScope 按 code 匹配 P-01/P-02）
        jdbc.update("DELETE FROM plots WHERE code IN ('P-01', 'P-02') AND name = '照片测试地块'");
    }

    @Test
    void farmerUploadsAndAdminSeesSamePhoto() throws Exception {
        String farmer = login("app", "wangq");
        String admin = login("admin", "admin");
        long workOrderId = insertWorkOrder("IT-WOP-01", insertPlot("P-01"));
        byte[] payload = "photo-content-拍照内容".getBytes(StandardCharsets.UTF_8);

        JsonNode photo = uploadPhoto(farmer, workOrderId, "field.jpg", "image/jpeg", payload, 200);
        long photoId = photo.path("id").asLong();
        long fileId = photo.path("fileId").asLong();
        try {
            assertThat(photo.path("uploader").asText()).isEqualTo("王强");

            // 管理端列表可见同一张照片
            MvcResult list = mockMvc.perform(withToken(
                            get("/api/v1/farm/work-order-photos?workOrderId=" + workOrderId), admin))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode records = objectMapper.readTree(list.getResponse().getContentAsByteArray())
                    .path("data").path("records");
            assertThat(records.size()).isEqualTo(1);
            assertThat(records.get(0).path("id").asLong()).isEqualTo(photoId);

            // content 字节一致，inline 展示
            MvcResult content = mockMvc.perform(withToken(
                            get("/api/v1/farm/work-order-photos/" + photoId + "/content"), admin))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(content.getResponse().getContentAsByteArray()).isEqualTo(payload);
            assertThat(content.getResponse().getHeader("Content-Disposition")).contains("inline");

            // files 行存在且 url 落在临时根目录
            String url = jdbc.queryForObject("SELECT url FROM files WHERE id = ?", String.class, fileId);
            assertThat(Files.exists(STORAGE_ROOT.resolve(url))).isTrue();
        } finally {
            mockMvc.perform(withToken(delete("/api/v1/farm/work-order-photos/" + photoId), admin))
                    .andExpect(status().isOk());
        }

        // 删除联动：照片行、files 行、磁盘文件均消失
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM workOrderPhotos WHERE id = ?", Long.class, photoId))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE id = ?", Long.class, fileId)).isZero();
        mockMvc.perform(withToken(get("/api/v1/farm/work-order-photos/" + photoId + "/content"), admin))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(delete("/api/v1/farm/work-order-photos/" + photoId), admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void uploadRejectsOutOfScopeNonImageAndAnonymous() throws Exception {
        String farmer = login("app", "wangq");
        long ownOrderId = insertWorkOrder("IT-WOP-02", insertPlot("P-01"));
        long otherOrderId = insertWorkOrder("IT-WOP-03", insertPlot("P-02"));

        // 范围外工单（P-02 不在 wangq 的 plotScope）→ 403
        uploadPhoto(farmer, otherOrderId, "out.jpg", "image/jpeg", "x".getBytes(StandardCharsets.UTF_8), 403);
        // 非图片 → 400
        uploadPhoto(farmer, ownOrderId, "doc.txt", "text/plain", "x".getBytes(StandardCharsets.UTF_8), 400);
        // 未登录 → 401
        uploadPhoto(null, ownOrderId, "anon.jpg", "image/jpeg", "x".getBytes(StandardCharsets.UTF_8), 401);
        // 农户删除 → 403（DELETE 仅 FARM）
        JsonNode photo = uploadPhoto(farmer, ownOrderId, "keep.jpg", "image/jpeg",
                "keep".getBytes(StandardCharsets.UTF_8), 200);
        mockMvc.perform(withToken(delete("/api/v1/farm/work-order-photos/" + photo.path("id").asLong()), farmer))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptanceRequiresAtLeastOnePhoto() throws Exception {
        String farmer = login("app", "wangq");
        String admin = login("admin", "admin");
        long workOrderId = insertWorkOrder("IT-WOP-04", insertPlot("P-01"));
        jdbc.update("UPDATE workOrders SET status = '进行中' WHERE id = ?", workOrderId);

        // 无照片 → 400
        mockMvc.perform(withToken(patch("/api/v1/farm/work-orders/" + workOrderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"待验收\",\"progress\":100}"), farmer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("提交验收前需至少上传 1 张现场照片"));

        // 上传 1 张 → 200
        JsonNode photo = uploadPhoto(farmer, workOrderId, "gate.jpg", "image/jpeg",
                "gate".getBytes(StandardCharsets.UTF_8), 200);
        try {
            mockMvc.perform(withToken(patch("/api/v1/farm/work-orders/" + workOrderId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"待验收\",\"progress\":100}"), farmer))
                    .andExpect(status().isOk());
        } finally {
            mockMvc.perform(withToken(delete("/api/v1/farm/work-order-photos/" + photo.path("id").asLong()), admin))
                    .andExpect(status().isOk());
        }
    }

    private JsonNode uploadPhoto(String token, long workOrderId, String filename, String contentType,
                                 byte[] bytes, int expectedStatus) throws Exception {
        var request = multipart("/api/v1/farm/work-order-photos")
                .file(new MockMultipartFile("file", filename, contentType, bytes))
                .param("workOrderId", String.valueOf(workOrderId));
        if (token != null) {
            request = withToken(request, token);
        }
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn();
        if (expectedStatus != 200) {
            return null;
        }
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).path("data");
    }

    private long insertPlot(String code) {
        jdbc.update("INSERT INTO `plots` (`code`,`name`,`crop`,`variety`,`area`,`greenhouse`,`stage`,"
                        + "`soil`,`manager`,`status`,`color`) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                code, "照片测试地块", "番茄", "粉果", 1.0, "1号温室", "苗期", "壤土", "王强", "正常", "#22c55e");
        return jdbc.queryForObject("SELECT id FROM plots WHERE code = ?", Long.class, code);
    }

    private long insertWorkOrder(String woNo, long plotId) {
        jdbc.update("INSERT INTO `workOrders` (`woNo`,`title`,`plotId`,`crop`,`type`,`assigneeId`,"
                        + "`phone`,`status`,`priority`,`progress`,`requirement`) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                woNo, "照片测试工单", plotId, "番茄", "施肥", 2, "13900000000", "待接单", "中", 0, "集成测试");
        long id = jdbc.queryForObject("SELECT id FROM workOrders WHERE woNo = ?", Long.class, woNo);
        workOrderIds.add(id);
        return id;
    }
}
