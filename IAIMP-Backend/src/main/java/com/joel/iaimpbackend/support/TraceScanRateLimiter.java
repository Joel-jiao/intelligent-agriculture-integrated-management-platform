package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 公开扫码限流：按「IP + 溯源码」做固定窗口计数。
 *
 * <p>计数保存在单实例内存：重启清零、多实例不共享；如需跨实例需引入 Redis。
 * 不存在的溯源码同样计数（防枚举），超限直接 429 且不产生业务副作用。
 */
@Component
public class TraceScanRateLimiter {

    /** 内存 key 上限，超过后清理过期窗口，避免无界增长 */
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final boolean enabled;
    private final int maxRequests;
    private final long windowMillis;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public TraceScanRateLimiter(
            @Value("${app.trace.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.trace.rate-limit.max-requests:60}") int maxRequests,
            @Value("${app.trace.rate-limit.window-seconds:60}") long windowSeconds) {
        this.enabled = enabled;
        this.maxRequests = maxRequests;
        this.windowMillis = Math.max(1, windowSeconds) * 1000L;
    }

    public void check(String ip, String code) {
        if (!enabled || maxRequests <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (windows.size() > MAX_TRACKED_KEYS) {
            purgeExpired(now);
        }
        Window window = windows.computeIfAbsent(key(ip, code), ignored -> new Window(now));
        if (!window.hit(now, windowMillis, maxRequests)) {
            throw ApiException.tooManyRequests("扫码过于频繁，请稍后再试");
        }
    }

    private void purgeExpired(long now) {
        windows.entrySet().removeIf(entry -> now - entry.getValue().start() >= windowMillis);
    }

    private static String key(String ip, String code) {
        return (ip == null || ip.isBlank() ? "unknown" : ip) + "|" + (code == null ? "" : code);
    }

    private static final class Window {

        private long start;
        private int count;

        private Window(long start) {
            this.start = start;
        }

        synchronized boolean hit(long now, long windowMillis, int maxRequests) {
            if (now - start >= windowMillis) {
                start = now;
                count = 0;
            }
            count++;
            return count <= maxRequests;
        }

        synchronized long start() {
            return start;
        }
    }
}
