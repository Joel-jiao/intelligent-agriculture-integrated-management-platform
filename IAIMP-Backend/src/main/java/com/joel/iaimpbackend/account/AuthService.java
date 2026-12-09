package com.joel.iaimpbackend.account;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.account.dto.LoginResponse;
import com.joel.iaimpbackend.account.dto.RegisterResponse;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.common.security.JwtService;
import com.joel.iaimpbackend.common.security.Permissions;
import com.joel.iaimpbackend.common.security.RolePermissions;
import com.joel.iaimpbackend.common.security.TokenRevocationService;
import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.entity.Role;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.RoleMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.LoginAlertWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 认证服务：登录（校验 {@code users} + 签发 JWT + 写登录审计）、注册、改密、登出。
 */
@Service
public class AuthService {

    /** 注意：方法内已有局部变量 {@code log}（AuditLog），logger 字段不能同名，否则会被遮蔽 */
    private static final Logger LOGGER = LoggerFactory.getLogger(AuthService.class);

    private static final Map<String, String> PORTAL_NAMES = Map.of(
            "admin", "管理员端",
            "ops", "运维端",
            "sup", "监管端",
            "app", "农户端");

    private static final String PORTAL_APP = "app";
    private static final String ROLE_FARMER = "农户";
    private static final String ROLE_CODE_FARMER = "FARMER";
    private static final int MIN_REGISTER_PASSWORD_LENGTH = 8;
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile("[A-Za-z0-9_]{4,20}");

    private static final Map<String, String> FALLBACK_ROLES = Map.of(
            "农户", ROLE_CODE_FARMER,
            "园区管理员", "ADMIN",
            "运维", "OPS",
            "监管人员", "SUPERVISE",
            "大屏展示", "SCREEN",
            "只读大屏", "SCREEN",
            "访客", "GUEST");

    private record RoleSpec(String name, String code, String portal) {}

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final LoginAuditWriter loginAuditWriter;
    private final LoginAlertWriter loginAlertWriter;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RolePermissions rolePermissions;
    private final TokenRevocationService tokenRevocationService;

    private static final int MAX_FAILURES = 5;
    private static final long WINDOW_MS = 10 * 60 * 1000L;
    private static final long LOCK_MS = 10 * 60 * 1000L;

    private record Attempt(int failures, long lastFailAt, long lockedUntil) {}

    private final Map<String, Attempt> attempts = new java.util.concurrent.ConcurrentHashMap<>();

    public AuthService(UserMapper userMapper,
                       RoleMapper roleMapper,
                       LoginAuditWriter loginAuditWriter,
                       LoginAlertWriter loginAlertWriter,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       RolePermissions rolePermissions,
                       TokenRevocationService tokenRevocationService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.loginAuditWriter = loginAuditWriter;
        this.loginAlertWriter = loginAlertWriter;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rolePermissions = rolePermissions;
        this.tokenRevocationService = tokenRevocationService;
    }

