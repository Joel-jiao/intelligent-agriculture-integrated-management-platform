package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * MQTT 环境报文字段解析：只认 8 个指标 + 可选 {@code collectedAt}（{@code yyyy-MM-dd HH:mm:ss}）。
 *
 * <p>宽松解析：未知字段忽略、非数字字段丢弃、{@code collectedAt} 缺失或非法交给调用方补 now；
 * 报文超过 4KB 或一个有效指标都没有时返回 {@link Optional#empty()}。
 */
public final class EnvPayloadParser {

    /** 单条报文上限，防止异常设备刷爆内存 / 数据库。 */
    public static final int MAX_PAYLOAD_LENGTH = 4096;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public record Payload(BigDecimal temperature, BigDecimal humidity, BigDecimal soilTemperature,
                          BigDecimal soilMoisture, BigDecimal co2, BigDecimal light, BigDecimal ph,
                          BigDecimal waterTemperature, LocalDateTime collectedAt) {
        public boolean hasMetric() {
            return temperature != null || humidity != null || soilTemperature != null
                    || soilMoisture != null || co2 != null || light != null || ph != null
                    || waterTemperature != null;
        }
    }

    private EnvPayloadParser() {}

    public static Optional<Payload> parse(String payload) {
        if (payload == null || payload.isBlank() || payload.length() > MAX_PAYLOAD_LENGTH) {
            return Optional.empty();
        }
        try {
            JsonNode root = MAPPER.readTree(payload);
            if (root == null || !root.isObject()) {
                return Optional.empty();
            }
            Payload parsed = new Payload(
                    decimal(root, "temperature"),
                    decimal(root, "humidity"),
                    decimal(root, "soilTemperature"),
                    decimal(root, "soilMoisture"),
                    decimal(root, "co2"),
                    decimal(root, "light"),
                    decimal(root, "ph"),
                    decimal(root, "waterTemperature"),
                    time(root.path("collectedAt").asText(null)));
            return parsed.hasMetric() ? Optional.of(parsed) : Optional.empty();
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static BigDecimal decimal(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isTextual()) {
            String text = node.asText().trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static LocalDateTime time(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text.trim(), DATETIME);
        } catch (Exception ignored) {
            return null;
        }
    }
}
