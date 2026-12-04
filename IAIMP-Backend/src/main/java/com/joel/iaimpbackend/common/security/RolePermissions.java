package com.joel.iaimpbackend.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.entity.Role;
import com.joel.iaimpbackend.entity.RolePermission;
import com.joel.iaimpbackend.mapper.RoleMapper;
import com.joel.iaimpbackend.mapper.RolePermissionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色 → 权限模块集合。
 *
 * <p>数据来源：{@code role_permissions} 表（{@code role_id} 关联 {@code roles.id}），
 * 按 {@code roles.code} 索引。门户到角色编码的固定映射见 {@link #roleCodeOf(String)}。
 *
 * <p>读取失败或库里没有该角色时回落到 {@link #DEFAULTS}，避免一次数据问题把整站锁成 403。
 */
@Component
public class RolePermissions {

    private static final Logger log = LoggerFactory.getLogger(RolePermissions.class);

    /** 代码内置兜底表：与 roles / role_permissions 初始数据保持一致 */
    private static final Map<String, Set<String>> DEFAULTS = Map.of(
            "ADMIN", Set.of(
                    Permissions.DASHBOARD, Permissions.IOT, Permissions.CONTROL, Permissions.FARM,
                    Permissions.TRACE, Permissions.GIS, Permissions.ALARM, Permissions.REPORT,
                    Permissions.SCREEN),
            "OPS", Set.of(
                    Permissions.WORKBENCH, Permissions.USERS, Permissions.ROLES,
                    Permissions.DEVICE_ACCESS, Permissions.DICT, Permissions.LOGS, Permissions.BACKUP,
                    Permissions.OPENAPI, Permissions.FILES),
            "SUPERVISE", Set.of(
                    Permissions.SUP_OVERVIEW, Permissions.SUP_QUALITY, Permissions.SUP_TRACE,
                    Permissions.SUP_PESTICIDE, Permissions.SUP_WARNING, Permissions.SUP_REPORT),
            "FARMER", Set.of(
                    Permissions.APP_HOME, Permissions.APP_TASKS, Permissions.APP_ENV,
                    Permissions.APP_DEVICE, Permissions.APP_TRACE, Permissions.APP_PLOT,
                    Permissions.APP_MINE),
            "GUEST", Set.of(Permissions.H5_TRACE),
            "SCREEN", Set.of(
                    Permissions.SCREEN, Permissions.IOT, Permissions.FARM,
                    Permissions.TRACE, Permissions.ALARM));

    private final RoleMapper roleMapper;
    private final RolePermissionMapper rolePermissionMapper;

    private volatile Map<String, Set<String>> cache;

    public RolePermissions(RoleMapper roleMapper, RolePermissionMapper rolePermissionMapper) {
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
    }

    /** 门户 → 角色编码（固定 1:1，新增门户时同步这里） */
    public static String roleCodeOf(String portal) {
        if (portal == null) {
            return "GUEST";
        }
        return switch (portal) {
            case "admin" -> "ADMIN";
            case "ops" -> "OPS";
            case "sup" -> "SUPERVISE";
            case "app" -> "FARMER";
            default -> "GUEST";
        };
    }

    public Set<String> ofRoleCode(String roleCode) {
        Map<String, Set<String>> snapshot = cache;
        if (snapshot == null) {
            snapshot = load();
            cache = snapshot;
        }
        return snapshot.getOrDefault(roleCode, DEFAULTS.getOrDefault(roleCode, Set.of()));
    }

    public Set<String> ofPortal(String portal) {
        return ofRoleCode(roleCodeOf(portal));
    }

    /** 角色权限被修改后主动失效缓存 */
    public void invalidate() {
        cache = null;
    }

    private Map<String, Set<String>> load() {
        Map<String, Set<String>> result = new java.util.HashMap<>(DEFAULTS);
        try {
            List<Role> roles = roleMapper.selectList(null);
            for (Role role : roles) {
                if (role.getCode() == null || role.getCode().isBlank()) {
                    continue;
                }
                List<RolePermission> perms = rolePermissionMapper.selectList(
                        new LambdaQueryWrapper<RolePermission>()
                                .eq(RolePermission::getRoleId, role.getId()));
                Set<String> modules = new LinkedHashSet<>();
                for (RolePermission p : perms) {
                    String key = p.getPermission();
                    if (key == null || key.isBlank()) {
                        continue;
                    }
                    if (Permissions.ALL.contains(key)) {
                        modules.add(key);
                    } else {
                        log.warn("忽略未知权限键 {}（角色 {}）", key, role.getCode());
                    }
                }
                if (modules.isEmpty()) {
                    log.warn("角色 {} 的权限为空，沿用内置默认权限 {}", role.getCode(),
                            DEFAULTS.getOrDefault(role.getCode(), Set.of()));
                    continue;
                }
                result.put(role.getCode(), modules);
            }
        } catch (Exception ex) {
            log.warn("读取角色权限失败，使用内置默认表：{}", ex.getMessage());
        }
        return Map.copyOf(result);
    }
}
