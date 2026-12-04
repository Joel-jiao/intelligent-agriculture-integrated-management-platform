package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.ScreenConfig;
import com.joel.iaimpbackend.mapper.ScreenConfigMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/screen-config")
@Tag(name = "大屏配置（单行）")
public class ScreenConfigController {

    private final ScreenConfigMapper mapper;

    public ScreenConfigController(ScreenConfigMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询大屏配置")
    public ApiResult<ScreenConfig> get() {
        return ApiResult.ok(mapper.selectById(1L));
    }

    @PatchMapping
    @Operation(summary = "更新大屏配置")
    public ApiResult<ScreenConfig> update(@RequestBody ScreenConfig config) {
        config.setId(1L);
        if (mapper.updateById(config) == 0) {
            throw ApiException.notFound("尚无配置数据");
        }
        return ApiResult.ok(mapper.selectById(1L));
    }
}
