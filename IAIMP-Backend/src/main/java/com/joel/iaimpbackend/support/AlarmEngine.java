package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.entity.Alarm;
import com.joel.iaimpbackend.entity.AlarmRule;
import com.joel.iaimpbackend.entity.EnvReading;
import com.joel.iaimpbackend.mapper.AlarmMapper;
import com.joel.iaimpbackend.mapper.AlarmRuleMapper;
import com.joel.iaimpbackend.mapper.EnvReadingMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 告警引擎：按 {@code alarmRules} 扫描最新的环境读数，命中阈值即生成告警并联动站内消息。
 *
 * <p>只消费 {@code envReadings} 已有行（采集写入是 C2 的事）；为避免对陈旧读数反复告警，
 * 只认 {@code collectedAt >= now - maxAgeMinutes} 的读数。去重按规则 {@code lastTriggered}
 * + {@code cooldownMinutes}，冷却期内不重复生成。调度线程没有登录上下文，消息来源回落 {@code system}。
 */
@Component
public class AlarmEngine {

    private static final Logger log = LoggerFactory.getLogger(AlarmEngine.class);

    private static final Map<String, String> METRIC_LABELS = Map.of(
            "temperature", "温度",
            "humidity", "湿度",
            "soilTemperature", "土壤温度",
            "soilMoisture", "土壤湿度",
            "co2", "CO₂",
            "light", "光照",
            "ph", "pH",
            "waterTemperature", "水温");

    private static final int MAX_TITLE_LENGTH = 128;

    private final AlarmRuleMapper ruleMapper;
    private final EnvReadingMapper readingMapper;
    private final AlarmMapper alarmMapper;
    private final NaturalKeyGenerator generator;
    private final AlarmMessageWriter messageWriter;

    @Value("${app.alarm.engine.max-age-minutes:30}")
    private long maxAgeMinutes = 30;

    public AlarmEngine(AlarmRuleMapper ruleMapper, EnvReadingMapper readingMapper, AlarmMapper alarmMapper,
                       NaturalKeyGenerator generator, AlarmMessageWriter messageWriter) {
        this.ruleMapper = ruleMapper;
        this.readingMapper = readingMapper;
        this.alarmMapper = alarmMapper;
        this.generator = generator;
        this.messageWriter = messageWriter;
    }

    /**
     * 执行一轮扫描：逐条启用规则判定，返回本轮新生成的告警条数。
     *
     * <p>单条规则异常只记 WARN，不阻断其余规则；整体在一个事务内完成。
     */
    @Transactional
    public int scanOnce() {
        LocalDateTime now = LocalDateTime.now();
        List<AlarmRule> rules = ruleMapper.selectList(
                new LambdaQueryWrapper<AlarmRule>()
                        .eq(AlarmRule::getEnabled, true)
                        .orderByAsc(AlarmRule::getId));
        int created = 0;
        for (AlarmRule rule : rules) {
            try {
                if (trigger(rule, now)) {
                    created++;
                }
            } catch (Exception ex) {
                log.warn("告警规则 {}（{}）扫描失败：{}", rule.getNo(), rule.getName(), ex.getMessage());
            }
        }
        if (created > 0) {
            log.info("告警引擎本轮生成 {} 条告警", created);
        }
        return created;
    }

