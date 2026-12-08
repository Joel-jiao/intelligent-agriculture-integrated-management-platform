package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.EnvReading;
import com.joel.iaimpbackend.mapper.EnvReadingMapper;
import com.joel.iaimpbackend.support.EnvIngestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/iot/env-readings")
@Tag(name = "环境读数")
public class EnvReadingController extends BaseCrudController<EnvReading> {

    private final EnvReadingMapper mapper;
    private final DataScopeService dataScope;
    private final EnvIngestService ingestService;

    public EnvReadingController(EnvReadingMapper mapper, DataScopeService dataScope,
                                EnvIngestService ingestService) {
        super(mapper);
        this.mapper = mapper;
        this.dataScope = dataScope;
        this.ingestService = ingestService;
    }

    /** 农户只看本人地块的环境读数（首页曲线与环境页共用） */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<EnvReading>> page(@RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<EnvReading> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(EnvReading::getPlotId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(EnvReading reading) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(reading.getPlotId());
    }

    @PostMapping
    @Operation(summary = "新增环境读数")
    public ApiResult<EnvReading> create(@RequestBody EnvReading entity) {
        return ApiResult.ok(ingestService.create(entity));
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
