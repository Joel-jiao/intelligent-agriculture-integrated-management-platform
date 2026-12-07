package com.joel.iaimpbackend.common.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文档开关一致性校验：参数为 application.yaml 解析后的
 * springdoc.api-docs.enabled / knife4j.enable。
 */
class AppConfigDocsSwitchTest {

    @Test
    void defaultSwitchesStart() {
        assertDoesNotThrow(() -> new AppConfig(true, true));
    }

    @Test
    void onlyKnife4jOffStarts() {
        assertDoesNotThrow(() -> new AppConfig(true, false));
    }

    @Test
    void onlyApiDocsOffStarts() {
        // 只设 API_DOCS_ENABLED=false 时，yaml 让 knife4j.enable 继承为 false
        assertDoesNotThrow(() -> new AppConfig(false, false));
    }

    @Test
    void contradictorySwitchesFailFastWithReadableMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new AppConfig(false, true));

        String message = exception.getMessage();
        assertTrue(message.contains("springdoc.api-docs.enabled=false"), message);
        assertTrue(message.contains("knife4j.enable=true"), message);
        assertTrue(message.contains("同时开启或同时关闭"), message);
    }
}
