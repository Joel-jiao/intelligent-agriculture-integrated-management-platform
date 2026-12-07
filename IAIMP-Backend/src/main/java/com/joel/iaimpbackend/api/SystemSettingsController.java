package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.SystemSettings;
import com.joel.iaimpbackend.mapper.SystemSettingsMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/settings")
@Tag(name = "系统设置（单行）")
public class SystemSettingsController {

    /** 与建表脚本的列默认值保持一致 */
    private static final boolean DEFAULT_ENABLED = true;
    private static final String DEFAULT_FREQUENCY = "每日";
    private static final int DEFAULT_KEEP = 30;

    /** 保留份数范围：正整数，1 ~ 365 */
    private static final int MIN_KEEP = 1;
    private static final int MAX_KEEP = 365;

    /** backupFrequency 列宽 VARCHAR(32) */
    private static final int MAX_FREQUENCY_LENGTH = 32;

    private final SystemSettingsMapper mapper;

    public SystemSettingsController(SystemSettingsMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询系统设置", description = "空表时返回默认单例（id=1，启用 / 每日 / 保留 30 份），不返回 null")
    public ApiResult<SystemSettings> get() {
        return ApiResult.ok(current());
    }

    @PatchMapping
    @Operation(summary = "更新系统设置",
            description = "单行表：行不存在时自动插入 id=1（upsert），缺省字段取默认值；"
                    + "backupKeep 只接受 1~365 的整数，backupFrequency 最长 32 字符")
    public ApiResult<SystemSettings> update(@RequestBody SystemSettings settings) {
        validate(settings);
        settings.setId(1L);
        if (mapper.updateById(settings) == 0) {
            try {
                mapper.insert(withDefaults(settings));
            } catch (DuplicateKeyException ex) {
                // 并发首次写入：另一请求已插入，回退为更新
                mapper.updateById(settings);
            }
        }
        return ApiResult.ok(current());
    }

    /** 只校验本次传入的字段：null 表示「不修改」（updateById 的 NOT_NULL 策略） */
    private void validate(SystemSettings settings) {
        Integer keep = settings.getBackupKeep();
        if (keep != null && (keep < MIN_KEEP || keep > MAX_KEEP)) {
            throw ApiException.badRequest("保留份数需为 " + MIN_KEEP + " ~ " + MAX_KEEP + " 的整数");
        }
        String frequency = settings.getBackupFrequency();
        if (frequency != null) {
            if (frequency.isBlank()) {
                throw ApiException.badRequest("备份频率不能为空");
            }
            if (frequency.length() > MAX_FREQUENCY_LENGTH) {
                throw ApiException.badRequest("备份频率最长 " + MAX_FREQUENCY_LENGTH + " 个字符");
            }
        }
    }

    private SystemSettings current() {
        SystemSettings settings = mapper.selectById(1L);
        return settings == null ? defaults() : settings;
    }

    /** 插入时补齐 NOT NULL 列，避免「只传部分字段 + 空表」触发约束冲突 */
    private SystemSettings withDefaults(SystemSettings settings) {
        SystemSettings filled = new SystemSettings();
        filled.setId(1L);
        filled.setBackupEnabled(settings.getBackupEnabled() == null
                ? DEFAULT_ENABLED : settings.getBackupEnabled());
        filled.setBackupFrequency(settings.getBackupFrequency() == null
                ? DEFAULT_FREQUENCY : settings.getBackupFrequency());
        filled.setBackupKeep(settings.getBackupKeep() == null
                ? DEFAULT_KEEP : settings.getBackupKeep());
        return filled;
    }

    private SystemSettings defaults() {
        return withDefaults(new SystemSettings());
    }
}