    private boolean trigger(AlarmRule rule, LocalDateTime now) {
        if (rule.getPlotId() == null || !METRIC_LABELS.containsKey(rule.getMetric())) {
            return false;
        }
        int cooldown = rule.getCooldownMinutes() == null || rule.getCooldownMinutes() <= 0
                ? 60 : rule.getCooldownMinutes();
        if (rule.getLastTriggered() != null
                && rule.getLastTriggered().plusMinutes(cooldown).isAfter(now)) {
            return false;
        }
        EnvReading reading = latestReading(rule, now);
        if (reading == null) {
            return false;
        }
        BigDecimal value = valueOf(reading, rule.getMetric());
        if (value == null || rule.getThresholdNum() == null) {
            return false;
        }
        if (!compare(value, rule.getOperator(), rule.getThresholdNum())) {
            return false;
        }

        Alarm alarm = new Alarm();
        alarm.setNo(generator.next("alarms.no", "alarms", "no", "ALM-", 2, true));
        alarm.setLevel(rule.getLevel());
        alarm.setTitle(titleOf(rule));
        alarm.setSource("环境监测");
        alarm.setDeviceId(reading.getDeviceId());
        alarm.setPlotId(reading.getPlotId());
        alarm.setCreatedAt(now);
        alarm.setStatus("待确认");
        alarm.setValueNum(value);
        alarm.setThresholdNum(rule.getThresholdNum());
        alarmMapper.insert(alarm);
        messageWriter.write(alarm);

        AlarmRule touched = new AlarmRule();
        touched.setId(rule.getId());
        touched.setLastTriggered(now);
        ruleMapper.updateById(touched);
        return true;
    }

    private EnvReading latestReading(AlarmRule rule, LocalDateTime now) {
        long age = maxAgeMinutes <= 0 ? 30 : maxAgeMinutes;
        LambdaQueryWrapper<EnvReading> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(EnvReading::getPlotId, rule.getPlotId())
                .ge(EnvReading::getCollectedAt, now.minusMinutes(age));
        switch (rule.getMetric()) {
            case "temperature" -> wrapper.isNotNull(EnvReading::getTemperature);
            case "humidity" -> wrapper.isNotNull(EnvReading::getHumidity);
            case "soilTemperature" -> wrapper.isNotNull(EnvReading::getSoilTemperature);
            case "soilMoisture" -> wrapper.isNotNull(EnvReading::getSoilMoisture);
            case "co2" -> wrapper.isNotNull(EnvReading::getCo2);
            case "light" -> wrapper.isNotNull(EnvReading::getLight);
            case "ph" -> wrapper.isNotNull(EnvReading::getPh);
            case "waterTemperature" -> wrapper.isNotNull(EnvReading::getWaterTemperature);
            default -> {
                return null;
            }
        }
        wrapper.orderByDesc(EnvReading::getCollectedAt).orderByDesc(EnvReading::getId).last("LIMIT 1");
        List<EnvReading> rows = readingMapper.selectList(wrapper);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private BigDecimal valueOf(EnvReading reading, String metric) {
        return switch (metric) {
            case "temperature" -> reading.getTemperature();
            case "humidity" -> reading.getHumidity();
            case "soilTemperature" -> reading.getSoilTemperature();
            case "soilMoisture" -> reading.getSoilMoisture();
            case "co2" -> reading.getCo2();
            case "light" -> reading.getLight();
            case "ph" -> reading.getPh();
            case "waterTemperature" -> reading.getWaterTemperature();
            default -> null;
        };
    }

    private boolean compare(BigDecimal value, String operator, BigDecimal threshold) {
        int result = value.compareTo(threshold);
        return switch (operator == null ? "" : operator) {
            case ">" -> result > 0;
            case ">=" -> result >= 0;
            case "<" -> result < 0;
            case "<=" -> result <= 0;
            default -> false;
        };
    }

    private String titleOf(AlarmRule rule) {
        String title = rule.getTitle();
        if (title != null && !title.isBlank()) {
            return title.length() > MAX_TITLE_LENGTH ? title.substring(0, MAX_TITLE_LENGTH) : title;
        }
        String fallback = "环境告警：" + METRIC_LABELS.get(rule.getMetric()) + " "
                + rule.getOperator() + " " + rule.getThresholdNum().stripTrailingZeros().toPlainString();
        return fallback.length() > MAX_TITLE_LENGTH ? fallback.substring(0, MAX_TITLE_LENGTH) : fallback;
    }
}
