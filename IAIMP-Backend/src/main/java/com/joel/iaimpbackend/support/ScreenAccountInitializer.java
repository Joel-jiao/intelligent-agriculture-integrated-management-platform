package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.security.RolePermissions;
import com.joel.iaimpbackend.entity.Role;
import com.joel.iaimpbackend.entity.RolePermission;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.RoleMapper;
import com.joel.iaimpbackend.mapper.RolePermissionMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 大屏只读账号幂等初始化：确保角色 {@code SCREEN} 与账号 {@code screen} 存在。
 */
@Component
public class ScreenAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ScreenAccountInitializer.class);

    private static final String ROLE_CODE = "SCREEN";
    private static final String ROLE_NAME = "只读大屏";
    private static final String ACCOUNT = "screen";
    private static final Set<String> MODULES = Set.of("screen", "iot", "farm", "trace", "alarm", "control");

    private static final String PASSWORD_ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*";
    private static final java.security.SecureRandom SECURE_RANDOM = new java.security.SecureRandom();

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final PasswordEncoder passwordEncoder;
    private final RolePermissions rolePermissions;
    private final boolean enabled;
    private final String initialPassword;

    public ScreenAccountInitializer(UserMapper userMapper,
                                    RoleMapper roleMapper,
                                    RolePermissionMapper rolePermissionMapper,
                                    PasswordEncoder passwordEncoder,
                                    RolePermissions rolePermissions,
                                    @Value("${app.screen.enabled:true}") boolean enabled,
                                    @Value("${app.screen.password:}") String initialPassword) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.passwordEncoder = passwordEncoder;
        this.rolePermissions = rolePermissions;
        this.enabled = enabled;
        this.initialPassword = initialPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("app.screen.enabled=false，跳过大屏账号初始化");
            return;
        }
        try {
            ensureRole();
            ensureAccount();
        } catch (Exception ex) {
            log.warn("大屏账号初始化失败：{}", ex.getMessage());
        }
    }

    private void ensureRole() {
        Role role = roleMapper.selectOne(
                new LambdaQueryWrapper<Role>().eq(Role::getCode, ROLE_CODE));
        if (role == null) {
            role = new Role();
            role.setName(ROLE_NAME);
            role.setCode(ROLE_CODE);
            role.setDescription("指挥中心大屏常驻只读账号，仅用于展示，不允许修改任何数据");
            roleMapper.insert(role);
            log.info("已创建只读角色：{}", ROLE_NAME);
        }
        repairPermissions(role);
    }

    private void repairPermissions(Role role) {
        List<RolePermission> existing = rolePermissionMapper.selectList(
                new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, role.getId()));
        Set<String> current = new LinkedHashSet<>();
        for (RolePermission p : existing) {
            if (p.getPermission() != null && !p.getPermission().isBlank()) {
                current.add(p.getPermission());
            }
        }
        if (current.containsAll(MODULES)) {
            return;
        }
        Set<String> merged = new LinkedHashSet<>(current);
        merged.addAll(MODULES);
        for (String module : merged) {
            if (!current.contains(module)) {
                RolePermission p = new RolePermission();
                p.setRoleId(role.getId());
                p.setPermission(module);
                rolePermissionMapper.insert(p);
            }
        }
        rolePermissions.invalidate();
        log.info("已修复只读角色权限：{} → {}", current, merged);
    }

    private void ensureAccount() {
        Long exists = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getAccount, ACCOUNT));
        if (exists != null && exists > 0) {
            return;
        }
        Role role = roleMapper.selectOne(
                new LambdaQueryWrapper<Role>().eq(Role::getCode, ROLE_CODE));
        User user = new User();
        user.setPortal("admin");
        user.setAccount(ACCOUNT);
        user.setName("大屏展示");
        user.setRoleId(role == null ? null : role.getId());
        user.setStatus("启用");
        user.setPlotScope("系统全部");
        boolean generated = initialPassword == null || initialPassword.isBlank();
        String password = generated ? generatePassword() : initialPassword;
        user.setPassword(passwordEncoder.encode(password));
        userMapper.insert(user);
        if (generated) {
            log.warn("已创建大屏只读账号：{}，本次随机初始密码 {}（仅打印一次，请登录后立即修改）", ACCOUNT, password);
        } else {
            log.info("已创建大屏只读账号：{}（初始密码来自 app.screen.password）", ACCOUNT);
        }
    }

    private static String generatePassword() {
        StringBuilder password = new StringBuilder(14);
        for (int i = 0; i < 14; i++) {
            password.append(PASSWORD_ALPHABET.charAt(SECURE_RANDOM.nextInt(PASSWORD_ALPHABET.length())));
        }
        return password.toString();
    }
}