    @Transactional
    public LoginResponse login(String portal, String account, String password, String ip) {
        String key = portal + ":" + (account == null ? "" : account);
        assertNotLocked(key);

        User entry = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPortal, portal)
                .eq(User::getAccount, account));

        if (entry == null
                || !"启用".equals(entry.getStatus())
                || !passwordEncoder.matches(password == null ? "" : password, entry.getPassword())) {
            if (entry != null) {
                appendLoginLog(entry, "密码错误", "失败", ip);
            } else {
                // 账号不存在：没有 users 行，accountId 留空、name 记尝试的账号
                appendLoginLog(null, account, portal, "登录失败（账号不存在）", "失败", ip);
            }
            recordFailure(key);
            throw ApiException.unauthorized("账号或密码错误");
        }

        attempts.remove(key);
        Role role = entry.getRoleId() == null ? null : roleMapper.selectById(entry.getRoleId());
        String roleCode = role != null && role.getCode() != null && !role.getCode().isBlank()
                ? role.getCode() : RolePermissions.roleCodeOf(entry.getPortal());
        String roleName = role != null && role.getName() != null ? role.getName()
                : entry.getPortal() == null ? "" : entry.getPortal();
        long ttlMs = sessionTimeoutMs(entry);
        String token = jwtService.sign(entry.getPortal(), entry.getAccount(),
                entry.getName(), roleName, roleCode, ttlMs);
        // 必须在写本次登录审计之前比对上一次成功登录的 IP；失败只 WARN，不影响登录。
        try {
            loginAlertWriter.remind(entry.getId(), entry.getAccount(), ip);
        } catch (Exception ex) {
            LOGGER.warn("异地登录提醒写入失败（不影响登录）：{}", ex.getMessage());
        }
        appendLoginLog(entry, "登录系统", "成功", ip);
        List<String> permissions = rolePermissions.ofRoleCode(roleCode).stream().sorted().toList();
        return new LoginResponse(token, new LoginResponse.SessionUser(
                entry.getPortal(), entry.getAccount(), entry.getName(), roleName,
                roleCode, permissions));
    }

    @Transactional
    public RegisterResponse register(String account, String password, String name, String phone, String role) {
        String acc = account == null ? "" : account.trim();
        String nm = name == null ? "" : name.trim();
        String pwd = password == null ? "" : password;
        String tel = phone == null ? "" : phone.trim();

        if (!ACCOUNT_PATTERN.matcher(acc).matches()) {
            throw ApiException.badRequest("账号需为 4-20 位字母、数字或下划线");
        }
        if (nm.isEmpty() || nm.length() > 32) {
            throw ApiException.badRequest("姓名不能为空且不超过 32 个字符");
        }
        if (pwd.length() < MIN_REGISTER_PASSWORD_LENGTH) {
            throw ApiException.badRequest("密码长度不能少于 " + MIN_REGISTER_PASSWORD_LENGTH + " 位");
        }
        if (tel.length() > 32) {
            throw ApiException.badRequest("手机号长度不能超过 32 个字符");
        }

        RoleSpec spec = resolveRole(role);
        if (!publicRegistrationAllowed(spec.code())) {
            assertCanManageUsers();
        }

        Long exists = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getAccount, acc));
        if (exists != null && exists > 0) {
            throw ApiException.badRequest("账号 " + acc + " 已存在");
        }

        Role roleEntity = findRoleByCode(spec.code());
        User user = new User();
        user.setAccount(acc);
        user.setName(nm);
        user.setPassword(passwordEncoder.encode(pwd));
        user.setPortal(spec.portal());
        user.setRoleId(roleEntity == null ? null : roleEntity.getId());
        user.setPhone(tel.isEmpty() ? "—" : tel);
        user.setPlotScope(plotScopeOf(spec.portal()));
        user.setStatus("启用");
        user.setCreatedAt(LocalDate.now());
        userMapper.insert(user);

        return new RegisterResponse(acc, nm, spec.portal());
    }

    static boolean publicRegistrationAllowed(String roleCode) {
        return ROLE_CODE_FARMER.equals(roleCode);
    }

    private void assertCanManageUsers() {
        CurrentUser.User current = CurrentUser.get();
        if (current == null) {
            throw ApiException.forbidden("匿名只能注册农户账号；其他角色请先以运维账号登录");
        }
        String code = (current.roleCode() == null || current.roleCode().isBlank())
                ? RolePermissions.roleCodeOf(current.portal())
                : current.roleCode();
        if (!rolePermissions.ofRoleCode(code).contains(Permissions.USERS)) {
            throw ApiException.forbidden("当前账号无权注册其他角色（需要用户管理权限）");
        }
    }

    private RoleSpec resolveRole(String requested) {
        String wanted = requested == null ? "" : requested.trim();
        if (wanted.isEmpty()) {
            return new RoleSpec(ROLE_FARMER, ROLE_CODE_FARMER, PORTAL_APP);
        }
        try {
            List<Role> roles = roleMapper.selectList(null);
            for (Role role : roles) {
                if (role.getCode() == null || role.getCode().isBlank()) {
                    continue;
                }
                if (wanted.equals(role.getName()) || wanted.equalsIgnoreCase(role.getCode())) {
                    String display = role.getName() == null || role.getName().isBlank()
                            ? wanted : role.getName();
                    return new RoleSpec(display, role.getCode(), portalOf(role.getCode(), display));
                }
            }
        } catch (Exception ignored) {
            // roles 表不可读时走内置兜底
        }
        String code = FALLBACK_ROLES.get(wanted);
        if (code == null) {
            String upper = wanted.toUpperCase();
            for (Map.Entry<String, String> entry : FALLBACK_ROLES.entrySet()) {
                if (entry.getValue().equals(upper)) {
                    return new RoleSpec(entry.getKey(), entry.getValue(),
                            portalOf(entry.getValue(), entry.getKey()));
                }
            }
        }
        if (code == null) {
            throw ApiException.badRequest("角色不存在：" + wanted);
        }
        return new RoleSpec(wanted, code, portalOf(code, wanted));
    }

    static String portalOf(String roleCode, String roleName) {
        return switch (roleCode) {
            case "ADMIN", "SCREEN" -> "admin";
            case "OPS" -> "ops";
            case "SUPERVISE" -> "sup";
            case "FARMER" -> PORTAL_APP;
            default -> {
                String name = roleName == null ? "" : roleName;
                if (name.contains("监管")) yield "sup";
                if (name.contains("运维")) yield "ops";
                if (name.contains("农户") || name.contains("农场")) yield PORTAL_APP;
                yield "admin";
            }
        };
    }

    private static String plotScopeOf(String portal) {
        return switch (portal) {
            case PORTAL_APP -> "待分配";
            case "sup" -> "璧山区辖区";
            default -> "系统全部";
        };
    }

    private long sessionTimeoutMs(User entry) {
        Integer minutes = entry.getSessionTimeout();
        if (minutes != null && minutes > 0) {
            return minutes * 60_000L;
        }
        // 写入侧（/system/me 与 /system/users）已校验范围，这里只做兜底并留痕，不再静默
        LOGGER.warn("账号 {} 的 sessionTimeout={} 非法，本次登录回落全局默认 12 小时",
                entry.getAccount(), minutes);
        return 12 * 60 * 60 * 1000L;
    }

    @Transactional
    public void changePassword(CurrentUser.User user, String oldPassword, String newPassword) {
        if (user == null || user.portal() == null || user.account() == null) {
            throw ApiException.unauthorized("未登录或登录已过期");
        }
        String next = newPassword == null ? "" : newPassword;
        if (next.length() < 6) {
            throw ApiException.badRequest("新密码长度不能少于 6 位");
        }
        User entry = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPortal, user.portal())
                .eq(User::getAccount, user.account()));
        if (entry == null) {
            throw ApiException.notFound("账号不存在");
        }
        if (!passwordEncoder.matches(oldPassword == null ? "" : oldPassword, entry.getPassword())) {
            throw ApiException.badRequest("原密码错误");
        }
        entry.setPassword(passwordEncoder.encode(next));
        userMapper.updateById(entry);
        tokenRevocationService.revokeAccount(user.account());
    }

    public void logout(String token, String ip) {
        if (token == null || token.isBlank()) {
            return;
        }
        Map<String, Object> payload = jwtService.verify(token);
        if (payload == null) {
            return;
        }
        Object jti = payload.get("jti");
        tokenRevocationService.revokeJti(jti == null ? null : jti.toString());
        appendLogoutLog(CurrentUser.get(), ip);
    }

    /** 退出审计：与登录行同构（logType=login），accountId 按 portal + account 回查。 */
    private void appendLogoutLog(CurrentUser.User user, String ip) {
        if (user == null || user.portal() == null || user.account() == null) {
            return;
        }
        Long accountId = null;
        try {
            User entry = userMapper.selectOne(new LambdaQueryWrapper<User>()
                    .eq(User::getPortal, user.portal())
                    .eq(User::getAccount, user.account()));
            accountId = entry == null ? null : entry.getId();
        } catch (Exception ignored) {
            // 查不到用户不影响登出
        }
        String name = user.name() == null || user.name().isBlank() ? user.account() : user.name();
        appendLoginLog(accountId, name, user.portal(), "退出登录", "成功", ip);
    }

    private void assertNotLocked(String key) {
        Attempt attempt = attempts.get(key);
        if (attempt == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (attempt.lockedUntil() > now) {
            long seconds = Math.max(1, (attempt.lockedUntil() - now) / 1000);
            throw ApiException.tooManyRequests(
                    "登录失败次数过多，请 " + ((seconds + 59) / 60) + " 分钟后再试");
        }
        if (now - attempt.lastFailAt() > WINDOW_MS) {
            attempts.remove(key);
        }
    }

    private void recordFailure(String key) {
        long now = System.currentTimeMillis();
        attempts.compute(key, (k, previous) -> {
            int failures = (previous == null || now - previous.lastFailAt() > WINDOW_MS)
                    ? 0 : previous.failures();
            failures += 1;
            long lockedUntil = failures >= MAX_FAILURES ? now + LOCK_MS : 0L;
            return new Attempt(failures, now, lockedUntil);
        });
        if (attempts.size() > 2000) {
            attempts.entrySet().removeIf(e -> now - e.getValue().lastFailAt() > WINDOW_MS);
        }
    }

    private Role findRoleByCode(String code) {
        return roleMapper.selectOne(new LambdaQueryWrapper<Role>().eq(Role::getCode, code));
    }

    private void appendLoginLog(User entry, String action, String result, String ip) {
        appendLoginLog(entry.getId(), entry.getName(), entry.getPortal(), action, result, ip);
    }

    /**
     * 写一条登录审计（独立事务，失败不阻塞登录）。
     *
     * <p>{@code accountId} 为 null 表示账号不存在；此时 {@code name} 记尝试的账号串。
     */
    private void appendLoginLog(Long accountId, String name, String portal, String action,
                                String result, String ip) {
        try {
            AuditLog log = new AuditLog();
            log.setLogType("login");
            log.setAccountId(accountId);
            log.setName(name);
            log.setAction(action);
            log.setModule(PORTAL_NAMES.getOrDefault(portal, portal));
            log.setIp(ip == null || ip.isBlank() ? "127.0.0.1" : ip);
            log.setTime(LocalDateTime.now());
            log.setResult(result);
            loginAuditWriter.write(log);
        } catch (Exception ignored) {
            // 登录日志写入失败不阻塞登录流程
        }
    }
}
