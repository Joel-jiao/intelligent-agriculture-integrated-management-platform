package com.joel.iaimpbackend.it;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 集成测试专用 MySQL 库。
 *
 * <p>本机没有 Docker，无法使用 Testcontainers，因此直接复用本机 MySQL 8：
 * 每次测试进程启动时删除并重建 {@code agri_platform_it}，再执行唯一的建表脚本
 * {@code sql/agri_platform.sql}（脚本里的库名会替换为测试库名，绝不触碰开发库）。
 *
 * <p>连接信息可用环境变量覆盖：{@code IT_DB_HOST}/{@code IT_DB_PORT}/{@code IT_DB_USERNAME}/
 * {@code IT_DB_PASSWORD}，未设置时依次回落到 {@code DB_USERNAME}/{@code DB_PASSWORD}
 * 与本地默认 {@code root/password}。
 */
final class IntegrationTestDatabase {

    static final String DB_NAME = "agri_platform_it";

    private static final String HOST = env("IT_DB_HOST", "127.0.0.1");
    private static final String PORT = env("IT_DB_PORT", "3306");
    private static final String USERNAME = env("IT_DB_USERNAME", env("DB_USERNAME", "root"));
    private static final String PASSWORD = env("IT_DB_PASSWORD", env("DB_PASSWORD", "password"));

    private static final String PARAMS =
            "?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai"
                    + "&useSSL=false&allowPublicKeyRetrieval=true";

    private static final String SERVER_URL = "jdbc:mysql://" + HOST + ":" + PORT + "/" + PARAMS;
    private static final String APP_URL =
            "jdbc:mysql://" + HOST + ":" + PORT + "/" + DB_NAME + PARAMS;

    private static boolean prepared;

    private IntegrationTestDatabase() {}

    static synchronized void prepare() {
        if (prepared) {
            return;
        }
        String ddl = readScript();
        try (Connection connection = DriverManager.getConnection(SERVER_URL, USERNAME, PASSWORD)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP DATABASE IF EXISTS `" + DB_NAME + "`");
            }
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ByteArrayResource(ddl.getBytes(StandardCharsets.UTF_8)),
                            StandardCharsets.UTF_8));
        } catch (SQLException ex) {
            throw new IllegalStateException("初始化集成测试库失败（请确认本机 MySQL 8 已启动）：" + ex.getMessage(), ex);
        }
        prepared = true;
    }

    private static String readScript() {
        Path script = Path.of("sql", "agri_platform.sql");
        if (!Files.exists(script)) {
            throw new IllegalStateException("找不到建表脚本：" + script.toAbsolutePath()
                    + "（集成测试需在 IAIMP-Backend 模块目录下运行）");
        }
        try {
            return Files.readString(script, StandardCharsets.UTF_8)
                    .replace("`agri_platform`", "`" + DB_NAME + "`");
        } catch (IOException ex) {
            throw new IllegalStateException("读取建表脚本失败：" + script.toAbsolutePath(), ex);
        }
    }

    static String url() {
        return APP_URL;
    }

    static String username() {
        return USERNAME;
    }

    static String password() {
        return PASSWORD;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
