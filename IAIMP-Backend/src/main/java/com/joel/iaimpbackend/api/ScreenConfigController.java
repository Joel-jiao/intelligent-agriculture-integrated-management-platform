package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.ScreenConfig;
import com.joel.iaimpbackend.mapper.ScreenConfigMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/system/screen-config")
@Tag(name = "大屏配置（单行）")
public class ScreenConfigController {

    private final ScreenConfigMapper mapper;

    public ScreenConfigController(ScreenConfigMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询大屏配置", description = "空表时返回默认单例（id=1，轮播 15 秒），不返回 null")
    public ApiResult<ScreenConfig> get() {
        ScreenConfig config = mapper.selectById(1L);
        return ApiResult.ok(config == null ? defaults() : config);
    }

    @PatchMapping
    @Operation(summary = "更新大屏配置", description = "单行表：行不存在时自动插入 id=1（upsert）")
    public ApiResult<ScreenConfig> update(@RequestBody ScreenConfig config) {
        config.setId(1L);
        if (mapper.updateById(config) == 0) {
            try {
                mapper.insert(config);
            } catch (DuplicateKeyException ex) {
                // 并发首次写入：另一请求已插入，回退为更新
                mapper.updateById(config);
            }
        }
        return ApiResult.ok(mapper.selectById(1L));
    }

    private ScreenConfig defaults() {
        ScreenConfig config = new ScreenConfig();
        config.setId(1L);
        config.setSections(List.of());
        config.setInterval(15);
        config.setTheme("深色主题");
        config.setResolution("1920 × 1080");
        config.setDefaultScope("全部地块");
        return config;
    }
}
