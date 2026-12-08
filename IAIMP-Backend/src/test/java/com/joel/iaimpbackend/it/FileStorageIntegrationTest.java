package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.joel.iaimpbackend.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 文件二进制存储：上传 → 鉴权下载字节一致、无权限拦截、删除联动磁盘文件。
 *
 * <p>上传根目录由 {@link AbstractIntegrationTest#STORAGE_ROOT} 指向进程临时目录，JVM 退出时清理。
 */
class FileStorageIntegrationTest extends AbstractIntegrationTest {

    @Test
    void uploadThenDownloadReturnsSameBytesAndMetadata() throws Exception {
        String ops = login("ops", "ops");
        byte[] payload = "智慧农业文件内容".getBytes(StandardCharsets.UTF_8);
        // MockMvc 的 multipart 文件名按 ISO-8859-1 解析，这里用 ASCII 名验证链路（中文名由存储单测覆盖）
        JsonNode data = upload(ops, "report.txt", "text/plain", payload);
        long id = data.path("id").asLong();
        try {
            assertThat(data.path("no").asText()).startsWith("F-");
            assertThat(data.path("name").asText()).isEqualTo("report.txt");
            assertThat(data.path("type").asText()).isEqualTo("文档");
            assertThat(data.path("uploader").asText()).isEqualTo("张运维");
            String relative = data.path("url").asText();
            assertThat(relative).matches("\\d{4}/\\d{2}/F-\\d+\\.txt");
            assertThat(Files.exists(STORAGE_ROOT.resolve(relative))).isTrue();

            MvcResult content = mockMvc.perform(
                            withToken(get("/api/v1/system/files/" + id + "/content"), ops))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(content.getResponse().getContentAsByteArray()).isEqualTo(payload);
            assertThat(content.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                    .contains("attachment");
        } finally {
            mockMvc.perform(withToken(delete("/api/v1/system/files/" + id), ops));
        }
    }

    @Test
    void contentRequiresLoginAndFilesPermission() throws Exception {
        String ops = login("ops", "ops");
        JsonNode data = upload(ops, "auth.txt", "text/plain", "x".getBytes(StandardCharsets.UTF_8));
        long id = data.path("id").asLong();
        String path = "/api/v1/system/files/" + id + "/content";
        try {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());

            String farmer = login("app", "wangq");
            mockMvc.perform(withToken(get(path), farmer)).andExpect(status().isForbidden());
        } finally {
            mockMvc.perform(withToken(delete("/api/v1/system/files/" + id), ops));
        }
    }

    @Test
    void deleteRemovesRowAndFileAndRejectsInvalidUploads() throws Exception {
        String ops = login("ops", "ops");

        // 空文件 → 400
        mockMvc.perform(withToken(multipart("/api/v1/system/files/upload")
                        .file(new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0])), ops))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        JsonNode data = upload(ops, "remove.txt", "text/plain",
                "to-be-removed".getBytes(StandardCharsets.UTF_8));
        long id = data.path("id").asLong();
        Path stored = STORAGE_ROOT.resolve(data.path("url").asText());
        assertThat(Files.exists(stored)).isTrue();

        mockMvc.perform(withToken(delete("/api/v1/system/files/" + id), ops))
                .andExpect(status().isOk());
        assertThat(Files.exists(stored)).isFalse();
        mockMvc.perform(withToken(get("/api/v1/system/files/" + id + "/content"), ops))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(delete("/api/v1/system/files/" + id), ops))
                .andExpect(status().isNotFound());

        // MockMvc 不经过容器的 multipart 大小校验，这里直接验证超限分支的 400 与可读文案
        var response = new GlobalExceptionHandler(1)
                .handleMaxUploadSize(new MaxUploadSizeExceededException(1024 * 1024));
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).contains("1MB");
    }

    private JsonNode upload(String token, String filename, String contentType, byte[] bytes) throws Exception {
        MvcResult result = mockMvc.perform(withToken(multipart("/api/v1/system/files/upload")
                        .file(new MockMultipartFile("file", filename, contentType, bytes)), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        // MockMvc 的 getContentAsString() 默认按 ISO-8859-1 解码，中文断言需直接按字节解析
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).path("data");
    }
}
