package com.joel.iaimpbackend.common.config;

import com.joel.iaimpbackend.common.security.AuthInterceptor;
import com.joel.iaimpbackend.common.security.JwtService;
import com.joel.iaimpbackend.common.security.PermissionCatalog;
import com.joel.iaimpbackend.common.security.RolePermissions;
import com.joel.iaimpbackend.common.security.TokenRevocationService;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import com.joel.iaimpbackend.mapper.OpenApiMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * 基础设施 Bean 装配：JWT 服务、密码编码器、鉴权拦截器。
 */
@Configuration
public class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    private static final String DEMO_SECRET = "agri-platform-demo-secret-2026";
    private static final int MIN_SECRET_LENGTH = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * 文档开关一致性校验：Knife4j 依赖 springdoc 的配置 Bean，
     * 「关闭 api-docs + 开启 knife4j」会让应用在装配阶段抛出难读的 Bean 缺失错误，
     * 这里提前按解析后的属性拦截，给出可读的修复提示。
     */
    public AppConfig(@Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled,
                     @Value("${knife4j.enable:false}") boolean knife4jEnabled) {
        if (!apiDocsEnabled && knife4jEnabled) {
            throw new IllegalStateException(
                    "检测到矛盾的文档开关配置：springdoc.api-docs.enabled=false（API_DOCS_ENABLED=false），"
                            + "但 knife4j.enable=true（KNIFE4J_ENABLED=true）。"
                            + "Knife4j 依赖 springdoc 的配置 Bean，两项必须同时开启或同时关闭；"
                            + "若只需要关闭接口文档，请把 KNIFE4J_ENABLED 也设为 false，"
                            + "或删除该变量让 Knife4j 继承 API_DOCS_ENABLED。");
        }
    }

    @Bean
    public JwtService jwtService(
            @Value("${app.auth.secret:}") String secret,
            @Value("${app.auth.ttl-ms:43200000}") long ttlMs,
            @Value("${app.auth.enforce-secret:false}") boolean enforceSecret) {
        String configured = secret == null ? "" : secret.trim();
        boolean insecure = configured.isEmpty()
                || DEMO_SECRET.equals(configured)
                || configured.length() < MIN_SECRET_LENGTH;
        if (!insecure) {
            return new JwtService(configured, ttlMs);
        }
        if (enforceSecret) {
            throw new IllegalStateException("AUTH_SECRET 未配置、仍是公开示例或长度不足 "
                    + MIN_SECRET_LENGTH + " 字符。请设置环境变量 AUTH_SECRET 后重启。");
        }
        String ephemeral = randomSecret();
        log.warn("未配置安全的 AUTH_SECRET（当前 {} 字符），已生成一次性随机密钥；"
                        + "重启后所有登录令牌将失效。生产请设置 AUTH_SECRET（>= {} 字符）"
                        + "并开启 app.auth.enforce-secret=true。",
                configured.length(), MIN_SECRET_LENGTH);
        return new JwtService(ephemeral, ttlMs);
    }

    private static String randomSecret() {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthInterceptor authInterceptor(JwtService jwtService,
                                           PermissionCatalog permissionCatalog,
                                           RolePermissions rolePermissions,
                                           TokenRevocationService tokenRevocationService,
                                           AuditLogMapper auditLogMapper,
                                           OpenApiMapper openApiMapper,
                                           UserMapper userMapper) {
        return new AuthInterceptor(jwtService, permissionCatalog, rolePermissions,
                tokenRevocationService, auditLogMapper, openApiMapper, userMapper);
    }
}
