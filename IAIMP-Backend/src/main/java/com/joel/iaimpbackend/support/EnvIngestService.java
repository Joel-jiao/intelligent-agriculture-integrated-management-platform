package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.entity.EnvReading;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import com.joel.iaimpbackend.mapper.EnvReadingMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 环境读数统一入库：HTTP 手工录入与 MQTT 采集共用。
 *
 * <p>写库成功后立即广播 SSE。MQTT 报文按 {@code devices.topic} 精确匹配设备；
 * topic 未匹配或匹配到多台设备时丢弃并 WARN（`devices.topic` 无唯一约束）。
 */
@Service
public class EnvIngestService {

    private static final Logger log = LoggerFactory.getLogger(EnvIngestService.class);

    private final DeviceMapper deviceMapper;
    private final EnvReadingMapper readingMapper;
    private final EnvStreamHub streamHub;

    public EnvIngestService(DeviceMapper deviceMapper, EnvReadingMapper readingMapper, EnvStreamHub streamHub) {
        this.deviceMapper = deviceMapper;
        this.readingMapper = readingMapper;
        this.streamHub = streamHub;
    }

    public Optional<EnvReading> ingest(String topic, String payload) {
        if (topic == null || topic.isBlank()) {
            return Optional.empty();
        }
        Optional<EnvPayloadParser.Payload> parsed = EnvPayloadParser.parse(payload);
        if (parsed.isEmpty()) {
            log.warn("MQTT 报文解析失败或没有有效指标，topic={}", topic);
            return Optional.empty();
        }
        List<Device> devices = deviceMapper.selectList(
                new LambdaQueryWrapper<Device>().eq(Device::getTopic, topic));
        if (devices.size() != 1) {
            log.warn("MQTT topic {} 匹配到 {} 台设备，已丢弃该报文", topic, devices.size());
            return Optional.empty();
        }
        Device device = devices.get(0);
        EnvPayloadParser.Payload data = parsed.get();
        EnvReading reading = new EnvReading();
        reading.setDeviceId(device.getId());
        reading.setPlotId(device.getPlotId());
        reading.setCollectedAt(data.collectedAt() == null ? LocalDateTime.now() : data.collectedAt());
        reading.setTemperature(data.temperature());
        reading.setHumidity(data.humidity());
        reading.setSoilTemperature(data.soilTemperature());
        reading.setSoilMoisture(data.soilMoisture());
        reading.setCo2(data.co2());
        reading.setLight(data.light());
        reading.setPh(data.ph());
        reading.setWaterTemperature(data.waterTemperature());
        return Optional.of(save(reading));
    }

    public EnvReading create(EnvReading reading) {
        if (reading == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        if (!hasAnyMetric(reading)) {
            throw ApiException.badRequest("至少填写一个环境指标");
        }
        if (reading.getCollectedAt() == null) {
            reading.setCollectedAt(LocalDateTime.now());
        }
        if (reading.getDeviceId() != null) {
            Device device = deviceMapper.selectById(reading.getDeviceId());
            if (device != null && reading.getPlotId() == null) {
                reading.setPlotId(device.getPlotId());
            }
        }
        return save(reading);
    }

    private EnvReading save(EnvReading reading) {
        readingMapper.insert(reading);
        streamHub.broadcast(reading);
        return reading;
    }

    private boolean hasAnyMetric(EnvReading reading) {
        return reading.getTemperature() != null || reading.getHumidity() != null
                || reading.getSoilTemperature() != null || reading.getSoilMoisture() != null
                || reading.getCo2() != null || reading.getLight() != null
                || reading.getPh() != null || reading.getWaterTemperature() != null;
    }
}
