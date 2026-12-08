package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 演示用环境读数模拟器：向 MQTT 设备的 {@code topic} 发布随机但合理的读数。
 *
 * <p>默认关闭（`app.mqtt.simulator.enabled=false`），且仅在 MQTT 已启用并连接成功时工作；
 * 生产禁用。数据范围刻意避开演示告警阈值，避免验证时刷出告警。
 */
@Component
@ConditionalOnProperty(name = "app.mqtt.simulator.enabled", havingValue = "true")
public class MqttEnvSimulator {

    private static final Logger log = LoggerFactory.getLogger(MqttEnvSimulator.class);

    private final DeviceMapper deviceMapper;
    private final ObjectProvider<MqttEnvSubscriber> subscriberProvider;
    private final ObjectMapper mapper;

    public MqttEnvSimulator(DeviceMapper deviceMapper, ObjectProvider<MqttEnvSubscriber> subscriberProvider,
                            ObjectMapper mapper) {
        this.deviceMapper = deviceMapper;
        this.subscriberProvider = subscriberProvider;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${app.mqtt.simulator.interval-ms:10000}", initialDelayString = "5000")
    public void tick() {
        MqttEnvSubscriber subscriber = subscriberProvider.getIfAvailable();
        if (subscriber == null || !subscriber.isConnected()) {
            return;
        }
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getProtocol, "MQTT")
                .isNotNull(Device::getTopic));
        for (Device device : devices) {
            try {
                subscriber.publish(device.getTopic(), mapper.writeValueAsString(sample()));
            } catch (Exception ex) {
                log.warn("模拟读数发布失败 device={}：{}", device.getNo(), ex.getMessage());
            }
        }
    }

    private Map<String, Object> sample() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("temperature", round(random.nextDouble(18.0, 28.0), 1));
        payload.put("humidity", round(random.nextDouble(45.0, 80.0), 1));
        payload.put("soilTemperature", round(random.nextDouble(15.0, 24.0), 1));
        payload.put("soilMoisture", round(random.nextDouble(40.0, 70.0), 1));
        payload.put("co2", round(random.nextDouble(420.0, 760.0), 0));
        payload.put("light", round(random.nextDouble(6000.0, 26000.0), 0));
        payload.put("ph", round(random.nextDouble(6.2, 7.4), 2));
        payload.put("waterTemperature", round(random.nextDouble(15.0, 24.0), 1));
        return payload;
    }

    private double round(double value, int digits) {
        double factor = Math.pow(10, digits);
        return Math.round(value * factor) / factor;
    }
}
