package com.joel.iaimpbackend.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.entity.OpenApi;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import com.joel.iaimpbackend.mapper.OpenApiMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 鉴权 + 授权拦截器。
 *
 * <p>流程：非 {@code /api/v1/**} 放行；CORS 预检放行；公开白名单放行（尽力解析令牌）；
 * 其余接口验签 → 查 {@link PermissionCatalog}（未登记默认 403）→ 模块不匹配 403。
 * 写操作在 afterCompletion 落一条 {@code auditLogs}（{@code logType=operation}）。
 */
public class AuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);

    private static final String READ_ONLY_ROLE_CODE = "SCREEN";
    private static final String READ_ONLY_ROLE_NAME = "只读大屏";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private static final Map<String, String> MODULE_NAMES = Map.ofEntries(
            Map.entry("farm", "农事管理"),
            Map.entry("farmer", "农户自助"),
            Map.entry("iot", "物联网"),
            Map.entry("control", "设备控制"),
            Map.entry("trace", "产品溯源"),
            Map.entry("supervise", "监管预警"),
            Map.entry("quality", "质量安全"),
            Map.entry("alarm", "告警"),
            Map.entry("message", "消息"),
            Map.entry("report", "报表"),
            Map.entry("screen", "大屏"),
            Map.entry("park", "园区"),
            Map.entry("system", "系统管理"));

    /** 公开白名单（方法, Ant 路径模式）——前后端同步 */
    private static final List<Map.Entry<String, String>> PUBLIC = List.of(
            Map.entry("POST", "/api/v1/auth/login"),
            Map.entry("POST", "/api/v1/auth/register"),
            Map.entry("GET", "/api/v1/park/overview"),
            Map.entry("GET", "/api/v1/system/info"),
            Map.entry("GET", "/api/v1/trace/codes/*"),
            Map.entry("GET", "/api/v1/trace/public/batches/*"));

    private final JwtService jwtService;
    private final PermissionCatalog permissionCatalog;
    private final RolePermissions rolePermissions;
    private final TokenRevocationService tokenRevocationService;
    private final AuditLogMapper auditLogMapper;
    private final OpenApiMapper openApiMapper;
    private final UserMapper userMapper;
    private final AntPathMatcher matcher = new AntPathMatcher();

    public AuthInterceptor(JwtService jwtService,
                           PermissionCatalog permissionCatalog,
                           RolePermissions rolePermissions,
                           TokenRevocationService tokenRevocationService,
                           AuditLogMapper auditLogMapper,
                           OpenApiMapper openApiMapper,
                           UserMapper userMapper) {
        this.jwtService = jwtService;
        this.permissionCatalog = permissionCatalog;
        this.rolePermissions = rolePermissions;
        this.tokenRevocationService = tokenRevocationService;
        this.auditLogMapper = auditLogMapper;
        this.openApiMapper = openApiMapper;
        this.userMapper = userMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (!path.startsWith("/api/v1/")) {
            return true;
        }

        Map<String, Object> payload = verify(request);
        if (isPublic(request.getMethod(), path)) {
            if (payload != null && !tokenRevocationService.isRevoked(payload)) {
                CurrentUser.set(toUser(payload));
            }
            return true;
        }

        if (payload == null) {
            // 无 JWT 时尝试 X-API-Key：仅放行「已登记且启用」的 method + path（登记行即授权）
            if (authenticateByApiKey(request)) {
                return true;
            }
            reject(response, HttpServletResponse.SC_UNAUTHORIZED, "未登录或登录已过期");
            return false;
        }
        if (tokenRevocationService.isRevoked(payload)) {
            reject(response, HttpServletResponse.SC_UNAUTHORIZED, "登录已失效，请重新登录");
            return false;
        }

        CurrentUser.User user = toUser(payload);
        CurrentUser.set(user);

        if (isReadOnly(user) && !"GET".equalsIgnoreCase(request.getMethod())) {
            reject(response, HttpServletResponse.SC_FORBIDDEN, "该账号为只读展示账号，不允许修改数据");
            return false;
        }

        Optional<Set<String>> required = permissionCatalog.required(request.getMethod(), path);
        if (required.isEmpty()) {
            log.warn("未登记的接口被访问：{} {}（已拒绝）", request.getMethod(), path);
            reject(response, HttpServletResponse.SC_FORBIDDEN, "该功能未配置访问权限");
            return false;
        }
        Set<String> allowed = required.get();
        if (allowed.isEmpty()) {
            return true;
        }
        Set<String> owned = rolePermissions.ofRoleCode(resolveRoleCode(user));
        if (owned.stream().noneMatch(allowed::contains)) {
            log.info("越权拦截 portal={} roleCode={} {} {} 需要 {} 实际 {}",
                    user.portal(), resolveRoleCode(user), request.getMethod(), path, allowed, owned);
            reject(response, HttpServletResponse.SC_FORBIDDEN, "当前账号无权访问该功能");
            return false;
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        try {
            appendAudit(request, response);
        } catch (Exception e) {
            log.warn("写操作审计日志失败：{} {} — {}", request.getMethod(),
                    request.getRequestURI(), e.getMessage());
        } finally {
            CurrentUser.clear();
        }
    }

    private void appendAudit(HttpServletRequest request, HttpServletResponse response) {
        if (!WRITE_METHODS.contains(request.getMethod().toUpperCase())) {
            return;
        }
        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/system/audit-logs")) {
            return;
        }
        CurrentUser.User user = CurrentUser.get();
        if (user == null || user.account() == null || user.account().isBlank()) {
            return;
        }
        AuditLog entry = new AuditLog();
        entry.setLogType("operation");
        entry.setAccountId(resolveAccountId(user));
        entry.setName(user.name() == null ? user.account() : user.name());
        entry.setAction(request.getMethod().toUpperCase() + " " + path);
        entry.setModule(moduleNameOf(path));
        entry.setIp(clientIp(request));
        entry.setTime(LocalDateTime.now());
        entry.setResult(response.getStatus() < 400 ? "成功" : "失败");
        entry.setDetail(truncate(request.getQueryString(), 255));
        auditLogMapper.insert(entry);
    }

    /** 审计行补操作人 id：按 portal + account 回查，失败不阻断审计写入。 */
    private Long resolveAccountId(CurrentUser.User user) {
        try {
            User entry = userMapper.selectOne(new LambdaQueryWrapper<User>()
                    .eq(User::getPortal, user.portal())
                    .eq(User::getAccount, user.account()));
            return entry == null ? null : entry.getId();
        } catch (Exception e) {
            log.warn("审计账号回查失败：{} — {}", user.account(), e.getMessage());
            return null;
        }
    }

    private static String moduleNameOf(String path) {
        String[] parts = path.split("/");
        String domain = parts.length > 3 ? parts[3] : "";
        return MODULE_NAMES.getOrDefault(domain, domain.isBlank() ? "未知" : domain);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null ? "" : remote;
    }

    /**
     * X-API-Key 鉴权：仅当登记行启用、方法相等、路径精确匹配时放行。
     * 登记行本身就是授权，因此该分支跳过模块权限（见 AGENTS §4.3）。
     */
    private boolean authenticateByApiKey(HttpServletRequest request) {
        String key = request.getHeader("X-API-Key");
        if (key == null || key.isBlank()) {
            return false;
        }
        OpenApi api = openApiMapper.selectOne(new LambdaQueryWrapper<OpenApi>()
                .eq(OpenApi::getKey, key.trim())
                .last("LIMIT 1"));
        if (api == null || !Boolean.TRUE.equals(api.getEnabled())) {
            return false;
        }
        if (api.getMethod() == null || !api.getMethod().equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        if (!normalizeRegisteredPath(api.getPath()).equals(request.getRequestURI())) {
            return false;
        }
        CurrentUser.set(new CurrentUser.User("openapi", api.getNo(), api.getName(), "开放接口", "OPENAPI"));
        return true;
    }

    /** 登记路径缺少 /api/v1 前缀时自动补齐（兼容早期演示数据 /open/weather） */
    private static String normalizeRegisteredPath(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String normalized = path.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.startsWith("/api/v1/")) {
            normalized = "/api/v1" + normalized;
        }
        return normalized;
    }

    private Map<String, Object> verify(HttpServletRequest request) {        String auth = request.getHeader("Authorization");
        String token = (auth != null && auth.startsWith("Bearer ")) ? auth.substring(7) : "";
        if (token.isBlank()) {
            return null;
        }
        return jwtService.verify(token);
    }

    private CurrentUser.User toUser(Map<String, Object> payload) {
        return new CurrentUser.User(
                str(payload.get("portal")),
                str(payload.get("account")),
                str(payload.get("name")),
                str(payload.get("role")),
                str(payload.get("roleCode")));
    }

    private static String resolveRoleCode(CurrentUser.User user) {
        String code = user.roleCode();
        return (code == null || code.isBlank()) ? RolePermissions.roleCodeOf(user.portal()) : code;
    }

    private static boolean isReadOnly(CurrentUser.User user) {
        return READ_ONLY_ROLE_CODE.equals(resolveRoleCode(user))
                || READ_ONLY_ROLE_NAME.equals(user.role());
    }

    private boolean isPublic(String method, String path) {
        for (Map.Entry<String, String> entry : PUBLIC) {
            if (entry.getKey().equalsIgnoreCase(method) && matcher.match(entry.getValue(), path)) {
                return true;
            }
        }
        return false;
    }

    private void reject(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(
                ("{\"code\":" + status + ",\"message\":\"" + message + "\",\"data\":null}")
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
