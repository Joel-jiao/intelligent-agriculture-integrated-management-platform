package com.joel.iaimpbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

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
        "app.screen.enabled=false"
})
abstract class AbstractIntegrationTest {

    protected static final String SEED_PASSWORD = "12345678";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        IntegrationTestDatabase.prepare();
        registry.add("spring.datasource.url", IntegrationTestDatabase::url);
        registry.add("spring.datasource.username", IntegrationTestDatabase::username);
        registry.add("spring.datasource.password", IntegrationTestDatabase::password);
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
}
