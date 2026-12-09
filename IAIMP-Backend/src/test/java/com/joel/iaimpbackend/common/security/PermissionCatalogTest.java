package com.joel.iaimpbackend.common.security;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionCatalogTest {

    private final PermissionCatalog catalog = new PermissionCatalog();

    @Test
    void unregisteredIsDenied() {
        assertTrue(catalog.required("GET", "/api/v1/unknown/thing").isEmpty());
    }

    @Test
    void farmPlotsReadableByFarm() {
        Optional<Set<String>> required = catalog.required("GET", "/api/v1/farm/plots");
        assertTrue(required.isPresent());
        assertTrue(required.get().contains(Permissions.FARM));
    }

    @Test
    void authLoginIsAuthOnly() {
        Optional<Set<String>> required = catalog.required("POST", "/api/v1/auth/login");
        assertTrue(required.isPresent());
        assertTrue(required.get().isEmpty());
    }

    @Test
    void readOnlyScreenWriteProtected() {
        // 只读大屏的写保护在拦截器按角色判定，此处仅验证规则表可查
        assertFalse(catalog.required("POST", "/api/v1/farm/plots").isEmpty());
    }

    @Test
    void appCanPatchWorkOrdersButCannotCreateOrDelete() {
        assertTrue(catalog.required("PATCH", "/api/v1/farm/work-orders").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertFalse(catalog.required("POST", "/api/v1/farm/work-orders").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertFalse(catalog.required("DELETE", "/api/v1/farm/work-orders").orElseThrow()
                .contains(Permissions.APP_TASKS));
    }

    @Test
    void appWorkOrderExecutionsReadAndCheckinOnly() {
        assertTrue(catalog.required("POST", "/api/v1/farm/work-order-executions").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertFalse(catalog.required("PATCH", "/api/v1/farm/work-order-executions").orElseThrow()
                .contains(Permissions.APP_TASKS));
    }

    @Test
    void appWorkOrderPhotosUploadAndPreviewButNotDelete() {
        assertTrue(catalog.required("GET", "/api/v1/farm/work-order-photos").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertTrue(catalog.required("POST", "/api/v1/farm/work-order-photos").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertTrue(catalog.required("GET", "/api/v1/farm/work-order-photos/1/content").orElseThrow()
                .contains(Permissions.APP_TASKS));
        assertFalse(catalog.required("DELETE", "/api/v1/farm/work-order-photos").orElseThrow()
                .contains(Permissions.APP_TASKS));
    }

    @Test
    void pdfExportRequiresReportOrSupReport() {
        assertTrue(catalog.required("POST", "/api/v1/system/export-pdf").orElseThrow()
                .contains(Permissions.REPORT));
        assertTrue(catalog.required("POST", "/api/v1/system/export-pdf").orElseThrow()
                .contains(Permissions.SUP_REPORT));
        // 其它模块账号不得导出 PDF
        assertFalse(catalog.required("POST", "/api/v1/system/export-pdf").orElseThrow()
                .contains(Permissions.FILES));
    }

    @Test
    void appDevicesAndEnvReadingsAreReadOnly() {
        assertTrue(catalog.required("GET", "/api/v1/iot/devices").orElseThrow()
                .contains(Permissions.APP_DEVICE));
        assertFalse(catalog.required("POST", "/api/v1/iot/devices").orElseThrow()
                .contains(Permissions.APP_DEVICE));
        assertTrue(catalog.required("GET", "/api/v1/iot/env-readings").orElseThrow()
                .contains(Permissions.APP_ENV));
        assertFalse(catalog.required("POST", "/api/v1/iot/env-readings").orElseThrow()
                .contains(Permissions.APP_ENV));
    }

    @Test
    void appAlarmsAreReadOnly() {
        assertTrue(catalog.required("GET", "/api/v1/alarm").orElseThrow()
                .contains(Permissions.APP_HOME));
        assertFalse(catalog.required("POST", "/api/v1/alarm").orElseThrow()
                .contains(Permissions.APP_HOME));
    }

    @Test
    void envStreamAllowsIotAndAppEnvOnly() {
        Optional<Set<String>> required = catalog.required("GET", "/api/v1/iot/env-stream");
        assertTrue(required.isPresent());
        assertTrue(required.orElseThrow().contains(Permissions.IOT));
        assertTrue(required.orElseThrow().contains(Permissions.APP_ENV));
        assertFalse(required.orElseThrow().contains(Permissions.APP_HOME));
        Optional<Set<String>> post = catalog.required("POST", "/api/v1/iot/env-stream");
        assertTrue(post.isPresent());
        assertFalse(post.orElseThrow().contains(Permissions.APP_ENV));
    }

    @Test
    void alarmRulesRequireAlarmModuleOnly() {
        for (String method : new String[]{"GET", "POST", "PATCH", "DELETE"}) {
            Optional<Set<String>> required = catalog.required(method, "/api/v1/alarm/rules");
            assertTrue(required.isPresent(), method + " 应命中告警规则");
            assertTrue(required.orElseThrow().contains(Permissions.ALARM), method + " 应允许 ALARM");
            assertFalse(required.orElseThrow().contains(Permissions.APP_HOME), method + " 不应允许 APP_HOME");
            assertFalse(required.orElseThrow().contains(Permissions.APP_TASKS), method + " 不应允许 APP_TASKS");
        }
    }

    @Test
    void farmerDeviceControlStillAllowsApp() {
        assertTrue(catalog.required("POST", "/api/v1/farmer/device-controls").orElseThrow()
                .contains(Permissions.APP_DEVICE));
    }

    @Test
    void farmerDeviceCommandsRequireAppDeviceOnly() {
        for (String method : new String[]{"GET", "POST"}) {
            Optional<Set<String>> required = catalog.required(method, "/api/v1/farmer/device-commands");
            assertTrue(required.isPresent(), method + " 应命中农户设备命令规则");
            assertTrue(required.orElseThrow().contains(Permissions.APP_DEVICE), method + " 应允许 APP_DEVICE");
            assertFalse(required.orElseThrow().contains(Permissions.APP_ENV), method + " 不应允许 APP_ENV");
            assertFalse(required.orElseThrow().contains(Permissions.CONTROL), method + " 不应允许 CONTROL");
        }
    }

    @Test
    void screenConfigUsesScreenModuleNotUsers() {
        for (String method : new String[]{"GET", "PATCH"}) {
            Optional<Set<String>> required = catalog.required(method, "/api/v1/system/screen-config");
            assertTrue(required.isPresent());
            assertTrue(required.get().contains(Permissions.SCREEN), method + " 应命中 SCREEN");
            assertFalse(required.get().contains(Permissions.USERS), method + " 不应命中 USERS");
        }
    }

    @Test
    void reportAndScreenPathsAreUnregistered() {
        // 后端无 /report、/screen 控制器，规则已删除：未登记即默认拒绝
        assertTrue(catalog.required("GET", "/api/v1/report").isEmpty());
        assertTrue(catalog.required("GET", "/api/v1/report/summary").isEmpty());
        assertTrue(catalog.required("POST", "/api/v1/report/exports").isEmpty());
        assertTrue(catalog.required("GET", "/api/v1/screen").isEmpty());
        assertTrue(catalog.required("GET", "/api/v1/screen/config").isEmpty());
    }

    @Test
    void retainedQualityAndExportRulesStillApply() {
        assertTrue(catalog.required("GET", "/api/v1/quality/pesticide-ledger").orElseThrow()
                .contains(Permissions.SUP_PESTICIDE));
        assertTrue(catalog.required("GET", "/api/v1/system/export-records").orElseThrow()
                .contains(Permissions.REPORT));
    }

    @Test
    void messagesReadableByAnyLoginButCreateStillRequiresAlarm() {
        Optional<Set<String>> get = catalog.required("GET", "/api/v1/message/messages");
        assertTrue(get.isPresent());
        assertTrue(get.orElseThrow().isEmpty(), "GET 消息应为登录即可");
        Optional<Set<String>> patch = catalog.required("PATCH", "/api/v1/message/messages");
        assertTrue(patch.isPresent());
        assertTrue(patch.orElseThrow().isEmpty(), "PATCH 已读应为登录即可");
        Optional<Set<String>> post = catalog.required("POST", "/api/v1/message/messages");
        assertTrue(post.isPresent());
        assertFalse(post.orElseThrow().isEmpty(), "POST 建消息仍需模块权限");
        assertTrue(post.orElseThrow().contains(Permissions.ALARM));
    }

    @Test
    void loginSessionsAllowsLogsAndKeepsWorkbenchReferenced() {
        // 登录日志页实际读 audit-logs：只有 logs 的角色也必须能调用 login-sessions
        Optional<Set<String>> loginSessions = catalog.required("GET", "/api/v1/system/login-sessions");
        assertTrue(loginSessions.isPresent());
        assertTrue(loginSessions.orElseThrow().contains(Permissions.LOGS));
        // WORKBENCH 仅剩这一条规则引用，不能移除（AGENTS §4.3）
        assertTrue(loginSessions.orElseThrow().contains(Permissions.WORKBENCH));

        Optional<Set<String>> auditLogs = catalog.required("GET", "/api/v1/system/audit-logs");
        assertTrue(auditLogs.isPresent());
        assertTrue(auditLogs.orElseThrow().contains(Permissions.LOGS));
    }
}
