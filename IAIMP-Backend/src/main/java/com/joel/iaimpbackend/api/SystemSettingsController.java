package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.SystemSettings;
import com.joel.iaimpbackend.mapper.SystemSettingsMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/settings")
@Tag(name = "系统设置（单行）")
public class SystemSettingsController {

    private final SystemSettingsMapper mapper;

    public SystemSettingsController(SystemSettingsMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询系统设置")
    public ApiResult<SystemSettings> get() {
        return ApiResult.ok(mapper.selectById(1L));
    }

    @PatchMapping
    @Operation(summary = "更新系统设置")
    public ApiResult<SystemSettings> update(@RequestBody SystemSettings settings) {
        settings.setId(1L);
        if (mapper.updateById(settings) == 0) {
            throw ApiException.notFound("尚无配置数据");
        }
        return ApiResult.ok(mapper.selectById(1L));
    }
}
