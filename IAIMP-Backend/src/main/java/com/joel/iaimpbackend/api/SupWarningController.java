package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.SupWarning;
import com.joel.iaimpbackend.mapper.SupWarningMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/supervise/warnings")
@Tag(name = "监管预警")
public class SupWarningController extends BaseCrudController<SupWarning> {

    private final SupWarningMapper mapper;    private final NaturalKeyGenerator generator;

    public SupWarningController(SupWarningMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增监管预警")
    public ApiResult<SupWarning> create(@RequestBody SupWarning entity) {
        entity.setNo(generator.next("supWarnings.no", "supWarnings", "no", "SW-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新监管预警")
    public ApiResult<SupWarning> update(@PathVariable Long id, @RequestBody SupWarning entity) {
        entity.setId(id);
        assertUpdated(mapper.updateById(entity), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}