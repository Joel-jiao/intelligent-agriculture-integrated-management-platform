package com.joel.iaimpbackend.support;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 演示用设备回执模拟器：命令「已下发」后延迟回执成功。
 *
 * <p>仅当 {@code app.mqtt.simulator.enabled=true} 且 {@code app.mqtt.simulator.auto-ack=true} 时生效（默认关闭）。
 * 不监听真实 MQTT 主题、不替代真实网关；生产必须关闭。
 */
@Component
@ConditionalOnProperty(name = {"app.mqtt.simulator.enabled", "app.mqtt.simulator.auto-ack"}, havingValue = "true")
public class DeviceCommandSimulator {

    private static final Logger log = LoggerFactory.getLogger(DeviceCommandSimulator.class);

    private final DeviceCommandService service;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "device-command-simulator");
        thread.setDaemon(true);
        return thread;
    });

    @Value("${app.mqtt.simulator.ack-delay-ms:1500}")
    private long ackDelayMs = 1500;

    public DeviceCommandSimulator(DeviceCommandService service) {
        this.service = service;
    }

    @EventListener
    public void onDispatched(DeviceCommandDispatchedEvent event) {
        if (event == null || event.commandId() == null) {
            return;
        }
        scheduler.schedule(() -> {
            try {
                service.ack(event.commandId(), "成功", "模拟设备回执");
            } catch (Exception ex) {
                log.warn("模拟回执失败 commandId={}：{}", event.commandId(), ex.getMessage());
            }
        }, Math.max(ackDelayMs, 0), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() {
        scheduler.shutdownNow();
    }
}
