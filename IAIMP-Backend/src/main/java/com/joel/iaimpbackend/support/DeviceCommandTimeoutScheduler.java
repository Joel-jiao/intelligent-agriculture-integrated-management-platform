package com.joel.iaimpbackend.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 命令超时扫描：把长时间「已下发」未回执的命令置「超时」并补写失败日志。
 *
 * <p>单实例内存调度（多实例会重复扫描，但乐观锁 + 状态机保证终态只落一次）；
 * {@code app.command.timeout-enabled=false} 可整体关闭（集成测试基座已关闭）。
 */
@Component
@ConditionalOnProperty(name = "app.command.timeout-enabled", havingValue = "true", matchIfMissing = true)
public class DeviceCommandTimeoutScheduler {

    private final DeviceCommandService service;

    public DeviceCommandTimeoutScheduler(DeviceCommandService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.command.scan-interval-ms:30000}",
            initialDelayString = "${app.command.scan-initial-delay-ms:15000}")
    public void scan() {
        service.timeoutOnce();
    }
}
