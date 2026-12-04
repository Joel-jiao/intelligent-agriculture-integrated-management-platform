package com.joel.iaimpbackend.common.security;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.joel.iaimpbackend.common.security.Permissions.*;

/**
 * 接口 → 所需权限模块规则表。
 *
 * <p>语义：empty = 未登记（默认拒绝）；空集合 = 登录即可；非空 = 命中其一即可（any-of）。
 * 匹配：最长前缀优先；同长度具体方法优先于通配。
 */
@Component
public class PermissionCatalog {

    private record Rule(String method, String prefix, Set<String> modules) {}

    private static final Set<String> AUTH_ONLY = Set.of();

    private static final List<Rule> RAW = List.of(
            // 登录即可
            new Rule("*", "/api/v1/auth", AUTH_ONLY),
            new Rule("*", "/api/v1/park", AUTH_ONLY),
            new Rule("*", "/api/v1/system/info", AUTH_ONLY),
            new Rule("*", "/api/v1/system/me", AUTH_ONLY),

            // 农场
            new Rule("GET", "/api/v1/farm/plots", Set.of(
                    FARM, IOT, DEVICE_ACCESS,
                    SUP_OVERVIEW, SUP_TRACE, SUP_PESTICIDE, SUP_REPORT,
                    APP_HOME, APP_TASKS, APP_ENV, APP_DEVICE, APP_TRACE, APP_PLOT, APP_MINE)),
            new Rule("GET", "/api/v1/farm/materials", Set.of(FARM, APP_TASKS)),
            // 农户端可读工单、可接单/提交验收（PATCH）；新增与删除仅农场管理员
            new Rule("GET", "/api/v1/farm/work-orders", Set.of(FARM, APP_TASKS)),
            new Rule("PATCH", "/api/v1/farm/work-orders", Set.of(FARM, APP_TASKS)),
            new Rule("*", "/api/v1/farm/work-orders", Set.of(FARM)),
            // 农户端可读执行记录、可打卡（POST）；修改与删除仅农场管理员
            new Rule("GET", "/api/v1/farm/work-order-executions", Set.of(FARM, APP_TASKS)),
            new Rule("POST", "/api/v1/farm/work-order-executions", Set.of(FARM, APP_TASKS)),
            new Rule("*", "/api/v1/farm/work-order-executions", Set.of(FARM)),
            new Rule("*", "/api/v1/farm", Set.of(FARM)),
            new Rule("POST", "/api/v1/farmer/plot-audits", Set.of(APP_PLOT, FARM)),
            new Rule("POST", "/api/v1/farmer/trace-submissions", Set.of(APP_TRACE, TRACE)),
            new Rule("*", "/api/v1/farmer/device-controls", Set.of(APP_DEVICE, CONTROL)),
            new Rule("*", "/api/v1/farmer", Set.of(FARM, APP_PLOT)),

            // 物联网：农户端只读，写操作仅管理员/运维
            new Rule("GET", "/api/v1/iot/devices", Set.of(IOT, DEVICE_ACCESS, APP_DEVICE)),
            new Rule("*", "/api/v1/iot/devices", Set.of(IOT, DEVICE_ACCESS)),
            new Rule("GET", "/api/v1/iot/env-readings", Set.of(IOT, APP_ENV)),
            new Rule("*", "/api/v1/iot/env-readings", Set.of(IOT)),
            new Rule("*", "/api/v1/iot", Set.of(IOT)),

            // 控制
            new Rule("*", "/api/v1/control", Set.of(CONTROL)),

            // 告警 / 消息：农户端只读告警（首页角标）
            new Rule("GET", "/api/v1/alarm", Set.of(ALARM, APP_HOME, APP_TASKS)),
            new Rule("*", "/api/v1/alarm", Set.of(ALARM)),
            new Rule("*", "/api/v1/message", Set.of(ALARM, APP_HOME, APP_MINE)),

            // 监管
            new Rule("*", "/api/v1/supervise", Set.of(SUP_WARNING)),

            // 质量
            new Rule("GET", "/api/v1/quality/overview", Set.of(SUP_QUALITY, SUP_OVERVIEW, DASHBOARD)),
            new Rule("*", "/api/v1/quality", Set.of(SUP_PESTICIDE)),

            // 报表
            new Rule("GET", "/api/v1/report", Set.of(REPORT, SUP_REPORT)),
            new Rule("POST", "/api/v1/report/exports", Set.of(REPORT, SUP_REPORT)),
            new Rule("*", "/api/v1/report", Set.of(REPORT)),
            new Rule("*", "/api/v1/screen", Set.of(SCREEN)),

            // 溯源
            new Rule("GET", "/api/v1/trace", Set.of(TRACE, SUP_TRACE, APP_TRACE, H5_TRACE)),
            new Rule("*", "/api/v1/trace", Set.of(TRACE)),

            // 系统
            new Rule("*", "/api/v1/system/audit-logs", Set.of(LOGS)),
            new Rule("*", "/api/v1/system/login-sessions", Set.of(WORKBENCH)),
            new Rule("*", "/api/v1/system/users", Set.of(USERS)),
            new Rule("*", "/api/v1/system/roles", Set.of(ROLES)),
            new Rule("GET", "/api/v1/system/permissions", Set.of(ROLES)),
            new Rule("*", "/api/v1/system/dict-types", Set.of(DICT)),
            new Rule("*", "/api/v1/system/dict-items", Set.of(DICT)),
            new Rule("*", "/api/v1/system/open-apis", Set.of(OPENAPI)),
            new Rule("*", "/api/v1/system/files", Set.of(FILES)),
            new Rule("*", "/api/v1/system/export-records", Set.of(REPORT, SUP_REPORT)),
            // 大屏配置属于大屏模块，不能落入 /system 的 USERS 兜底规则
            new Rule("*", "/api/v1/system/screen-config", Set.of(SCREEN)),
            new Rule("*", "/api/v1/system", Set.of(USERS)));

    private static final List<Rule> RULES = new ArrayList<>(RAW);

    static {
        RULES.sort(Comparator
                .comparingInt((Rule r) -> r.prefix().length()).reversed()
                .thenComparingInt(r -> "*".equals(r.method()) ? 1 : 0));
        for (Rule rule : RULES) {
            for (String module : rule.modules()) {
                if (!ALL.contains(module)) {
                    throw new IllegalStateException("未知权限模块键：" + module + "（规则 " + rule.prefix() + "）");
                }
            }
        }
    }

    public Optional<Set<String>> required(String method, String path) {
        for (Rule rule : RULES) {
            if (!"*".equals(rule.method()) && !rule.method().equalsIgnoreCase(method)) {
                continue;
            }
            if (matches(path, rule.prefix())) {
                return Optional.of(rule.modules());
            }
        }
        return Optional.empty();
    }

    private static boolean matches(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}
