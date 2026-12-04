package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Park;
import com.joel.iaimpbackend.mapper.ParkMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/park")
@Tag(name = "园区信息（单行）")
public class ParkController {

    private final ParkMapper mapper;

    public ParkController(ParkMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询园区信息")
    public ApiResult<Park> get() {
        return ApiResult.ok(mapper.selectById(1L));
    }

    @PatchMapping
    @Operation(summary = "更新园区信息")
    public ApiResult<Park> update(@RequestBody Park park) {
        park.setId(1L);
        if (mapper.updateById(park) == 0) {
            throw ApiException.notFound("尚无配置数据");
        }
        return ApiResult.ok(mapper.selectById(1L));
    }
}
