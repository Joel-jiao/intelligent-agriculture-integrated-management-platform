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
    void farmerDeviceControlStillAllowsApp() {
        assertTrue(catalog.required("POST", "/api/v1/farmer/device-controls").orElseThrow()
                .contains(Permissions.APP_DEVICE));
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
}
