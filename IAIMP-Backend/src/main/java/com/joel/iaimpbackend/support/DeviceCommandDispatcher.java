package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.joel.iaimpbackend.entity.DeviceCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 命令下发通道：通过 MQTT 向 {@code iot/cmd/{deviceId}} 发布启停指令。
 *
 * <p>MQTT 未启用 / broker 未连接时返回 {@code false}（不抛异常），由调用方把命令置「失败」。
 * 命令主题与遥测主题 {@code devices.topic} 完全分离；订阅器会把该前缀的报文直接从采集链路分流。
 */
@Component
public class DeviceCommandDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DeviceCommandDispatcher.class);

    private final ObjectProvider<MqttEnvSubscriber> subscriberProvider;
    private final ObjectMapper mapper;

    @Value("${app.mqtt.command-topic-prefix:iot/cmd}")
    private String topicPrefix = "iot/cmd";

    public DeviceCommandDispatcher(ObjectProvider<MqttEnvSubscriber> subscriberProvider, ObjectMapper mapper) {
        this.subscriberProvider = subscriberProvider;
        this.mapper = mapper;
    }

    /**
     * @return true 表示已交给 broker；false 表示 MQTT 关闭 / 未连接 / 发布异常
     */
    public boolean dispatch(DeviceCommand command) {
        MqttEnvSubscriber subscriber = subscriberProvider.getIfAvailable();
        if (subscriber == null || !subscriber.isConnected()) {
            return false;
        }
        if (command == null || command.getDeviceId() == null) {
            return false;
        }
        String topic = topicPrefix + "/" + command.getDeviceId();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("commandId", command.getId());
        payload.put("no", command.getNo());
        payload.put("deviceId", command.getDeviceId());
        payload.put("action", command.getAction());
        payload.put("issuedAt", command.getRequestedAt());
        try {
            subscriber.publish(topic, mapper.writeValueAsString(payload));
            return true;
        } catch (Exception ex) {
            log.warn("命令下发失败 device={} no={}：{}", command.getDeviceId(), command.getNo(), ex.getMessage());
            return false;
        }
    }
}
