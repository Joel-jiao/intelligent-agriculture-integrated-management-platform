package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.AlarmRule;
import com.joel.iaimpbackend.mapper.AlarmRuleMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * 告警规则：引擎扫描 {@code envReadings} 的阈值配置。
 *
 * <p>{@code no} 由服务端发号；{@code lastTriggered} 只由 {@code AlarmEngine} 维护，
 * 客户端传值一律忽略（防止回退冷却时间）。
 */
@RestController
@RequestMapping("/api/v1/alarm/rules")
@Tag(name = "告警规则")
public class AlarmRuleController extends BaseCrudController<AlarmRule> {

    private static final Set<String> METRICS = Set.of(
            "temperature", "humidity", "soilTemperature", "soilMoisture",
            "co2", "light", "ph", "waterTemperature");
    private static final Set<String> OPERATORS = Set.of(">", ">=", "<", "<=");
    private static final Set<String> LEVELS = Set.of("紧急", "重要", "一般");
    private static final int MAX_COOLDOWN_MINUTES = 10080;

    private final AlarmRuleMapper mapper;
    private final NaturalKeyGenerator generator;

    public AlarmRuleController(AlarmRuleMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增告警规则")
    public ApiResult<AlarmRule> create(@RequestBody AlarmRule rule) {
        validateCreate(rule);
        rule.setId(null);
        rule.setNo(generator.next("alarmRules.no", "alarmRules", "no", "AR-", 2, false));
        if (rule.getEnabled() == null) {
            rule.setEnabled(Boolean.TRUE);
        }
        if (rule.getCooldownMinutes() == null) {
            rule.setCooldownMinutes(60);
        }
        rule.setLastTriggered(null);
        rule.setVersion(null);
        mapper.insert(rule);
        return ApiResult.ok(rule);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新告警规则")
    public ApiResult<AlarmRule> update(@PathVariable Long id, @RequestBody AlarmRule rule) {
        validateUpdate(rule);
        rule.setId(id);
        rule.setNo(null);
        rule.setLastTriggered(null);
        assertUpdated(mapper.updateById(rule), id);
        return ApiResult.ok(mapper.selectById(id));
    }

    private void validateCreate(AlarmRule rule) {
        if (rule == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        requireName(rule.getName());
        if (rule.getPlotId() == null) {
            throw ApiException.badRequest("请选择地块");
        }
        requireMetric(rule.getMetric());
        requireOperator(rule.getOperator());
        if (rule.getThresholdNum() == null) {
            throw ApiException.badRequest("请填写阈值");
        }
        requireLevel(rule.getLevel());
        checkTitle(rule.getTitle());
        checkCooldown(rule.getCooldownMinutes());
    }

    private void validateUpdate(AlarmRule rule) {
        if (rule == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        if (rule.getName() != null) {
            requireName(rule.getName());
        }
        if (rule.getMetric() != null) {
            requireMetric(rule.getMetric());
        }
        if (rule.getOperator() != null) {
            requireOperator(rule.getOperator());
        }
        if (rule.getLevel() != null) {
            requireLevel(rule.getLevel());
        }
        checkTitle(rule.getTitle());
        checkCooldown(rule.getCooldownMinutes());
    }

    private void requireName(String name) {
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("规则名称不能为空");
        }
        if (name.length() > 64) {
            throw ApiException.badRequest("规则名称不能超过 64 个字符");
        }
    }

    private void requireMetric(String metric) {
        if (metric == null || !METRICS.contains(metric)) {
            throw ApiException.badRequest("指标不合法，可选：temperature / humidity / soilTemperature / "
                    + "soilMoisture / co2 / light / ph / waterTemperature");
        }
    }

    private void requireOperator(String operator) {
        if (operator == null || !OPERATORS.contains(operator)) {
            throw ApiException.badRequest("比较符不合法，可选：> / >= / < / <=");
        }
    }

    private void requireLevel(String level) {
        if (level == null || !LEVELS.contains(level)) {
            throw ApiException.badRequest("级别不合法，可选：紧急 / 重要 / 一般");
        }
    }

    private void checkTitle(String title) {
        if (title != null && title.length() > 128) {
            throw ApiException.badRequest("告警标题不能超过 128 个字符");
        }
    }

    private void checkCooldown(Integer cooldownMinutes) {
        if (cooldownMinutes != null && (cooldownMinutes < 1 || cooldownMinutes > MAX_COOLDOWN_MINUTES)) {
            throw ApiException.badRequest("冷却时间必须是 1~" + MAX_COOLDOWN_MINUTES + " 的整数分钟");
        }
    }
}
