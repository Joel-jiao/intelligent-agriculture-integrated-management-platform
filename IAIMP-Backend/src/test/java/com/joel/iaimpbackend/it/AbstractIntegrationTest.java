package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 集成测试基座：真实 Spring 上下文 + MockMvc + 真实 MySQL（见 {@link IntegrationTestDatabase}）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.auth.secret=integration-test-secret-0123456789abcdefghijklmn",
        // 种子数据里已包含 screen 账号；关掉初始化器，避免测试改动角色权限表
        "app.screen.enabled=false",
        // 关闭告警引擎调度，避免后台线程在断言期间插入 alarms/messages
        "app.alarm.engine.enabled=false",
        // 测试环境无 broker：关闭 MQTT 订阅与模拟器，避免连接重试 / 后台写库
        "app.mqtt.enabled=false",
        "app.mqtt.simulator.enabled=false",
        "app.mqtt.simulator.auto-ack=false",
        // 关闭命令超时扫描，避免后台线程把测试创建的命令提前置为超时
        "app.command.timeout-enabled=false",
        // 文件存储：二进制写到进程临时目录，不污染仓库；限额调小以便验证超限分支
        "app.storage.max-file-mb=1",
        "spring.servlet.multipart.max-file-size=1MB",
        "spring.servlet.multipart.max-request-size=1MB"
})
abstract class AbstractIntegrationTest {

    protected static final String SEED_PASSWORD = "12345678";

    /** 测试专用上传根目录：JVM 退出时递归清理。 */
    protected static final Path STORAGE_ROOT = createStorageRoot();

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    /** 各 IT 子类共用：直接读写测试库（夹具准备、清理与状态断言） */
    @Autowired
    protected JdbcTemplate jdbc;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        IntegrationTestDatabase.prepare();
        registry.add("spring.datasource.url", IntegrationTestDatabase::url);
        registry.add("spring.datasource.username", IntegrationTestDatabase::username);
        registry.add("spring.datasource.password", IntegrationTestDatabase::password);
        registry.add("app.storage.root", () -> STORAGE_ROOT.toString());
    }

    private static Path createStorageRoot() {
        try {
            Path dir = Files.createTempDirectory("iaimp-it-uploads-");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(dir)));
            return dir;
        } catch (IOException e) {
            throw new IllegalStateException("无法创建测试上传目录", e);
        }
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 清理失败不影响测试结果
                }
            });
        } catch (IOException ignored) {
            // 目录可能已被清理
        }
    }

    protected String login(String portal, String account) throws Exception {
        return login(portal, account, SEED_PASSWORD);
    }

    protected String login(String portal, String account, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("portal", portal, "account", account, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("token").asText();
        if (token.isBlank()) {
            throw new IllegalStateException("登录未返回令牌：" + account);
        }
        return token;
    }

    protected MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    /** 读取账号当前 plotScope：用于「记录原值 → 临时修改 → finally 还原」，避免硬编码还原值。 */
    protected String plotScopeOf(String account) {
        try {
            return jdbc.queryForObject(
                    "SELECT `plotScope` FROM `users` WHERE `account` = ?", String.class, account);
        } catch (EmptyResultDataAccessException ex) {
            throw new IllegalStateException("测试账号不存在：" + account, ex);
        }
    }

    /** 覆盖账号的 plotScope；务必在 finally 里还原为 {@link #plotScopeOf} 记录的原值。 */
    protected void setPlotScope(String account, String scope) {
        int rows = jdbc.update("UPDATE `users` SET `plotScope` = ? WHERE `account` = ?", scope, account);
        if (rows == 0) {
            throw new IllegalStateException("测试账号不存在：" + account);
        }
    }
}
