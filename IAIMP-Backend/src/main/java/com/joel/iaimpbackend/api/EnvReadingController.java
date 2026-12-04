package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.EnvReading;
import com.joel.iaimpbackend.mapper.EnvReadingMapper;import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/iot/env-readings")
@Tag(name = "环境读数")
public class EnvReadingController extends BaseCrudController<EnvReading> {

    private final EnvReadingMapper mapper;
    public EnvReadingController(EnvReadingMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增环境读数")
    public ApiResult<EnvReading> create(@RequestBody EnvReading entity) {
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新环境读数")
    public ApiResult<EnvReading> update(@PathVariable Long id, @RequestBody EnvReading entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}