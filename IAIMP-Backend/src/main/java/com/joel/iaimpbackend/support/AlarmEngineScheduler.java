package com.joel.iaimpbackend.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 告警引擎调度入口：按固定间隔调用 {@link AlarmEngine#scanOnce()}。
 *
 * <p>单实例内存调度，无分布式锁；{@code app.alarm.engine.enabled=false} 可整体关闭。
 */
@Component
@ConditionalOnProperty(name = "app.alarm.engine.enabled", havingValue = "true", matchIfMissing = true)
public class AlarmEngineScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlarmEngineScheduler.class);

    private final AlarmEngine engine;

    public AlarmEngineScheduler(AlarmEngine engine) {
        this.engine = engine;
    }

    @Scheduled(fixedDelayString = "${app.alarm.engine.interval-ms:60000}",
            initialDelayString = "${app.alarm.engine.initial-delay-ms:30000}")
    public void run() {
        try {
            engine.scanOnce();
        } catch (Exception ex) {
            log.warn("告警引擎调度执行失败：{}", ex.getMessage());
        }
    }
}
