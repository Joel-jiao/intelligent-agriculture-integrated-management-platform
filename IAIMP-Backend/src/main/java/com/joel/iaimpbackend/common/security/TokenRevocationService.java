package com.joel.iaimpbackend.common.security;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 令牌吊销登记（内存态，单实例语义）。
 *
 * <p>JWT 本身无状态、不可主动作废，此前「改密 / 停用 / 登出」之后旧令牌仍有效直到 12 小时过期。
 * 这里维护两类登记：
 * <ol>
 *   <li>{@code revokedJti}：单条令牌（登出）——按 jti 精确作废；</li>
 *   <li>{@code accountRevokedBefore}：某账号在时间点之后签发的令牌才有效（改密 / 停用）
 *       ——旧令牌 {@code iat} 早于该时间点即视为失效。</li>
 * </ol>
 *
 * <p>多实例部署时需换成 Redis；单实例下内存登记与登录失败限流一致，已满足当前验收。
 */
@Service
public class TokenRevocationService {

    private final Set<String> revokedJti = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> accountRevokedBefore = new ConcurrentHashMap<>();

    /** 登出：作废单条令牌 */
    public void revokeJti(String jti) {
        if (jti != null && !jti.isBlank()) {
            revokedJti.add(jti);
        }
    }

    /** 改密 / 停用：作废该账号在此之前签发的所有令牌 */
    public void revokeAccount(String account) {
        if (account != null && !account.isBlank()) {
            accountRevokedBefore.put(account, System.currentTimeMillis());
        }
    }

    /** 判断令牌 payload 是否已被吊销 */
    public boolean isRevoked(Map<String, Object> payload) {
        if (payload == null) {
            return true;
        }
        Object jti = payload.get("jti");
        if (jti != null && revokedJti.contains(jti.toString())) {
            return true;
        }
        Object account = payload.get("account");
        Long revokedBefore = accountRevokedBefore.get(account == null ? "" : account.toString());
        if (revokedBefore == null) {
            return false;
        }
        Object iat = payload.get("iat");
        long issuedAt = iat instanceof Number ? ((Number) iat).longValue() : 0L;
        return issuedAt < revokedBefore;
    }
}
