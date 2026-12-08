package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.joel.iaimpbackend.entity.EnvReading;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 环境读数实时推送注册表（SSE）。
 *
 * <p>订阅时固化数据范围：农户只收到本人地块事件，admin/ops 收到全部；发送失败立即移除。
 * 注册表是进程内内存，多实例部署时每个实例只推本实例的订阅者（单实例假设）。
 */
@Component
public class EnvStreamHub {

    private static final Logger log = LoggerFactory.getLogger(EnvStreamHub.class);

    private record Subscriber(long id, SseEmitter emitter, Set<Long> plotScope) {}

    private final Map<Long, Subscriber> subscribers = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final ObjectMapper mapper;

    public EnvStreamHub(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public long subscribe(SseEmitter emitter, Set<Long> plotScope) {
        long id = sequence.incrementAndGet();
        subscribers.put(id, new Subscriber(id, emitter, plotScope));
        Runnable remove = () -> subscribers.remove(id);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        return id;
    }

    public int size() {
        return subscribers.size();
    }

    public void sendReady(SseEmitter emitter, Set<Long> plotScope) {
        String scope = plotScope == null ? "all" : plotScope.toString();
        try {
            emitter.send(SseEmitter.event().name("ready").data(scope));
        } catch (Exception ex) {
            log.debug("SSE ready 事件发送失败：{}", ex.getMessage());
        }
    }

    public void broadcast(EnvReading reading) {
        if (reading == null || subscribers.isEmpty()) {
            return;
        }
        String json;
        try {
            json = mapper.writeValueAsString(reading);
        } catch (Exception ex) {
            log.warn("环境读数序列化失败：{}", ex.getMessage());
            return;
        }
        for (Subscriber subscriber : subscribers.values()) {
            if (subscriber.plotScope() != null && !subscriber.plotScope().contains(reading.getPlotId())) {
                continue;
            }
            try {
                subscriber.emitter().send(SseEmitter.event()
                        .name("env")
                        .id(String.valueOf(reading.getId()))
                        .data(json));
            } catch (Exception ex) {
                drop(subscriber);
            }
        }
    }

    /** 心跳：SSE 注释帧，顺便清理已断开的连接。 */
    @Scheduled(fixedDelayString = "${app.sse.heartbeat-ms:15000}")
    public void heartbeat() {
        for (Subscriber subscriber : subscribers.values()) {
            try {
                subscriber.emitter().send(SseEmitter.event().comment("ping"));
            } catch (Exception ex) {
                drop(subscriber);
            }
        }
    }

    /** 客户端断开：仅移除订阅；响应已不可写，不要再调用 complete 触发二次写。 */
    private void drop(Subscriber subscriber) {
        subscribers.remove(subscriber.id());
    }

    @PreDestroy
    public void completeAll() {
        for (Subscriber subscriber : subscribers.values()) {
            try {
                subscriber.emitter().complete();
            } catch (Exception ignored) {
                // 连接已断开时忽略
            }
        }
        subscribers.clear();
    }
}
