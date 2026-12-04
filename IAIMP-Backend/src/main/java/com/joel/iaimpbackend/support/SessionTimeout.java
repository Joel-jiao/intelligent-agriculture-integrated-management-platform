package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;

/**
 * 会话超时（{@code users.sessionTimeout}，分钟）的取值范围与写入校验。
 *
 * <p>为什么写入侧必须挡住 {@code <= 0}：签发链路（{@code AuthService.sessionTimeoutMs} /
 * {@code JwtService.sign}）对 0 与负数不报错，而是静默回落到全局默认 12 小时，
 * 库内值会与实际令牌有效期不一致。
 *
 * <p>{@code /system/me} 与 {@code /system/users} 共用本类，避免两处范围常量漂移。
 */
public final class SessionTimeout {

    /** 允许范围：5 分钟 ~ 30 天 */
    public static final int MIN = 5;
    public static final int MAX = 43200;

    private SessionTimeout() {
    }

    /** 校验 JSON 值：只接受整数且落在 [{@link #MIN}, {@link #MAX}]，其余类型与越界一律 400 */
    public static Integer validate(Object value, String field) {
        if (value instanceof Integer number && number >= MIN && number <= MAX) {
            return number;
        }
        throw ApiException.badRequest(field + " 必须是 " + MIN + " ~ " + MAX + " 之间的整数（分钟）");
    }

    /** 校验实体字段：{@code null} 视为「不修改」，直接返回 null；其余同 {@link #validate} */
    public static Integer validateOrNull(Integer value, String field) {
        return value == null ? null : validate(value, field);
    }
}
