package com.joel.iaimpbackend.common.security;

/**
 * 当前请求的登录用户上下文（ThreadLocal），由 AuthInterceptor 注入，
 * 供控制器读取 portal/account 等信息（例如改密时定位账号）。
 */
public final class CurrentUser {

    /**
     * 令牌解析出的登录用户。
     *
     * <p>{@code roleCode} 可能为空：2026-12-02 之前签发的旧令牌没有该字段，
     * 鉴权时会按 {@code portal} 兜底，保证老会话不掉线。
     */
    public record User(String portal, String account, String name, String role, String roleCode) {}

    private static final ThreadLocal<User> HOLDER = new ThreadLocal<>();

    private CurrentUser() {}

    public static void set(User user) {
        HOLDER.set(user);
    }

    public static User get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
