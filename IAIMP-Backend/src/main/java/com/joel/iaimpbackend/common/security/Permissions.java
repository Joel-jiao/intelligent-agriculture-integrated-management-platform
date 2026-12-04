package com.joel.iaimpbackend.common.security;

import java.util.Set;

/**
 * 权限模块键（前后端共用同一套命名，与菜单/路由一一对应）。
 *
 * <p>一个键代表「一个业务模块」的访问权，而不是 read/write 粒度：
 * 现有 4 个门户的写操作都在有读权限的页面内发生，按模块授权足够表达现状；
 * 需要更细粒度时再拆成 {@code farm:write} 这类子键。
 */
public final class Permissions {

    public static final String DASHBOARD = "dashboard";
    public static final String IOT = "iot";
    public static final String CONTROL = "control";
    public static final String FARM = "farm";
    public static final String TRACE = "trace";
    public static final String GIS = "gis";
    public static final String ALARM = "alarm";
    public static final String REPORT = "report";
    public static final String SCREEN = "screen";

    public static final String WORKBENCH = "workbench";
    public static final String USERS = "users";
    public static final String ROLES = "roles";
    public static final String TENANTS = "tenants";
    public static final String DEVICE_ACCESS = "device-access";
    public static final String DICT = "dict";
    public static final String LOGS = "logs";
    public static final String BACKUP = "backup";
    public static final String OPENAPI = "openapi";
    public static final String FILES = "files";

    public static final String SUP_OVERVIEW = "sup-overview";
    public static final String SUP_QUALITY = "sup-quality";
    public static final String SUP_TRACE = "sup-trace";
    public static final String SUP_PESTICIDE = "sup-pesticide";
    public static final String SUP_WARNING = "sup-warning";
    public static final String SUP_REPORT = "sup-report";

    public static final String APP_HOME = "app-home";
    public static final String APP_TASKS = "app-tasks";
    public static final String APP_ENV = "app-env";
    public static final String APP_DEVICE = "app-device";
    public static final String APP_TRACE = "app-trace";
    public static final String APP_PLOT = "app-plot";
    public static final String APP_MINE = "app-mine";

    public static final String H5_TRACE = "h5-trace";

    /** 全部合法模块键，用于启动自检（防止拼写错误导致权限永不命中）。 */
    public static final Set<String> ALL = Set.of(
            DASHBOARD, IOT, CONTROL, FARM, TRACE, GIS, ALARM, REPORT, SCREEN,
            WORKBENCH, USERS, ROLES, TENANTS, DEVICE_ACCESS, DICT, LOGS, BACKUP, OPENAPI, FILES,
            SUP_OVERVIEW, SUP_QUALITY, SUP_TRACE, SUP_PESTICIDE, SUP_WARNING, SUP_REPORT,
            APP_HOME, APP_TASKS, APP_ENV, APP_DEVICE, APP_TRACE, APP_PLOT, APP_MINE,
            H5_TRACE);

    private Permissions() {}
}
